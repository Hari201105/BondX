package com.bondx.api.exception;

/**
 * Thrown when a REST request fails structural validation before domain calculation.
 */
public class InvalidRequestStructureException extends RuntimeException {

    private final String bondId;

    public InvalidRequestStructureException(String message) {
        this(message, null);
    }

    public InvalidRequestStructureException(String message, String bondId) {
        super(message);
        this.bondId = bondId;
    }

    public String bondId() {
        return bondId;
    }
}
