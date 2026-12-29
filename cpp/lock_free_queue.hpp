#pragma once

// Modern C++20 Lock-Free MPMC Queues with Explicit ABA Protection.
//
// Why the ABA problem breaks naive lock-free queues:
//
//   Thread 1 (popping)              Thread 2 (other workers)
//   -------------------------       ------------------------------------------
//   1. Reads head = A, next = B
//      (preempted before CAS)
//                                   2. Pops A, pops B, recycles A's slot/node
//                                   3. Pushes a new item that reuses A:
//                                      head is A again, but A->next is now D!
//   4. Wakes up:
//      naive CAS(head, A, B) SUCCEEDS because A == A, swinging head to B
//      (which is now free or mid-use elsewhere) -> silent queue corruption!
//
// This header provides two complementary, 100% lock-free MPMC queues:
//
// 1. lee::LockFreeQueue<T> (Unbounded MPMC, Michael-Scott + Segmented Arena)
//    - Packs every link into a 64-bit TaggedIndex: [36-bit monotonic ABA tag |
//      28-bit arena slot index], guaranteed hardware lock-free via
//      std::atomic<std::uint64_t> (no 128-bit DWCAS / libatomic fallback).
//    - Monotonic ABA tags protect ALL THREE CAS sites:
//        (a) head_ and tail_ transitions,
//        (b) node.next transitions (tag is preserved & incremented across
//            node lifetimes so a recycled tail slot still rejects stale CAS),
//        (c) free_head_ (the lock-free recycled-slot Treiber stack).
//    - Safe 2-milestone reference handoff (`refs`) guarantees a slot is never
//      returned to free_head_ until BOTH its T payload has been moved out and
//      destroyed AND the slot has been unlinked as the dummy sentinel node.
//
// 2. lee::BoundedLockFreeQueue<T> (Bounded MPMC, Vyukov Ring Buffer)
//    - Pre-allocated power-of-two ring of cache-line-isolated cells.
//    - Fixes slot-wraparound ABA via per-cell 64-bit monotonic turn/sequence
//      tags: when physical slot (pos & mask) wraps around, its sequence tag
//      has advanced by +capacity, immediately rejecting stale producers and
//      consumers.

#include <array>
#include <atomic>
#include <bit>
#include <cassert>
#include <concepts>
#include <cstddef>
#include <cstdint>
#include <limits>
#include <memory>
#include <new>
#include <optional>
#include <type_traits>
#include <utility>

namespace lee {

namespace detail {

inline constexpr std::size_t kCacheLine = 64;

// 64-bit packed handle: [63..28: 36-bit monotonic ABA tag | 27..0: 28-bit slot index].
// 28 index bits address up to ~268M simultaneous live nodes; 36 tag bits require
// 68.7 billion state transitions on the exact same atomic variable before wraparound.
struct TaggedIndex {
  static constexpr unsigned kIndexBits = 28;
  static constexpr unsigned kTagBits = 64 - kIndexBits;
  static constexpr std::uint32_t kNullIndex = (std::uint32_t{1} << kIndexBits) - 1u;
  static constexpr std::uint64_t kIndexMask = kNullIndex;
  static constexpr std::uint64_t kTagMask = (std::uint64_t{1} << kTagBits) - 1ull;

  static constexpr std::uint64_t pack(std::uint32_t index, std::uint64_t tag) noexcept {
    return ((tag & kTagMask) << kIndexBits) | (static_cast<std::uint64_t>(index) & kIndexMask);
  }

  static constexpr std::uint32_t index(std::uint64_t raw) noexcept {
    return static_cast<std::uint32_t>(raw & kIndexMask);
  }

  static constexpr std::uint64_t tag(std::uint64_t raw) noexcept {
    return (raw >> kIndexBits) & kTagMask;
  }

  static constexpr std::uint64_t next_tag(std::uint64_t current_tag) noexcept {
    return (current_tag + 1ull) & kTagMask;
  }
};

struct NoopQueueHook {
  void before_dequeue_cas(std::uint32_t /*head_index*/) noexcept {}
  void before_enqueue_cas(std::uint32_t /*tail_index*/) noexcept {}
};

static_assert(std::atomic<std::uint64_t>::is_always_lock_free,
              "64-bit lock-free atomics are required for ABA-tagged handles");
static_assert(std::atomic<std::uint32_t>::is_always_lock_free,
              "32-bit lock-free atomics are required");

}  // namespace detail

// Unbounded Multi-Producer Multi-Consumer (MPMC) lock-free FIFO queue.
//
// Lifetime: all concurrent push/emplace/try_pop callers must finish before
// destroying the queue.
template <typename T, typename Hook = detail::NoopQueueHook>
  requires std::move_constructible<T>
class LockFreeQueue {
 public:
  struct Stats {
    std::size_t approx_live_items = 0;
    std::uint32_t allocated_slots = 0;  // Includes the 1 sentinel slot.
    std::uint64_t fresh_allocs = 0;
    std::uint64_t reused_allocs = 0;
    std::uint64_t free_slots = 0;
  };

  LockFreeQueue() {
    const std::uint32_t sentinel = claim_fresh_slot();
    Node& dummy = slot(sentinel);
    // Sentinel has no user value to extract, so only Milestone 2 (unlinking
    // as sentinel when the first element is popped) applies to it.
    dummy.refs.store(1u, std::memory_order_relaxed);
    dummy.next.store(detail::TaggedIndex::pack(detail::TaggedIndex::kNullIndex, 0),
                     std::memory_order_relaxed);

    const std::uint64_t initial = detail::TaggedIndex::pack(sentinel, 0);
    head_.store(initial, std::memory_order_relaxed);
    tail_.store(initial, std::memory_order_release);
  }

  ~LockFreeQueue() {
    // Drain any unpopped items in FIFO order before releasing arena segments.
    while (try_pop().has_value()) {
    }
    for (std::atomic<Node*>& seg : segments_) {
      Node* ptr = seg.load(std::memory_order_relaxed);
      delete[] ptr;
    }
  }

  LockFreeQueue(const LockFreeQueue&) = delete;
  LockFreeQueue& operator=(const LockFreeQueue&) = delete;
  LockFreeQueue(LockFreeQueue&&) = delete;
  LockFreeQueue& operator=(LockFreeQueue&&) = delete;

  void push(const T& value)
    requires std::copy_constructible<T>
  {
    emplace(value);
  }

  void push(T&& value) {
    emplace(std::move(value));
  }

  template <typename... Args>
    requires std::constructible_from<T, Args...>
  void emplace(Args&&... args) {
    const std::uint32_t node_idx = allocate_slot();
    Node& node = slot(node_idx);
    try {
      node.value.emplace(std::forward<Args>(args)...);
    } catch (...) {
      push_free_slot(node_idx);
      throw;
    }

    // Two milestones must finish before `node_idx` can enter `free_head_`:
    //   1. Winning consumer extracts and destroys `node.value`.
    //   2. Subsequent consumer advances `head_` past `node_idx` (sentinel exit).
    node.refs.store(2u, std::memory_order_relaxed);

    // Advance `node.next`'s own ABA tag rather than resetting to 0 so stale
    // producers from an earlier lifetime of this slot still fail CAS.
    const std::uint64_t prev_next = node.next.load(std::memory_order_relaxed);
    node.next.store(
        detail::TaggedIndex::pack(detail::TaggedIndex::kNullIndex,
                                  detail::TaggedIndex::next_tag(detail::TaggedIndex::tag(prev_next))),
        std::memory_order_relaxed);

    for (;;) {
      std::uint64_t tail = tail_.load(std::memory_order_acquire);
      const std::uint32_t tail_idx = detail::TaggedIndex::index(tail);
      Node& tail_node = slot(tail_idx);
      std::uint64_t next = tail_node.next.load(std::memory_order_acquire);

      if (tail != tail_.load(std::memory_order_acquire)) {
        continue;
      }

      const std::uint32_t next_idx = detail::TaggedIndex::index(next);
      if (next_idx != detail::TaggedIndex::kNullIndex) {
        // `tail_` is lagging behind an already-linked node; help swing it forward.
        const std::uint64_t helped = detail::TaggedIndex::pack(
            next_idx, detail::TaggedIndex::next_tag(detail::TaggedIndex::tag(tail)));
        (void)tail_.compare_exchange_weak(tail, helped,
                                          std::memory_order_acq_rel,
                                          std::memory_order_relaxed);
        continue;
      }

      hook_.before_enqueue_cas(tail_idx);

      const std::uint64_t linked = detail::TaggedIndex::pack(
          node_idx, detail::TaggedIndex::next_tag(detail::TaggedIndex::tag(next)));
      if (tail_node.next.compare_exchange_weak(next, linked,
                                               std::memory_order_release,
                                               std::memory_order_relaxed)) {
        const std::uint64_t new_tail = detail::TaggedIndex::pack(
            node_idx, detail::TaggedIndex::next_tag(detail::TaggedIndex::tag(tail)));
        (void)tail_.compare_exchange_strong(tail, new_tail,
                                            std::memory_order_acq_rel,
                                            std::memory_order_relaxed);
        enqueued_.fetch_add(1, std::memory_order_relaxed);
        return;
      }
    }
  }

  [[nodiscard]] std::optional<T> try_pop() {
    for (;;) {
      std::uint64_t head = head_.load(std::memory_order_acquire);
      const std::uint32_t head_idx = detail::TaggedIndex::index(head);
      std::uint64_t tail = tail_.load(std::memory_order_acquire);
      std::uint64_t next = slot(head_idx).next.load(std::memory_order_acquire);

      // Re-verify both index AND 36-bit generation tag so we know `head_idx`
      // stayed the active sentinel throughout our reads above.
      if (head != head_.load(std::memory_order_acquire)) {
        continue;
      }

      const std::uint32_t next_idx = detail::TaggedIndex::index(next);
      if (next_idx == detail::TaggedIndex::kNullIndex) {
        return std::nullopt;
      }

      if (head_idx == detail::TaggedIndex::index(tail)) {
        // An item is linked after `head_idx`, but `tail_` has not caught up yet.
        const std::uint64_t helped = detail::TaggedIndex::pack(
            next_idx, detail::TaggedIndex::next_tag(detail::TaggedIndex::tag(tail)));
        (void)tail_.compare_exchange_weak(tail, helped,
                                          std::memory_order_acq_rel,
                                          std::memory_order_relaxed);
        continue;
      }

      hook_.before_dequeue_cas(head_idx);

      const std::uint64_t new_head = detail::TaggedIndex::pack(
          next_idx, detail::TaggedIndex::next_tag(detail::TaggedIndex::tag(head)));
      if (head_.compare_exchange_weak(head, new_head,
                                      std::memory_order_acq_rel,
                                      std::memory_order_relaxed)) {
        dequeued_.fetch_add(1, std::memory_order_relaxed);

        // Milestone 2 complete for the old sentinel `head_idx`.
        release_slot_ref(head_idx);

        // Extract payload from `next_idx`, then complete Milestone 1 even if
        // T's move constructor throws.
        Node& next_node = slot(next_idx);
        ReleaseGuard value_ref_guard{this, next_idx};
        T result = std::move(*next_node.value);
        next_node.value.reset();
        return result;
      }
    }
  }

  [[nodiscard]] bool try_pop(T& out)
    requires std::assignable_from<T&, T>
  {
    std::optional<T> popped = try_pop();
    if (!popped.has_value()) {
      return false;
    }
    out = std::move(*popped);
    return true;
  }

  [[nodiscard]] bool empty() const noexcept {
    for (;;) {
      const std::uint64_t head = head_.load(std::memory_order_acquire);
      const std::uint32_t head_idx = detail::TaggedIndex::index(head);
      const std::uint64_t next = slot(head_idx).next.load(std::memory_order_acquire);
      if (head == head_.load(std::memory_order_acquire)) {
        return detail::TaggedIndex::index(next) == detail::TaggedIndex::kNullIndex;
      }
    }
  }

  [[nodiscard]] std::size_t size_approx() const noexcept {
    const std::uint64_t enq = enqueued_.load(std::memory_order_relaxed);
    const std::uint64_t deq = dequeued_.load(std::memory_order_relaxed);
    return enq > deq ? static_cast<std::size_t>(enq - deq) : 0u;
  }

  [[nodiscard]] Stats stats() const noexcept {
    Stats out;
    out.approx_live_items = size_approx();
    out.allocated_slots = alloc_cursor_.load(std::memory_order_relaxed);
    out.fresh_allocs = fresh_allocs_.load(std::memory_order_relaxed);
    out.reused_allocs = reused_allocs_.load(std::memory_order_relaxed);
    out.free_slots = free_count_.load(std::memory_order_relaxed);
    return out;
  }

  [[nodiscard]] Hook& hook() noexcept { return hook_; }

 private:
  // Geometric lock-free arena: segment `s` holds `64 << s` nodes.
  // 22 segments cover 64 * (2^22 - 1) = 268,435,392 simultaneous slots.
  static constexpr unsigned kMinSegShift = 6;
  static constexpr std::size_t kNumSegments = 22;
  static constexpr std::uint32_t kMaxSlots =
      ((std::uint32_t{1} << kNumSegments) - 1u) << kMinSegShift;
  static_assert(kMaxSlots < detail::TaggedIndex::kNullIndex);
  static_assert(std::atomic<void*>::is_always_lock_free);

  struct Node {
    std::atomic<std::uint64_t> next{
        detail::TaggedIndex::pack(detail::TaggedIndex::kNullIndex, 0)};
    std::atomic<std::uint32_t> free_next{detail::TaggedIndex::kNullIndex};
    std::atomic<std::uint32_t> refs{0};
    std::optional<T> value{};
  };

  struct ReleaseGuard {
    LockFreeQueue* queue;
    std::uint32_t index;
    ~ReleaseGuard() noexcept {
      queue->release_slot_ref(index);
    }
  };

  struct SegmentCoord {
    std::uint32_t seg;
    std::uint32_t offset;
  };

  static constexpr SegmentCoord locate(std::uint32_t index) noexcept {
    const std::uint32_t group = (index >> kMinSegShift) + 1u;
    const auto seg = static_cast<std::uint32_t>(std::bit_width(group) - 1);
    const std::uint32_t seg_base = ((std::uint32_t{1} << seg) - 1u) << kMinSegShift;
    return SegmentCoord{seg, index - seg_base};
  }

  [[nodiscard]] Node& slot(std::uint32_t index) noexcept {
    assert(index < kMaxSlots);
    const auto [seg, offset] = locate(index);
    Node* base = segments_[seg].load(std::memory_order_acquire);
    assert(base != nullptr);
    return base[offset];
  }

  [[nodiscard]] const Node& slot(std::uint32_t index) const noexcept {
    assert(index < kMaxSlots);
    const auto [seg, offset] = locate(index);
    const Node* base = segments_[seg].load(std::memory_order_acquire);
    assert(base != nullptr);
    return base[offset];
  }

  void ensure_segment(std::uint32_t seg) {
    assert(seg < kNumSegments);
    Node* base = segments_[seg].load(std::memory_order_acquire);
    if (base != nullptr) {
      return;
    }
    const std::size_t count = std::size_t{1} << (seg + kMinSegShift);
    auto* candidate = new Node[count];
    if (!segments_[seg].compare_exchange_strong(base, candidate,
                                                std::memory_order_release,
                                                std::memory_order_acquire)) {
      delete[] candidate;
    }
  }

  [[nodiscard]] std::uint32_t claim_fresh_slot() {
    std::uint32_t idx = alloc_cursor_.load(std::memory_order_relaxed);
    for (;;) {
      if (idx >= kMaxSlots) {
        throw std::bad_alloc();
      }
      if (alloc_cursor_.compare_exchange_weak(idx, idx + 1u,
                                              std::memory_order_relaxed,
                                              std::memory_order_relaxed)) {
        break;
      }
    }
    const auto [seg, offset] = locate(idx);
    (void)offset;
    ensure_segment(seg);
    fresh_allocs_.fetch_add(1, std::memory_order_relaxed);
    return idx;
  }

  [[nodiscard]] std::uint32_t allocate_slot() {
    // Fast path: pop a retired slot from the ABA-tagged lock-free freelist.
    std::uint64_t head = free_head_.load(std::memory_order_acquire);
    while (detail::TaggedIndex::index(head) != detail::TaggedIndex::kNullIndex) {
      const std::uint32_t idx = detail::TaggedIndex::index(head);
      const std::uint32_t next_idx = slot(idx).free_next.load(std::memory_order_relaxed);
      const std::uint64_t desired = detail::TaggedIndex::pack(
          next_idx, detail::TaggedIndex::next_tag(detail::TaggedIndex::tag(head)));
      if (free_head_.compare_exchange_weak(head, desired,
                                           std::memory_order_acquire,
                                           std::memory_order_acquire)) {
        free_count_.fetch_sub(1, std::memory_order_relaxed);
        reused_allocs_.fetch_add(1, std::memory_order_relaxed);
        return idx;
      }
    }
    return claim_fresh_slot();
  }

  void push_free_slot(std::uint32_t idx) noexcept {
    Node& node = slot(idx);
    std::uint64_t head = free_head_.load(std::memory_order_relaxed);
    for (;;) {
      node.free_next.store(detail::TaggedIndex::index(head), std::memory_order_relaxed);
      const std::uint64_t desired = detail::TaggedIndex::pack(
          idx, detail::TaggedIndex::next_tag(detail::TaggedIndex::tag(head)));
      if (free_head_.compare_exchange_weak(head, desired,
                                           std::memory_order_release,
                                           std::memory_order_relaxed)) {
        free_count_.fetch_add(1, std::memory_order_relaxed);
        return;
      }
    }
  }

  void release_slot_ref(std::uint32_t idx) noexcept {
    if (slot(idx).refs.fetch_sub(1u, std::memory_order_acq_rel) == 1u) {
      push_free_slot(idx);
    }
  }

  alignas(detail::kCacheLine) std::atomic<std::uint64_t> head_{0};
  std::atomic<std::uint64_t> dequeued_{0};

  alignas(detail::kCacheLine) std::atomic<std::uint64_t> tail_{0};
  std::atomic<std::uint64_t> enqueued_{0};

  alignas(detail::kCacheLine) std::atomic<std::uint64_t> free_head_{
      detail::TaggedIndex::pack(detail::TaggedIndex::kNullIndex, 0)};
  std::atomic<std::uint64_t> free_count_{0};
  std::atomic<std::uint64_t> reused_allocs_{0};

  alignas(detail::kCacheLine) std::atomic<std::uint32_t> alloc_cursor_{0};
  std::atomic<std::uint64_t> fresh_allocs_{0};
  std::array<std::atomic<Node*>, kNumSegments> segments_{};
  Hook hook_{};
};

// Bounded Multi-Producer Multi-Consumer (MPMC) lock-free FIFO queue (Vyukov).
//
// Zero dynamic allocations on push/pop. Capacity is rounded up to a power of 2
// (>= 2). Per-cell 64-bit monotonic sequence counters prevent ABA across ring
// wraparounds: slot `i` expects `sequence == pos` for enqueue and
// `sequence == pos + 1` for dequeue, then advances to `pos + capacity`.
template <typename T>
  requires std::is_nothrow_move_constructible_v<T> && std::destructible<T>
class BoundedLockFreeQueue {
 public:
  explicit BoundedLockFreeQueue(std::size_t min_capacity) {
    const std::size_t requested = min_capacity < 2 ? std::size_t{2} : min_capacity;
    constexpr std::size_t kMaxPow2 =
        std::size_t{1} << (std::numeric_limits<std::size_t>::digits - 1);
    if (requested > kMaxPow2) {
      throw std::bad_alloc();
    }
    capacity_ = std::bit_ceil(requested);
    mask_ = capacity_ - 1u;
    cells_ = std::make_unique<Cell[]>(capacity_);
    for (std::size_t i = 0; i < capacity_; ++i) {
      cells_[i].sequence.store(i, std::memory_order_relaxed);
    }
  }

  ~BoundedLockFreeQueue() {
    while (try_pop().has_value()) {
    }
  }

  BoundedLockFreeQueue(const BoundedLockFreeQueue&) = delete;
  BoundedLockFreeQueue& operator=(const BoundedLockFreeQueue&) = delete;
  BoundedLockFreeQueue(BoundedLockFreeQueue&&) = delete;
  BoundedLockFreeQueue& operator=(BoundedLockFreeQueue&&) = delete;

  [[nodiscard]] bool try_push(const T& value)
    requires std::copy_constructible<T>
  {
    return try_emplace(value);
  }

  [[nodiscard]] bool try_push(T&& value) {
    return try_emplace(std::move(value));
  }

  template <typename... Args>
    requires std::constructible_from<T, Args...>
  [[nodiscard]] bool try_emplace(Args&&... args) {
    // Construct before claiming a ticket so a throwing T constructor can never
    // strand a claimed slot in an un-published state.
    T staged(std::forward<Args>(args)...);

    std::size_t pos = enqueue_pos_.load(std::memory_order_relaxed);
    for (;;) {
      Cell& cell = cells_[pos & mask_];
      const std::size_t seq = cell.sequence.load(std::memory_order_acquire);
      const auto diff =
          static_cast<std::ptrdiff_t>(seq) - static_cast<std::ptrdiff_t>(pos);
      if (diff == 0) {
        if (enqueue_pos_.compare_exchange_weak(pos, pos + 1u,
                                               std::memory_order_relaxed,
                                               std::memory_order_relaxed)) {
          std::construct_at(value_ptr(cell), std::move(staged));
          cell.sequence.store(pos + 1u, std::memory_order_release);
          return true;
        }
      } else if (diff < 0) {
        return false;  // Full.
      } else {
        pos = enqueue_pos_.load(std::memory_order_relaxed);
      }
    }
  }

  [[nodiscard]] std::optional<T> try_pop() noexcept {
    std::size_t pos = dequeue_pos_.load(std::memory_order_relaxed);
    for (;;) {
      Cell& cell = cells_[pos & mask_];
      const std::size_t seq = cell.sequence.load(std::memory_order_acquire);
      const auto diff =
          static_cast<std::ptrdiff_t>(seq) - static_cast<std::ptrdiff_t>(pos + 1u);
      if (diff == 0) {
        if (dequeue_pos_.compare_exchange_weak(pos, pos + 1u,
                                               std::memory_order_relaxed,
                                               std::memory_order_relaxed)) {
          T* ptr = std::launder(value_ptr(cell));
          std::optional<T> result(std::move(*ptr));
          std::destroy_at(ptr);
          // Advance sequence to the NEXT lap's expected ticket (`pos + capacity_`).
          cell.sequence.store(pos + mask_ + 1u, std::memory_order_release);
          return result;
        }
      } else if (diff < 0) {
        return std::nullopt;  // Empty.
      } else {
        pos = dequeue_pos_.load(std::memory_order_relaxed);
      }
    }
  }

  [[nodiscard]] bool try_pop(T& out) noexcept(std::is_nothrow_move_assignable_v<T>)
    requires std::assignable_from<T&, T>
  {
    std::optional<T> popped = try_pop();
    if (!popped.has_value()) {
      return false;
    }
    out = std::move(*popped);
    return true;
  }

  [[nodiscard]] std::size_t capacity() const noexcept { return capacity_; }

  [[nodiscard]] std::size_t size_approx() const noexcept {
    const std::size_t enq = enqueue_pos_.load(std::memory_order_relaxed);
    const std::size_t deq = dequeue_pos_.load(std::memory_order_relaxed);
    return enq > deq ? (enq - deq) : 0u;
  }

  [[nodiscard]] bool empty() const noexcept { return size_approx() == 0u; }

 private:
  static_assert(std::atomic<std::size_t>::is_always_lock_free,
                "size_t lock-free atomics are required");

  struct alignas(detail::kCacheLine) Cell {
    std::atomic<std::size_t> sequence{0};
    alignas(T) std::byte storage[sizeof(T)]{};
  };

  [[nodiscard]] static T* value_ptr(Cell& cell) noexcept {
    return reinterpret_cast<T*>(cell.storage);
  }

  alignas(detail::kCacheLine) std::unique_ptr<Cell[]> cells_;
  std::size_t capacity_ = 0;
  std::size_t mask_ = 0;

  alignas(detail::kCacheLine) std::atomic<std::size_t> enqueue_pos_{0};
  alignas(detail::kCacheLine) std::atomic<std::size_t> dequeue_pos_{0};
};

}  // namespace lee
