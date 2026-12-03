package com.bondx.domain.market;

import com.bondx.domain.model.PriceType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Immutable valuation result produced by combining a {@link com.bondx.domain.model.BondSpec}
 * with a {@link MarketDataSnapshot} under an explicit {@link YieldSourceMode}.
 *
 * <p>Optional comparison fields ({@code marketYieldMinusReferenceRate}, {@code comparedPriceType},
 * {@code suppliedMarketPrice}, {@code theoreticalMinusMarketPrice}, {@code rawTheoreticalMinusMarketPrice})
 * remain {@code null} when the corresponding market input is absent.
 */
public record MarketValuationResult(
        String snapshotId,
        Instant snapshotTimestamp,
        String bondId,
        String currency,
        LocalDate settlementDate,
        YieldSourceMode yieldSourceMode,
        BigDecimal valuationYield,
        BigDecimal rawValuationYield,
        BigDecimal dirtyPrice,
        BigDecimal cleanPrice,
        BigDecimal accruedInterest,
        BigDecimal rawDirtyPrice,
        BigDecimal rawCleanPrice,
        BigDecimal rawAccruedInterest,
        BigDecimal marketYieldMinusReferenceRate,
        PriceType comparedPriceType,
        BigDecimal suppliedMarketPrice,
        BigDecimal theoreticalMinusMarketPrice,
        BigDecimal rawTheoreticalMinusMarketPrice
) {
}
