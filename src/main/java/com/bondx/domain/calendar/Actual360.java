package com.bondx.domain.calendar;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.validation.BondInputValidator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * ACT/360 day-count convention: {@code actualDays / 360}.
 */
public final class Actual360 implements DayCountCalculator {

    private static final BigDecimal DAYS_IN_YEAR = new BigDecimal("360");

    @Override
    public DayCountConvention convention() {
        return DayCountConvention.ACT_360;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate) {
        BondInputValidator.validateDateRange(startDate, endDate);
        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }
        long actualDays = ChronoUnit.DAYS.between(startDate, endDate);
        return BigDecimalMathSupport.divide(BigDecimal.valueOf(actualDays), DAYS_IN_YEAR);
    }
}
