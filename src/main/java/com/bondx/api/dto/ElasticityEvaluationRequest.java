package com.bondx.api.dto;

import com.bondx.domain.model.BondSpec;
import com.bondx.io.model.ElasticityInput;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * REST request payload for {@code POST /api/v1/bonds/elasticity}.
 */
public record ElasticityEvaluationRequest(
        @NotNull(message = "bondSpec must not be null")
        BondSpec bondSpec,
        @NotNull(message = "settlementDate must not be null")
        LocalDate settlementDate,
        BigDecimal yield,
        @NotNull(message = "elasticity must not be null")
        ElasticityInput elasticity
) {
}
