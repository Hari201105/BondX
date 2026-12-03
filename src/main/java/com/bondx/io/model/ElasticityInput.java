package com.bondx.io.model;

import com.bondx.domain.model.PriceType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Optional elasticity scenario specification for a batch bond evaluation request.
 *
 * <p>Supports either direct {@code scenarioPrices} (with {@code baselinePrice}) or theoretical
 * {@code scenarioYields} (with {@code baselineYield}, evaluated via {@code BondPricingEngine})
 * on one consistent {@link PriceType} basis.
 */
public record ElasticityInput(
        PriceType priceBasis,
        BigDecimal baselinePrice,
        BigDecimal baselineYield,
        BigDecimal baselineDemand,
        BigDecimal elasticityCoefficient,
        List<BigDecimal> scenarioPrices,
        List<BigDecimal> scenarioYields
) {
    public ElasticityInput {
        scenarioPrices = scenarioPrices == null
                ? null
                : Collections.unmodifiableList(new ArrayList<>(scenarioPrices));
        scenarioYields = scenarioYields == null
                ? null
                : Collections.unmodifiableList(new ArrayList<>(scenarioYields));
    }
}
