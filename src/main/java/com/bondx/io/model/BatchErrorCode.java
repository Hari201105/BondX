package com.bondx.io.model;

/**
 * Stable per-record error codes for batch bond evaluation failures.
 */
public enum BatchErrorCode {
    INVALID_BOND_SPEC,
    INVALID_SETTLEMENT_DATE,
    INVALID_MARKET_DATA,
    INVALID_YIELD,
    INVALID_PRICE,
    CALCULATION_ERROR,
    UNSUPPORTED_REQUEST
}
