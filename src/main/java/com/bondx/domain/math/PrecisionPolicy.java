package com.bondx.domain.math;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Centralized numerical precision, scale, rounding, and tolerance policy for BondX.
 *
 * <p>All internal financial computations execute under {@link #INTERNAL_MC} (IEEE 754R Decimal128,
 * 34 significant digits, half-even rounding) without intermediate rounding. Output rounding is
 * applied exclusively at result boundaries.
 */
public final class PrecisionPolicy {

    /** Internal precision context: 34 significant digits with banker's rounding (HALF_EVEN). */
    public static final MathContext INTERNAL_MC = MathContext.DECIMAL128;

    /** Standard rounding mode across BondX calculations and output formatting. */
    public static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_EVEN;

    /** Output decimal places for monetary prices and accrued interest (Clean, Dirty, Accrued). */
    public static final int PRICE_SCALE = 6;

    /** Output decimal places for yields (YTM, coupon/benchmark rates). */
    public static final int YIELD_SCALE = 8;

    /** Output decimal places for analytical risk metrics (Duration, DV01, Convexity). */
    public static final int RISK_SCALE = 8;

    /** Output decimal places for demand projections and price elasticity metrics. */
    public static final int ELASTICITY_SCALE = 8;

    /** Convergence tolerance for price residual in the YTM solver (scaled per 100 face value). */
    public static final BigDecimal YTM_PRICE_TOLERANCE = new BigDecimal("1E-12");

    /** Convergence tolerance for yield bracket width in the YTM solver. */
    public static final BigDecimal YTM_RATE_TOLERANCE = new BigDecimal("1E-12");

    private PrecisionPolicy() {
    }

    /** Rounds a monetary price or accrued interest value to {@link #PRICE_SCALE}. */
    public static BigDecimal roundPrice(BigDecimal value) {
        return round(value, PRICE_SCALE, "price");
    }

    /** Rounds a yield value to {@link #YIELD_SCALE}. */
    public static BigDecimal roundYield(BigDecimal value) {
        return round(value, YIELD_SCALE, "yield");
    }

    /** Rounds a risk metric value (Duration, DV01, Convexity) to {@link #RISK_SCALE}. */
    public static BigDecimal roundRisk(BigDecimal value) {
        return round(value, RISK_SCALE, "riskMetric");
    }

    /** Rounds an elasticity or demand projection value to {@link #ELASTICITY_SCALE}. */
    public static BigDecimal roundElasticity(BigDecimal value) {
        return round(value, ELASTICITY_SCALE, "elasticity");
    }

    private static BigDecimal round(BigDecimal value, int scale, String fieldName) {
        Objects.requireNonNull(value, fieldName + " must not be null");
        return value.setScale(scale, ROUNDING_MODE);
    }
}
