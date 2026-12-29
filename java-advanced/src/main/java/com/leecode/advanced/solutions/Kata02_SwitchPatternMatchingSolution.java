package com.leecode.advanced.solutions;

import com.leecode.advanced.support.KataRunner;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.leecode.advanced.support.KataRunner.*;

/**
 * Reference Solution for KATA 02: Pattern Matching for `switch` & Record Patterns.
 */
public final class Kata02_SwitchPatternMatchingSolution {

    // ========================================================================
    // SOLUTION 2.1: Null-Safe Type Patterns & Guard Dominance
    // ========================================================================

    public static String formatMetricValue(Object raw) {
        return switch (raw) {
            case null -> "MISSING";
            case Integer i when i < 0 -> "NEG_INT(" + i + ")";
            case Integer i -> "INT(" + i + ")";
            case Double d when Double.isNaN(d) || Double.isInfinite(d) -> "NON_FINITE";
            case Double d -> String.format(Locale.ROOT, "DBL(%.2f)", d);
            case String s when s.isBlank() -> "BLANK_STR";
            case String s -> "STR(" + s.strip() + ")";
            case List<?> list when list.isEmpty() -> "EMPTY_LIST";
            case List<?> list -> "LIST(" + list.size() + ")";
            default -> "OTHER:" + raw.getClass().getSimpleName();
        };
    }

    // ========================================================================
    // SOLUTION 2.2: Deep Nested Record Patterns (Order Risk Router)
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

    public static RoutingDecision routeOrder(Order order) {
        return switch (order) {
            case null -> throw new IllegalArgumentException("order must not be null");

            // 1. Cancel orders
            case CancelOrder(var id, boolean emergency) ->
                    emergency ? RoutingDecision.FAST_CANCEL : RoutingDecision.STANDARD_CANCEL;

            // 2. Unverified KYC across MarketOrder & LimitOrder (nested Trader deconstruction!)
            case MarketOrder(Trader(var id, var tier, boolean kyc), var asset, int qty) when !kyc ->
                    RoutingDecision.REJECT_UNVERIFIED_KYC;
            case LimitOrder(Trader(var id, var tier, boolean kyc), var asset, int qty, double px) when !kyc ->
                    RoutingDecision.REJECT_UNVERIFIED_KYC;

            // 3. Leveraged ETF restriction for STANDARD retail tier
            case MarketOrder(Trader(var id, Tier tier, boolean kyc), Asset(var sym, boolean lev), int qty)
                    when lev && tier == Tier.STANDARD ->
                    RoutingDecision.REJECT_LEVERAGED_RETAIL;
            case LimitOrder(Trader(var id, Tier tier, boolean kyc), Asset(var sym, boolean lev), int qty, double px)
                    when lev && tier == Tier.STANDARD ->
                    RoutingDecision.REJECT_LEVERAGED_RETAIL;

            // 4. VIP / Institutional high-notional LimitOrder -> PRIORITY_DESK
            case LimitOrder(Trader(var id, Tier tier, boolean kyc), var asset, int qty, double px)
                    when (tier == Tier.VIP || tier == Tier.INSTITUTIONAL) && (qty * px >= 100_000.0) ->
                    RoutingDecision.PRIORITY_DESK;

            // 5. Large MarketOrder or large STANDARD LimitOrder -> MANUAL_REVIEW
            case MarketOrder(var trader, var asset, int qty) when qty >= 10_000 ->
                    RoutingDecision.MANUAL_REVIEW;
            case LimitOrder(var trader, var asset, int qty, double px) when qty * px >= 250_000.0 ->
                    RoutingDecision.MANUAL_REVIEW;

            // 6. Remaining valid orders (exhaustive — no `default` needed!)
            case MarketOrder m -> RoutingDecision.AUTO_EXECUTE;
            case LimitOrder l -> RoutingDecision.AUTO_EXECUTE;
        };
    }

    // ========================================================================
    // SOLUTION 2.3: Recursive AST Simplifier & Evaluator
    // ========================================================================

    public sealed interface Expr permits Const, Var, Neg, Add, Mul {}

    public record Const(double value) implements Expr {}
    public record Var(String name) implements Expr {}
    public record Neg(Expr inner) implements Expr {}
    public record Add(Expr left, Expr right) implements Expr {}
    public record Mul(Expr left, Expr right) implements Expr {}

    public static Expr simplify(Expr expr) {
        // Step 1: Simplify sub-expressions bottom-up
        Expr bottomUp = switch (expr) {
            case Const c -> c;
            case Var v -> v;
            case Neg(var inner) -> new Neg(simplify(inner));
            case Add(var l, var r) -> new Add(simplify(l), simplify(r));
            case Mul(var l, var r) -> new Mul(simplify(l), simplify(r));
        };

        // Step 2: Algebraic rewrite rules via nested record patterns
        return switch (bottomUp) {
            case Neg(Neg(var x)) -> x;
            case Neg(Const(double c)) -> new Const(c == 0.0 ? 0.0 : -c);

            case Add(Const(double a), Const(double b)) -> new Const(a + b);
            case Add(Const(double z), var r) when z == 0.0 -> r;
            case Add(var l, Const(double z)) when z == 0.0 -> l;

            case Mul(Const(double a), Const(double b)) -> new Const(a * b);
            case Mul(Const(double z), var r) when z == 0.0 -> new Const(0.0);
            case Mul(var l, Const(double z)) when z == 0.0 -> new Const(0.0);
            case Mul(Const(double o), var r) when o == 1.0 -> r;
            case Mul(var l, Const(double o)) when o == 1.0 -> l;

            case Expr other -> other;
        };
    }

    public static double evaluate(Expr expr, Map<String, Double> env) {
        return switch (expr) {
            case Const(double v) -> v;
            case Var(String name) -> {
                Double bound = env.get(name);
                if (bound == null) {
                    throw new IllegalArgumentException("Unbound variable: " + name);
                }
                yield bound;
            }
            case Neg(var inner) -> -evaluate(inner, env);
            case Add(var l, var r) -> evaluate(l, env) + evaluate(r, env);
            case Mul(var l, var r) -> evaluate(l, env) * evaluate(r, env);
        };
    }

    public static void main(String[] args) {
        KataRunner.suite("SOLUTION 02: Pattern Matching for switch & Record Patterns")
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
                    assertEquals(RoutingDecision.PRIORITY_DESK,
                            routeOrder(new LimitOrder(vip, tqqq, 2_000, 60.0)));
                    assertEquals(RoutingDecision.PRIORITY_DESK,
                            routeOrder(new LimitOrder(inst, aapl, 1_000, 180.0)));
                    assertEquals(RoutingDecision.MANUAL_REVIEW,
                            routeOrder(new LimitOrder(retail, aapl, 2_000, 150.0)));
                    assertEquals(RoutingDecision.MANUAL_REVIEW,
                            routeOrder(new MarketOrder(vip, aapl, 10_000)));
                    assertEquals(RoutingDecision.AUTO_EXECUTE,
                            routeOrder(new LimitOrder(retail, aapl, 10, 180.0)));
                })
                .exercise("2.3", "Recursive AST Simplification & Evaluation", () -> {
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
