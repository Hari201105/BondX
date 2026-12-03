package com.bondx.domain.calendar;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.validation.BondInputValidator;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 30E/360 (Eurobond Basis, ISDA 2006 Section 4.16(g)).
 *
 * <p>Exact date-adjustment rules applied to {@code startDate = (Y1, M1, D1)} and
 * {@code endDate = (Y2, M2, D2)}:
 * <ol>
 *   <li>If {@code D1 == 31}, set {@code D1 = 30}.</li>
 *   <li>If {@code D2 == 31}, set {@code D2 = 30} unconditionally (even if {@code D1 < 30}).</li>
 * </ol>
 *
 * <p>Unlike {@link Thirty360Us}, no February end-of-month adjustments are performed: February 28/29
 * keep their actual day numbers.
 */
public final class ThirtyE360 implements DayCountCalculator {

    private static final BigDecimal DAYS_IN_YEAR = new BigDecimal("360");

    @Override
    public DayCountConvention convention() {
        return DayCountConvention.THIRTY_E_360;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate) {
        BondInputValidator.validateDateRange(startDate, endDate);
        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }

        int y1 = startDate.getYear();
        int m1 = startDate.getMonthValue();
        int d1 = startDate.getDayOfMonth() == 31 ? 30 : startDate.getDayOfMonth();

        int y2 = endDate.getYear();
        int m2 = endDate.getMonthValue();
        int d2 = endDate.getDayOfMonth() == 31 ? 30 : endDate.getDayOfMonth();

        long numerator = 360L * (y2 - y1) + 30L * (m2 - m1) + (d2 - d1);
        return BigDecimalMathSupport.divide(BigDecimal.valueOf(numerator), DAYS_IN_YEAR);
    }
}
