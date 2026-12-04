package com.bondx.api.dto;

import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.PriceType;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * REST request payload for {@code POST /api/v1/bonds/ytm}.
 */
public record BondYtmRequest(
        @NotNull(message = "bondSpec must not be null")
        BondSpec bondSpec,
        @NotNull(message = "settlementDate must not be null")
        LocalDate settlementDate,
        @NotNull(message = "targetPrice must not be null")
        BigDecimal targetPrice,
        @NotNull(message = "priceType must not be null")
        PriceType priceType
) {
}
