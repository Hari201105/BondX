package com.bondx.api.exception;

/**
 * Thrown when an unexpected internal runtime error occurs while evaluating a single-bond REST request.
 */
public class UnexpectedCalculationFailureException extends RuntimeException {

    private final String bondId;

    public UnexpectedCalculationFailureException(String bondId, String message) {
        super(message);
        this.bondId = bondId;
    }

    public String bondId() {
        return bondId;
    }
}
