#pragma once

// Thread-safe sharded allocator (C++20).
//
//   thread shard                 thread shard
//   +----------------+           +----------------+
//   | size-class bins|           | size-class bins|   <- no lock, this thread only
//   +-------+--------+           +--------+-------+
//           |  refill / return            |
//           v                             v
//   +-----------------------------------------------+
//   | central bins: one mutex per size class       |
//   +-----------------------------------------------+
//           |
//           v
//   64 KiB chunks carved into fixed-size slots
//
// Allocating and freeing normally only touches the calling thread's shard.
// A lock is taken only to refill an empty bin or to return a bin that grew
// too large. Freeing a block on a different thread than the one that
// allocated it is safe: the block is cached on the freeing thread.
//
// Blocks larger than the biggest size class, and requests whose alignment is
// stricter than the slot alignment, go straight to ::operator new.
//
// Lifetime: join every thread that used this allocator before destroying it.
// Memory handed out by allocate() is valid only until the matching
// deallocate(), or until this object is destroyed, whichever comes first.
// Pass the same size and alignment to deallocate() that you passed to
// allocate(). Same contract as std::pmr::memory_resource.

#include <array>
#include <atomic>
#include <cassert>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <limits>
#include <memory>
#include <memory_resource>
#include <mutex>
#include <new>

namespace lee {

namespace detail {

inline constexpr std::size_t kSmallAlign = alignof(std::max_align_t);
inline constexpr std::size_t kNumClasses = 10;
inline constexpr std::size_t kChunkBytes = 64 * 1024;

constexpr bool is_pow2(std::size_t n) noexcept {
  return n != 0 && (n & (n - 1)) == 0;
}

constexpr std::size_t align_up(std::size_t value, std::size_t alignment) noexcept {
  return (value + alignment - 1) & ~(alignment - 1);
}

// Power-of-two classes: kSmallAlign, 2x, 4x, ... 
constexpr std::uint32_t class_size(std::size_t index) noexcept {
  return static_cast<std::uint32_t>(kSmallAlign << index);
}

constexpr std::uint32_t max_small() noexcept {
  return class_size(kNumClasses - 1);
}

constexpr std::uint32_t batch_for(std::size_t index) noexcept {
  constexpr std::uint32_t kTargetBytes = 32 * 1024;
  const std::uint32_t size = class_size(index);
  std::uint32_t count = kTargetBytes / size;
  if (count < 1) {
    count = 1;
  }
  if (count > 64) {
    count = 64;
  }
  return count;
}

constexpr std::uint32_t cache_limit(std::size_t index) noexcept {
  return batch_for(index) * 4;
}

inline int class_index(std::size_t bytes) noexcept {
  for (std::size_t i = 0; i < kNumClasses; ++i) {
    if (bytes <= class_size(i)) {
      return static_cast<int>(i);
    }
  }
  return -1;
}

inline void* read_next(void* slot) noexcept {
  void* next = nullptr;
  std::memcpy(&next, slot, sizeof(next));
  return next;
}

inline void write_next(void* slot, void* next) noexcept {
  std::memcpy(slot, &next, sizeof(next));
}

inline void steal(void*& from_head, std::uint32_t& from_count,
                  void*& to_head, std::uint32_t& to_count,
                  std::uint32_t n) noexcept {
  while (n > 0 && from_head != nullptr) {
    assert(from_count > 0);
    void* node = from_head;
    from_head = read_next(node);
    --from_count;
    write_next(node, to_head);
    to_head = node;
    ++to_count;
    --n;
  }
}

inline void prepend_list(void*& head, std::uint32_t& count, void* list,
                         std::uint32_t n) noexcept {
  if (list == nullptr || n == 0) {
    return;
  }
  void* tail = list;
  for (std::uint32_t i = 1; i < n; ++i) {
    tail = read_next(tail);
  }
  write_next(tail, head);
  head = list;
  count += n;
}

static_assert(is_pow2(kSmallAlign));
static_assert(kSmallAlign >= sizeof(void*));
static_assert(kNumClasses < 32);
static_assert(max_small() + 256 < kChunkBytes);

struct LargeHeader {
  void* raw = nullptr;
  std::uint64_t bytes = 0;
};

static_assert(sizeof(LargeHeader) % alignof(LargeHeader) == 0);

}  // namespace detail

// Drop-in std::pmr::memory_resource. Safe to call allocate/deallocate
// concurrently from many threads. Not safe to destroy concurrently with
// those calls.
class ShardedAllocator final : public std::pmr::memory_resource {
 public:
  struct Stats {
    std::uint64_t live_bytes = 0;
    std::uint64_t alloc_ops = 0;
    std::uint64_t free_ops = 0;
    std::uint64_t fast_path = 0;
    std::uint64_t slow_path = 0;
    std::uint64_t large_ops = 0;
    std::uint64_t chunks = 0;
    std::uint64_t heap_bytes = 0;
  };

  ShardedAllocator();
  ~ShardedAllocator() override;

  ShardedAllocator(const ShardedAllocator&) = delete;
  ShardedAllocator& operator=(const ShardedAllocator&) = delete;
  ShardedAllocator(ShardedAllocator&&) = delete;
  ShardedAllocator& operator=(ShardedAllocator&&) = delete;

  [[nodiscard]] Stats stats() const;

 private:
  struct State;
  struct Shard;
  struct Tls;

  void* do_allocate(std::size_t bytes, std::size_t alignment) override;
  void do_deallocate(void* ptr, std::size_t bytes, std::size_t alignment) override;
  bool do_is_equal(const std::pmr::memory_resource& other) const noexcept override;

  [[nodiscard]] Shard& this_shard();
  [[nodiscard]] static Tls& tls();

  void refill(void*& head, std::uint32_t& count, std::size_t cls);
  void create_chunk(std::size_t cls, void*& list, std::uint32_t& count);
  [[nodiscard]] void* allocate_small(std::size_t cls);
  [[nodiscard]] void* allocate_large(std::size_t bytes, std::size_t alignment);
  void deallocate_small(void* ptr, std::size_t cls);
  void deallocate_large(void* ptr, std::size_t bytes) noexcept;

  static bool same_owner(const std::weak_ptr<State>& weak,
                         const std::shared_ptr<State>& strong) noexcept;

  std::shared_ptr<State> state_;
};

struct ShardedAllocator::Shard {
  struct Bin {
    void* head = nullptr;
    std::uint32_t count = 0;
  };

  // Control block of the State this shard caches for. Compared with
  // owner_less so a freed State is never confused with a new one that
  // reused the same address.
  std::weak_ptr<State> life;
  std::array<Bin, detail::kNumClasses> bins{};
  Shard* next = nullptr;
};

struct ShardedAllocator::State {
  struct Chunk {
    Chunk* next = nullptr;
    std::uint32_t size_class = 0;
    std::uint32_t slot_size = 0;
    std::uint32_t slot_count = 0;
  };

  // Pad so adjacent size-class locks do not sit on the same cache line.
  struct CentralBin {
    std::mutex mu;
    void* head = nullptr;
    std::uint32_t count = 0;
    char pad_[64]{};
  };

  std::atomic<bool> alive{true};
  std::mutex shutdown_mu;
  std::mutex chunks_mu;
  Chunk* chunks = nullptr;
  std::array<CentralBin, detail::kNumClasses> central{};

  std::atomic<std::uint64_t> live_bytes{0};
  std::atomic<std::uint64_t> alloc_ops{0};
  std::atomic<std::uint64_t> free_ops{0};
  std::atomic<std::uint64_t> fast_path{0};
  std::atomic<std::uint64_t> slow_path{0};
  std::atomic<std::uint64_t> large_ops{0};
  std::atomic<std::uint64_t> chunk_count{0};
  std::atomic<std::uint64_t> heap_bytes{0};

  void reclaim(Shard& shard) {
    std::lock_guard shutdown(shutdown_mu);
    if (!alive.load(std::memory_order_relaxed)) {
      return;
    }
    for (std::size_t i = 0; i < detail::kNumClasses; ++i) {
      auto& bin = shard.bins[i];
      if (bin.head == nullptr) {
        continue;
      }
      std::lock_guard lock(central[i].mu);
      detail::steal(bin.head, bin.count, central[i].head, central[i].count, bin.count);
      assert((bin.head == nullptr) == (bin.count == 0));
    }
  }

  void free_chunks() {
    std::lock_guard lock(chunks_mu);
    Chunk* current = chunks;
    chunks = nullptr;
    while (current != nullptr) {
      Chunk* next = current->next;
      current->~Chunk();
      ::operator delete(current);
      current = next;
    }
  }
};

struct ShardedAllocator::Tls {
  Shard* head = nullptr;
  ~Tls();
};

inline ShardedAllocator::ShardedAllocator() : state_(std::make_shared<State>()) {}

inline ShardedAllocator::~ShardedAllocator() {
  if (!state_) {
    return;
  }
  // Hold shutdown_mu across the flag and the chunk release so a thread
  // that is exiting cannot reclaim slots into memory we just freed.
  std::lock_guard shutdown(state_->shutdown_mu);
  state_->alive.store(false, std::memory_order_relaxed);
  state_->free_chunks();
}

inline ShardedAllocator::Stats ShardedAllocator::stats() const {
  Stats out;
  out.live_bytes = state_->live_bytes.load(std::memory_order_relaxed);
  out.alloc_ops = state_->alloc_ops.load(std::memory_order_relaxed);
  out.free_ops = state_->free_ops.load(std::memory_order_relaxed);
  out.fast_path = state_->fast_path.load(std::memory_order_relaxed);
  out.slow_path = state_->slow_path.load(std::memory_order_relaxed);
  out.large_ops = state_->large_ops.load(std::memory_order_relaxed);
  out.chunks = state_->chunk_count.load(std::memory_order_relaxed);
  out.heap_bytes = state_->heap_bytes.load(std::memory_order_relaxed);
  return out;
}

inline bool ShardedAllocator::same_owner(const std::weak_ptr<State>& weak,
                                         const std::shared_ptr<State>& strong) noexcept {
  // owner_less<> compares control blocks and stays valid after State is destroyed.
  const std::owner_less<> cmp;
  return !cmp(weak, strong) && !cmp(strong, weak);
}

inline ShardedAllocator::Tls& ShardedAllocator::tls() {
  thread_local Tls caches;
  return caches;
}

inline ShardedAllocator::Tls::~Tls() {
  while (head != nullptr) {
    Shard* shard = head;
    head = shard->next;
    // lock() keeps State alive for the duration of reclaim, and fails
    // cleanly if the allocator was already destroyed.
    if (auto state = shard->life.lock()) {
      state->reclaim(*shard);
    }
    delete shard;
  }
}

inline ShardedAllocator::Shard& ShardedAllocator::this_shard() {
  Shard** link = &tls().head;
  while (*link != nullptr) {
    Shard* current = *link;
    if (same_owner(current->life, state_)) {
      return *current;
    }
    if (current->life.expired()) {
      *link = current->next;
      delete current;
      continue;
    }
    link = &current->next;
  }

  auto* created = new Shard;
  created->life = state_;
  created->next = tls().head;
  tls().head = created;
  return *created;
}

inline void ShardedAllocator::create_chunk(std::size_t cls, void*& list, std::uint32_t& count) {
  void* memory = ::operator new(detail::kChunkBytes);
  auto* chunk = new (memory) State::Chunk;
  chunk->size_class = static_cast<std::uint32_t>(cls);
  chunk->slot_size = detail::class_size(cls);

  const std::size_t header = detail::align_up(sizeof(State::Chunk), detail::kSmallAlign);
  if (header >= detail::kChunkBytes || chunk->slot_size == 0) {
    chunk->~Chunk();
    ::operator delete(memory);
    throw std::bad_alloc();
  }
  const std::size_t slots = (detail::kChunkBytes - header) / chunk->slot_size;
  if (slots == 0 || slots > std::numeric_limits<std::uint32_t>::max()) {
    chunk->~Chunk();
    ::operator delete(memory);
    throw std::bad_alloc();
  }
  chunk->slot_count = static_cast<std::uint32_t>(slots);

  auto* base = static_cast<std::byte*>(memory) + header;
  void* head = nullptr;
  for (std::uint32_t i = chunk->slot_count; i-- > 0;) {
    void* slot = base + static_cast<std::size_t>(i) * chunk->slot_size;
    detail::write_next(slot, head);
    head = slot;
  }

  try {
    std::lock_guard guard(state_->chunks_mu);
    chunk->next = state_->chunks;
    state_->chunks = chunk;
  } catch (...) {
    chunk->~Chunk();
    ::operator delete(memory);
    throw;
  }
  state_->chunk_count.fetch_add(1, std::memory_order_relaxed);
  state_->heap_bytes.fetch_add(detail::kChunkBytes, std::memory_order_relaxed);

  list = head;
  count = chunk->slot_count;
}

inline void ShardedAllocator::refill(void*& head, std::uint32_t& count, std::size_t cls) {
  const std::uint32_t batch = detail::batch_for(cls);
  {
    std::lock_guard guard(state_->central[cls].mu);
    if (state_->central[cls].head != nullptr) {
      detail::steal(state_->central[cls].head, state_->central[cls].count, head, count, batch);
      if (head != nullptr) {
        return;
      }
    }
  }

  void* list = nullptr;
  std::uint32_t list_count = 0;
  create_chunk(cls, list, list_count);

  std::lock_guard guard(state_->central[cls].mu);
  detail::prepend_list(state_->central[cls].head, state_->central[cls].count, list, list_count);
  detail::steal(state_->central[cls].head, state_->central[cls].count, head, count, batch);
  if (head == nullptr) {
    throw std::bad_alloc();
  }
}

inline void* ShardedAllocator::allocate_small(std::size_t cls) {
  Shard& shard = this_shard();
  auto& bin = shard.bins[cls];
  if (bin.head == nullptr) {
    refill(bin.head, bin.count, cls);
    state_->slow_path.fetch_add(1, std::memory_order_relaxed);
  } else {
    state_->fast_path.fetch_add(1, std::memory_order_relaxed);
  }

  assert(bin.head != nullptr && bin.count > 0);
  void* node = bin.head;
  bin.head = detail::read_next(node);
  --bin.count;
  assert((bin.head == nullptr) == (bin.count == 0));
  return node;
}

inline void* ShardedAllocator::allocate_large(std::size_t bytes, std::size_t alignment) {
  const std::size_t align = alignment > alignof(detail::LargeHeader)
                                ? alignment
                                : alignof(detail::LargeHeader);
  if (bytes > std::numeric_limits<std::size_t>::max() - sizeof(detail::LargeHeader) - align) {
    throw std::bad_alloc();
  }
  const std::size_t total = sizeof(detail::LargeHeader) + align + bytes;
  void* raw = ::operator new(total);

  const auto base = reinterpret_cast<std::uintptr_t>(raw);
  const auto start = base + sizeof(detail::LargeHeader);
  const auto aligned = (start + align - 1) & ~(static_cast<std::uintptr_t>(align) - 1);
  auto* header = std::launder(new (reinterpret_cast<void*>(aligned - sizeof(detail::LargeHeader)))
                                  detail::LargeHeader{raw, bytes});
  (void)header;
  return reinterpret_cast<void*>(aligned);
}

inline void ShardedAllocator::deallocate_small(void* ptr, std::size_t cls) {
  Shard& shard = this_shard();
  auto& bin = shard.bins[cls];
  detail::write_next(ptr, bin.head);
  bin.head = ptr;
  ++bin.count;

  if (bin.count > detail::cache_limit(cls)) {
    std::lock_guard guard(state_->central[cls].mu);
    detail::steal(bin.head, bin.count, state_->central[cls].head, state_->central[cls].count,
                  bin.count / 2);
    assert((bin.head == nullptr) == (bin.count == 0));
  }
}

inline void ShardedAllocator::deallocate_large(void* ptr, std::size_t bytes) noexcept {
  const auto address = reinterpret_cast<std::uintptr_t>(ptr) - sizeof(detail::LargeHeader);
  auto* header = std::launder(reinterpret_cast<detail::LargeHeader*>(address));
  assert(header->bytes == bytes);
  void* raw = header->raw;
  header->~LargeHeader();
  ::operator delete(raw);
  (void)bytes;
}

inline void* ShardedAllocator::do_allocate(std::size_t bytes, std::size_t alignment) {
  if (!detail::is_pow2(alignment)) {
    throw std::bad_alloc();
  }
  // allocate(0) still returns a distinct block so deallocate(p, 0) is well-defined.
  if (bytes == 0) {
    bytes = 1;
  }

  void* result = nullptr;
  if (bytes > detail::max_small() || alignment > detail::kSmallAlign) {
    result = allocate_large(bytes, alignment);
    state_->large_ops.fetch_add(1, std::memory_order_relaxed);
  } else {
    const int cls = detail::class_index(bytes);
    assert(cls >= 0);
    result = allocate_small(static_cast<std::size_t>(cls));
  }

  state_->live_bytes.fetch_add(bytes, std::memory_order_relaxed);
  state_->alloc_ops.fetch_add(1, std::memory_order_relaxed);
  return result;
}

inline void ShardedAllocator::do_deallocate(void* ptr, std::size_t bytes,
                                           std::size_t alignment) {
  if (ptr == nullptr) {
    return;
  }
  if (bytes == 0) {
    bytes = 1;
  }

  if (bytes > detail::max_small() || alignment > detail::kSmallAlign) {
    deallocate_large(ptr, bytes);
  } else {
    const int cls = detail::class_index(bytes);
    assert(cls >= 0);
    deallocate_small(ptr, static_cast<std::size_t>(cls));
  }

  state_->live_bytes.fetch_sub(bytes, std::memory_order_relaxed);
  state_->free_ops.fetch_add(1, std::memory_order_relaxed);
}

inline bool ShardedAllocator::do_is_equal(const std::pmr::memory_resource& other) const noexcept {
  return this == &other;
}

}  // namespace lee
