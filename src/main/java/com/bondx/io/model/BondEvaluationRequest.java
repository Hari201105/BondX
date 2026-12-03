package com.bondx.io.model;

import com.bondx.domain.market.MarketDataSnapshot;
import com.bondx.domain.market.YieldSourceMode;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.PriceType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Single bond evaluation request inside a {@link BatchEvaluationRequest}.
 */
public record BondEvaluationRequest(
        BondSpec bondSpec,
        String currency,
        LocalDate settlementDate,
        BigDecimal yield,
        BigDecimal targetPrice,
        PriceType priceType,
        MarketDataSnapshot marketData,
        YieldSourceMode yieldSourceMode,
        ElasticityInput elasticity,
        List<RequestedCalculation> calculations
) {
    public BondEvaluationRequest {
        calculations = calculations == null
                ? null
                : Collections.unmodifiableList(new ArrayList<>(calculations));
    }
}
