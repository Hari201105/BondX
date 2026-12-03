package com.bondx.io.model;

/**
 * Explicit calculation types that callers may request per bond in a batch evaluation.
 */
public enum RequestedCalculation {
    PRICE,
    YTM,
    RISK,
    MARKET_VALUATION,
    ELASTICITY
}
