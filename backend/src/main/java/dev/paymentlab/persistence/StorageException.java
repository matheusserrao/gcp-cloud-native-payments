package dev.paymentlab.persistence;

public class StorageException extends RuntimeException {
    public StorageException(Throwable cause) {
        super("Storage unavailable", cause);
    }
}
