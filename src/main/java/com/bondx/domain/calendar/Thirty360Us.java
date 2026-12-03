package com.bondx.domain.calendar;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.validation.BondInputValidator;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 30/360 US (SIA / NASD US Corporate &amp; Municipal Bond Basis with February End-of-Month rules).
 *
 * <p>Exact date-adjustment rules applied to {@code startDate = (Y1, M1, D1)} and
 * {@code endDate = (Y2, M2, D2)} in order:
 * <ol>
 *   <li>If {@code startDate} is the last day of February ({@code M1 == 2 && D1 == startDate.lengthOfMonth()})
 *       <strong>and</strong> {@code endDate} is the last day of February
 *       ({@code M2 == 2 && D2 == endDate.lengthOfMonth()}), set {@code D2 = 30}.</li>
 *   <li>If {@code startDate} is the last day of February, set {@code D1 = 30}.</li>
 *   <li>If {@code D2 == 31} <strong>and</strong> {@code D1 >= 30} (after rule 2), set {@code D2 = 30}.</li>
 *   <li>If {@code D1 == 31}, set {@code D1 = 30}.</li>
 * </ol>
 *
 * <p>Distinction from {@link ThirtyE360} (30E/360 Eurobond Basis):
 * <ul>
 *   <li>{@code 30/360 US} applies February end-of-month adjustments (rules 1–2); {@code 30E/360} does not.</li>
 *   <li>{@code 30/360 US} adjusts {@code D2 = 31 -> 30} <em>only when</em> {@code D1 >= 30} (rule 3);
 *       {@code 30E/360} adjusts {@code D2 = 31 -> 30} unconditionally regardless of {@code D1}.</li>
 * </ul>
 */
public final class Thirty360Us implements DayCountCalculator {

    private static final BigDecimal DAYS_IN_YEAR = new BigDecimal("360");

    @Override
    public DayCountConvention convention() {
        return DayCountConvention.THIRTY_360_US;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate) {
        BondInputValidator.validateDateRange(startDate, endDate);
        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }

        int y1 = startDate.getYear();
        int m1 = startDate.getMonthValue();
        int d1 = startDate.getDayOfMonth();

        int y2 = endDate.getYear();
        int m2 = endDate.getMonthValue();
        int d2 = endDate.getDayOfMonth();

        boolean startIsLastDayOfFeb = m1 == 2 && d1 == startDate.lengthOfMonth();
        boolean endIsLastDayOfFeb = m2 == 2 && d2 == endDate.lengthOfMonth();

        if (startIsLastDayOfFeb && endIsLastDayOfFeb) {
            d2 = 30;
        }
        if (startIsLastDayOfFeb) {
            d1 = 30;
        }
        if (d2 == 31 && d1 >= 30) {
            d2 = 30;
        }
        if (d1 == 31) {
            d1 = 30;
        }

        long numerator = 360L * (y2 - y1) + 30L * (m2 - m1) + (d2 - d1);
        return BigDecimalMathSupport.divide(BigDecimal.valueOf(numerator), DAYS_IN_YEAR);
    }
}
