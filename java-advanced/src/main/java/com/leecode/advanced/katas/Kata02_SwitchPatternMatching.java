package com.leecode.advanced.katas;

import com.leecode.advanced.support.KataRunner;

import java.util.List;
import java.util.Map;

import static com.leecode.advanced.support.KataRunner.*;

/**
 * ============================================================================
 * KATA 02: Pattern Matching for `switch` & Record Patterns (JEPs 440, 441)
 * ============================================================================
 *
 * KEY CONCEPTS TO PRACTICE:
 *   1. Null-Safe Type Patterns in `switch`:
 *      - Historically, `switch (obj)` threw `NullPointerException` if `obj == null`.
 *      - In Java 21+, adding `case null -> ...` handles `null` directly inside `switch`!
 *
 *   2. Guarded Patterns (`when` clauses) & Pattern Dominance:
 *      - `case Integer n when n < 0 -> ...` refines a pattern with an arbitrary boolean guard.
 *      - DOMINANCE RULE: More specific / guarded cases MUST appear BEFORE an unguarded
 *        `case Integer n -> ...`, otherwise `javac` rejects the code as unreachable!
 *
 *   3. Nested Record Deconstruction (JEP 440):
 *      - Unpack nested graphs of records in a single declarative pattern:
 *        `case LimitOrder(Trader(var id, Tier.VIP, true), Asset(var sym, _), int qty, double px) when qty * px >= 100_000 -> ...`
 *      - Replaces verbose Gang-of-Four Visitor classes when traversing ASTs or events!
 *
 * HOW TO RUN:
 *   .\run-kata.ps1 2
 *   .\run-kata.ps1 2 -Solution
 * ============================================================================
 */
public final class Kata02_SwitchPatternMatching {

    // ========================================================================
    // EXERCISE 2.1: Null-Safe Type Patterns, `when` Guards & Dominance Ordering
    // ========================================================================

    /**
     * TODO (Exercise 2.1):
     *   Format an untyped telemetry metric value using a single `switch (raw)` expression:
     *     - `null`                                              -> `"MISSING"`
     *     - `Integer i` when `i < 0`                            -> `"NEG_INT(" + i + ")"`
     *     - `Integer i`                                         -> `"INT(" + i + ")"`
     *     - `Double d` when `Double.isNaN(d) || Double.isInfinite(d)` -> `"NON_FINITE"`
     *     - `Double d`                                          -> `String.format(java.util.Locale.ROOT, "DBL(%.2f)", d)`
     *     - `String s` when `s.isBlank()`                       -> `"BLANK_STR"`
     *     - `String s`                                          -> `"STR(" + s.strip() + ")"`
     *     - `List<?> list` when `list.isEmpty()`                -> `"EMPTY_LIST"`
     *     - `List<?> list`                                      -> `"LIST(" + list.size() + ")"`
     *     - Any other type                                      -> `"OTHER:" + raw.getClass().getSimpleName()`
     */
    public static String formatMetricValue(Object raw) {
        return KataRunner.todo("Exercise 2.1: formatMetricValue");
    }

    // ========================================================================
    // EXERCISE 2.2: Deep Nested Record Patterns (Trading Risk Router)
    // ========================================================================

    public enum Tier { STANDARD, VIP, INSTITUTIONAL }

    public record Trader(String traderId, Tier tier, boolean kycVerified) {}

    public record Asset(String symbol, boolean leveragedEtf) {}

    public sealed interface Order permits MarketOrder, LimitOrder, CancelOrder {}

    public record MarketOrder(Trader trader, Asset asset, int quantity) implements Order {}

    public record LimitOrder(Trader trader, Asset asset, int quantity, double limitPrice) implements Order {}

    public record CancelOrder(String targetOrderId, boolean emergencyKillSwitch) implements Order {}

    public enum RoutingDecision {
        REJECT_UNVERIFIED_KYC,
        REJECT_LEVERAGED_RETAIL,
        PRIORITY_DESK,
        MANUAL_REVIEW,
        AUTO_EXECUTE,
        FAST_CANCEL,
        STANDARD_CANCEL
    }

    /**
     * TODO (Exercise 2.2):
     *   Route an `Order` using nested record patterns + `when` guards inside an exhaustive `switch`:
     *     1. `null` -> throw `IllegalArgumentException("order must not be null")`
     *     2. `CancelOrder`:
     *          - `emergencyKillSwitch == true`  -> `FAST_CANCEL`
     *          - `emergencyKillSwitch == false` -> `STANDARD_CANCEL`
     *     3. Any `MarketOrder` or `LimitOrder` whose nested `Trader` has `kycVerified == false`
     *          -> `REJECT_UNVERIFIED_KYC`
     *     4. Any `MarketOrder` or `LimitOrder` where `asset.leveragedEtf() == true` AND
     *        `trader.tier() == Tier.STANDARD`
     *          -> `REJECT_LEVERAGED_RETAIL`
     *     5. A `LimitOrder` from a `VIP` or `INSTITUTIONAL` trader with notional
     *        `quantity * limitPrice >= 100_000.0`
     *          -> `PRIORITY_DESK`
     *     6. A `MarketOrder` with `quantity >= 10_000`, OR a `LimitOrder` (from a `STANDARD` trader)
     *        with notional `quantity * limitPrice >= 250_000.0`
     *          -> `MANUAL_REVIEW`
     *     7. All remaining valid orders -> `AUTO_EXECUTE`
     */
    public static RoutingDecision routeOrder(Order order) {
        return KataRunner.todo("Exercise 2.2: routeOrder");
    }

    // ========================================================================
    // EXERCISE 2.3: Algebraic AST Simplifier & Evaluator (Replacing Visitor Pattern)
    // ========================================================================

    public sealed interface Expr permits Const, Var, Neg, Add, Mul {}

    public record Const(double value) implements Expr {}
    public record Var(String name) implements Expr {}
    public record Neg(Expr inner) implements Expr {}
    public record Add(Expr left, Expr right) implements Expr {}
    public record Mul(Expr left, Expr right) implements Expr {}

    /**
     * TODO (Exercise 2.3a):
     *   Perform bottom-up algebraic simplification of `Expr`:
     *     Step 1: Recursively simplify sub-expressions first (`Neg`, `Add`, `Mul`).
     *     Step 2: Pattern-match the simplified node with nested record patterns:
     *       - `Neg(Neg(var x))`                        -> `x`
     *       - `Neg(Const(double c))`                   -> `new Const(c == 0.0 ? 0.0 : -c)`
     *       - `Add(Const(double a), Const(double b))`  -> `new Const(a + b)`
     *       - `Add(Const(double z), var r)` when `z == 0.0` -> `r`
     *       - `Add(var l, Const(double z))` when `z == 0.0` -> `l`
     *       - `Mul(Const(double a), Const(double b))`  -> `new Const(a * b)`
     *       - `Mul(Const(double z), var r)` when `z == 0.0` -> `new Const(0.0)`
     *       - `Mul(var l, Const(double z))` when `z == 0.0` -> `new Const(0.0)`
     *       - `Mul(Const(double o), var r)` when `o == 1.0` -> `r`
     *       - `Mul(var l, Const(double o))` when `o == 1.0` -> `l`
     *       - Otherwise return the node with its simplified children.
     */
    public static Expr simplify(Expr expr) {
        return KataRunner.todo("Exercise 2.3a: simplify(Expr)");
    }

    /**
     * TODO (Exercise 2.3b):
     *   Evaluate `expr` against variable bindings `env` using an exhaustive `switch`:
     *     - If `Var(var name)` is not present in `env`, throw `IllegalArgumentException`.
     */
    public static double evaluate(Expr expr, Map<String, Double> env) {
        return KataRunner.todo("Exercise 2.3b: evaluate(Expr, Map)");
    }

    // ========================================================================
    // SELF-CHECKING TEST HARNESS
    // ========================================================================

    public static void main(String[] args) {
        KataRunner.suite("KATA 02: Pattern Matching for switch & Record Patterns")
                .exercise("2.1", "Null-Safe Type Patterns & Guard Dominance", () -> {
                    assertEquals("MISSING", formatMetricValue(null));
                    assertEquals("NEG_INT(-42)", formatMetricValue(-42));
                    assertEquals("INT(0)", formatMetricValue(0));
                    assertEquals("INT(99)", formatMetricValue(99));
                    assertEquals("NON_FINITE", formatMetricValue(Double.NaN));
                    assertEquals("NON_FINITE", formatMetricValue(Double.POSITIVE_INFINITY));
                    assertEquals("DBL(3.14)", formatMetricValue(3.14159));
                    assertEquals("BLANK_STR", formatMetricValue("   \t "));
                    assertEquals("STR(latency_ms)", formatMetricValue("  latency_ms "));
                    assertEquals("EMPTY_LIST", formatMetricValue(List.of()));
                    assertEquals("LIST(3)", formatMetricValue(List.of("a", "b", "c")));
                    assertEquals("OTHER:Boolean", formatMetricValue(Boolean.TRUE));
                })
                .exercise("2.2", "Nested Record Deconstruction in Order Risk Router", () -> {
                    Asset aapl = new Asset("AAPL", false);
                    Asset tqqq = new Asset("TQQQ", true);

                    Trader unverified = new Trader("t-0", Tier.VIP, false);
                    Trader retail = new Trader("t-1", Tier.STANDARD, true);
                    Trader vip = new Trader("t-2", Tier.VIP, true);
                    Trader inst = new Trader("t-3", Tier.INSTITUTIONAL, true);

                    assertThrows(IllegalArgumentException.class, () -> routeOrder(null),
                            "null order must throw IllegalArgumentException");
                    assertEquals(RoutingDecision.FAST_CANCEL,
                            routeOrder(new CancelOrder("ord-1", true)));
                    assertEquals(RoutingDecision.STANDARD_CANCEL,
                            routeOrder(new CancelOrder("ord-2", false)));
                    assertEquals(RoutingDecision.REJECT_UNVERIFIED_KYC,
                            routeOrder(new LimitOrder(unverified, aapl, 500, 250.0)));
                    assertEquals(RoutingDecision.REJECT_LEVERAGED_RETAIL,
                            routeOrder(new MarketOrder(retail, tqqq, 10)));
                    // VIP trading leveraged ETF with $120k notional -> allowed & routed to PRIORITY_DESK
                    assertEquals(RoutingDecision.PRIORITY_DESK,
                            routeOrder(new LimitOrder(vip, tqqq, 2_000, 60.0)));
                    assertEquals(RoutingDecision.PRIORITY_DESK,
                            routeOrder(new LimitOrder(inst, aapl, 1_000, 180.0)));
                    // Retail $300k notional limit order -> MANUAL_REVIEW
                    assertEquals(RoutingDecision.MANUAL_REVIEW,
                            routeOrder(new LimitOrder(retail, aapl, 2_000, 150.0)));
                    // Large market order >= 10,000 shares -> MANUAL_REVIEW
                    assertEquals(RoutingDecision.MANUAL_REVIEW,
                            routeOrder(new MarketOrder(vip, aapl, 10_000)));
                    // Everyday normal order -> AUTO_EXECUTE
                    assertEquals(RoutingDecision.AUTO_EXECUTE,
                            routeOrder(new LimitOrder(retail, aapl, 10, 180.0)));
                })
                .exercise("2.3", "Recursive AST Simplification & Evaluation", () -> {
                    // ((0 * y) + (1 * --x)) + (2 + 3)  ===>  x + 5.0
                    Expr complex = new Add(
                            new Add(
                                    new Mul(new Const(0.0), new Var("unbound_var_eliminated")),
                                    new Mul(new Const(1.0), new Neg(new Neg(new Var("x"))))
                            ),
                            new Add(new Const(2.0), new Const(3.0))
                    );

                    Expr simplified = simplify(complex);
                    assertEquals(new Add(new Var("x"), new Const(5.0)), simplified,
                            "AST should algebraically fold constants and eliminate 0*y and --x");

                    double val = evaluate(simplified, Map.of("x", 12.5));
                    assertDoubleEquals(17.5, val, 1e-9, "evaluate(x + 5.0) where x = 12.5");

                    assertEquals(new Const(0.0), simplify(new Neg(new Const(0.0))),
                            "Neg(0.0) should normalize to +0.0");

                    assertThrows(IllegalArgumentException.class,
                            () -> evaluate(new Var("missing"), Map.of()),
                            "Unbound variable must throw IllegalArgumentException");
                })
                .finishAndExitOnFailure(args);
    }
}
