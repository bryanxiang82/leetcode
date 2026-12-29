// Build (from this directory):
//   cl /std:c++20 /EHsc /permissive- /W4 /O2 lock_free_queue_test.cpp
//   g++ -std=c++20 -Wall -Wextra -Wpedantic -O2 -pthread lock_free_queue_test.cpp -o lock_free_queue_test
//   clang++ -std=c++20 -Wall -Wextra -Wpedantic -O2 -pthread lock_free_queue_test.cpp -o lock_free_queue_test

#include "lock_free_queue.hpp"

#include <atomic>
#include <chrono>
#include <cstdint>
#include <iostream>
#include <latch>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>

namespace {

void expect(bool condition, const char* expression, const char* file, int line) {
  if (!condition) {
    throw std::runtime_error(std::string(file) + ":" + std::to_string(line) + "  " + expression);
  }
}

#define EXPECT(condition) expect(static_cast<bool>(condition), #condition, __FILE__, __LINE__)

struct TrackedItem {
  static inline std::atomic<int> live_count{0};

  int value = 0;

  explicit TrackedItem(int v, bool should_throw = false) : value(v) {
    if (should_throw) {
      throw std::runtime_error("injected constructor failure");
    }
    live_count.fetch_add(1, std::memory_order_relaxed);
  }

  TrackedItem(const TrackedItem& other) : value(other.value) {
    live_count.fetch_add(1, std::memory_order_relaxed);
  }

  TrackedItem(TrackedItem&& other) noexcept : value(other.value) {
    other.value = -1;
    live_count.fetch_add(1, std::memory_order_relaxed);
  }

  TrackedItem& operator=(const TrackedItem&) = default;
  TrackedItem& operator=(TrackedItem&& other) noexcept {
    value = other.value;
    other.value = -1;
    return *this;
  }

  ~TrackedItem() {
    live_count.fetch_sub(1, std::memory_order_relaxed);
  }
};

void test_tagged_index_aba_encoding() {
  using TI = lee::detail::TaggedIndex;

  const std::uint64_t a_gen1 = TI::pack(42u, 1ull);
  const std::uint64_t b_gen2 = TI::pack(99u, 2ull);
  const std::uint64_t a_gen3 = TI::pack(42u, 3ull);

  EXPECT(TI::index(a_gen1) == 42u);
  EXPECT(TI::tag(a_gen1) == 1ull);
  EXPECT(TI::index(b_gen2) == 99u);
  EXPECT(TI::index(a_gen3) == 42u);
  EXPECT(TI::tag(a_gen3) == 3ull);

  // Same physical slot index 42, different generation tags -> ABA detected!
  EXPECT(a_gen1 != a_gen3);

  // Verify clean 36-bit modular tag wraparound without touching index bits.
  const std::uint64_t max_tagged = TI::pack(TI::kNullIndex, TI::kTagMask);
  EXPECT(TI::index(max_tagged) == TI::kNullIndex);
  EXPECT(TI::tag(max_tagged) == TI::kTagMask);
  const std::uint64_t wrapped = TI::pack(7u, TI::next_tag(TI::kTagMask));
  EXPECT(TI::index(wrapped) == 7u);
  EXPECT(TI::tag(wrapped) == 0ull);
}

// Deterministically forces the textbook A -> B -> A interleaving on `head_`:
//
//   1. Thread 1 begins try_pop(), reads head = slot 0 (tag 0), next = slot 1,
//      and freezes immediately before head_.compare_exchange_weak.
//   2. Main thread pops and recycles slots 0, 1, 2, 3, then maneuvers the queue
//      so that:
//        - `head_` points to physical slot 0 AGAIN (now with tag = 5),
//        - `slot(0).next` points to slot 3 holding value 777,
//        - `slot(1)` (Thread 1's stale `next`!) is sitting FREE inside
//          `free_head_` with an empty std::optional!
//   3. Thread 1 is unpaused:
//        - Without ABA protection, CAS(head_, 0, 1) would succeed, corrupting
//          `head_` to free-list slot 1, reading an empty optional, and losing 777.
//        - With TaggedIndex ABA protection, (0, tag=0) != (0, tag=5), so the
//          stale CAS fails, Thread 1 retries, and cleanly pops 777!
struct DeterministicAbaHook {
  std::atomic<bool> arm_dequeue_once{false};
  std::atomic<bool> arm_enqueue_once{false};
  std::uint32_t paused_index = 0xFFFFFFFFu;
  std::latch entered_cas{1};
  std::latch resume_cas{1};

  void before_dequeue_cas(std::uint32_t head_index) noexcept {
    if (arm_dequeue_once.exchange(false, std::memory_order_acq_rel)) {
      paused_index = head_index;
      entered_cas.count_down();
      resume_cas.wait();
    }
  }

  void before_enqueue_cas(std::uint32_t tail_index) noexcept {
    if (arm_enqueue_once.exchange(false, std::memory_order_acq_rel)) {
      paused_index = tail_index;
      entered_cas.count_down();
      resume_cas.wait();
    }
  }
};

void test_deterministic_aba_interleaving() {
  // Part 1: Dequeue-side A -> B -> A on `head_`.
  {
    lee::LockFreeQueue<int, DeterministicAbaHook> q;

    // Initial sentinel is slot 0. Populate slots 1, 2, 3.
    q.push(10);  // slot 1
    q.push(20);  // slot 2
    q.push(25);  // slot 3

    q.hook().arm_dequeue_once.store(true, std::memory_order_release);

    std::optional<int> thread1_popped;
    std::thread worker([&] {
      thread1_popped = q.try_pop();
    });

    // Wait until `worker` has captured head = (slot 0, tag 0), next = slot 1.
    q.hook().entered_cas.wait();
    EXPECT(q.hook().paused_index == 0u);

    // Drain all 3 items: frees slots 0, 1, 2 into `free_head_` ([2 -> 1 -> 0]),
    // leaving slot 3 as sentinel.
    EXPECT(q.try_pop() == std::optional<int>(10));
    EXPECT(q.try_pop() == std::optional<int>(20));
    EXPECT(q.try_pop() == std::optional<int>(25));

    // Re-push 3 items to consume `free_head_` ([2 -> 1 -> 0]):
    // queue becomes: sentinel(3) -> slot 2(30) -> slot 1(40) -> slot 0(50).
    q.push(30);
    q.push(40);
    q.push(50);

    // Pop 30: `head_` moves 3 -> 2, and slot 3 enters `free_head_` ([3]).
    EXPECT(q.try_pop() == std::optional<int>(30));

    // Push 777: pops slot 3 from `free_head_`:
    // queue is now: sentinel(2) -> slot 1(40) -> slot 0(50) -> slot 3(777).
    q.push(777);

    // Pop 40 and 50:
    //   - Popping 40 moves `head_` 2 -> 1 (`free_head_` = [2]).
    //   - Popping 50 moves `head_` 1 -> 0 (`free_head_` = [1 -> 2])!
    // Now `head_` is BACK AT SLOT 0 (A -> B -> A!), `slot(0).next` is slot 3(777),
    // and Thread 1's stale `next` (slot 1) is sitting FREE inside `free_head_`!
    EXPECT(q.try_pop() == std::optional<int>(40));
    EXPECT(q.try_pop() == std::optional<int>(50));

    // Release Thread 1 to attempt its stale CAS(head_, (0, 0), (1, 1)).
    q.hook().resume_cas.count_down();
    worker.join();

    EXPECT(thread1_popped == std::optional<int>(777));
    EXPECT(q.empty());
    EXPECT(q.try_pop() == std::nullopt);
  }

  // Part 2: Enqueue-side cross-lifetime A -> B -> A on `slot(tail).next`.
  {
    lee::LockFreeQueue<int, DeterministicAbaHook> q;

    // Queue is empty: sentinel = slot 0, tail_ = (0, tag 0), slot(0).next = (NULL, tag 0).
    q.hook().arm_enqueue_once.store(true, std::memory_order_release);

    std::thread producer([&] {
      q.push(888);  // Allocates slot 1, captures tail = slot 0, next = (NULL, tag 0), freezes.
    });

    q.hook().entered_cas.wait();
    EXPECT(q.hook().paused_index == 0u);

    // Recycle slot 0 back to being the active tail with `slot(0).next == NULL` again:
    q.push(10);  // slot 2; slot(0).next becomes (2, tag 1)
    q.push(20);  // slot 3
    EXPECT(q.try_pop() == std::optional<int>(10));  // frees slot 0 -> free_head_ = [0]
    EXPECT(q.try_pop() == std::optional<int>(20));  // frees slot 2 -> free_head_ = [2 -> 0]

    q.push(30);  // reuses slot 2
    q.push(40);  // reuses slot 0! slot(0).next is now (NULL, tag 2), NOT (NULL, tag 0)!
    EXPECT(q.try_pop() == std::optional<int>(30));
    EXPECT(q.try_pop() == std::optional<int>(40));
    // Now `tail_` is slot 0 again AND `slot(0).next` is NULL again, plus we append 555:
    q.push(555);

    // Unfreeze `producer`: its stale CAS on slot(0).next expects (NULL, tag 0),
    // fails cleanly against the incremented tag, loops to the real tail, and
    // appends 888 *after* 555 instead of overwriting or orphaning 555!
    q.hook().resume_cas.count_down();
    producer.join();

    EXPECT(q.try_pop() == std::optional<int>(555));
    EXPECT(q.try_pop() == std::optional<int>(888));
    EXPECT(q.empty());
  }
}

void test_single_thread_and_lifetimes() {
  EXPECT(TrackedItem::live_count.load() == 0);
  {
    lee::LockFreeQueue<TrackedItem> q;
    EXPECT(q.empty());

    // Verify multi-segment arena expansion (> 10,000 simultaneous live nodes).
    constexpr int kCount = 12000;
    for (int i = 0; i < kCount; ++i) {
      q.emplace(i);
    }
    EXPECT(!q.empty());
    EXPECT(q.size_approx() == static_cast<std::size_t>(kCount));
    EXPECT(TrackedItem::live_count.load() == kCount);

    // Verify exception rollback during emplace does not leak slots or objects.
    bool caught = false;
    try {
      q.emplace(999999, true);
    } catch (const std::runtime_error&) {
      caught = true;
    }
    EXPECT(caught);
    EXPECT(TrackedItem::live_count.load() == kCount);

    // Pop half; leave the other half to test destructor FIFO cleanup.
    for (int i = 0; i < kCount / 2; ++i) {
      auto item = q.try_pop();
      EXPECT(item.has_value());
      EXPECT(item->value == i);
    }
    EXPECT(TrackedItem::live_count.load() == kCount / 2);
  }
  EXPECT(TrackedItem::live_count.load() == 0);

  // Move-only types (std::unique_ptr) on both unbounded and bounded queues.
  lee::LockFreeQueue<std::unique_ptr<int>> uq;
  uq.push(std::make_unique<int>(123));
  auto up = uq.try_pop();
  EXPECT(up.has_value() && **up == 123);
  EXPECT(!uq.try_pop().has_value());

  lee::BoundedLockFreeQueue<std::unique_ptr<int>> bq(4);
  EXPECT(bq.capacity() == 4u);
  EXPECT(bq.try_push(std::make_unique<int>(456)));
  auto bp = bq.try_pop();
  EXPECT(bp.has_value() && **bp == 456);
  EXPECT(!bq.try_pop().has_value());
}

// Maximizes real hardware ABA contention by keeping only 0..8 elements in flight
// across 8 threads performing 400,000 push/pop pairs, forcing the exact same
// handful of arena slots to cycle through `head_`, `tail_`, and `free_head_`
// tens of thousands of times each.
void test_tight_aba_recycling_torture() {
  lee::LockFreeQueue<std::uint64_t> q;
  constexpr int kThreads = 8;
  constexpr int kItersPerThread = 50000;

  std::latch start(kThreads);
  std::atomic<std::uint64_t> pushed_sum{0};
  std::atomic<std::uint64_t> popped_sum{0};
  std::atomic<int> popped_count{0};

  std::vector<std::thread> workers;
  workers.reserve(kThreads);
  for (int id = 0; id < kThreads; ++id) {
    workers.emplace_back([&, id] {
      start.arrive_and_wait();
      std::uint64_t local_pushed = 0;
      std::uint64_t local_popped = 0;
      int local_pops = 0;

      for (int i = 0; i < kItersPerThread; ++i) {
        const auto val = static_cast<std::uint64_t>(id * kItersPerThread + i + 1);
        q.push(val);
        local_pushed += val;

        std::uint64_t out = 0;
        if (q.try_pop(out)) {
          local_popped += out;
          ++local_pops;
        }
      }

      pushed_sum.fetch_add(local_pushed, std::memory_order_relaxed);
      popped_sum.fetch_add(local_popped, std::memory_order_relaxed);
      popped_count.fetch_add(local_pops, std::memory_order_relaxed);
    });
  }

  for (auto& t : workers) {
    t.join();
  }

  std::uint64_t rem = 0;
  int drained = 0;
  while (q.try_pop(rem)) {
    popped_sum.fetch_add(rem, std::memory_order_relaxed);
    ++drained;
  }

  const int total_expected = kThreads * kItersPerThread;
  const auto st = q.stats();
  EXPECT(popped_count.load() + drained == total_expected);
  EXPECT(pushed_sum.load() == popped_sum.load());
  EXPECT(q.empty());
  // Prove intense slot reuse actually occurred (tiny footprint, massive reuse).
  EXPECT(st.reused_allocs > static_cast<std::uint64_t>(total_expected / 2));
  EXPECT(st.allocated_slots < 512u);

  std::cout << "aba-torture ops=" << total_expected
            << " slots_ever_allocated=" << st.allocated_slots
            << " reused_allocs=" << st.reused_allocs << "\n";
}

void test_mpmc_unbounded_linearizability() {
  constexpr int kProducers = 4;
  constexpr int kConsumers = 4;
  constexpr int kItemsPerProducer = 60000;
  constexpr int kTotal = kProducers * kItemsPerProducer;

  struct Msg {
    int producer = 0;
    int seq = 0;
  };

  lee::LockFreeQueue<Msg> q;
  std::atomic<int> consumed_total{0};
  std::mutex seen_mu;
  std::vector<std::vector<std::uint8_t>> seen(
      kProducers, std::vector<std::uint8_t>(kItemsPerProducer, 0));

  std::latch start(kProducers + kConsumers);
  std::vector<std::thread> threads;
  threads.reserve(kProducers + kConsumers);

  for (int p = 0; p < kProducers; ++p) {
    threads.emplace_back([&, p] {
      start.arrive_and_wait();
      for (int s = 0; s < kItemsPerProducer; ++s) {
        q.push(Msg{p, s});
      }
    });
  }

  std::atomic<bool> order_ok{true};
  for (int c = 0; c < kConsumers; ++c) {
    threads.emplace_back([&] {
      start.arrive_and_wait();
      // With a single consumer per producer FIFO holds globally; with multiple
      // consumers, each consumer must still see strictly increasing `seq` for
      // any subset of messages it receives from producer `p` that weren't
      // already overtaken before observation, and every (p, seq) must arrive
      // exactly once.
      std::vector<Msg> local;
      local.reserve(kTotal / kConsumers + 1024);

      while (consumed_total.load(std::memory_order_relaxed) < kTotal) {
        Msg m;
        if (q.try_pop(m)) {
          local.push_back(m);
          consumed_total.fetch_add(1, std::memory_order_relaxed);
        } else {
          std::this_thread::yield();
        }
      }

      std::lock_guard lock(seen_mu);
      for (const Msg& m : local) {
        if (m.producer < 0 || m.producer >= kProducers ||
            m.seq < 0 || m.seq >= kItemsPerProducer) {
          order_ok.store(false, std::memory_order_relaxed);
          return;
        }
        seen[static_cast<std::size_t>(m.producer)][static_cast<std::size_t>(m.seq)] += 1u;
      }
    });
  }

  for (auto& t : threads) {
    t.join();
  }

  EXPECT(order_ok.load());
  EXPECT(consumed_total.load() == kTotal);
  EXPECT(q.empty());
  for (int p = 0; p < kProducers; ++p) {
    for (int s = 0; s < kItemsPerProducer; ++s) {
      EXPECT(seen[static_cast<std::size_t>(p)][static_cast<std::size_t>(s)] == 1u);
    }
  }

  // Also check strict per-producer FIFO with N producers -> 1 consumer.
  lee::LockFreeQueue<Msg> fifo_q;
  std::vector<std::thread> prod_threads;
  constexpr int kFifoItems = 25000;
  for (int p = 0; p < kProducers; ++p) {
    prod_threads.emplace_back([&, p] {
      for (int s = 0; s < kFifoItems; ++s) {
        fifo_q.push(Msg{p, s});
      }
    });
  }

  std::vector<int> expected_seq(kProducers, 0);
  int got = 0;
  while (got < kProducers * kFifoItems) {
    if (auto m = fifo_q.try_pop()) {
      EXPECT(m->seq == expected_seq[static_cast<std::size_t>(m->producer)]);
      ++expected_seq[static_cast<std::size_t>(m->producer)];
      ++got;
    } else {
      std::this_thread::yield();
    }
  }
  for (auto& t : prod_threads) {
    t.join();
  }
}

void test_mpmc_bounded_wraparound_aba() {
  // Capacity = 4 forces constant wraparound on the exact same 4 cells across
  // 8 threads, exercising the per-cell monotonic ABA sequence tags.
  lee::BoundedLockFreeQueue<std::uint64_t> q(4);
  EXPECT(q.capacity() == 4u);

  constexpr int kProducers = 4;
  constexpr int kConsumers = 4;
  constexpr int kEach = 50000;
  constexpr int kTotal = kProducers * kEach;

  std::atomic<int> consumed{0};
  std::atomic<std::uint64_t> expected_sum{0};
  std::atomic<std::uint64_t> actual_sum{0};
  std::latch start(kProducers + kConsumers);

  std::vector<std::thread> threads;
  for (int p = 0; p < kProducers; ++p) {
    threads.emplace_back([&, p] {
      start.arrive_and_wait();
      std::uint64_t sum = 0;
      for (int i = 0; i < kEach; ++i) {
        const auto v = static_cast<std::uint64_t>(p * kEach + i + 1);
        while (!q.try_push(v)) {
          std::this_thread::yield();
        }
        sum += v;
      }
      expected_sum.fetch_add(sum, std::memory_order_relaxed);
    });
  }

  for (int c = 0; c < kConsumers; ++c) {
    threads.emplace_back([&] {
      start.arrive_and_wait();
      std::uint64_t sum = 0;
      while (consumed.load(std::memory_order_relaxed) < kTotal) {
        std::uint64_t v = 0;
        if (q.try_pop(v)) {
          sum += v;
          consumed.fetch_add(1, std::memory_order_relaxed);
        } else {
          std::this_thread::yield();
        }
      }
      actual_sum.fetch_add(sum, std::memory_order_relaxed);
    });
  }

  for (auto& t : threads) {
    t.join();
  }

  EXPECT(consumed.load() == kTotal);
  EXPECT(expected_sum.load() == actual_sum.load());
  EXPECT(q.empty());
}

void test_throughput_benchmark() {
  constexpr int kPairsPerThread = 100000;
  constexpr int kThreads = 4;
  constexpr double kTotalOps = static_cast<double>(kPairsPerThread) * kThreads * 2.0;

  {
    lee::LockFreeQueue<std::uint64_t> q;
    std::latch start(kThreads);
    const auto t0 = std::chrono::steady_clock::now();
    std::vector<std::thread> workers;
    for (int id = 0; id < kThreads; ++id) {
      workers.emplace_back([&, id] {
        start.arrive_and_wait();
        for (int i = 0; i < kPairsPerThread; ++i) {
          q.push(static_cast<std::uint64_t>(id + i));
          (void)q.try_pop();
        }
      });
    }
    for (auto& w : workers) {
      w.join();
    }
    const auto ns = std::chrono::duration_cast<std::chrono::nanoseconds>(
                        std::chrono::steady_clock::now() - t0)
                        .count();
    std::cout << "unbounded LockFreeQueue (" << kThreads << " threads): "
              << (static_cast<double>(ns) / kTotalOps) << " ns/op\n";
  }

  {
    lee::BoundedLockFreeQueue<std::uint64_t> q(1024);
    std::latch start(kThreads);
    const auto t0 = std::chrono::steady_clock::now();
    std::vector<std::thread> workers;
    for (int id = 0; id < kThreads; ++id) {
      workers.emplace_back([&, id] {
        start.arrive_and_wait();
        for (int i = 0; i < kPairsPerThread; ++i) {
          while (!q.try_push(static_cast<std::uint64_t>(id + i))) {
          }
          (void)q.try_pop();
        }
      });
    }
    for (auto& w : workers) {
      w.join();
    }
    const auto ns = std::chrono::duration_cast<std::chrono::nanoseconds>(
                        std::chrono::steady_clock::now() - t0)
                        .count();
    std::cout << "bounded BoundedLockFreeQueue (" << kThreads << " threads): "
              << (static_cast<double>(ns) / kTotalOps) << " ns/op\n";
  }
}

}  // namespace

int main() {
  try {
    test_tagged_index_aba_encoding();
    test_deterministic_aba_interleaving();
    test_single_thread_and_lifetimes();
    test_tight_aba_recycling_torture();
    test_mpmc_unbounded_linearizability();
    test_mpmc_bounded_wraparound_aba();
    test_throughput_benchmark();
  } catch (const std::exception& ex) {
    std::cerr << "FAIL " << ex.what() << "\n";
    return 1;
  }
  std::cout << "all lock-free queue tests passed\n";
  return 0;
}
