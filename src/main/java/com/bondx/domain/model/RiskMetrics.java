package com.bondx.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Immutable analytical risk metrics for a fixed-rate or zero-coupon bond at a given yield.
 *
 * <p>Units and sign conventions:
 * <ul>
 *   <li>{@code macaulayDuration}: weighted average time to cash flows in <b>years</b>.</li>
 *   <li>{@code modifiedDuration}: {@code macaulayDuration / (1 + y/f)} in <b>years</b>
 *       (equals {@code -(1 / P_dirty) * dP/dy}).</li>
 *   <li>{@code dv01}: {@code P_dirty * modifiedDuration * 0.0001}, reported as a <b>positive</b>
 *       monetary amount representing the estimated price loss for a +1 basis point (0.0001)
 *       parallel yield increase.</li>
 *   <li>{@code convexity}: {@code (1 / P_dirty) * d^2P/dy^2} in <b>years^2</b>.</li>
 * </ul>
 *
 * <p>Boundary fields are rounded using {@link com.bondx.domain.math.PrecisionPolicy}, while
 * {@code raw*} fields retain full 34-digit {@code DECIMAL128} internal precision.
 */
public record RiskMetrics(
        String bondId,
        LocalDate settlementDate,
        BigDecimal annualYield,
        BigDecimal dirtyPrice,
        BigDecimal macaulayDuration,
        BigDecimal modifiedDuration,
        BigDecimal dv01,
        BigDecimal convexity,
        BigDecimal rawDirtyPrice,
        BigDecimal rawMacaulayDuration,
        BigDecimal rawModifiedDuration,
        BigDecimal rawDv01,
        BigDecimal rawConvexity
) {
}
