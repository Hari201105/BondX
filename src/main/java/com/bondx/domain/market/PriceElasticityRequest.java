package com.bondx.domain.market;

import com.bondx.domain.model.PriceType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable input request for isoelastic demand-versus-price scenario analysis.
 *
 * @param bondId identifier of the analyzed bond
 * @param priceBasis consistent price basis ({@link PriceType#CLEAN} or {@link PriceType#DIRTY})
 *                   used for {@code baselinePrice} and all {@code scenarioPrices}
 * @param baselinePrice strictly positive baseline price {@code P0 > 0}
 * @param baselineDemand non-negative baseline demand {@code Q0 >= 0}
 * @param elasticityCoefficient explicitly supplied price elasticity coefficient {@code epsilon}
 * @param scenarioPrices ordered list of strictly positive scenario prices {@code P > 0}
 */
public record PriceElasticityRequest(
        String bondId,
        PriceType priceBasis,
        BigDecimal baselinePrice,
        BigDecimal baselineDemand,
        BigDecimal elasticityCoefficient,
        List<BigDecimal> scenarioPrices
) {
    public PriceElasticityRequest {
        scenarioPrices = scenarioPrices == null
                ? null
                : Collections.unmodifiableList(new ArrayList<>(scenarioPrices));
    }
}
