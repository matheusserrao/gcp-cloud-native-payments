package dev.paymentlab.api;

import dev.paymentlab.domain.Payment;
import dev.paymentlab.domain.PaymentRequest;
import dev.paymentlab.domain.PaymentRequestedEvent;
import dev.paymentlab.messaging.EventPublisher;
import dev.paymentlab.persistence.PaymentRepository;
import dev.paymentlab.persistence.StorageException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "app.role", havingValue = "api")
class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository payments;
    private final EventPublisher publisher;

    PaymentService(PaymentRepository payments, EventPublisher publisher) {
        this.payments = payments;
        this.publisher = publisher;
    }

    /**
     * Stores the payment, then publishes its event. If publishing fails the payment stays PENDING and the
     * caller retries with the same key, which publishes the same event again. The worker absorbs duplicates.
     */
    Payment submit(String idempotencyKey, PaymentRequest request, String correlationId) {
        var now = Instant.now().truncatedTo(ChronoUnit.MICROS);  // Firestore precision
        var candidate = Payment.pending(UUID.randomUUID().toString(), UUID.randomUUID().toString(), request, correlationId, now);
        var payment = payments.createOrGet(idempotencyKey, candidate);
        if (payment.publishedAt() != null || payment.status().isTerminal()) {
            return payment;
        }
        publisher.publish(PaymentRequestedEvent.of(payment));
        try {
            payments.markPublished(payment.paymentId(), Instant.now());
        } catch (StorageException e) {
            log.warn("Event published but not marked; a client retry may publish a harmless duplicate");
        }
        return payment;
    }
}
