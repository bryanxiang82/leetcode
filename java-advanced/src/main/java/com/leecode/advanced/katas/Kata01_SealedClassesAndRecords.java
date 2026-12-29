package com.leecode.advanced.katas;

import com.leecode.advanced.support.KataRunner;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.leecode.advanced.support.KataRunner.*;

/**
 * ============================================================================
 * KATA 01: Sealed Classes, Records & Data-Oriented Programming (JEPs 395, 409)
 * ============================================================================
 *
 * KEY CONCEPTS TO PRACTICE:
 * 1. Records (`record`) are transparent, immutable Product Types (tuples with
 * named components). Use compact constructors (`public Money { ... }`) to
 * validate invariants, normalize fields, and defensively copy mutable
 * collections.
 *
 * 2. Sealed Hierarchies (`sealed interface ... permits A, B, C`) are Sum Types:
 * the compiler knows the COMPLETE, CLOSED set of direct subtypes.
 * Every permitted subtype MUST choose one of three explicit modifiers:
 * - `final` (or `record`, which is implicitly `final`): closes the branch.
 * - `sealed`: continues a controlled sub-hierarchy with its own `permits`.
 * - `non-sealed`: re-opens one specific branch for open extension/plugins.
 *
 * 3. Data-Oriented Programming (DOP): Instead of one bloated mutable class with
 * nullable fields (`authCode`, `declineReason`, `refundedAmount`), represent
 * each lifecycle state as its own record in a `sealed interface` so illegal
 * states become unrepresentable at compile time!
 *
 * HOW TO RUN:
 * .\run-kata.ps1 1
 * .\run-kata.ps1 1 -Solution
 * ============================================================================
 */
public final class Kata01_SealedClassesAndRecords {

    // ========================================================================
    // EXERCISE 1.1: Records, Compact Constructors & Invariant Normalization
    // ========================================================================

    /**
     * Represents a non-negative monetary amount in minor units (e.g., 1050 = $10.50
     * USD).
     *
     * TODO (Exercise 1.1):
     * 1. In the compact constructor `public Money`:
     * - Reject `minorUnits < 0` with `IllegalArgumentException`.
     * - Reject `currency == null || currency.isBlank()` with
     * `IllegalArgumentException`.
     * - Normalize `currency` by stripping whitespace and uppercasing
     * (`Locale.ROOT`).
     * - Validate the normalized `currency` is exactly 3 ASCII letters (`[A-Z]{3}`);
     * otherwise throw `IllegalArgumentException`.
     * 2. Implement `add(Money other)`:
     * - Reject `other == null` or mismatched currencies with
     * `IllegalArgumentException`.
     * - Return a new `Money` summing `minorUnits` (use `Math.addExact` to guard
     * overflow).
     */
    public record Money(long minorUnits, String currency) {
        public Money {
            if (minorUnits < 0) {
                throw new IllegalArgumentException("Minor units must be non-negative");
            }
            if (currency == null || currency.isBlank()) {
                throw new IllegalArgumentException("Currency must be non-null and not blank");
            }
            currency = currency.trim().toUpperCase(Locale.ROOT);
            if (!currency.matches("[A-Z]{3}")) {
                throw new IllegalArgumentException(currency + " is not a valid currency");
            }
        }

        public Money add(Money other) {
            if (other == null || !this.currency.equals(other.currency)) {
                throw new IllegalArgumentException("Currency mismatch: " + this.currency + " vs " + other.currency);
            }
            return new Money(Math.addExact(this.minorUnits, other.minorUnits), this.currency);
        }
    }

    // ========================================================================
    // EXERCISE 1.2: Multi-Level Sealed Hierarchy & Defensive Record Copying
    // ========================================================================

    public enum CardNetwork {
        VISA, MASTERCARD, AMEX
    }

    /**
     * Notice all three subtype flavours under one `sealed` root:
     * - `CreditCard` -> `record` (implicitly `final`)
     * - `BankRail` -> `sealed` sub-interface (`AchTransfer` | `WireTransfer`)
     * - `PluginWallet` -> `non-sealed` extension point for external wallet plugins
     */
    public sealed interface PaymentInstrument
            permits CreditCard, BankRail, PluginWallet {
    }

    /**
     * TODO (Exercise 1.2a):
     * Implement a compact constructor on `CreditCard`:
     * - Validate `last4 != null && last4.matches("\\d{4}")` (else
     * `IllegalArgumentException`).
     * - Validate `network != null` and `fraudTags != null` (else
     * `IllegalArgumentException`).
     * - Defensively copy `fraudTags` via `List.copyOf(fraudTags)` so external list
     * mutations cannot violate record immutability!
     */
    public record CreditCard(String last4, CardNetwork network, List<String> fraudTags)
            implements PaymentInstrument {
        public CreditCard {
            if (last4 == null || !last4.matches("\\d{4}")) {
                throw new IllegalArgumentException("Last 4 digits must be exactly 4 digits");
            }
            if (network == null || fraudTags == null) {
                throw new IllegalArgumentException("Network and fraud tags must be non-null");
            }
            fraudTags = List.copyOf(fraudTags);
        }
    }

    public sealed interface BankRail extends PaymentInstrument
            permits AchTransfer, WireTransfer {
    }

    public record AchTransfer(String routingNumber, boolean sameDay) implements BankRail {
    }

    public record WireTransfer(String swiftBic, String countryIso2) implements BankRail {
    }

    /**
     * `non-sealed` intentionally opens ONLY this branch for 3rd-party extensions,
     * while `PaymentInstrument` itself remains exhaustive over its 3 direct
     * subtypes!
     */
    public non-sealed static abstract class PluginWallet implements PaymentInstrument {
        private final String providerId;

        protected PluginWallet(String providerId) {
            this.providerId = providerId;
        }

        public String providerId() {
            return providerId;
        }

        public abstract long flatNetworkFeeMinorUnits();
    }

    public static final class LightningWallet extends PluginWallet {
        private final long routingSatsMinorUnits;

        public LightningWallet(String providerId, long routingSatsMinorUnits) {
            super(providerId);
            this.routingSatsMinorUnits = routingSatsMinorUnits;
        }

        @Override
        public long flatNetworkFeeMinorUnits() {
            return routingSatsMinorUnits;
        }
    }

    /**
     * TODO (Exercise 1.2b):
     * Compute the gateway processing fee (in minor units) using an exhaustive
     * `switch`
     * over `PaymentInstrument` (NO `default` branch!):
     *
     * Rules:
     * - `CreditCard`:
     * * `AMEX` -> (amount.minorUnits() * 300 / 10_000) + 30
     * * `VISA`/`MASTERCARD` -> (amount.minorUnits() * 200 / 10_000) + 20
     * * Plus +25 minor units surcharge if `fraudTags` contains `"HIGH_RISK"`.
     * - `AchTransfer`:
     * * `sameDay == true` -> 100
     * * `sameDay == false` -> 25
     * - `WireTransfer`:
     * * `"US".equalsIgnoreCase(countryIso2)` -> 1500
     * * Any other country -> 3500
     * - `PluginWallet`:
     * * `wallet.flatNetworkFeeMinorUnits()`
     */
    public static long processingFeeMinorUnits(PaymentInstrument instrument, Money amount) {

        return switch( instrument)
        {
            case CreditCard(var last4, var network, var tags) -> {
                long baseFee = switch(network) 
                {
                    case AMEX -> (amount.minorUnits() * 300 / 10_000) +30L;
                    case VISA, MASTERCARD -> (amount.minorUnits() * 200 / 10_000) + 20L;
                };
                long riskSurcharge = tags.contains("HIGH_RISK") ? 25L : 0L;
                yield baseFee + riskSurcharge;
            }
            case AchTransfer(var routing, boolean sameDay) -> sameDay ? 100L : 25L;
            case WireTransfer(var swift, String country) -> "US".equalsIgnoreCase(country) ? 1500L : 3500L;
            case PluginWallet wallet -> wallet.flatNetworkFeeMinorUnits();
        };
    }

    // ========================================================================
    // EXERCISE 1.3: Sealed Algebraic State Machine (Illegal States Unrepresentable)
    // ========================================================================

    public sealed interface TxState
            permits Created, Authorized, Captured, Refunded, Declined {
        String txId();
    }

    public record Created(String txId, Money amount) implements TxState {
    }

    public record Authorized(String txId, Money amount, String authCode) implements TxState {
    }

    public record Captured(String txId, Money amount, String authCode, long feeMinorUnits) implements TxState {
    }

    public record Refunded(String txId, Money originalAmount, Money refundedAmount, String authCode)
            implements TxState {
    }

    public record Declined(String txId, Money amount, String reasonCode) implements TxState {
    }

    public sealed interface TxEvent
            permits AuthorizeEvent, CaptureEvent, RefundEvent, DeclineEvent {
    }

    public record AuthorizeEvent(String authCode) implements TxEvent {
    }

    public record CaptureEvent(long feeMinorUnits) implements TxEvent {
    }

    public record RefundEvent(Money refundAmount) implements TxEvent {
    }

    public record DeclineEvent(String reasonCode) implements TxEvent {
    }

    /**
     * TODO (Exercise 1.3):
     * Implement pure state transitions for `(TxState current, TxEvent event)`:
     * 1. `Created` + `AuthorizeEvent(code)` -> `Authorized(txId, amount, code)`
     * 2. `Created` + `DeclineEvent(reason)` -> `Declined(txId, amount, reason)`
     * 3. `Authorized` + `CaptureEvent(fee)` -> `Captured(txId, amount, authCode,
     * fee)`
     * 4. `Authorized` + `DeclineEvent(reason)` -> `Declined(txId, amount, reason)`
     * 5. `Captured` + `RefundEvent(refund)` ->
     * Validate `refund.currency().equals(amount.currency())` AND
     * `refund.minorUnits() > 0 && refund.minorUnits() <= amount.minorUnits()`;
     * otherwise throw `IllegalArgumentException`.
     * Return `Refunded(txId, amount, refund, authCode)`.
     * 6. ANY other `(state, event)` pair (e.g., capturing `Created`, refunding
     * `Authorized`,
     * or transitioning out of terminal states `Refunded` / `Declined`) ->
     * throw `IllegalStateException`.
     */
    public static TxState transition(TxState current, TxEvent event) {
        return KataRunner.todo("Exercise 1.3: TxState transition");
    }

    // ========================================================================
    // SELF-CHECKING TEST HARNESS
    // ========================================================================

    public static void main(String[] args) {
        KataRunner.suite("KATA 01: Sealed Classes, Records & Data-Oriented Programming")
                .exercise("1.1", "Money Record Compact Constructor & Safe Arithmetic", () -> {
                    Money m1 = new Money(1_050, " usd ");
                    assertEquals("USD", m1.currency(), "Currency should be stripped and uppercased");
                    assertEquals(1_050L, m1.minorUnits());

                    Money sum = m1.add(new Money(450, "USD"));
                    assertEquals(new Money(1_500, "USD"), sum, "1050 + 450 minor units");

                    assertThrows(IllegalArgumentException.class, () -> new Money(-1, "USD"),
                            "Negative minorUnits must be rejected");
                    assertThrows(IllegalArgumentException.class, () -> new Money(100, "US"),
                            "2-letter currency must be rejected");
                    assertThrows(IllegalArgumentException.class, () -> new Money(100, "U$D"),
                            "Non-alphabetic currency must be rejected");
                    assertThrows(IllegalArgumentException.class, () -> m1.add(new Money(100, "EUR")),
                            "Adding mismatched currencies must throw IllegalArgumentException");
                })
                .exercise("1.2", "Multi-Level Sealed Hierarchy & Defensive Record Copy", () -> {
                    List<String> mutableTags = new ArrayList<>(List.of("NEW_DEVICE"));
                    CreditCard visa = new CreditCard("4242", CardNetwork.VISA, mutableTags);
                    mutableTags.add("HIGH_RISK"); // Must NOT mutate visa.fraudTags()!
                    assertEquals(List.of("NEW_DEVICE"), visa.fraudTags(),
                            "CreditCard must defensively copy fraudTags");
                    assertThrows(UnsupportedOperationException.class,
                            () -> visa.fraudTags().add("BYPASS"),
                            "CreditCard.fraudTags() must be unmodifiable");
                    assertThrows(IllegalArgumentException.class,
                            () -> new CreditCard("42A2", CardNetwork.VISA, List.of()),
                            "Invalid last4 digits must be rejected");

                    Money tenDollars = new Money(1_000, "USD");
                    assertEquals(40L, processingFeeMinorUnits(visa, tenDollars), "VISA normal fee");

                    CreditCard riskyAmex = new CreditCard("9999", CardNetwork.AMEX, List.of("HIGH_RISK"));
                    assertEquals(85L, processingFeeMinorUnits(riskyAmex, tenDollars), "AMEX high-risk fee");

                    assertEquals(25L, processingFeeMinorUnits(new AchTransfer("021000021", false), tenDollars));
                    assertEquals(100L, processingFeeMinorUnits(new AchTransfer("021000021", true), tenDollars));
                    assertEquals(1_500L, processingFeeMinorUnits(new WireTransfer("CHASUS33", "us"), tenDollars));
                    assertEquals(3_500L, processingFeeMinorUnits(new WireTransfer("DEUTDEFF", "DE"), tenDollars));
                    assertEquals(7L, processingFeeMinorUnits(new LightningWallet("strike", 7L), tenDollars));
                })
                .exercise("1.3", "Type-Safe Transaction State Machine", () -> {
                    Money amt = new Money(5_000, "USD");
                    TxState s0 = new Created("tx-100", amt);
                    TxState s1 = transition(s0, new AuthorizeEvent("AUTH-77"));
                    assertEquals(new Authorized("tx-100", amt, "AUTH-77"), s1);

                    TxState s2 = transition(s1, new CaptureEvent(120L));
                    assertEquals(new Captured("tx-100", amt, "AUTH-77", 120L), s2);

                    TxState s3 = transition(s2, new RefundEvent(new Money(2_000, "USD")));
                    assertEquals(new Refunded("tx-100", amt, new Money(2_000, "USD"), "AUTH-77"), s3);

                    // Illegal transitions must throw IllegalStateException
                    assertThrows(IllegalStateException.class,
                            () -> transition(s0, new CaptureEvent(10L)),
                            "Cannot capture Created directly without authorization");
                    assertThrows(IllegalStateException.class,
                            () -> transition(s3, new RefundEvent(new Money(100, "USD"))),
                            "Refunded is a terminal state");

                    // Over-refund must throw IllegalArgumentException
                    assertThrows(IllegalArgumentException.class,
                            () -> transition(s2, new RefundEvent(new Money(6_000, "USD"))),
                            "Cannot refund more than captured amount");
                })
                .finishAndExitOnFailure(args);
    }
}
