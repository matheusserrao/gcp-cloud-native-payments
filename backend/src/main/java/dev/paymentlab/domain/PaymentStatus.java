package dev.paymentlab.domain;

public enum PaymentStatus {
    PENDING, SUCCEEDED, DECLINED;

    public boolean isTerminal() {
        return this != PENDING;
    }
}
