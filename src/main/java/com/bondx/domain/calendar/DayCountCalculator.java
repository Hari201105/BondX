package com.bondx.domain.calendar;

import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Strategy interface for calculating accrual year fractions under a {@link DayCountConvention}.
 *
 * <p>All calculations return {@link BigDecimal} using {@link com.bondx.domain.math.PrecisionPolicy#INTERNAL_MC}
 * with zero {@code double} or {@code float} conversions.
 */
public interface DayCountCalculator {

    /** Returns the convention implemented by this calculator. */
    DayCountConvention convention();

    /**
     * Computes the year fraction for {@code [startDate, endDate)}.
     *
     * <p>Conventions that require explicit coupon reference periods (such as {@link DayCountConvention#ACT_ACT_ICMA})
     * reject calls to this 2-argument method and require
     * {@link #yearFraction(LocalDate, LocalDate, LocalDate, LocalDate, CouponFrequency)}.
     */
    BigDecimal yearFraction(LocalDate startDate, LocalDate endDate);

    /**
     * Computes the year fraction for {@code [startDate, endDate)} with optional reference coupon-period
     * bounds and coupon frequency (required by {@link DayCountConvention#ACT_ACT_ICMA} and supported
     * uniformly by all conventions).
     */
    default BigDecimal yearFraction(
            LocalDate startDate,
            LocalDate endDate,
            LocalDate referenceStartDate,
            LocalDate referenceEndDate,
            CouponFrequency frequency
    ) {
        return yearFraction(startDate, endDate);
    }
}
