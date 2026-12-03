package com.bondx.domain.validation;

/**
 * Thrown when a bond specification, settlement date, yield, price, or date interval
 * fails domain validation rules.
 */
public class BondValidationException extends IllegalArgumentException {

    public BondValidationException(String message) {
        super(message);
    }

    public BondValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
