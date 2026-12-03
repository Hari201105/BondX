package com.bondx.io.model;

import java.math.BigDecimal;

/**
 * Serialized analytical risk metrics output block for a bond evaluation record.
 */
public record RiskOutput(
        BigDecimal macaulayDuration,
        BigDecimal modifiedDuration,
        BigDecimal dv01,
        BigDecimal convexity
) {
}
