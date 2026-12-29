package com.leecode.advanced.solutions;

import com.leecode.advanced.support.KataRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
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
 * Reference Solution for KATA 04: Virtual Thread Pinning, ReentrantLock & Backpressure.
 */
public final class Kata04_VirtualThreadPinningAndBackpressureSolution {

    // ========================================================================
    // SOLUTION 4.1: `Semaphore` Backpressure Limiter Over Virtual Threads
    // ========================================================================

    public static <T, R> List<R> executeWithBackpressure(
            List<T> items,
            int maxConcurrency,
            Function<T, R> downstreamCall) throws Exception {
        if (maxConcurrency < 1) {
            throw new IllegalArgumentException("maxConcurrency must be >= 1, got: " + maxConcurrency);
        }
        Semaphore semaphore = new Semaphore(maxConcurrency);
        List<Future<R>> futures = new ArrayList<>(items.size());

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (T item : items) {
                futures.add(executor.submit(() -> {
                    semaphore.acquire();
                    try {
                        return downstreamCall.apply(item);
                    } finally {
                        semaphore.release();
                    }
                }));
            }
        }

        List<R> results = new ArrayList<>(items.size());
        for (Future<R> future : futures) {
            results.add(future.get());
        }
        return List.copyOf(results);
    }

    // ========================================================================
    // SOLUTION 4.2: Pinning-Free Stampede Protection (`ReentrantLock`)
    // ========================================================================

    public record FetchedToken(String value, long validUntilEpochMs) {}

    public static final class PinningFreeTokenCache {
        private final Supplier<FetchedToken> refreshEndpoint;
        private final ReentrantLock lock = new ReentrantLock();

        // Storing both fields inside an immutable record reference makes reads/writes atomic!
        private volatile FetchedToken current;

        public PinningFreeTokenCache(Supplier<FetchedToken> refreshEndpoint) {
            this.refreshEndpoint = refreshEndpoint;
        }

        public String getValidToken(long nowEpochMs) {
            FetchedToken snapshot = current;
            if (snapshot != null && nowEpochMs < snapshot.validUntilEpochMs()) {
                return snapshot.value();
            }

            lock.lock();
            try {
                snapshot = current;
                if (snapshot != null && nowEpochMs < snapshot.validUntilEpochMs()) {
                    return snapshot.value();
                }
                FetchedToken refreshed = refreshEndpoint.get();
                current = refreshed;
                return refreshed.value();
            } finally {
                lock.unlock();
            }
        }
    }

    // ========================================================================
    // SOLUTION 4.3: Bounded Scratch Buffer Pool
    // ========================================================================

    public static final class BoundedScratchBufferPool {
        private final ArrayBlockingQueue<byte[]> queue;

        public BoundedScratchBufferPool(int poolSize, int bufferSize) {
            if (poolSize < 1 || bufferSize < 1) {
                throw new IllegalArgumentException("poolSize and bufferSize must be >= 1");
            }
            this.queue = new ArrayBlockingQueue<>(poolSize);
            for (int i = 0; i < poolSize; i++) {
                this.queue.offer(new byte[bufferSize]);
            }
        }

        public <R> R withBuffer(Function<byte[], R> work) throws InterruptedException {
            byte[] buf = queue.take();
            try {
                return work.apply(buf);
            } finally {
                Arrays.fill(buf, (byte) 0);
                queue.offer(buf);
            }
        }

        public int availableBuffers() {
            return queue.size();
        }
    }

    public static void main(String[] args) {
        KataRunner.suite("SOLUTION 04: Virtual Thread Pinning, ReentrantLock & Backpressure")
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
                            Thread.sleep(40);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException(e);
                        }
                        return new FetchedToken("jwt-v" + n, n * 1_000L);
                    });

                    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                        List<Future<String>> wave1 = IntStream.range(0, 100)
                                .mapToObj(i -> executor.submit(() -> cache.getValidToken(100L)))
                                .toList();
                        for (Future<String> f : wave1) {
                            assertEquals("jwt-v1", f.get());
                        }
                    }
                    assertEquals(1, endpointCalls.get(), "Stampede of 100 VTs must trigger exactly 1 refresh");
                    assertEquals("jwt-v1", cache.getValidToken(999L));
                    assertEquals(1, endpointCalls.get());
                    assertEquals("jwt-v2", cache.getValidToken(1_000L));
                    assertEquals(2, endpointCalls.get());
                })
                .exercise("4.3", "Bounded Scratch Buffer Pool Across 500 Virtual Threads", () -> {
                    BoundedScratchBufferPool pool = new BoundedScratchBufferPool(6, 256);
                    assertEquals(6, pool.availableBuffers(), "Pool must pre-allocate 6 buffers");

                    java.util.Set<Integer> ids = java.util.concurrent.ConcurrentHashMap.newKeySet();
                    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                        List<Future<Integer>> jobs = IntStream.range(0, 500)
                                .mapToObj(i -> (Callable<Integer>) () -> pool.withBuffer(buf -> {
                                    ids.add(System.identityHashCode(buf));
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
                                }))
                                .map(executor::submit)
                                .toList();

                        for (Future<Integer> f : jobs) {
                            assertEquals(256, f.get());
                        }
                    }

                    assertEquals(6, pool.availableBuffers(), "All 6 buffers must be returned after completion");
                    assertTrue(ids.size() <= 6, "500 VTs must reuse <= 6 distinct buffers, saw " + ids.size());
                })
                .finishAndExitOnFailure(args);
    }
}
