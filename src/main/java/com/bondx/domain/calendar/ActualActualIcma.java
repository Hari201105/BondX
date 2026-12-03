package com.bondx.domain.calendar;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.validation.BondInputValidator;
import com.bondx.domain.validation.BondValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * ACT/ACT ICMA (ISMA Rule 251) day-count convention.
 *
 * <p>Requires an explicit notional/regular coupon reference period {@code [referenceStartDate, referenceEndDate)}
 * and {@link CouponFrequency} ({@code f > 0}). For an interval lying within a single reference period:
 * {@code DCF = actualDays(startDate, endDate) / (f * actualDays(referenceStartDate, referenceEndDate))}.
 *
 * <p>For irregular long stubs extending outside {@code [referenceStartDate, referenceEndDate]}, the interval
 * is partitioned across notional quasi-coupon periods stepped by {@code frequency.monthsPerPeriod()},
 * summing each overlapping sub-period's ICMA fraction.
 */
public final class ActualActualIcma implements DayCountCalculator {

    @Override
    public DayCountConvention convention() {
        return DayCountConvention.ACT_ACT_ICMA;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate) {
        throw new BondValidationException(
                "ACT/ACT ICMA requires explicit referenceStartDate, referenceEndDate, and CouponFrequency");
    }

    @Override
    public BigDecimal yearFraction(
            LocalDate startDate,
            LocalDate endDate,
            LocalDate referenceStartDate,
            LocalDate referenceEndDate,
            CouponFrequency frequency
    ) {
        BondInputValidator.validateDateRange(startDate, endDate);
        validateReferenceInputs(referenceStartDate, referenceEndDate, frequency);

        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }

        BigDecimal paymentsPerYear = BigDecimal.valueOf(frequency.paymentsPerYear());

        // Fast path: [startDate, endDate) falls entirely inside [referenceStartDate, referenceEndDate]
        if (!startDate.isBefore(referenceStartDate) && !endDate.isAfter(referenceEndDate)) {
            return singlePeriodFraction(startDate, endDate, referenceStartDate, referenceEndDate, paymentsPerYear);
        }

        // Long stub or multi-period span: step notional quasi-coupon periods from an un-clamped anchor
        // without chaining plusMonths() across Feb 28/29 to prevent day-of-month drift.
        int monthsPerPeriod = frequency.monthsPerPeriod();
        boolean preserveEom = isEndOfMonth(referenceStartDate) && isEndOfMonth(referenceEndDate);

        long k = 0;
        while (startDate.isBefore(notionalBoundary(k, referenceStartDate, referenceEndDate, monthsPerPeriod, preserveEom))) {
            k--;
        }

        BigDecimal total = BigDecimal.ZERO;
        LocalDate qStart = notionalBoundary(k, referenceStartDate, referenceEndDate, monthsPerPeriod, preserveEom);
        while (qStart.isBefore(endDate)) {
            LocalDate qEnd = notionalBoundary(k + 1, referenceStartDate, referenceEndDate, monthsPerPeriod, preserveEom);
            LocalDate overlapStart = startDate.isAfter(qStart) ? startDate : qStart;
            LocalDate overlapEnd = endDate.isBefore(qEnd) ? endDate : qEnd;
            if (overlapStart.isBefore(overlapEnd)) {
                BigDecimal subFraction = singlePeriodFraction(
                        overlapStart, overlapEnd, qStart, qEnd, paymentsPerYear);
                total = total.add(subFraction, PrecisionPolicy.INTERNAL_MC);
            }
            k++;
            qStart = qEnd;
        }

        return total;
    }

    private static LocalDate notionalBoundary(
            long index,
            LocalDate refStart,
            LocalDate refEnd,
            int monthsPerPeriod,
            boolean preserveEom
    ) {
        if (index == 0) {
            return refStart;
        }
        if (index == 1) {
            return refEnd;
        }
        if (refEnd.getDayOfMonth() >= refStart.getDayOfMonth()) {
            return stepMonths(refEnd, (index - 1) * monthsPerPeriod, preserveEom);
        }
        return stepMonths(refStart, index * monthsPerPeriod, preserveEom);
    }

    private static BigDecimal singlePeriodFraction(
            LocalDate subStart,
            LocalDate subEnd,
            LocalDate refStart,
            LocalDate refEnd,
            BigDecimal paymentsPerYear
    ) {
        long actualDays = ChronoUnit.DAYS.between(subStart, subEnd);
        long refDays = ChronoUnit.DAYS.between(refStart, refEnd);
        BigDecimal denominator = BigDecimal.valueOf(refDays)
                .multiply(paymentsPerYear, PrecisionPolicy.INTERNAL_MC);
        return BigDecimalMathSupport.divide(BigDecimal.valueOf(actualDays), denominator);
    }

    private static void validateReferenceInputs(
            LocalDate referenceStartDate,
            LocalDate referenceEndDate,
            CouponFrequency frequency
    ) {
        if (referenceStartDate == null || referenceEndDate == null) {
            throw new BondValidationException(
                    "ACT/ACT ICMA requires non-null referenceStartDate and referenceEndDate");
        }
        if (!referenceStartDate.isBefore(referenceEndDate)) {
            throw new BondValidationException(
                    "referenceStartDate (" + referenceStartDate
                            + ") must be strictly before referenceEndDate (" + referenceEndDate + ")");
        }
        if (frequency == null || frequency.isZeroCoupon()) {
            throw new BondValidationException(
                    "ACT/ACT ICMA requires a positive coupon frequency (paymentsPerYear > 0)");
        }
    }

    private static boolean isEndOfMonth(LocalDate date) {
        return date.getDayOfMonth() == date.lengthOfMonth();
    }

    private static LocalDate stepMonths(LocalDate date, long months, boolean preserveEom) {
        LocalDate shifted = date.plusMonths(months);
        if (preserveEom) {
            return shifted.withDayOfMonth(shifted.lengthOfMonth());
        }
        return shifted;
    }
}
