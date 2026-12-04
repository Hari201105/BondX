package com.bondx.api.dto;

import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.PriceType;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * REST request payload for {@code POST /api/v1/bonds/price}.
 */
public record BondPriceRequest(
        @NotNull(message = "bondSpec must not be null")
        BondSpec bondSpec,
        String currency,
        @NotNull(message = "settlementDate must not be null")
        LocalDate settlementDate,
        @NotNull(message = "yield must not be null")
        BigDecimal yield,
        PriceType priceType
) {
}
