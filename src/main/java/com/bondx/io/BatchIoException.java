package com.bondx.io;

/**
 * Thrown when batch-level input reading, JSON parsing, or output writing fails.
 */
public class BatchIoException extends RuntimeException {

    public BatchIoException(String message) {
        super(message);
    }

    public BatchIoException(String message, Throwable cause) {
        super(message, cause);
    }
}
