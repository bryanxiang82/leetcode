package com.leecode.advanced.solutions;

import com.leecode.advanced.support.KataRunner;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.leecode.advanced.support.KataRunner.*;

/**
 * Reference Solution for KATA 01: Sealed Classes, Records & Data-Oriented Programming.
 */
public final class Kata01_SealedClassesAndRecordsSolution {

    // ========================================================================
    // SOLUTION 1.1: Money Record
    // ========================================================================

    public record Money(long minorUnits, String currency) {
        public Money {
            if (minorUnits < 0) {
                throw new IllegalArgumentException("minorUnits must be >= 0, got: " + minorUnits);
            }
            if (currency == null || currency.isBlank()) {
                throw new IllegalArgumentException("currency must not be null or blank");
            }
            currency = currency.strip().toUpperCase(Locale.ROOT);
            if (!currency.matches("[A-Z]{3}")) {
                throw new IllegalArgumentException("currency must be a 3-letter ISO code, got: " + currency);
            }
        }

        public Money add(Money other) {
            if (other == null || !this.currency.equals(other.currency)) {
                throw new IllegalArgumentException("Currency mismatch: " + this.currency + " vs "
                        + (other == null ? "null" : other.currency));
            }
            return new Money(Math.addExact(this.minorUnits, other.minorUnits), this.currency);
        }
    }

    // ========================================================================
    // SOLUTION 1.2: Multi-Level Sealed Hierarchy & Defensive Copy
    // ========================================================================

    public enum CardNetwork { VISA, MASTERCARD, AMEX }

    public sealed interface PaymentInstrument
            permits CreditCard, BankRail, PluginWallet {}

    public record CreditCard(String last4, CardNetwork network, List<String> fraudTags)
            implements PaymentInstrument {
        public CreditCard {
            if (last4 == null || !last4.matches("\\d{4}")) {
                throw new IllegalArgumentException("last4 must be exactly 4 digits, got: " + last4);
            }
            if (network == null) {
                throw new IllegalArgumentException("network must not be null");
            }
            if (fraudTags == null) {
                throw new IllegalArgumentException("fraudTags must not be null");
            }
            // List.copyOf creates an unmodifiable defensive copy (and rejects null elements)
            fraudTags = List.copyOf(fraudTags);
        }
    }

    public sealed interface BankRail extends PaymentInstrument
            permits AchTransfer, WireTransfer {}

    public record AchTransfer(String routingNumber, boolean sameDay) implements BankRail {}

    public record WireTransfer(String swiftBic, String countryIso2) implements BankRail {}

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

    public static long processingFeeMinorUnits(PaymentInstrument instrument, Money amount) {
        // Notice: ZERO `default` branch! Because PaymentInstrument and BankRail are sealed,
        // the compiler proves this switch is 100% exhaustive.
        return switch (instrument) {
            case CreditCard(var last4, var network, var tags) -> {
                long baseFee = switch (network) {
                    case AMEX -> (amount.minorUnits() * 300 / 10_000) + 30;
                    case VISA, MASTERCARD -> (amount.minorUnits() * 200 / 10_000) + 20;
                };
                long riskSurcharge = tags.contains("HIGH_RISK") ? 25L : 0L;
                yield baseFee + riskSurcharge;
            }
            case AchTransfer(var routing, boolean sameDay) -> sameDay ? 100L : 25L;
            case WireTransfer(var swift, String country) -> "US".equalsIgnoreCase(country) ? 1_500L : 3_500L;
            case PluginWallet wallet -> wallet.flatNetworkFeeMinorUnits();
        };
    }

    // ========================================================================
    // SOLUTION 1.3: Sealed Algebraic State Machine
    // ========================================================================

    public sealed interface TxState
            permits Created, Authorized, Captured, Refunded, Declined {
        String txId();
    }

    public record Created(String txId, Money amount) implements TxState {}
    public record Authorized(String txId, Money amount, String authCode) implements TxState {}
    public record Captured(String txId, Money amount, String authCode, long feeMinorUnits) implements TxState {}
    public record Refunded(String txId, Money originalAmount, Money refundedAmount, String authCode) implements TxState {}
    public record Declined(String txId, Money amount, String reasonCode) implements TxState {}

    public sealed interface TxEvent
            permits AuthorizeEvent, CaptureEvent, RefundEvent, DeclineEvent {}

    public record AuthorizeEvent(String authCode) implements TxEvent {}
    public record CaptureEvent(long feeMinorUnits) implements TxEvent {}
    public record RefundEvent(Money refundAmount) implements TxEvent {}
    public record DeclineEvent(String reasonCode) implements TxEvent {}

    public static TxState transition(TxState current, TxEvent event) {
        return switch (current) {
            case Created(var id, var amt) -> switch (event) {
                case AuthorizeEvent(var code) -> new Authorized(id, amt, code);
                case DeclineEvent(var reason) -> new Declined(id, amt, reason);
                case CaptureEvent ignored ->
                        throw new IllegalStateException("Cannot apply " + event + " in Created state");
                case RefundEvent ignored ->
                        throw new IllegalStateException("Cannot apply " + event + " in Created state");
            };
            case Authorized(var id, var amt, var authCode) -> switch (event) {
                case CaptureEvent(var fee) -> new Captured(id, amt, authCode, fee);
                case DeclineEvent(var reason) -> new Declined(id, amt, reason);
                case AuthorizeEvent ignored ->
                        throw new IllegalStateException("Cannot apply " + event + " in Authorized state");
                case RefundEvent ignored ->
                        throw new IllegalStateException("Cannot apply " + event + " in Authorized state");
            };
            case Captured(var id, var amt, var authCode, var fee) -> switch (event) {
                case RefundEvent(var refund) -> {
                    if (refund == null || !amt.currency().equals(refund.currency())
                            || refund.minorUnits() <= 0
                            || refund.minorUnits() > amt.minorUnits()) {
                        throw new IllegalArgumentException("Invalid refund amount: " + refund);
                    }
                    yield new Refunded(id, amt, refund, authCode);
                }
                case AuthorizeEvent ignored ->
                        throw new IllegalStateException("Cannot apply " + event + " in Captured state");
                case CaptureEvent ignored ->
                        throw new IllegalStateException("Cannot apply " + event + " in Captured state");
                case DeclineEvent ignored ->
                        throw new IllegalStateException("Cannot apply " + event + " in Captured state");
            };
            case Refunded ignored ->
                    throw new IllegalStateException("Terminal state cannot transition: " + current);
            case Declined ignored ->
                    throw new IllegalStateException("Terminal state cannot transition: " + current);
        };
    }

    public static void main(String[] args) {
        KataRunner.suite("SOLUTION 01: Sealed Classes, Records & Data-Oriented Programming")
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
                    mutableTags.add("HIGH_RISK");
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

                    assertThrows(IllegalStateException.class,
                            () -> transition(s0, new CaptureEvent(10L)),
                            "Cannot capture Created directly without authorization");
                    assertThrows(IllegalStateException.class,
                            () -> transition(s3, new RefundEvent(new Money(100, "USD"))),
                            "Refunded is a terminal state");
                    assertThrows(IllegalArgumentException.class,
                            () -> transition(s2, new RefundEvent(new Money(6_000, "USD"))),
                            "Cannot refund more than captured amount");
                })
                .finishAndExitOnFailure(args);
    }
}
