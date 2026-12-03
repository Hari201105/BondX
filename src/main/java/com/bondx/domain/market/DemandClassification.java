package com.bondx.domain.market;

import java.math.BigDecimal;

/**
 * Economic classification of demand responsiveness based on the supplied elasticity coefficient {@code epsilon}.
 */
public enum DemandClassification {
    /** {@code epsilon < -1}: percentage demand change exceeds percentage price change in magnitude. */
    ELASTIC,
    /** {@code epsilon == -1}: percentage demand change matches percentage price change in magnitude. */
    UNIT_ELASTIC,
    /** {@code -1 < epsilon < 0}: percentage demand change is smaller in magnitude than price change. */
    INELASTIC,
    /** {@code epsilon == 0}: perfectly inelastic demand (constant across prices). */
    PERFECTLY_INELASTIC,
    /** {@code epsilon > 0}: positive demand-price relationship. */
    POSITIVE_ELASTICITY;

    /** Classifies the supplied {@code epsilon} value. */
    public static DemandClassification fromCoefficient(BigDecimal epsilon) {
        int cmpZero = epsilon.compareTo(BigDecimal.ZERO);
        if (cmpZero > 0) {
            return POSITIVE_ELASTICITY;
        }
        if (cmpZero == 0) {
            return PERFECTLY_INELASTIC;
        }
        int cmpNegOne = epsilon.compareTo(BigDecimal.ONE.negate());
        if (cmpNegOne < 0) {
            return ELASTIC;
        }
        if (cmpNegOne == 0) {
            return UNIT_ELASTIC;
        }
        return INELASTIC;
    }
}
