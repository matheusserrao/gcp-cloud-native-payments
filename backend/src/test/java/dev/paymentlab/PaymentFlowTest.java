package dev.paymentlab;

import static org.assertj.core.api.Assertions.assertThat;

import dev.paymentlab.domain.PaymentRequestedEvent;
import dev.paymentlab.messaging.EventPublisher;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs the API and the worker as two applications, as in production, against a real Firestore emulator. */
class PaymentFlowTest {

    static class RecordingPublisher implements EventPublisher {
        final List<PaymentRequestedEvent> events = new CopyOnWriteArrayList<>();
        volatile boolean failing;

        @Override
        public void publish(PaymentRequestedEvent event) {
            if (failing) {
                throw new PublishException(new IllegalStateException("broker down"));
            }
            events.add(event);
        }
    }

    @Configuration
    static class FakeBroker {
        @Bean
        @Primary
        RecordingPublisher recordingPublisher() {
            return new RecordingPublisher();
        }
    }

    static ConfigurableApplicationContext api;
    static ConfigurableApplicationContext worker;
    static RecordingPublisher broker;
    static final HttpClient http = HttpClient.newHttpClient();
    static final JsonMapper json = JsonMapper.builder().build();

    @BeforeAll
    static void start() {
        api = run("api", FirestoreEmulator.host());
        worker = run("worker", FirestoreEmulator.host());
        broker = api.getBean(RecordingPublisher.class);
    }

    static ConfigurableApplicationContext run(String role, String firestore) {
        return new SpringApplicationBuilder(PaymentLabApplication.class, FakeBroker.class).run(
                "--server.port=0", "--app.role=" + role, "--app.firestore-emulator=" + firestore,
                "--app.pubsub-emulator=localhost:1");
    }

    @AfterAll
    static void stop() {
        api.close();
        worker.close();
    }

    @BeforeEach
    void reset() {
        broker.events.clear();
        broker.failing = false;
    }

    @Test
    void approvesPayment() throws Exception {
        var id = created(post(key(), 2500));
        assertThat(get(id).path("status").asString()).isEqualTo("PENDING");
        assertThat(deliver(broker.events.getFirst())).isEqualTo(204);
        var payment = get(id);
        assertThat(payment.path("status").asString()).isEqualTo("SUCCEEDED");
        assertThat(payment.path("publishedAt").isNull()).isFalse();
        assertThat(payment.path("processedAt").isNull()).isFalse();
    }

    @Test
    void declinesAmountsEndingIn99() throws Exception {
        var id = created(post(key(), 1099));
        deliver(broker.events.getFirst());
        assertThat(get(id).path("status").asString()).isEqualTo("DECLINED");
    }

    @Test
    void sameKeyAndContentReturnsOriginalPayment() throws Exception {
        var key = key();
        assertThat(created(post(key, 2500))).isEqualTo(created(post(key, 2500)));
        assertThat(broker.events).hasSize(1);
    }

    @Test
    void sameKeyWithDifferentContentConflicts() throws Exception {
        var key = key();
        post(key, 2500);
        assertThat(post(key, 2600).statusCode()).isEqualTo(409);
    }

    @Test
    void concurrentSubmissionsCreateOnePayment() throws Exception {
        var key = key();
        var responses = inParallel(6, () -> post(key, 2500));
        var ids = new HashSet<String>();
        for (var r : responses) {
            if (r.statusCode() == 202) {
                ids.add(json.readTree(r.body()).path("paymentId").asString());
            } else {
                assertThat(r.statusCode()).isEqualTo(503);  // lock contention is reported as retryable
            }
        }
        assertThat(ids).hasSize(1);
        assertThat(broker.events.stream().map(PaymentRequestedEvent::eventId).distinct()).hasSize(1);
    }

    @Test
    void concurrentDeliveriesTransitionOnce() throws Exception {
        var id = created(post(key(), 2500));
        var event = broker.events.getFirst();
        assertThat(inParallel(5, () -> deliver(event))).contains(204);
        var processedAt = get(id).path("processedAt").asString();
        assertThat(deliver(event)).isEqualTo(204);
        assertThat(get(id).path("processedAt").asString()).isEqualTo(processedAt);
    }

    @Test
    void publishFailureIsRecoveredByRetryingWithTheSameKey() throws Exception {
        var key = key();
        broker.failing = true;
        assertThat(post(key, 2500).statusCode()).isEqualTo(503);
        assertThat(broker.events).isEmpty();
        broker.failing = false;
        var id = created(post(key, 2500));
        assertThat(broker.events).hasSize(1);
        deliver(broker.events.getFirst());
        assertThat(get(id).path("status").asString()).isEqualTo("SUCCEEDED");
    }

    @Test
    void mismatchedOrInvalidEventsNeverChangeThePayment() throws Exception {
        var id = created(post(key(), 2500));
        var e = broker.events.getFirst();
        var p = e.payload();
        assertThat(deliver(new PaymentRequestedEvent(UUID.randomUUID().toString(), e.eventType(), 1, e.occurredAt(), e.correlationId(), id, p))).isEqualTo(400);
        assertThat(deliver(new PaymentRequestedEvent(e.eventId(), e.eventType(), 2, e.occurredAt(), e.correlationId(), id, p))).isEqualTo(400);
        assertThat(deliver(new PaymentRequestedEvent(e.eventId(), e.eventType(), 1, e.occurredAt(), e.correlationId(), UUID.randomUUID().toString(), p))).isEqualTo(400);
        assertThat(push("not-json")).isEqualTo(400);
        assertThat(get(id).path("status").asString()).isEqualTo("PENDING");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"merchantReference\":\"A\",\"amountMinor\":0,\"currency\":\"EUR\"}",
            "{\"merchantReference\":\"A\",\"amountMinor\":10.5,\"currency\":\"EUR\"}",
            "{\"merchantReference\":\"A\",\"amountMinor\":10,\"currency\":\"GBP\"}",
            "{\"merchantReference\":\"has space\",\"amountMinor\":10,\"currency\":\"EUR\"}",
            "{"})
    void rejectsInvalidInput(String body) throws Exception {
        assertThat(postBody(key(), body).statusCode()).isEqualTo(400);
        assertThat(broker.events).isEmpty();
    }

    @Test
    void rolesExposeOnlyTheirOwnRoutes() throws Exception {
        assertThat(send(worker, "GET", "/api/v1/payments/" + UUID.randomUUID(), null, null).statusCode()).isEqualTo(404);
        assertThat(send(api, "POST", "/internal/pubsub/payment-requested", null, "{}").statusCode()).isEqualTo(404);
        assertThat(send(api, "GET", "/api/v1/payments/" + UUID.randomUUID(), null, null).statusCode()).isEqualTo(404);
        assertThat(send(api, "GET", "/actuator/health/readiness", null, null).statusCode()).isEqualTo(200);
    }

    static String key() {
        return UUID.randomUUID().toString();
    }

    static HttpResponse<String> post(String key, long amount) throws Exception {
        return postBody(key, "{\"merchantReference\":\"ORDER-42\",\"amountMinor\":" + amount + ",\"currency\":\"EUR\"}");
    }

    static HttpResponse<String> postBody(String key, String body) throws Exception {
        return send(api, "POST", "/api/v1/payments", key, body);
    }

    static String created(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(202);
        var id = json.readTree(response.body()).path("paymentId").asString();
        assertThat(response.headers().firstValue("Location")).contains("/api/v1/payments/" + id);
        return id;
    }

    static JsonNode get(String id) throws Exception {
        return json.readTree(send(api, "GET", "/api/v1/payments/" + id, null, null).body());
    }

    static int deliver(PaymentRequestedEvent event) throws Exception {
        return push(json.writeValueAsString(event));
    }

    static int push(String data) throws Exception {
        var encoded = Base64.getEncoder().encodeToString(data.getBytes());
        return send(worker, "POST", "/internal/pubsub/payment-requested", null,
                json.writeValueAsString(Map.of("message", Map.of("data", encoded, "messageId", "1")))).statusCode();
    }

    static HttpResponse<String> send(ConfigurableApplicationContext app, String method, String path, String key, String body) throws Exception {
        var port = app.getEnvironment().getProperty("local.server.port");
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    static <T> List<T> inParallel(int n, Callable<T> task) throws Exception {
        try (var pool = Executors.newFixedThreadPool(n)) {
            var results = new java.util.ArrayList<T>();
            for (var f : pool.invokeAll(java.util.Collections.nCopies(n, task))) {
                results.add(f.get());
            }
            return results;
        }
    }
}
