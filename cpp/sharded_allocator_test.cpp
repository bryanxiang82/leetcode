// Build (from this directory):
//   cl /std:c++20 /EHsc /permissive- /W4 /O2 sharded_allocator_test.cpp
//   g++ -std=c++20 -Wall -Wextra -O2 -pthread sharded_allocator_test.cpp -o sharded_allocator_test
//   clang++ -std=c++20 -Wall -Wextra -O2 -pthread sharded_allocator_test.cpp -o sharded_allocator_test

#include "sharded_allocator.hpp"

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <cstring>
#include <iostream>
#include <mutex>
#include <queue>
#include <random>
#include <stdexcept>
#include <string>
#include <thread>
#include <unordered_set>
#include <utility>
#include <vector>

namespace {

void expect(bool condition, const char* expression, const char* file, int line) {
  if (!condition) {
    throw std::runtime_error(std::string(file) + ":" + std::to_string(line) + "  " + expression);
  }
}

#define EXPECT(condition) expect(static_cast<bool>(condition), #condition, __FILE__, __LINE__)

void fill_pattern(void* ptr, std::size_t bytes, unsigned char pattern) {
  std::memset(ptr, pattern, bytes);
}

void check_pattern(const void* ptr, std::size_t bytes, unsigned char pattern) {
  const auto* bytes_ptr = static_cast<const unsigned char*>(ptr);
  const std::size_t limit = bytes < 128 ? bytes : 128;
  for (std::size_t i = 0; i < limit; ++i) {
    EXPECT(bytes_ptr[i] == pattern);
  }
  if (bytes > limit) {
    EXPECT(bytes_ptr[bytes - 1] == pattern);
  }
}

void test_lifo_and_alignment() {
  lee::ShardedAllocator alloc;

  void* first = alloc.allocate(32);
  EXPECT(first != nullptr);
  EXPECT(reinterpret_cast<std::uintptr_t>(first) % alignof(std::max_align_t) == 0);
  fill_pattern(first, 32, 0x11);
  check_pattern(first, 32, 0x11);
  alloc.deallocate(first, 32);

  // The shard is a LIFO, so the block just freed is handed out again.
  void* second = alloc.allocate(32);
  EXPECT(second == first);
  alloc.deallocate(second, 32);

  void* zero = alloc.allocate(0);
  EXPECT(zero != nullptr);
  alloc.deallocate(zero, 0);

  constexpr std::size_t kAlignments[] = {64, 128, 256};
  for (std::size_t alignment : kAlignments) {
    void* block = alloc.allocate(100, alignment);
    EXPECT(reinterpret_cast<std::uintptr_t>(block) % alignment == 0);
    fill_pattern(block, 100, 0x5A);
    check_pattern(block, 100, 0x5A);
    alloc.deallocate(block, 100, alignment);
  }

  void* huge = alloc.allocate(1 << 20);
  fill_pattern(huge, 64, 0x22);
  check_pattern(huge, 64, 0x22);
  alloc.deallocate(huge, 1 << 20);

  bool threw = false;
  try {
    (void)alloc.allocate(16, 3);
  } catch (const std::bad_alloc&) {
    threw = true;
  }
  EXPECT(threw);

  const auto stats = alloc.stats();
  EXPECT(stats.live_bytes == 0);
  EXPECT(stats.alloc_ops == stats.free_ops);
  EXPECT(stats.fast_path > 0);
}

void test_many_chunks() {
  lee::ShardedAllocator alloc;
  std::vector<void*> live;
  live.reserve(20000);
  for (int i = 0; i < 20000; ++i) {
    void* block = alloc.allocate(16);
    fill_pattern(block, 16, static_cast<unsigned char>(i));
    live.push_back(block);
  }
  EXPECT(alloc.stats().chunks >= 2);
  EXPECT(alloc.stats().live_bytes == 20000u * 16u);

  for (int i = 0; i < 20000; ++i) {
    check_pattern(live[static_cast<std::size_t>(i)], 16, static_cast<unsigned char>(i));
    alloc.deallocate(live[static_cast<std::size_t>(i)], 16);
  }
  EXPECT(alloc.stats().live_bytes == 0);

  // Reuse after the cache and the central bins are full.
  void* again = alloc.allocate(16);
  EXPECT(again != nullptr);
  alloc.deallocate(again, 16);
  EXPECT(alloc.stats().live_bytes == 0);
}

void test_pmr_containers() {
  lee::ShardedAllocator alloc;
  lee::ShardedAllocator other;

  EXPECT(alloc.is_equal(alloc));
  EXPECT(!alloc.is_equal(other));

  {
    std::pmr::vector<int> numbers(&alloc);
    for (int i = 0; i < 10000; ++i) {
      numbers.push_back(i);
    }
    EXPECT(numbers.size() == 10000);
    EXPECT(numbers.front() == 0);
    EXPECT(numbers.back() == 9999);

    std::pmr::vector<std::pmr::string> words(&alloc);
    words.emplace_back("short");
    words.emplace_back(512, 'q');
    EXPECT(words[0] == "short");
    EXPECT(words[1].size() == 512);
    EXPECT(words[1].front() == 'q');
  }
  EXPECT(alloc.stats().live_bytes == 0);
}

void test_cross_thread_free() {
  lee::ShardedAllocator alloc;
  constexpr int kProducers = 4;
  constexpr int kEach = 4000;

  struct Block {
    void* ptr = nullptr;
    std::size_t bytes = 0;
    unsigned char pattern = 0;
  };

  std::mutex mutex;
  std::condition_variable cv;
  std::queue<Block> queue;
  int produced = 0;
  constexpr int kTotal = kProducers * kEach;

  std::mutex error_mutex;
  std::string error;
  std::atomic<bool> failed{false};
  auto note_error = [&](const std::exception& ex) {
    {
      std::lock_guard lock(error_mutex);
      if (error.empty()) {
        error = ex.what();
      }
    }
    failed.store(true, std::memory_order_release);
    cv.notify_all();
  };

  std::vector<std::thread> producers;
  producers.reserve(kProducers);
  for (int id = 0; id < kProducers; ++id) {
    producers.emplace_back([&, id] {
      try {
        for (int i = 0; i < kEach; ++i) {
          const std::size_t bytes = 16u + static_cast<std::size_t>((i * 17 + id) % 200);
          void* ptr = alloc.allocate(bytes);
          const auto pattern = static_cast<unsigned char>(id + 1);
          fill_pattern(ptr, bytes, pattern);
          {
            std::lock_guard lock(mutex);
            queue.push(Block{ptr, bytes, pattern});
            ++produced;
          }
          cv.notify_one();
        }
      } catch (const std::exception& ex) {
        note_error(ex);
      }
    });
  }

  std::thread consumer([&] {
    try {
      int taken = 0;
      while (taken < kTotal) {
        Block block;
        {
          std::unique_lock lock(mutex);
          cv.wait(lock, [&] {
            return !queue.empty() || failed.load(std::memory_order_acquire);
          });
          if (queue.empty()) {
            return;
          }
          block = queue.front();
          queue.pop();
        }
        check_pattern(block.ptr, block.bytes, block.pattern);
        alloc.deallocate(block.ptr, block.bytes);
        ++taken;
      }
    } catch (const std::exception& ex) {
      note_error(ex);
    }
  });

  for (auto& producer : producers) {
    producer.join();
  }
  consumer.join();
  if (!error.empty()) {
    throw std::runtime_error(error);
  }

  EXPECT(produced == kTotal);
  EXPECT(alloc.stats().live_bytes == 0);
  EXPECT(alloc.stats().alloc_ops == alloc.stats().free_ops);
}

void test_stress() {
  lee::ShardedAllocator alloc;
  const unsigned hw = std::thread::hardware_concurrency();
  const int threads = static_cast<int>(hw == 0 ? 4 : (hw > 8 ? 8 : hw));
  constexpr int kOps = 20000;

  std::mutex error_mutex;
  std::string error;
  std::vector<std::thread> workers;
  workers.reserve(static_cast<std::size_t>(threads));
  for (int id = 0; id < threads; ++id) {
    workers.emplace_back([&alloc, &error_mutex, &error, id] {
      constexpr std::size_t kSizes[] = {1,   8,   15,  16,   24,   32,   63,   64,    127,   128,
                                        255, 256, 511, 512,  1000, 1024, 2048, 4096,  8192,  8193,
                                        9000, 16384, 100000};
      std::mt19937 rng(1000u + static_cast<unsigned>(id));
      constexpr int kSizeCount = static_cast<int>(sizeof(kSizes) / sizeof(kSizes[0]));
      std::uniform_int_distribution<int> size_dist(0, kSizeCount - 1);
      std::uniform_int_distribution<int> coin(0, 99);

      struct Live {
        void* ptr;
        std::size_t bytes;
        unsigned char pattern;
      };
      std::vector<Live> live;
      live.reserve(512);
      std::unordered_set<void*> seen;

      try {
        for (int op = 0; op < kOps; ++op) {
          const bool should_free = !live.empty() && (live.size() >= 256 || coin(rng) < 45);
          if (should_free) {
            std::uniform_int_distribution<std::size_t> pick(0, live.size() - 1);
            const std::size_t index = pick(rng);
            Live block = live[index];
            live[index] = live.back();
            live.pop_back();
            check_pattern(block.ptr, block.bytes, block.pattern);
            seen.erase(block.ptr);
            alloc.deallocate(block.ptr, block.bytes);
          } else {
            const std::size_t bytes = kSizes[size_dist(rng)];
            void* ptr = alloc.allocate(bytes);
            EXPECT(ptr != nullptr);
            EXPECT(seen.insert(ptr).second);
            const auto pattern = static_cast<unsigned char>(0xA0 + (id & 0x0F));
            fill_pattern(ptr, bytes, pattern);
            live.push_back(Live{ptr, bytes, pattern});
          }
        }

        while (!live.empty()) {
          Live block = live.back();
          live.pop_back();
          check_pattern(block.ptr, block.bytes, block.pattern);
          alloc.deallocate(block.ptr, block.bytes);
        }
      } catch (const std::exception& ex) {
        for (const Live& block : live) {
          alloc.deallocate(block.ptr, block.bytes);
        }
        std::lock_guard lock(error_mutex);
        if (error.empty()) {
          error = ex.what();
        }
      }
    });
  }

  for (auto& worker : workers) {
    worker.join();
  }
  if (!error.empty()) {
    throw std::runtime_error(error);
  }

  const auto stats = alloc.stats();
  EXPECT(stats.live_bytes == 0);
  EXPECT(stats.alloc_ops == stats.free_ops);
  EXPECT(stats.alloc_ops > 0);
  std::cout << "stress threads=" << threads << " ops/thread=" << kOps
            << " allocs=" << stats.alloc_ops << " fast=" << stats.fast_path
            << " slow=" << stats.slow_path << " large=" << stats.large_ops
            << " chunks=" << stats.chunks << " heap=" << stats.heap_bytes << "\n";
}

void test_fast_path_ratio() {
  lee::ShardedAllocator alloc;
  constexpr int kThreads = 4;
  constexpr int kOps = 100000;

  const auto started = std::chrono::steady_clock::now();
  std::vector<std::thread> workers;
  for (int id = 0; id < kThreads; ++id) {
    workers.emplace_back([&alloc] {
      constexpr std::size_t kBytes = 64;
      void* batch[32] = {};
      for (int op = 0; op < kOps; ++op) {
        for (void*& slot : batch) {
          slot = alloc.allocate(kBytes);
        }
        for (void* slot : batch) {
          alloc.deallocate(slot, kBytes);
        }
      }
    });
  }
  for (auto& worker : workers) {
    worker.join();
  }
  const auto elapsed = std::chrono::steady_clock::now() - started;
  const auto stats = alloc.stats();
  EXPECT(stats.live_bytes == 0);
  EXPECT(stats.fast_path > stats.slow_path);

  const auto us = std::chrono::duration_cast<std::chrono::microseconds>(elapsed).count();
  const double total_ops = static_cast<double>(stats.alloc_ops + stats.free_ops);
  const double ns_per_op = us * 1000.0 / total_ops;
  std::cout << "fast-path " << stats.fast_path << " / slow " << stats.slow_path
            << "  " << ns_per_op << " ns/op\n";
}

}  // namespace

int main() {
  try {
    test_lifo_and_alignment();
    test_many_chunks();
    test_pmr_containers();
    test_cross_thread_free();
    test_stress();
    test_fast_path_ratio();
  } catch (const std::exception& ex) {
    std::cerr << "FAIL " << ex.what() << "\n";
    return 1;
  }
  std::cout << "all tests passed\n";
  return 0;
}
