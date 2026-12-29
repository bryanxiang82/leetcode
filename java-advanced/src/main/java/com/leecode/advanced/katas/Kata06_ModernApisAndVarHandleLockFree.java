package com.leecode.advanced.katas;

import com.leecode.advanced.support.KataRunner;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

import static com.leecode.advanced.support.KataRunner.*;

/**
 * ============================================================================
 * KATA 06: Sequenced Collections, Modern Streams & VarHandle Lock-Free Stack
 * ============================================================================
 *
 * KEY CONCEPTS TO PRACTICE:
 *   1. Sequenced Collections (JEP 431 — Finalized in Java 21):
 *      - Unified interfaces `SequencedCollection<E>`, `SequencedSet<E>`, and
 *        `SequencedMap<K, V>` finally give `List`, `Deque`, `LinkedHashSet`, and
 *        `LinkedHashMap` first/last operations (`getFirst()`, `getLast()`,
 *        `putFirst(k, v)`, `pollLastEntry()`) AND O(1) `.reversed()` views!
 *
 *   2. Modern Stream Pipelines (`Stream.mapMulti` & `Collectors.teeing`):
 *      - `mapMulti` (Java 16+) is a push-based 1-to-N / filter+map fusion operator
 *        that avoids allocating intermediate `Stream` objects per element like `flatMap`.
 *      - `Collectors.teeing(c1, c2, merger)` (Java 12+) feeds each stream element
 *        into TWO independent downstream collectors in a SINGLE pass!
 *
 *   3. `java.lang.invoke.VarHandle` Lock-Free Concurrency (Java 9+ replacement for `Unsafe`):
 *      - Performs hardware atomic CAS (`compareAndSet`) and C++11-style Acquire/Release
 *        memory ordering directly on fields (`private volatile Node<E> head`) without
 *        allocating an `AtomicReference` object wrapper per node/struct.
 *
 * HOW TO RUN:
 *   .\run-kata.ps1 6
 *   .\run-kata.ps1 6 -Solution
 * ============================================================================
 */
public final class Kata06_ModernApisAndVarHandleLockFree {

    // ========================================================================
    // EXERCISE 6.1: `SequencedMap` Bounded MRU Cache (`LinkedHashMap` in JDK 21)
    // ========================================================================

    /**
     * A bounded Most-Recently-Used (MRU-first) window backed by `LinkedHashMap<K, V>`:
     *   - Front (`firstEntry`) = MOST recently recorded/touched key
     *   - Back  (`lastEntry`)  = LEAST recently recorded/touched key
     *
     * TODO (Exercise 6.1):
     *   1. `recordAccess(K key, V value)`:
     *      - Use JDK 21 `map.putFirst(key, value)` to insert OR move `key` directly to the front!
     *      - If `map.size() > capacity`, evict the oldest entry at the back via `map.pollLastEntry()`.
     *   2. `keysNewestFirst()`:
     *      - Return an unmodifiable snapshot (`List.copyOf(map.sequencedKeySet())`).
     *   3. `keysOldestFirst()`:
     *      - Use the zero-copy reversed view `map.reversed().sequencedKeySet()` (or `map.sequencedKeySet().reversed()`)
     *        and return `List.copyOf(...)`!
     */
    public static final class BoundedMruWindow<K, V> {
        private final int capacity;
        private final LinkedHashMap<K, V> map = new LinkedHashMap<>();

        public BoundedMruWindow(int capacity) {
            if (capacity < 1) {
                throw new IllegalArgumentException("capacity must be >= 1");
            }
            this.capacity = capacity;
        }

        public void recordAccess(K key, V value) {
            KataRunner.todo("Exercise 6.1a: BoundedMruWindow.recordAccess");
        }

        public List<K> keysNewestFirst() {
            return KataRunner.todo("Exercise 6.1b: BoundedMruWindow.keysNewestFirst");
        }

        public List<K> keysOldestFirst() {
            return KataRunner.todo("Exercise 6.1c: BoundedMruWindow.keysOldestFirst");
        }
    }

    // ========================================================================
    // EXERCISE 6.2: `Stream.mapMulti` + Single-Pass `Collectors.teeing`
    // ========================================================================

    public record LatencySample(int statusCode, long latencyMs) {}

    public record TelemetryReport(long validSampleCount, long serverErrorCount, long maxLatencyMs) {}

    /**
     * Each raw batch string contains comma-separated tokens like:
     *   `"200:14, 503:120, MALFORMED, 200:-5, 500:88"`
     *
     * A token is valid iff it has the form `"<statusCode>:<latencyMs>"` where:
     *   - `statusCode` parses as an `int` in `[100, 599]`
     *   - `latencyMs`  parses as a `long >= 0`
     * Malformed tokens or out-of-range numbers must be silently skipped.
     *
     * TODO (Exercise 6.2):
     *   In a SINGLE Stream pipeline over `rawBatches`:
     *     1. Use `.mapMulti(...)` to split each batch on `","`, trim tokens, parse valid
     *        `LatencySample` records, and push them downstream via `consumer.accept(...)`.
     *     2. Collect with `Collectors.teeing(...)` to compute in ONE pass:
     *        - Collector 1: total valid count AND 5xx (`statusCode >= 500`) count
     *          (e.g., via another `Collectors.teeing(Collectors.counting(), Collectors.filtering(s -> s.statusCode() >= 500, Collectors.counting()), ...)`!)
     *        - Collector 2: maximum `latencyMs` (`Collectors.mapping(LatencySample::latencyMs, Collectors.maxBy(Long::compareTo))`, defaulting to `0L` if empty)
     *        - Merger: combine into `new TelemetryReport(validCount, errorCount, maxLatencyMs)`.
     */
    public static TelemetryReport analyzeTelemetrySinglePass(List<String> rawBatches) {
        return KataRunner.todo("Exercise 6.2: analyzeTelemetrySinglePass");
    }

    // ========================================================================
    // EXERCISE 6.3: Lock-Free MPMC Treiber Stack via `VarHandle`
    // ========================================================================

    /**
     * Classic lock-free Treiber Stack using `java.lang.invoke.VarHandle` directly on
     * `private volatile Node<E> head` — zero `synchronized`, zero `ReentrantLock`,
     * zero `AtomicReference` wrapper object!
     *
     * TODO (Exercise 6.3):
     *   1. `push(E value)`:
     *      - Reject `value == null` with `NullPointerException` (`Objects.requireNonNull`).
     *      - Loop: read `Node<E> oldHead = this.head` (or `(Node<E>) HEAD.getAcquire(this)`),
     *        create/link `Node<E> newHead = new Node<>(value, oldHead)`, and attempt
     *        `HEAD.compareAndSet(this, oldHead, newHead)` until it succeeds!
     *   2. `tryPop()`:
     *      - Loop: read `Node<E> oldHead = this.head`.
     *      - If `oldHead == null`, return `Optional.empty()`.
     *      - Attempt `HEAD.compareAndSet(this, oldHead, oldHead.next)`. If it succeeds,
     *        return `Optional.of(oldHead.item)`; otherwise retry!
     */
    public static final class LockFreeTreiberStack<E> {

        private static final class Node<E> {
            final E item;
            final Node<E> next;

            Node(E item, Node<E> next) {
                this.item = item;
                this.next = next;
            }
        }

        private static final VarHandle HEAD;

        static {
            try {
                HEAD = MethodHandles.lookup().findVarHandle(
                        LockFreeTreiberStack.class, "head", Node.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        @SuppressWarnings("unused")
        private volatile Node<E> head;

        public void push(E value) {
            KataRunner.todo("Exercise 6.3a: LockFreeTreiberStack.push");
        }

        public Optional<E> tryPop() {
            return KataRunner.todo("Exercise 6.3b: LockFreeTreiberStack.tryPop");
        }

        public boolean isEmpty() {
            return head == null;
        }
    }

    // ========================================================================
    // SELF-CHECKING TEST HARNESS
    // ========================================================================

    public static void main(String[] args) {
        KataRunner.suite("KATA 06: Sequenced Collections, Modern Streams & VarHandle Lock-Free")
                .exercise("6.1", "SequencedMap Bounded MRU Window & Reversed View", () -> {
                    BoundedMruWindow<String, Integer> window = new BoundedMruWindow<>(3);
                    window.recordAccess("page-A", 1);
                    window.recordAccess("page-B", 2);
                    window.recordAccess("page-C", 3);
                    // Order newest -> oldest: C, B, A
                    assertEquals(List.of("page-C", "page-B", "page-A"), window.keysNewestFirst());
                    assertEquals(List.of("page-A", "page-B", "page-C"), window.keysOldestFirst());

                    // Re-touching page-A promotes it to newest without evicting anything!
                    window.recordAccess("page-A", 10);
                    assertEquals(List.of("page-A", "page-C", "page-B"), window.keysNewestFirst());

                    // Recording page-D exceeds capacity 3 -> evicts oldest (page-B)!
                    window.recordAccess("page-D", 4);
                    assertEquals(List.of("page-D", "page-A", "page-C"), window.keysNewestFirst());
                    assertEquals(List.of("page-C", "page-A", "page-D"), window.keysOldestFirst());
                })
                .exercise("6.2", "Single-Pass Telemetry Aggregation (mapMulti + Collectors.teeing)", () -> {
                    List<String> batches = List.of(
                            "200:15, 201:22, INVALID, 500:140",
                            "  404:9 , 999:50, 200:-3, 503:310, 502:85 "
                    );

                    TelemetryReport report = analyzeTelemetrySinglePass(batches);
                    // Valid samples: (200,15), (201,22), (500,140), (404,9), (503,310), (502,85) => 6 total, 3 5xx, max 310
                    assertEquals(new TelemetryReport(6L, 3L, 310L), report);
                    assertEquals(new TelemetryReport(0L, 0L, 0L), analyzeTelemetrySinglePass(List.of("BAD, DATA")));
                })
                .exercise("6.3", "VarHandle Lock-Free Treiber Stack MPMC Stress Test (80,000 Ops)", () -> {
                    LockFreeTreiberStack<Long> stack = new LockFreeTreiberStack<>();
                    assertTrue(stack.isEmpty(), "New stack must be empty");
                    assertEquals(Optional.empty(), stack.tryPop());
                    assertThrows(NullPointerException.class, () -> { stack.push(null); return null; },
                            "push(null) must throw NullPointerException");

                    final int producers = 8;
                    final int consumers = 8;
                    final int itemsPerProducer = 10_000;
                    final int totalItems = producers * itemsPerProducer;

                    CountDownLatch startGate = new CountDownLatch(1);
                    LongAdder pushedSum = new LongAdder();
                    LongAdder poppedSum = new LongAdder();
                    AtomicInteger poppedCount = new AtomicInteger();

                    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                        List<java.util.concurrent.Future<?>> tasks = new ArrayList<>();

                        for (int p = 0; p < producers; p++) {
                            final int prodId = p;
                            tasks.add(executor.submit(() -> {
                                startGate.await();
                                long localSum = 0;
                                for (int i = 1; i <= itemsPerProducer; i++) {
                                    long val = (long) prodId * itemsPerProducer + i;
                                    stack.push(val);
                                    localSum += val;
                                }
                                pushedSum.add(localSum);
                                return null;
                            }));
                        }

                        for (int c = 0; c < consumers; c++) {
                            tasks.add(executor.submit(() -> {
                                startGate.await();
                                long localSum = 0;
                                while (poppedCount.get() < totalItems) {
                                    Optional<Long> v = stack.tryPop();
                                    if (v.isPresent()) {
                                        localSum += v.get();
                                        poppedCount.incrementAndGet();
                                    } else {
                                        Thread.onSpinWait();
                                        Thread.yield();
                                    }
                                }
                                poppedSum.add(localSum);
                                return null;
                            }));
                        }

                        startGate.countDown();
                        for (var f : tasks) {
                            f.get();
                        }
                    }

                    assertEquals(totalItems, poppedCount.get(), "Every pushed item must be popped exactly once");
                    assertEquals(pushedSum.sum(), poppedSum.sum(), "Pushed sum must equal popped sum (zero lost/duplicated nodes)");
                    assertTrue(stack.isEmpty(), "Stack must be empty after draining all items");
                })
                .finishAndExitOnFailure(args);
    }
}
