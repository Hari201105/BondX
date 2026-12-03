package com.bondx.domain.market;

import com.bondx.domain.model.PriceType;

import java.math.BigDecimal;
import java.util.List;

/**
 * Immutable scenario-analysis output produced by {@link PriceElasticityCalculator}.
 */
public record PriceElasticityResult(
        String bondId,
        PriceType priceBasis,
        BigDecimal elasticityCoefficient,
        DemandClassification demandClassification,
        String modelDisclaimer,
        ScenarioResult baseline,
        List<ScenarioResult> scenarios
) {
    public PriceElasticityResult {
        scenarios = List.copyOf(scenarios);
    }
}
