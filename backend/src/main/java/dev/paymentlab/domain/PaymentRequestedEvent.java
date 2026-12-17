package dev.paymentlab.domain;

import java.time.Instant;

public record PaymentRequestedEvent(String eventId, String eventType, int schemaVersion, Instant occurredAt,
                                    String correlationId, String paymentId, PaymentRequest payload) {

    public static final String TYPE = "payment.requested";
    public static final int VERSION = 1;

    public static PaymentRequestedEvent of(Payment payment) {
        return new PaymentRequestedEvent(payment.eventId(), TYPE, VERSION, payment.createdAt(),
                payment.correlationId(), payment.paymentId(), payment.request());
    }
}
