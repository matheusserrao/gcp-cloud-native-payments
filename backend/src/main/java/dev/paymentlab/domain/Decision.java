package dev.paymentlab.domain;

/** Deterministic simulated outcome: amounts ending in 99 are declined. */
public record Decision(PaymentStatus status, String reason) {

    public static Decision forAmount(long amountMinor) {
        return amountMinor % 100 == 99
                ? new Decision(PaymentStatus.DECLINED, "SIMULATED_DECLINE")
                : new Decision(PaymentStatus.SUCCEEDED, "APPROVED");
    }
}
