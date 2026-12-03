package com.bondx.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Immutable representation of a single scheduled bond cash flow.
 *
 * @param periodIndex 1-based sequential cash flow number
 * @param accrualStartDate start of the accrual period
 * @param accrualEndDate end of the accrual period
 * @param paymentDate scheduled cash flow payment date
 * @param referenceStartDate notional quasi-coupon period start date (used by {@code ACT/ACT ICMA})
 * @param referenceEndDate notional quasi-coupon period end date (used by {@code ACT/ACT ICMA})
 * @param couponAmount scheduled coupon payment amount
 * @param principalAmount scheduled principal redemption amount
 * @param totalAmount sum of {@code couponAmount} and {@code principalAmount}
 * @param stubPeriod true if this period is shorter or longer than a regular coupon period
 */
public record CashFlow(
        int periodIndex,
        LocalDate accrualStartDate,
        LocalDate accrualEndDate,
        LocalDate paymentDate,
        LocalDate referenceStartDate,
        LocalDate referenceEndDate,
        BigDecimal couponAmount,
        BigDecimal principalAmount,
        BigDecimal totalAmount,
        boolean stubPeriod
) {
    /**
     * Creates a {@link CashFlow} computing {@code totalAmount} directly from {@code couponAmount + principalAmount}.
     */
    public static CashFlow of(
            int periodIndex,
            LocalDate accrualStartDate,
            LocalDate accrualEndDate,
            LocalDate paymentDate,
            LocalDate referenceStartDate,
            LocalDate referenceEndDate,
            BigDecimal couponAmount,
            BigDecimal principalAmount,
            boolean stubPeriod
    ) {
        BigDecimal total = couponAmount.add(principalAmount);
        return new CashFlow(
                periodIndex,
                accrualStartDate,
                accrualEndDate,
                paymentDate,
                referenceStartDate,
                referenceEndDate,
                couponAmount,
                principalAmount,
                total,
                stubPeriod
        );
    }
}
