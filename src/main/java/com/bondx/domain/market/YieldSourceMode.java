package com.bondx.domain.market;

/**
 * Explicit yield selection rule for market-data bond valuation.
 */
public enum YieldSourceMode {
    /**
     * Uses {@link MarketDataSnapshot#marketYield()} directly without adding credit or liquidity spreads.
     */
    DIRECT_MARKET_YIELD,
    /**
     * Derives valuation yield explicitly as
     * {@code referenceRate + creditSpread + (liquiditySpread if present)}.
     */
    DERIVED_FROM_RATE_AND_SPREADS
}
