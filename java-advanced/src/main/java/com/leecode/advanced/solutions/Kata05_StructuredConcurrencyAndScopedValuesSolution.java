package com.leecode.advanced.solutions;

import com.leecode.advanced.support.KataRunner;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.leecode.advanced.support.KataRunner.*;

/**
 * Reference Solution for KATA 05: Structured Concurrency & ScopedValue.
 */
public final class Kata05_StructuredConcurrencyAndScopedValuesSolution {

    // ========================================================================
    // SOLUTION 5.1: `ScopedValue` Context Propagation & Nested Rebinding
    // ========================================================================

    public record RequestContext(String traceId, String tenantId) {}

    public static final ScopedValue<RequestContext> REQUEST_CTX = ScopedValue.newInstance();

    public static List<RequestContext> traceScopedContextPropagation(
            RequestContext outerCtx,
            String overrideTenant) throws Exception {

        return ScopedValue.where(REQUEST_CTX, outerCtx).call(() -> {
            RequestContext outerObserved = REQUEST_CTX.get();

            RequestContext rebindCtx = new RequestContext(outerCtx.traceId(), overrideTenant);
            RequestContext childObserved = ScopedValue.where(REQUEST_CTX, rebindCtx).call(() -> {
                try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {
                    var childSubtask = scope.fork(() -> {
                        assertTrue(Thread.currentThread().isVirtual(), "Subtask runs on Virtual Thread");
                        // Child virtual thread automatically inherits the enclosing ScopedValue binding!
                        return REQUEST_CTX.get();
                    });
                    scope.join().throwIfFailed();
                    return childSubtask.get();
                }
            });

            RequestContext restoredObserved = REQUEST_CTX.get();
            return List.of(outerObserved, childObserved, restoredObserved);
        });
    }

    // ========================================================================
    // SOLUTION 5.2: `StructuredTaskScope.ShutdownOnFailure`
    // ========================================================================

    public record CheckoutBundle(String userProfile, String inventoryReservation, int fraudScore) {}

    public static CheckoutBundle fetchCheckoutBundle(
            Callable<String> profileTask,
            Callable<String> inventoryTask,
            Callable<Integer> fraudTask,
            Instant deadline) throws Exception {

        try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {
            StructuredTaskScope.Subtask<String> profSub = scope.fork(profileTask);
            StructuredTaskScope.Subtask<String> invSub = scope.fork(inventoryTask);
            StructuredTaskScope.Subtask<Integer> fraudSub = scope.fork(fraudTask);

            scope.joinUntil(deadline).throwIfFailed();

            return new CheckoutBundle(profSub.get(), invSub.get(), fraudSub.get());
        }
    }

    // ========================================================================
    // SOLUTION 5.3: `StructuredTaskScope.ShutdownOnSuccess<T>`
    // ========================================================================

    public static String hedgedReadFirstSuccess(List<Callable<String>> replicas) throws Exception {
        if (replicas == null || replicas.isEmpty()) {
            throw new IllegalArgumentException("replicas must not be null or empty");
        }
        try (var scope = new StructuredTaskScope.ShutdownOnSuccess<String>()) {
            for (Callable<String> replica : replicas) {
                scope.fork(replica);
            }
            return scope.join().result();
        }
    }

    public static void main(String[] args) {
        KataRunner.suite("SOLUTION 05: Structured Concurrency & ScopedValue (JDK 21 Preview)")
                .exercise("5.1", "ScopedValue Lexical Scope, Nested Rebinding & Child VT Inheritance", () -> {
                    assertFalse(REQUEST_CTX.isBound(), "REQUEST_CTX must start unbound");

                    RequestContext initial = new RequestContext("tr-900", "tenant-alpha");
                    List<RequestContext> snapshots = traceScopedContextPropagation(initial, "tenant-sudo");

                    assertEquals(3, snapshots.size());
                    assertEquals(new RequestContext("tr-900", "tenant-alpha"), snapshots.get(0));
                    assertEquals(new RequestContext("tr-900", "tenant-sudo"), snapshots.get(1));
                    assertEquals(new RequestContext("tr-900", "tenant-alpha"), snapshots.get(2));

                    assertFalse(REQUEST_CTX.isBound(), "REQUEST_CTX must automatically unbind on exit");
                    assertThrows(NoSuchElementException.class, REQUEST_CTX::get,
                            "Reading unbound ScopedValue must throw NoSuchElementException");
                })
                .exercise("5.2", "ShutdownOnFailure Fast Cancellation (No Orphan Sibling Threads)", () -> {
                    CheckoutBundle ok = fetchCheckoutBundle(
                            () -> { Thread.sleep(20); return "user:bryan"; },
                            () -> { Thread.sleep(25); return "rsv:sku-9"; },
                            () -> { Thread.sleep(15); return 98; },
                            Instant.now().plusSeconds(2)
                    );
                    assertEquals(new CheckoutBundle("user:bryan", "rsv:sku-9", 98), ok);

                    AtomicBoolean slowSiblingInterrupted = new AtomicBoolean(false);
                    CountDownLatch interruptedSignal = new CountDownLatch(1);

                    long t0 = System.nanoTime();
                    assertThrows(Exception.class, () -> fetchCheckoutBundle(
                            () -> { Thread.sleep(30); return "user:bryan"; },
                            () -> {
                                try {
                                    Thread.sleep(5_000);
                                    return "never-reached";
                                } catch (InterruptedException ie) {
                                    slowSiblingInterrupted.set(true);
                                    interruptedSignal.countDown();
                                    throw ie;
                                }
                            },
                            () -> {
                                Thread.sleep(15);
                                throw new IllegalStateException("FRAUD_SERVICE_DOWN");
                            },
                            Instant.now().plusSeconds(5)
                    ), "Failed subtask must abort CheckoutBundle");

                    long elapsedMs = (System.nanoTime() - t0) / 1_000_000;
                    assertTrue(interruptedSignal.await(500, TimeUnit.MILLISECONDS) && slowSiblingInterrupted.get(),
                            "Slow sibling task must be interrupted immediately upon failure");
                    assertTrue(elapsedMs < 1_000,
                            "Fast-fail should return in << 1000ms, took " + elapsedMs + "ms");
                })
                .exercise("5.3", "ShutdownOnSuccess Hedged Replica Race", () -> {
                    AtomicBoolean slowReplicaCancelled = new AtomicBoolean(false);

                    long t0 = System.nanoTime();
                    String winner = hedgedReadFirstSuccess(List.of(
                            () -> {
                                Thread.sleep(10);
                                throw new RuntimeException("replica-1 503");
                            },
                            () -> {
                                Thread.sleep(30);
                                return "payload-from-replica-2";
                            },
                            () -> {
                                try {
                                    Thread.sleep(5_000);
                                    return "payload-from-replica-3";
                                } catch (InterruptedException ie) {
                                    slowReplicaCancelled.set(true);
                                    throw ie;
                                }
                            }
                    ));
                    long elapsedMs = (System.nanoTime() - t0) / 1_000_000;

                    assertEquals("payload-from-replica-2", winner);
                    assertTrue(slowReplicaCancelled.get(), "Slower replica must be cancelled once winner finishes");
                    assertTrue(elapsedMs < 1_000, "Hedged read should finish in ~30ms, took " + elapsedMs + "ms");
                })
                .finishAndExitOnFailure(args);
    }
}
