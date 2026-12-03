package com.bondx.domain.market;

import java.math.BigDecimal;

/**
 * Immutable demand and revenue metrics for a single price scenario under the isoelastic model.
 */
public record ScenarioResult(
        BigDecimal scenarioPrice,
        BigDecimal percentagePriceChange,
        BigDecimal estimatedDemand,
        BigDecimal percentageDemandChange,
        BigDecimal estimatedRevenue,
        BigDecimal revenueChange,
        BigDecimal percentageRevenueChange,
        BigDecimal rawScenarioPrice,
        BigDecimal rawEstimatedDemand,
        BigDecimal rawEstimatedRevenue,
        BigDecimal rawPercentagePriceChange,
        BigDecimal rawPercentageDemandChange,
        BigDecimal rawRevenueChange,
        BigDecimal rawPercentageRevenueChange
) {
}
