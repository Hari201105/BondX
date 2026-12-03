package com.bondx.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Immutable specification of a fixed-rate or zero-coupon bullet bond.
 *
 * @param bondId unique bond identifier
 * @param faceValue redemption notional (must be strictly positive)
 * @param couponRate annual coupon rate as a decimal (e.g., {@code 0.05} for 5%; {@code 0} for zero-coupon)
 * @param couponFrequency scheduled coupon payment frequency
 * @param dayCountConvention accrual and discounting day-count convention
 * @param issueDate original bond issue date
 * @param datedDate date from which interest begins to accrue; defaults to {@code issueDate} when null
 * @param maturityDate final redemption date
 * @param firstCouponDate optional explicit first coupon date for irregular first stub periods
 * @param penultimateCouponDate optional explicit penultimate coupon date for irregular last stub periods
 * @param endOfMonth whether coupon schedule generation preserves end-of-month dates
 * @param zeroCouponCompoundingFrequency optional compounding frequency for {@link CouponFrequency#ZERO_COUPON};
 *                                       defaults to {@link CouponFrequency#SEMI_ANNUAL} when null
 */
public record BondSpec(
        String bondId,
        BigDecimal faceValue,
        BigDecimal couponRate,
        CouponFrequency couponFrequency,
        DayCountConvention dayCountConvention,
        LocalDate issueDate,
        LocalDate datedDate,
        LocalDate maturityDate,
        LocalDate firstCouponDate,
        LocalDate penultimateCouponDate,
        boolean endOfMonth,
        CouponFrequency zeroCouponCompoundingFrequency
) {

    /**
     * Convenience factory for standard regular bullet bonds without irregular stubs.
     */
    public static BondSpec regular(
            String bondId,
            BigDecimal faceValue,
            BigDecimal couponRate,
            CouponFrequency couponFrequency,
            DayCountConvention dayCountConvention,
            LocalDate issueDate,
            LocalDate maturityDate,
            boolean endOfMonth
    ) {
        return new BondSpec(
                bondId,
                faceValue,
                couponRate,
                couponFrequency,
                dayCountConvention,
                issueDate,
                issueDate,
                maturityDate,
                null,
                null,
                endOfMonth,
                null
        );
    }

    /** Returns {@code datedDate} if specified, otherwise {@code issueDate}. */
    public LocalDate effectiveDatedDate() {
        return datedDate != null ? datedDate : issueDate;
    }

    /**
     * Returns the compounding frequency used for discounting and yield conversions:
     * for coupon bonds this is {@code couponFrequency}; for zero-coupon bonds this defaults to
     * {@link CouponFrequency#SEMI_ANNUAL} unless {@code zeroCouponCompoundingFrequency} is provided.
     */
    public CouponFrequency effectiveCompoundingFrequency() {
        if (couponFrequency != null && !couponFrequency.isZeroCoupon()) {
            return couponFrequency;
        }
        return zeroCouponCompoundingFrequency != null
                ? zeroCouponCompoundingFrequency
                : CouponFrequency.SEMI_ANNUAL;
    }
}
