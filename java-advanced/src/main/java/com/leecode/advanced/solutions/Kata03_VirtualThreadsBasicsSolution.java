package com.leecode.advanced.solutions;

import com.leecode.advanced.support.KataRunner;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

import static com.leecode.advanced.support.KataRunner.*;

/**
 * Reference Solution for KATA 03: Virtual Threads Basics & High-Throughput Blocking I/O.
 */
public final class Kata03_VirtualThreadsBasicsSolution {

    // ========================================================================
    // SOLUTION 3.1: `Thread.ofVirtual()` Builder
    // ========================================================================

    public static List<String> runNamedVirtualWorkers(int count) throws InterruptedException {
        String[] slots = new String[count];
        List<Thread> threads = new ArrayList<>(count);
        Thread.Builder builder = Thread.ofVirtual().name("vt-worker-", 0);

        for (int i = 0; i < count; i++) {
            final int idx = i;
            Thread vt = builder.start(() -> {
                Thread current = Thread.currentThread();
                slots[idx] = current.getName() + "|virtual=" + current.isVirtual();
            });
            threads.add(vt);
        }

        for (Thread vt : threads) {
            vt.join();
        }
        return List.of(slots);
    }

    // ========================================================================
    // SOLUTION 3.2: High-Fanout Blocking I/O
    // ========================================================================

    public static Map<Integer, String> fetchAllQuotesConcurrently(
            List<Integer> skuIds,
            IntFunction<String> blockingRpc) throws Exception {

        record SkuFuture(int skuId, Future<String> future) {}
        List<SkuFuture> futures = new ArrayList<>(skuIds.size());

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int skuId : skuIds) {
                futures.add(new SkuFuture(skuId, executor.submit(() -> blockingRpc.apply(skuId))));
            }
        } // Automatically awaits completion of all submitted virtual threads!

        Map<Integer, String> results = HashMap.newHashMap(skuIds.size());
        for (SkuFuture sf : futures) {
            results.put(sf.skuId(), sf.future().get());
        }
        return Map.copyOf(results);
    }

    // ========================================================================
    // SOLUTION 3.3: Sequential Auth + Parallel Virtual-Thread Fan-Out
    // ========================================================================

    public record OrderSummary(String userId, int itemCount, long totalCents, boolean creditApproved) {}

    public interface BlockingCommerceGateway {
        String authenticate(String userId) throws InterruptedException;
        List<Long> fetchCartItemPricesCents(String authToken) throws InterruptedException;
        long fetchAvailableCreditCents(String authToken) throws InterruptedException;
    }

    public static OrderSummary assembleOrderPipeline(String userId, BlockingCommerceGateway gateway)
            throws Exception {
        String token = gateway.authenticate(userId);

        Future<List<Long>> cartFuture;
        Future<Long> creditFuture;
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            cartFuture = executor.submit(() -> gateway.fetchCartItemPricesCents(token));
            creditFuture = executor.submit(() -> gateway.fetchAvailableCreditCents(token));
        }

        List<Long> prices = cartFuture.get();
        long availableCredit = creditFuture.get();
        long totalCents = prices.stream().mapToLong(Long::longValue).sum();
        return new OrderSummary(userId, prices.size(), totalCents, totalCents <= availableCredit);
    }

    public static void main(String[] args) {
        KataRunner.suite("SOLUTION 03: Virtual Threads Basics & High-Throughput Blocking I/O")
                .exercise("3.1", "Thread.ofVirtual() Naming & isVirtual() Verification", () -> {
                    List<String> results = runNamedVirtualWorkers(5);
                    assertEquals(5, results.size(), "Should return 5 worker reports");
                    assertEquals("vt-worker-0|virtual=true", results.get(0));
                    assertEquals("vt-worker-4|virtual=true", results.get(4));
                })
                .exercise("3.2", "1,500 Concurrent Blocking RPCs via VirtualThreadPerTaskExecutor", () -> {
                    List<Integer> skus = IntStream.range(0, 1_500).boxed().toList();
                    long t0 = System.nanoTime();

                    Map<Integer, String> quotes = fetchAllQuotesConcurrently(skus, sku -> {
                        try {
                            Thread.sleep(Duration.ofMillis(25));
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException(e);
                        }
                        assertTrue(Thread.currentThread().isVirtual(),
                                "RPC should execute on a Virtual Thread");
                        return "QUOTE-" + sku;
                    });

                    long elapsedMs = (System.nanoTime() - t0) / 1_000_000;
                    assertEquals(1_500, quotes.size(), "All 1,500 SKU quotes must be present");
                    assertEquals("QUOTE-0", quotes.get(0));
                    assertEquals("QUOTE-1499", quotes.get(1_499));
                    assertTrue(elapsedMs < 2_500,
                            "1,500 x 25ms blocking calls took " + elapsedMs + "ms");
                })
                .exercise("3.3", "Sequential Auth + Parallel Virtual-Thread Fan-Out", () -> {
                    BlockingCommerceGateway gateway = new BlockingCommerceGateway() {
                        @Override
                        public String authenticate(String userId) throws InterruptedException {
                            Thread.sleep(30);
                            return "tok-" + userId;
                        }

                        @Override
                        public List<Long> fetchCartItemPricesCents(String authToken) throws InterruptedException {
                            assertEquals("tok-alice", authToken);
                            Thread.sleep(150);
                            return List.of(1_200L, 3_500L, 800L);
                        }

                        @Override
                        public long fetchAvailableCreditCents(String authToken) throws InterruptedException {
                            assertEquals("tok-alice", authToken);
                            Thread.sleep(150);
                            return 6_000L;
                        }
                    };

                    long t0 = System.nanoTime();
                    OrderSummary summary = assembleOrderPipeline("alice", gateway);
                    long elapsedMs = (System.nanoTime() - t0) / 1_000_000;

                    assertEquals(new OrderSummary("alice", 3, 5_500L, true), summary);
                    assertTrue(elapsedMs < 290,
                            "Expected parallel Step 2 fan-out (~180ms, < 290ms vs >= 330ms sequential), but took " + elapsedMs + "ms");
                })
                .finishAndExitOnFailure(args);
    }
}
