package dev.paymentlab.messaging;

import dev.paymentlab.domain.PaymentRequestedEvent;

public interface EventPublisher {
    /** Returns only after the broker confirmed the message. */
    void publish(PaymentRequestedEvent event);

    class PublishException extends RuntimeException {
        public PublishException(Throwable cause) {
            super("Event could not be published", cause);
        }
    }
}
