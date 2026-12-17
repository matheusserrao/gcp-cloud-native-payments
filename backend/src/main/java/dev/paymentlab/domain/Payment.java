package dev.paymentlab.domain;

import java.time.Instant;

public record Payment(String paymentId, String eventId, PaymentRequest request, PaymentStatus status,
                      String decisionReason, String correlationId,
                      Instant createdAt, Instant publishedAt, Instant processedAt) {

    public static Payment pending(String paymentId, String eventId, PaymentRequest request,
                                  String correlationId, Instant now) {
        return new Payment(paymentId, eventId, request, PaymentStatus.PENDING, null, correlationId, now, null, null);
    }
}
