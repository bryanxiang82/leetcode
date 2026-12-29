package com.leecode.advanced.katas;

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
 * ============================================================================
 * KATA 05: Structured Concurrency & ScopedValue (JEPs 453 & 446 — JDK 21 Preview)
 * ============================================================================
 *
 * WHY `ScopedValue` REPLACES `ThreadLocal` FOR CONTEXT PROPAGATION:
 *   - `ThreadLocal` is mutable anywhere, leaks across pooled threads if `.remove()`
 *     is forgotten, and copies eagerly when inherited.
 *   - `ScopedValue<T>` is:
 *       1. IMMUTABLE (written once per lexical `ScopedValue.where(KEY, val).call(...)` scope)
 *       2. AUTOMATICALLY UNBOUND the instant `.call(...)` / `.run(...)` exits
 *       3. ZERO-COPY INHERITED by child Virtual Threads forked inside `StructuredTaskScope`!
 *
 * WHY `StructuredTaskScope` REPLACES UNSTRUCTURED `ExecutorService.submit`:
 *   - Enforces a strict lexical tree: child virtual threads CANNOT outlive the `try` block!
 *   - `ShutdownOnFailure`: "All-or-nothing" — if ANY subtask fails, siblings are
 *     immediately interrupted/cancelled (no orphan background threads wasting DB/CPU!).
 *   - `ShutdownOnSuccess<T>`: "First-wins race / hedging" — returns as soon as the FIRST
 *     subtask succeeds and cancels slower replicas immediately!
 *
 * NOTE: Requires `--enable-preview` on JDK 21 LTS (already configured in `run-kata.ps1` & `pom.xml`).
 *
 * HOW TO RUN:
 *   .\run-kata.ps1 5
 *   .\run-kata.ps1 5 -Solution
 * ============================================================================
 */
public final class Kata05_StructuredConcurrencyAndScopedValues {

    // ========================================================================
    // EXERCISE 5.1: `ScopedValue` Lexical Binding, Nested Rebinding & Inheritance
    // ========================================================================

    public record RequestContext(String traceId, String tenantId) {}

    public static final ScopedValue<RequestContext> REQUEST_CTX = ScopedValue.newInstance();

    /**
     * TODO (Exercise 5.1):
     *   1. Bind `outerCtx` to `REQUEST_CTX` using `ScopedValue.where(REQUEST_CTX, outerCtx).call(...)`.
     *   2. Inside that scope:
     *      - Read `REQUEST_CTX.get()` on the current thread (`outerObserved`).
     *      - Temporarily rebind `REQUEST_CTX` to ` impersonatedTenantCtx = new RequestContext(outerCtx.traceId(), overrideTenant)`
     *        in a nested `ScopedValue.where(...).call(...)` block, AND inside that nested scope
     *        fork a child task inside `try (var scope = new StructuredTaskScope.ShutdownOnFailure())`
     *        that reads `REQUEST_CTX.get()` from the child virtual thread (`childObserved`).
     *      - After the nested `ScopedValue.where` finishes, read `REQUEST_CTX.get()` again (`restoredObserved`)
     *        to prove the outer binding is automatically restored!
     *   3. Return `List.of(outerObserved, childObserved, restoredObserved)`.
     */
    public static List<RequestContext> traceScopedContextPropagation(
            RequestContext outerCtx,
            String overrideTenant) throws Exception {
        return KataRunner.todo("Exercise 5.1: traceScopedContextPropagation");
    }

    // ========================================================================
    // EXERCISE 5.2: All-or-Nothing Fan-Out with `StructuredTaskScope.ShutdownOnFailure`
    // ========================================================================

    public record CheckoutBundle(String userProfile, String inventoryReservation, int fraudScore) {}

    /**
     * TODO (Exercise 5.2):
     *   Use `try (var scope = new StructuredTaskScope.ShutdownOnFailure())` to run
     *   `profileTask`, `inventoryTask`, and `fraudTask` concurrently:
     *     1. Fork all 3 tasks via `var profSub = scope.fork(profileTask)` etc.
     *     2. Wait up to `deadline` via `scope.joinUntil(deadline)`.
     *     3. Propagate any failure via `scope.throwIfFailed()` (if `fraudTask` fails at 15ms,
     *        `ShutdownOnFailure` immediately interrupts the slow `inventoryTask`!).
     *     4. Return `new CheckoutBundle(profSub.get(), invSub.get(), fraudSub.get())`.
     */
    public static CheckoutBundle fetchCheckoutBundle(
            Callable<String> profileTask,
            Callable<String> inventoryTask,
            Callable<Integer> fraudTask,
            Instant deadline) throws Exception {
        return KataRunner.todo("Exercise 5.2: fetchCheckoutBundle");
    }

    // ========================================================================
    // EXERCISE 5.3: Hedged Replica Read with `StructuredTaskScope.ShutdownOnSuccess<T>`
    // ========================================================================

    /**
     * TODO (Exercise 5.3):
     *   Race all `replicas` concurrently using
     *   `try (var scope = new StructuredTaskScope.ShutdownOnSuccess<String>())`:
     *     - Validate `replicas != null && !replicas.isEmpty()` (else `IllegalArgumentException`).
     *     - Fork every replica `Callable<String>`.
     *     - Call `scope.join()`.
     *     - Return `scope.result()` (returns the FIRST successful replica response and
     *       cancels all slower replicas; throws `ExecutionException` if ALL replicas fail!).
     */
    public static String hedgedReadFirstSuccess(List<Callable<String>> replicas) throws Exception {
        return KataRunner.todo("Exercise 5.3: hedgedReadFirstSuccess");
    }

    // ========================================================================
    // SELF-CHECKING TEST HARNESS
    // ========================================================================

    public static void main(String[] args) {
        KataRunner.suite("KATA 05: Structured Concurrency & ScopedValue (JDK 21 Preview)")
                .exercise("5.1", "ScopedValue Lexical Scope, Nested Rebinding & Child VT Inheritance", () -> {
                    assertFalse(REQUEST_CTX.isBound(), "REQUEST_CTX must start unbound");

                    RequestContext initial = new RequestContext("tr-900", "tenant-alpha");
                    List<RequestContext> snapshots = traceScopedContextPropagation(initial, "tenant-sudo");

                    assertEquals(3, snapshots.size());
                    assertEquals(new RequestContext("tr-900", "tenant-alpha"), snapshots.get(0), "Outer binding");
                    assertEquals(new RequestContext("tr-900", "tenant-sudo"), snapshots.get(1),
                            "Child VT inside nested rebinding");
                    assertEquals(new RequestContext("tr-900", "tenant-alpha"), snapshots.get(2),
                            "Outer binding automatically restored after inner scope");

                    assertFalse(REQUEST_CTX.isBound(), "REQUEST_CTX must automatically unbind on exit");
                    assertThrows(NoSuchElementException.class, REQUEST_CTX::get,
                            "Reading unbound ScopedValue must throw NoSuchElementException");
                })
                .exercise("5.2", "ShutdownOnFailure Fast Cancellation (No Orphan Sibling Threads)", () -> {
                    // Happy path: all 3 succeed in parallel
                    CheckoutBundle ok = fetchCheckoutBundle(
                            () -> { Thread.sleep(20); return "user:bryan"; },
                            () -> { Thread.sleep(25); return "rsv:sku-9"; },
                            () -> { Thread.sleep(15); return 98; },
                            Instant.now().plusSeconds(2)
                    );
                    assertEquals(new CheckoutBundle("user:bryan", "rsv:sku-9", 98), ok);

                    // Failure path: fraudTask fails in 15ms while inventoryTask would sleep 5,000ms.
                    // ShutdownOnFailure MUST interrupt inventoryTask immediately!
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
                            "Fast-fail should return in << 1000ms (not wait 5000ms!), took " + elapsedMs + "ms");
                })
                .exercise("5.3", "ShutdownOnSuccess Hedged Replica Race", () -> {
                    AtomicBoolean slowReplicaCancelled = new AtomicBoolean(false);

                    long t0 = System.nanoTime();
                    String winner = hedgedReadFirstSuccess(List.of(
                            // Replica 1: unhealthy / fails fast
                            () -> {
                                Thread.sleep(10);
                                throw new RuntimeException("replica-1 503");
                            },
                            // Replica 2: healthy & fast (30ms) -> WINS!
                            () -> {
                                Thread.sleep(30);
                                return "payload-from-replica-2";
                            },
                            // Replica 3: healthy but slow (5,000ms) -> cancelled automatically!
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
