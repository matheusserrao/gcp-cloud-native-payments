package dev.paymentlab.api;

import dev.paymentlab.domain.Payment;
import dev.paymentlab.domain.PaymentRequest;
import dev.paymentlab.domain.PaymentStatus;
import dev.paymentlab.persistence.PaymentRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
@ConditionalOnProperty(name = "app.role", havingValue = "api")
class PaymentController {

    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);

    record PaymentView(String paymentId, PaymentStatus status, String decisionReason, String merchantReference,
                       long amountMinor, String currency, String correlationId,
                       Instant createdAt, Instant publishedAt, Instant processedAt) {
        static PaymentView of(Payment p) {
            return new PaymentView(p.paymentId(), p.status(), p.decisionReason(), p.request().merchantReference(),
                    p.request().amountMinor(), p.request().currency(), p.correlationId(),
                    p.createdAt(), p.publishedAt(), p.processedAt());
        }
    }

    record Accepted(String paymentId) {
    }

    private final PaymentService service;
    private final PaymentRepository payments;

    PaymentController(PaymentService service, PaymentRepository payments) {
        this.service = service;
        this.payments = payments;
    }

    @PostMapping
    ResponseEntity<Accepted> create(
            @RequestHeader("Idempotency-Key") @Pattern(regexp = "[\\x21-\\x7E]{1,128}") String idempotencyKey,
            @RequestHeader(value = "X-Correlation-Id", required = false) @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String correlationId,
            @Valid @RequestBody PaymentRequest request) {
        var correlation = correlationId != null ? correlationId : UUID.randomUUID().toString();
        try (var c = MDC.putCloseable("correlationId", correlation)) {
            var payment = service.submit(idempotencyKey, request, correlation);
            log.info("Payment accepted paymentId={}", payment.paymentId());
            return ResponseEntity.accepted()
                    .location(URI.create("/api/v1/payments/" + payment.paymentId()))
                    .body(new Accepted(payment.paymentId()));
        }
    }

    @GetMapping("/{id}")
    ResponseEntity<PaymentView> get(@PathVariable UUID id) {
        return ResponseEntity.of(payments.find(id.toString()).map(PaymentView::of));
    }
}
