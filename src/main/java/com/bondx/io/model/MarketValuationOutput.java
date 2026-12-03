package com.bondx.io.model;

import com.bondx.domain.market.YieldSourceMode;
import com.bondx.domain.model.PriceType;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

/**
 * Serialized market-data valuation output block for a bond evaluation record.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MarketValuationOutput(
        BigDecimal valuationYield,
        YieldSourceMode yieldSourceMode,
        BigDecimal dirtyPrice,
        BigDecimal cleanPrice,
        BigDecimal accruedInterest,
        BigDecimal marketYieldMinusReferenceRate,
        PriceType comparedPriceType,
        BigDecimal suppliedMarketPrice,
        BigDecimal theoreticalMinusMarketPrice
) {
}
