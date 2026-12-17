package dev.paymentlab.messaging;

import com.google.api.gax.core.NoCredentialsProvider;
import com.google.api.gax.grpc.GrpcTransportChannel;
import com.google.api.gax.rpc.FixedTransportChannelProvider;
import com.google.cloud.pubsub.v1.Publisher;
import com.google.protobuf.ByteString;
import com.google.pubsub.v1.PubsubMessage;
import com.google.pubsub.v1.TopicName;
import dev.paymentlab.config.AppProperties;
import dev.paymentlab.domain.PaymentRequestedEvent;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "app.role", havingValue = "api")
class PubSubEventPublisher implements EventPublisher {

    private static final long TIMEOUT_SECONDS = 10;

    private final Publisher publisher;
    private final ManagedChannel emulatorChannel;
    private final JsonMapper json;

    PubSubEventPublisher(AppProperties props, JsonMapper json) throws IOException {
        this.json = json;
        var builder = Publisher.newBuilder(TopicName.of(props.projectId(), props.topic()));
        if (StringUtils.hasText(props.pubsubEmulator())) {
            emulatorChannel = ManagedChannelBuilder.forTarget(props.pubsubEmulator()).usePlaintext().build();
            builder.setCredentialsProvider(NoCredentialsProvider.create())
                    .setChannelProvider(FixedTransportChannelProvider.create(GrpcTransportChannel.create(emulatorChannel)));
        } else {
            emulatorChannel = null;
        }
        publisher = builder.build();
    }

    @Override
    public void publish(PaymentRequestedEvent event) {
        var message = PubsubMessage.newBuilder()
                .setData(ByteString.copyFrom(json.writeValueAsBytes(event)))
                .putAttributes("eventType", event.eventType())
                .putAttributes("correlationId", event.correlationId())
                .build();
        try {
            // Wait here: Cloud Run throttles CPU once the HTTP response is sent.
            var result = publisher.publish(message);
            publisher.publishAllOutstanding();
            result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PublishException(e);
        } catch (Exception e) {
            throw new PublishException(e);
        }
    }

    @PreDestroy
    void close() throws InterruptedException {
        publisher.shutdown();
        publisher.awaitTermination(5, TimeUnit.SECONDS);
        if (emulatorChannel != null) {
            emulatorChannel.shutdownNow();
        }
    }
}
