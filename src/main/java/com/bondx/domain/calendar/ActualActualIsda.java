package com.bondx.domain.calendar;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.validation.BondInputValidator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;

/**
 * ACT/ACT ISDA day-count convention.
 *
 * <p>Splits the interval {@code [startDate, endDate)} across calendar year boundaries and divides
 * days falling inside each year by that year's actual length (366 for leap years, 365 otherwise).
 */
public final class ActualActualIsda implements DayCountCalculator {

    @Override
    public DayCountConvention convention() {
        return DayCountConvention.ACT_ACT_ISDA;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate) {
        BondInputValidator.validateDateRange(startDate, endDate);
        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }

        int startYear = startDate.getYear();
        int endYear = endDate.getYear();

        if (startYear == endYear) {
            long days = ChronoUnit.DAYS.between(startDate, endDate);
            return BigDecimalMathSupport.divide(
                    BigDecimal.valueOf(days),
                    BigDecimal.valueOf(Year.of(startYear).length())
            );
        }

        // First partial calendar year: [startDate, Jan 1 of startYear + 1)
        LocalDate firstYearEnd = LocalDate.of(startYear + 1, 1, 1);
        long firstDays = ChronoUnit.DAYS.between(startDate, firstYearEnd);
        BigDecimal total = BigDecimalMathSupport.divide(
                BigDecimal.valueOf(firstDays),
                BigDecimal.valueOf(Year.of(startYear).length())
        );

        // Full intermediate calendar years contribute exactly 1.0 each
        int fullYears = endYear - startYear - 1;
        if (fullYears > 0) {
            total = total.add(BigDecimal.valueOf(fullYears), PrecisionPolicy.INTERNAL_MC);
        }

        // Final partial calendar year: [Jan 1 of endYear, endDate)
        LocalDate lastYearStart = LocalDate.of(endYear, 1, 1);
        long lastDays = ChronoUnit.DAYS.between(lastYearStart, endDate);
        if (lastDays > 0) {
            BigDecimal lastFraction = BigDecimalMathSupport.divide(
                    BigDecimal.valueOf(lastDays),
                    BigDecimal.valueOf(Year.of(endYear).length())
            );
            total = total.add(lastFraction, PrecisionPolicy.INTERNAL_MC);
        }

        return total;
    }
}
