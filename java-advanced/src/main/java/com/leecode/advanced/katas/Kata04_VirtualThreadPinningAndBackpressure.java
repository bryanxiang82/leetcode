package com.leecode.advanced.katas;

import com.leecode.advanced.support.KataRunner;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import static com.leecode.advanced.support.KataRunner.*;

/**
 * ============================================================================
 * KATA 04: Virtual Thread Internals — Pinning, ReentrantLock & Backpressure
 * ============================================================================
 *
 * PRODUCTION PITFALLS WITH VIRTUAL THREADS (JDK 21 LTS):
 *
 *   1. NEVER Pool Virtual Threads for Rate Limiting — Use `Semaphore`!
 *      - With platform threads, devs often used `Executors.newFixedThreadPool(10)`
 *        as an accidental concurrency limiter for a 10-connection DB pool.
 *      - Virtual threads are disposable (1 task = 1 virtual thread). To cap in-flight
 *        calls to a scarce downstream resource at `K`, acquire a `Semaphore(K)`!
 *        `Semaphore.acquire()` parks the virtual thread on the heap without holding
 *        any OS carrier thread.
 *
 *   2. Carrier Thread Pinning (`synchronized` vs `ReentrantLock` in JDK 21):
 *      - In JDK 21, blocking inside a `synchronized` block/method PINS the virtual
 *        thread to its underlying `ForkJoinPool` OS carrier thread! If all carriers
 *        become pinned simultaneously, throughput collapses or deadlocks.
 *      - Fix: Guard blocking I/O critical sections (such as OAuth token refresh or
 *        cache population) with `java.util.concurrent.locks.ReentrantLock`!
 *      - Tip: Run `.\run-kata.ps1 4 -TracePinning` (`-Djdk.tracePinnedThreads=short`)
 *        to detect pinned stack frames automatically. (Note: JDK 24 JEP 491 later
 *        reworked JVM object monitors to unmount inside `synchronized` too.)
 *
 *   3. Avoid Heavy `ThreadLocal` Caches on Virtual Threads:
 *      - Caching a 64 KB `byte[]` in `ThreadLocal` across 100,000 virtual threads
 *        allocates 6.4 GB! Use a bounded concurrent pool (`ArrayBlockingQueue`) instead.
 *
 * HOW TO RUN:
 *   .\run-kata.ps1 4
 *   .\run-kata.ps1 4 -TracePinning
 *   .\run-kata.ps1 4 -Solution
 * ============================================================================
 */
public final class Kata04_VirtualThreadPinningAndBackpressure {

    // ========================================================================
    // EXERCISE 4.1: `Semaphore` Backpressure Limiter Over Virtual Threads
    // ========================================================================

    /**
     * TODO (Exercise 4.1):
     *   Process all `items` concurrently using `Executors.newVirtualThreadPerTaskExecutor()`,
     *   while strictly capping the number of simultaneous executions of `downstreamCall`
     *   to `maxConcurrency` using a `Semaphore(maxConcurrency)`.
     *
     *   Requirements:
     *     - Validate `maxConcurrency >= 1` (else throw `IllegalArgumentException`).
     *     - Spawn one virtual thread per item.
     *     - Acquire a permit before invoking `downstreamCall.apply(item)`, and ALWAYS
     *       release the permit in a `finally` block (even if `downstreamCall` throws!).
     *     - Return the results in the exact same order as `items`.
     */
    public static <T, R> List<R> executeWithBackpressure(
            List<T> items,
            int maxConcurrency,
            Function<T, R> downstreamCall) throws Exception {
        return KataRunner.todo("Exercise 4.1: executeWithBackpressure");
    }

    // ========================================================================
    // EXERCISE 4.2: Pinning-Free Stampede Protection (`ReentrantLock` vs `synchronized`)
    // ========================================================================

    /**
     * Caches an auth token with expiry (`validUntilEpochMs`) and refreshes it lazily
     * by calling a slow blocking HTTP endpoint (`refreshEndpoint`).
     *
     * TODO (Exercise 4.2):
     *   Implement `getValidToken(long nowEpochMs)` WITHOUT using `synchronized`:
     *     1. Fast path (volatile read): if `cachedToken != null && nowEpochMs < validUntilEpochMs`,
     *        return `cachedToken` immediately without locking!
     *     2. Slow path: acquire `lock.lock()` (a `ReentrantLock`, so waiting virtual threads
     *        UNMOUNT cleanly from their carrier threads instead of pinning!).
     *     3. Re-check inside the lock (double-checked locking!) whether another virtual thread
     *        already refreshed the token while we waited.
     *     4. Otherwise call `FetchedToken fresh = refreshEndpoint.get()`, update `cachedToken`
     *        and `validUntilEpochMs` (write `cachedToken` before or together under the lock;
     *        ensure `validUntilEpochMs` and `cachedToken` are `volatile`), and return the token!
     *     5. Always `lock.unlock()` in `finally`.
     */
    public record FetchedToken(String value, long validUntilEpochMs) {}

    public static final class PinningFreeTokenCache {
        private final Supplier<FetchedToken> refreshEndpoint;
        private final ReentrantLock lock = new ReentrantLock();
        private volatile String cachedToken;
        private volatile long validUntilEpochMs;

        public PinningFreeTokenCache(Supplier<FetchedToken> refreshEndpoint) {
            this.refreshEndpoint = refreshEndpoint;
        }

        public String getValidToken(long nowEpochMs) {
            return KataRunner.todo("Exercise 4.2: PinningFreeTokenCache.getValidToken");
        }
    }

    // ========================================================================
    // EXERCISE 4.3: Replacing `ThreadLocal<byte[]>` with a Bounded Buffer Pool
    // ========================================================================

    /**
     * Instead of `ThreadLocal.withInitial(() -> new byte[bufferSize])` — which allocates
     * `N` buffers for `N` virtual threads — this bounded pool pre-allocates exactly `poolSize`
     * reusable `byte[]` buffers and lends them to virtual threads on demand.
     *
     * TODO (Exercise 4.3):
     *   1. In the constructor, validate `poolSize >= 1` and `bufferSize >= 1` (else `IllegalArgumentException`),
     *      and pre-populate `queue` (`ArrayBlockingQueue<byte[]>`) with `poolSize` fresh `new byte[bufferSize]` arrays.
     *   2. In `withBuffer(Function<byte[], R> work)`:
     *      - Borrow a `byte[]` via `queue.take()` (parks the virtual thread cleanly if all buffers are busy!).
     *      - Zero out the buffer (`java.util.Arrays.fill(buf, (byte) 0)`) before returning it to `queue.offer(buf)`
     *        inside a `finally` block so sensitive data never leaks across virtual threads!
     */
    public static final class BoundedScratchBufferPool {
        private final ArrayBlockingQueue<byte[]> queue;

        public BoundedScratchBufferPool(int poolSize, int bufferSize) {
            if (poolSize < 1 || bufferSize < 1) {
                throw new IllegalArgumentException("poolSize and bufferSize must be >= 1");
            }
            this.queue = new ArrayBlockingQueue<>(poolSize);
            // TODO (Exercise 4.3a): Replace KataRunner.todo(...) and pre-populate `queue` with `poolSize` buffers
            KataRunner.todo("Exercise 4.3a: BoundedScratchBufferPool constructor");
        }

        public <R> R withBuffer(Function<byte[], R> work) throws InterruptedException {
            return KataRunner.todo("Exercise 4.3b: BoundedScratchBufferPool.withBuffer");
        }

        public int availableBuffers() {
            return queue.size();
        }
    }

    // ========================================================================
    // SELF-CHECKING TEST HARNESS
    // ========================================================================

    public static void main(String[] args) {
        KataRunner.suite("KATA 04: Virtual Thread Pinning, ReentrantLock & Backpressure")
                .exercise("4.1", "Semaphore Backpressure Capping 200 Virtual Threads to <= 8 In-Flight", () -> {
                    AtomicInteger inFlight = new AtomicInteger();
                    AtomicInteger peakObserved = new AtomicInteger();

                    List<Integer> inputs = IntStream.range(0, 200).boxed().toList();
                    List<String> outputs = executeWithBackpressure(inputs, 8, item -> {
                        int cur = inFlight.incrementAndGet();
                        peakObserved.accumulateAndGet(cur, Math::max);
                        try {
                            Thread.sleep(10);
                            return "OK-" + item;
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException(e);
                        } finally {
                            inFlight.decrementAndGet();
                        }
                    });

                    assertEquals(200, outputs.size());
                    assertEquals("OK-0", outputs.get(0));
                    assertEquals("OK-199", outputs.get(199));
                    assertTrue(peakObserved.get() <= 8,
                            "Peak concurrency must NEVER exceed 8, but observed " + peakObserved.get());
                    assertTrue(peakObserved.get() >= 4,
                            "Tasks should still run concurrently up near the limit, observed " + peakObserved.get());
                    assertThrows(IllegalArgumentException.class,
                            () -> executeWithBackpressure(List.of(1), 0, Object::toString),
                            "maxConcurrency < 1 must throw IllegalArgumentException");
                })
                .exercise("4.2", "Pinning-Free OAuth Token Refresh Stampede Protection", () -> {
                    AtomicInteger endpointCalls = new AtomicInteger();
                    PinningFreeTokenCache cache = new PinningFreeTokenCache(() -> {
                        int n = endpointCalls.incrementAndGet();
                        try {
                            // Blocking I/O inside the lock! With ReentrantLock, waiting virtual
                            // threads unmount cleanly instead of pinning carrier threads.
                            Thread.sleep(40);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException(e);
                        }
                        return new FetchedToken("jwt-v" + n, n * 1_000L);
                    });

                    // 100 virtual threads simultaneously request a token at t=100ms -> ONLY 1 refresh!
                    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                        List<Future<String>> wave1 = IntStream.range(0, 100)
                                .mapToObj(i -> executor.submit(() -> cache.getValidToken(100L)))
                                .toList();
                        for (Future<String> f : wave1) {
                            assertEquals("jwt-v1", f.get());
                        }
                    }
                    assertEquals(1, endpointCalls.get(), "Stampede of 100 VTs must trigger exactly 1 refresh");

                    // Still valid at t=999ms -> 0 extra refreshes
                    assertEquals("jwt-v1", cache.getValidToken(999L));
                    assertEquals(1, endpointCalls.get());

                    // Expired at t=1000ms -> triggers refresh #2
                    assertEquals("jwt-v2", cache.getValidToken(1_000L));
                    assertEquals(2, endpointCalls.get());
                })
                .exercise("4.3", "Bounded Scratch Buffer Pool Across 500 Virtual Threads", () -> {
                    BoundedScratchBufferPool pool = new BoundedScratchBufferPool(6, 256);
                    assertEquals(6, pool.availableBuffers(), "Pool must pre-allocate 6 buffers");

                    SetTracker identityTracker = new SetTracker();
                    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                        List<Future<Integer>> jobs = IntStream.range(0, 500)
                                .mapToObj(CallableTask.of(i -> pool.withBuffer(buf -> {
                                    identityTracker.record(System.identityHashCode(buf));
                                    // Verify previous tenant's data was wiped to 0!
                                    for (byte b : buf) {
                                        if (b != 0) {
                                            throw new AssertionError("Buffer was not wiped before reuse!");
                                        }
                                    }
                                    buf[0] = (byte) (i & 0x7F);
                                    buf[255] = 42;
                                    try {
                                        Thread.sleep(2);
                                    } catch (InterruptedException e) {
                                        Thread.currentThread().interrupt();
                                    }
                                    return buf.length;
                                }), i -> i))
                                .map(executor::submit)
                                .toList();

                        for (Future<Integer> f : jobs) {
                            assertEquals(256, f.get());
                        }
                    }

                    assertEquals(6, pool.availableBuffers(), "All 6 buffers must be returned after completion");
                    assertTrue(identityTracker.distinctCount() <= 6,
                            "500 virtual threads must reuse <= 6 distinct byte[] instances, saw "
                                    + identityTracker.distinctCount());
                })
                .finishAndExitOnFailure(args);
    }

    private static final class SetTracker {
        private final java.util.Set<Integer> ids = java.util.concurrent.ConcurrentHashMap.newKeySet();
        void record(int id) { ids.add(id); }
        int distinctCount() { return ids.size(); }
    }

    private static final class CallableTask {
        @FunctionalInterface
        interface CheckedIntFn<R> { R apply(int value) throws Exception; }
        static <R> java.util.function.IntFunction<Callable<R>> of(CheckedIntFn<R> fn, java.util.function.IntUnaryOperator id) {
            return i -> () -> fn.apply(id.applyAsInt(i));
        }
    }
}
