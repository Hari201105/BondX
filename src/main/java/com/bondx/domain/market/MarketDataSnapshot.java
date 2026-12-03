package com.bondx.domain.market;

import com.bondx.domain.model.PriceType;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Immutable point-in-time market data snapshot for bond valuation and scenario analysis.
 *
 * <p>Field requirements:
 * <ul>
 *   <li><b>Required:</b> {@code snapshotId}, {@code timestamp}, {@code bondId}, {@code currency}
 *       (ISO-4217 3-letter code), {@code dataSource}.</li>
 *   <li><b>Yield inputs:</b> {@code marketYield} is required for {@link YieldSourceMode#DIRECT_MARKET_YIELD}
 *       and default snapshot validation; {@code referenceRate} and {@code creditSpread} are required for
 *       {@link YieldSourceMode#DERIVED_FROM_RATE_AND_SPREADS}.</li>
 *   <li><b>Optional:</b> {@code liquiditySpread} (null = not supplied; distinct from genuine {@code 0}),
 *       {@code marketPrice} and {@code marketPriceType} (both required together if a market price quote
 *       is supplied).</li>
 * </ul>
 *
 * <p>All rate and spread inputs are annualized decimal values (e.g., {@code 0.05} = 5%, {@code 0.0125} = 125 bps).
 */
public record MarketDataSnapshot(
        String snapshotId,
        Instant timestamp,
        String bondId,
        BigDecimal marketYield,
        BigDecimal referenceRate,
        BigDecimal creditSpread,
        BigDecimal liquiditySpread,
        BigDecimal marketPrice,
        PriceType marketPriceType,
        String currency,
        String dataSource
) {
}
