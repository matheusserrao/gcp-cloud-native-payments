package dev.paymentlab.domain;

/** The event can never be processed. Delivery fails until Pub/Sub dead-letters it. */
public class InvalidEventException extends RuntimeException {
    public InvalidEventException(String message) {
        super(message);
    }
}
