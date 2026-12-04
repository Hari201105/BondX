package com.bondx.api.exception;

import com.bondx.io.model.BatchErrorCode;

/**
 * Thrown when a single-bond REST calculation fails domain or financial validation.
 */
public class DomainValidationFailureException extends RuntimeException {

    private final BatchErrorCode errorCode;
    private final String bondId;

    public DomainValidationFailureException(BatchErrorCode errorCode, String bondId, String message) {
        super(message);
        this.errorCode = errorCode;
        this.bondId = bondId;
    }

    public BatchErrorCode errorCode() {
        return errorCode;
    }

    public String bondId() {
        return bondId;
    }
}
