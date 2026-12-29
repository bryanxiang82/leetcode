package com.leecode.advanced.katas;

import com.leecode.advanced.support.KataRunner;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

import static com.leecode.advanced.support.KataRunner.*;

/**
 * ============================================================================
 * KATA 03: Virtual Threads Basics & High-Throughput Blocking I/O (JEP 444)
 * ============================================================================
 *
 * KEY CONCEPTS TO PRACTICE:
 *   1. Platform Threads vs Virtual Threads:
 *      - Platform thread (`Thread.ofPlatform()`): 1:1 wrapper over an OS kernel thread
 *        (~1 MB reserved stack, expensive context switch, typically capped at hundreds/thousands).
 *      - Virtual thread (`Thread.ofVirtual()`): M:N lightweight user-mode continuation
 *        managed by the JVM (~few hundred bytes initial heap footprint, millions possible).
 *
 *   2. Mounting & Unmounting:
 *      - Virtual threads run on a small `ForkJoinPool` of OS "carrier threads"
 *        (default size = `Runtime.getRuntime().availableProcessors()`).
 *      - When code inside a virtual thread calls blocking JDK operations (`Thread.sleep`,
 *        `BlockingQueue.take`, `Socket`, `LockSupport.park`), the JVM saves its stack
 *        frames to the heap ("unmounts") and frees the OS carrier thread immediately!
 *
 *   3. `try (var executor = Executors.newVirtualThreadPerTaskExecutor())`:
 *      - `ExecutorService` implements `AutoCloseable` (Java 19+): exiting the `try` block
 *        automatically initiates shutdown AND waits for all submitted tasks to finish!
 *
 * HOW TO RUN:
 *   .\run-kata.ps1 3
 *   .\run-kata.ps1 3 -Solution
 * ============================================================================
 */
public final class Kata03_VirtualThreadsBasics {

    // ========================================================================
    // EXERCISE 3.1: `Thread.ofVirtual()` Builder & Thread Inspection
    // ========================================================================

    /**
     * TODO (Exercise 3.1):
     *   Create and start `count` virtual threads using a single named builder:
     *     `Thread.Builder builder = Thread.ofVirtual().name("vt-worker-", 0);`
     *
     *   Each virtual thread `i` (from `0` to `count - 1`) must record a string at index `i`:
     *     `Thread.currentThread().getName() + "|virtual=" + Thread.currentThread().isVirtual()`
     *
     *   Join all `count` threads and return the resulting `List<String>` in index order `0..count-1`.
     *   Expected element 0: `"vt-worker-0|virtual=true"`.
     */
    public static List<String> runNamedVirtualWorkers(int count) throws InterruptedException {
        return KataRunner.todo("Exercise 3.1: runNamedVirtualWorkers");
    }

    // ========================================================================
    // EXERCISE 3.2: High-Fanout Blocking I/O (`newVirtualThreadPerTaskExecutor`)
    // ========================================================================

    /**
     * TODO (Exercise 3.2):
     *   Fetch quotes for EVERY `skuId` in `skuIds` concurrently using
     *   `try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor())`.
     *
     *   For each `skuId`, submit a task calling `blockingRpc.apply(skuId)` and collect
     *   all results into an unmodifiable or standard `Map<Integer, String>` (`skuId -> quote`).
     *
     *   Notice: In our test, 1,500 SKUs each sleep for 25 ms (`37.5 seconds` of sequential I/O),
     *   yet all 1,500 complete in a fraction of a second on a handful of OS threads!
     */
    public static Map<Integer, String> fetchAllQuotesConcurrently(
            List<Integer> skuIds,
            IntFunction<String> blockingRpc) throws Exception {
        return KataRunner.todo("Exercise 3.2: fetchAllQuotesConcurrently");
    }

    // ========================================================================
    // EXERCISE 3.3: Clean Imperative Concurrency (Sequential + Parallel Fan-Out)
    // ========================================================================

    public record OrderSummary(String userId, int itemCount, long totalCents, boolean creditApproved) {}

    public interface BlockingCommerceGateway {
        String authenticate(String userId) throws InterruptedException;
        List<Long> fetchCartItemPricesCents(String authToken) throws InterruptedException;
        long fetchAvailableCreditCents(String authToken) throws InterruptedException;
    }

    /**
     * TODO (Exercise 3.3):
     *   Implement a readable, blocking-style workflow powered by Virtual Threads:
     *     Step 1: Call `gateway.authenticate(userId)` to obtain `authToken` (must happen first!).
     *     Step 2: Using `try (var executor = Executors.newVirtualThreadPerTaskExecutor())`,
     *             fan out TWO calls IN PARALLEL:
     *               - `Future<List<Long>> cartFuture = executor.submit(() -> gateway.fetchCartItemPricesCents(authToken));`
     *               - `Future<Long> creditFuture = executor.submit(() -> gateway.fetchAvailableCreditCents(authToken));`
     *     Step 3: Sum `cartPrices` into `totalCents`, check `creditApproved = (totalCents <= availableCredit)`,
     *             and return `new OrderSummary(userId, cartPrices.size(), totalCents, creditApproved)`.
     *
     *   Timing requirement: Step 1 takes ~20ms, Step 2a takes ~45ms, Step 2b takes ~45ms.
     *   Running Step 2a and Step 2b concurrently keeps total latency well under 95ms (vs ~110ms+ sequential).
     */
    public static OrderSummary assembleOrderPipeline(String userId, BlockingCommerceGateway gateway)
            throws Exception {
        return KataRunner.todo("Exercise 3.3: assembleOrderPipeline");
    }

    // ========================================================================
    // SELF-CHECKING TEST HARNESS
    // ========================================================================

    public static void main(String[] args) {
        KataRunner.suite("KATA 03: Virtual Threads Basics & High-Throughput Blocking I/O")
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
                            "1,500 x 25ms blocking calls took " + elapsedMs
                                    + "ms (expected < 2500ms; sequential would take 37,500ms!)");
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
