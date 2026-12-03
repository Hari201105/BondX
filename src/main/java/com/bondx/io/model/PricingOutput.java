package com.bondx.io.model;

import com.bondx.domain.model.PriceType;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

/**
 * Serialized pricing output block for a bond evaluation record.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PricingOutput(
        BigDecimal cleanPrice,
        BigDecimal dirtyPrice,
        BigDecimal accruedInterest,
        String currency,
        PriceType priceType
) {
}
