package dev.paymentlab.messaging;

import dev.paymentlab.domain.Decision;
import dev.paymentlab.domain.InvalidEventException;
import dev.paymentlab.domain.PaymentRequestedEvent;
import dev.paymentlab.persistence.PaymentRepository;
import jakarta.validation.Validator;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Pub/Sub push endpoint. 204 acknowledges; any other status makes Pub/Sub retry, then dead-letter. */
@RestController
@ConditionalOnProperty(name = "app.role", havingValue = "worker")
class PushController {

    private static final Logger log = LoggerFactory.getLogger(PushController.class);

    record PushEnvelope(Message message, Integer deliveryAttempt) {
        record Message(String data, String messageId) {
        }
    }

    private final PaymentRepository payments;
    private final JsonMapper json;
    private final Validator validator;

    PushController(PaymentRepository payments, JsonMapper json, Validator validator) {
        this.payments = payments;
        this.json = json;
        this.validator = validator;
    }

    @PostMapping("/internal/pubsub/payment-requested")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void receive(@RequestBody PushEnvelope envelope) {
        var event = decode(envelope);
        try (var c = MDC.putCloseable("correlationId", event.correlationId());
             var p = MDC.putCloseable("paymentId", event.paymentId())) {
            var decision = Decision.forAmount(event.payload().amountMinor());
            boolean transitioned = payments.complete(event, decision, Instant.now());
            if (transitioned) {
                log.info("Payment completed status={} deliveryAttempt={}", decision.status(), envelope.deliveryAttempt());
            } else {
                log.info("Duplicate event ignored deliveryAttempt={}", envelope.deliveryAttempt());
            }
        }
    }

    private PaymentRequestedEvent decode(PushEnvelope envelope) {
        if (envelope.message() == null || envelope.message().data() == null) {
            throw new InvalidEventException("Missing message data");
        }
        PaymentRequestedEvent event;
        try {
            event = json.readValue(Base64.getDecoder().decode(envelope.message().data()), PaymentRequestedEvent.class);
            UUID.fromString(event.eventId());
            UUID.fromString(event.paymentId());
        } catch (JacksonException | IllegalArgumentException | NullPointerException e) {
            throw new InvalidEventException("Malformed event");
        }
        if (!PaymentRequestedEvent.TYPE.equals(event.eventType()) || event.schemaVersion() != PaymentRequestedEvent.VERSION) {
            throw new InvalidEventException("Unsupported event type or version");
        }
        if (event.payload() == null || !validator.validate(event.payload()).isEmpty()) {
            throw new InvalidEventException("Invalid payload");
        }
        return event;
    }
}
