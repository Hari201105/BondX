package com.bondx.io.model;

import com.bondx.domain.market.DemandClassification;
import com.bondx.domain.model.PriceType;

import java.math.BigDecimal;
import java.util.List;

/**
 * Serialized elasticity scenario output block for a bond evaluation record.
 */
public record ElasticityOutput(
        PriceType priceBasis,
        BigDecimal elasticityCoefficient,
        DemandClassification demandClassification,
        String modelDisclaimer,
        ScenarioOutput baseline,
        List<ScenarioOutput> scenarios
) {
    public ElasticityOutput {
        scenarios = List.copyOf(scenarios);
    }

    public record ScenarioOutput(
            BigDecimal scenarioPrice,
            BigDecimal percentagePriceChange,
            BigDecimal estimatedDemand,
            BigDecimal percentageDemandChange,
            BigDecimal estimatedRevenue,
            BigDecimal revenueChange,
            BigDecimal percentageRevenueChange
    ) {
    }
}
