package dev.paymentlab.persistence;

import com.google.api.core.ApiFuture;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import dev.paymentlab.domain.Decision;
import dev.paymentlab.domain.Hashing;
import dev.paymentlab.domain.IdempotencyConflictException;
import dev.paymentlab.domain.InvalidEventException;
import dev.paymentlab.domain.Payment;
import dev.paymentlab.domain.PaymentRequest;
import dev.paymentlab.domain.PaymentRequestedEvent;
import dev.paymentlab.domain.PaymentStatus;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentRepository {

    private static final long TIMEOUT_SECONDS = 15;
    private static final String MERCHANT_SCOPE = "demo-merchant";

    private final Firestore db;

    public PaymentRepository(Firestore db) {
        this.db = db;
    }

    /** Atomically creates the payment and its idempotency record, or returns the original payment. */
    public Payment createOrGet(String idempotencyKey, Payment candidate) {
        var keyRef = db.collection("idempotency_keys").document(Hashing.sha256(MERCHANT_SCOPE + ":" + idempotencyKey));
        var hash = candidate.request().contentHash();
        return await(db.runTransaction(tx -> {
            var key = tx.get(keyRef).get();
            if (key.exists()) {
                if (!hash.equals(key.getString("requestHash"))) {
                    throw new IdempotencyConflictException();
                }
                return toPayment(tx.get(payment(key.getString("paymentId"))).get());
            }
            tx.create(payment(candidate.paymentId()), toMap(candidate));
            tx.create(keyRef, Map.of("requestHash", hash, "paymentId", candidate.paymentId(),
                    "createdAt", timestamp(candidate.createdAt())));
            return candidate;
        }));
    }

    public Optional<Payment> find(String paymentId) {
        var snapshot = await(payment(paymentId).get());
        return snapshot.exists() ? Optional.of(toPayment(snapshot)) : Optional.empty();
    }

    public void markPublished(String paymentId, Instant at) {
        await(payment(paymentId).update("publishedAt", timestamp(at)));
    }

    /**
     * Moves a PENDING payment to its terminal state exactly once.
     *
     * @return true if this call made the transition, false if the event was already processed
     */
    public boolean complete(PaymentRequestedEvent event, Decision decision, Instant at) {
        var ref = payment(event.paymentId());
        return await(db.runTransaction(tx -> {
            var snapshot = tx.get(ref).get();
            if (!snapshot.exists()) {
                throw new InvalidEventException("Unknown payment");
            }
            var stored = toPayment(snapshot);
            if (!stored.eventId().equals(event.eventId()) || !stored.request().equals(event.payload())) {
                throw new InvalidEventException("Event does not match the stored payment");
            }
            if (stored.status().isTerminal()) {
                return false;
            }
            tx.update(ref, Map.of("status", decision.status().name(),
                    "decisionReason", decision.reason(), "processedAt", timestamp(at)));
            return true;
        }));
    }

    private DocumentReference payment(String id) {
        return db.collection("payments").document(id);
    }

    private static Map<String, Object> toMap(Payment p) {
        var map = new HashMap<String, Object>();
        map.put("eventId", p.eventId());
        map.put("merchantReference", p.request().merchantReference());
        map.put("amountMinor", p.request().amountMinor());
        map.put("currency", p.request().currency());
        map.put("status", p.status().name());
        map.put("correlationId", p.correlationId());
        map.put("createdAt", timestamp(p.createdAt()));
        return map;
    }

    private static Payment toPayment(DocumentSnapshot s) {
        var request = new PaymentRequest(s.getString("merchantReference"), s.getLong("amountMinor"), s.getString("currency"));
        return new Payment(s.getId(), s.getString("eventId"), request, PaymentStatus.valueOf(s.getString("status")),
                s.getString("decisionReason"), s.getString("correlationId"),
                instant(s.getTimestamp("createdAt")), instant(s.getTimestamp("publishedAt")), instant(s.getTimestamp("processedAt")));
    }

    private static Timestamp timestamp(Instant at) {
        return Timestamp.ofTimeSecondsAndNanos(at.getEpochSecond(), at.getNano());
    }

    private static Instant instant(Timestamp at) {
        return at == null ? null : Instant.ofEpochSecond(at.getSeconds(), at.getNanos());
    }

    /** Domain exceptions thrown inside a transaction pass through; everything else is a storage failure. */
    private static <T> T await(ApiFuture<T> future) {
        try {
            return future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StorageException(e);
        } catch (TimeoutException e) {
            throw new StorageException(e);
        } catch (ExecutionException e) {
            for (Throwable t = e; t != null; t = t.getCause()) {
                if (t instanceof IdempotencyConflictException || t instanceof InvalidEventException) {
                    throw (RuntimeException) t;
                }
            }
            throw new StorageException(e);
        }
    }
}
