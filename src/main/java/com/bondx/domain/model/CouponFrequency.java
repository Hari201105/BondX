package com.bondx.domain.model;

/**
 * Coupon payment frequency per year and corresponding period length in months.
 */
public enum CouponFrequency {

    ZERO_COUPON(0, 0),
    ANNUAL(1, 12),
    SEMI_ANNUAL(2, 6),
    QUARTERLY(4, 3),
    MONTHLY(12, 1);

    private final int paymentsPerYear;
    private final int monthsPerPeriod;

    CouponFrequency(int paymentsPerYear, int monthsPerPeriod) {
        this.paymentsPerYear = paymentsPerYear;
        this.monthsPerPeriod = monthsPerPeriod;
    }

    /** Number of coupon periods in a standard year (0 for {@link #ZERO_COUPON}). */
    public int paymentsPerYear() {
        return paymentsPerYear;
    }

    /** Number of months per regular coupon period (0 for {@link #ZERO_COUPON}). */
    public int monthsPerPeriod() {
        return monthsPerPeriod;
    }

    /** Returns true if this frequency represents a zero-coupon instrument. */
    public boolean isZeroCoupon() {
        return this == ZERO_COUPON;
    }
}
