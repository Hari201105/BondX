package com.bondx.api.dto;

import com.bondx.domain.market.MarketDataSnapshot;
import com.bondx.domain.market.YieldSourceMode;
import com.bondx.domain.model.BondSpec;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * REST request payload for {@code POST /api/v1/bonds/market-valuation}.
 */
public record MarketValuationRequest(
        @NotNull(message = "bondSpec must not be null")
        BondSpec bondSpec,
        @NotNull(message = "settlementDate must not be null")
        LocalDate settlementDate,
        @NotNull(message = "marketData must not be null")
        MarketDataSnapshot marketData,
        @NotNull(message = "yieldSourceMode must not be null")
        YieldSourceMode yieldSourceMode
) {
}
