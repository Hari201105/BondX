package com.bondx.domain.pricing;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Immutable valuation result for a bond priced at a supplied yield.
 *
 * <p>Boundary outputs ({@code dirtyPrice}, {@code cleanPrice}, {@code accruedInterest}) are rounded
 * to {@link com.bondx.domain.math.PrecisionPolicy#PRICE_SCALE} while preserving
 * {@code dirtyPrice = cleanPrice + accruedInterest} identically. Full-precision internal values
 * ({@code raw*}) are retained for downstream analytical cross-checks.
 */
public record BondPriceQuote(
        String bondId,
        LocalDate settlementDate,
        BigDecimal annualYield,
        BigDecimal dirtyPrice,
        BigDecimal cleanPrice,
        BigDecimal accruedInterest,
        BigDecimal rawDirtyPrice,
        BigDecimal rawCleanPrice,
        BigDecimal rawAccruedInterest,
        int remainingCashFlowCount
) {
}
