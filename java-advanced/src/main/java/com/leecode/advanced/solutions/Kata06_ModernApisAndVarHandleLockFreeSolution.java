package com.leecode.advanced.solutions;

import com.leecode.advanced.support.KataRunner;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.Collectors;

import static com.leecode.advanced.support.KataRunner.*;

/**
 * Reference Solution for KATA 06: Sequenced Collections, Modern Streams & VarHandle Lock-Free.
 */
public final class Kata06_ModernApisAndVarHandleLockFreeSolution {

    // ========================================================================
    // SOLUTION 6.1: `SequencedMap` Bounded MRU Window
    // ========================================================================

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
            // JDK 21 SequencedMap.putFirst inserts at front OR moves existing entry to front!
            map.putFirst(key, value);
            if (map.size() > capacity) {
                map.pollLastEntry();
            }
        }

        public List<K> keysNewestFirst() {
            return List.copyOf(map.sequencedKeySet());
        }

        public List<K> keysOldestFirst() {
            return List.copyOf(map.sequencedKeySet().reversed());
        }
    }

    // ========================================================================
    // SOLUTION 6.2: `Stream.mapMulti` + Single-Pass `Collectors.teeing`
    // ========================================================================

    public record LatencySample(int statusCode, long latencyMs) {}

    public record TelemetryReport(long validSampleCount, long serverErrorCount, long maxLatencyMs) {}

    public static TelemetryReport analyzeTelemetrySinglePass(List<String> rawBatches) {
        record Counts(long total, long errors) {}

        return rawBatches.stream()
                .<LatencySample>mapMulti((batch, downstream) -> {
                    if (batch == null || batch.isBlank()) {
                        return;
                    }
                    for (String rawToken : batch.split(",")) {
                        String token = rawToken.strip();
                        int colon = token.indexOf(':');
                        if (colon <= 0 || colon == token.length() - 1) {
                            continue;
                        }
                        try {
                            int status = Integer.parseInt(token.substring(0, colon).strip());
                            long latency = Long.parseLong(token.substring(colon + 1).strip());
                            if (status >= 100 && status <= 599 && latency >= 0) {
                                downstream.accept(new LatencySample(status, latency));
                            }
                        } catch (NumberFormatException ignored) {
                            // Ignore malformed numeric token
                        }
                    }
                })
                .collect(Collectors.teeing(
                        Collectors.teeing(
                                Collectors.counting(),
                                Collectors.filtering(s -> s.statusCode() >= 500, Collectors.counting()),
                                Counts::new
                        ),
                        Collectors.mapping(LatencySample::latencyMs, Collectors.maxBy(Long::compareTo)),
                        (counts, maxOpt) -> new TelemetryReport(
                                counts.total(),
                                counts.errors(),
                                maxOpt.orElse(0L)
                        )
                ));
    }

    // ========================================================================
    // SOLUTION 6.3: Lock-Free MPMC Treiber Stack via `VarHandle`
    // ========================================================================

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

        @SuppressWarnings("unchecked")
        public void push(E value) {
            Objects.requireNonNull(value, "value must not be null");
            Node<E> oldHead;
            Node<E> newHead;
            do {
                oldHead = (Node<E>) HEAD.getAcquire(this);
                newHead = new Node<>(value, oldHead);
            } while (!HEAD.compareAndSet(this, oldHead, newHead));
        }

        @SuppressWarnings("unchecked")
        public Optional<E> tryPop() {
            Node<E> oldHead;
            do {
                oldHead = (Node<E>) HEAD.getAcquire(this);
                if (oldHead == null) {
                    return Optional.empty();
                }
            } while (!HEAD.compareAndSet(this, oldHead, oldHead.next));
            return Optional.of(oldHead.item);
        }

        public boolean isEmpty() {
            return HEAD.getAcquire(this) == null;
        }
    }

    public static void main(String[] args) {
        KataRunner.suite("SOLUTION 06: Sequenced Collections, Modern Streams & VarHandle Lock-Free")
                .exercise("6.1", "SequencedMap Bounded MRU Window & Reversed View", () -> {
                    BoundedMruWindow<String, Integer> window = new BoundedMruWindow<>(3);
                    window.recordAccess("page-A", 1);
                    window.recordAccess("page-B", 2);
                    window.recordAccess("page-C", 3);
                    assertEquals(List.of("page-C", "page-B", "page-A"), window.keysNewestFirst());
                    assertEquals(List.of("page-A", "page-B", "page-C"), window.keysOldestFirst());

                    window.recordAccess("page-A", 10);
                    assertEquals(List.of("page-A", "page-C", "page-B"), window.keysNewestFirst());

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
                    assertEquals(pushedSum.sum(), poppedSum.sum(), "Pushed sum must equal popped sum");
                    assertTrue(stack.isEmpty(), "Stack must be empty after draining all items");
                })
                .finishAndExitOnFailure(args);
    }
}
