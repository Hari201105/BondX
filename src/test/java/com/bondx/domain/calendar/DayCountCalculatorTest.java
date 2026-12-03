package com.bondx.domain.calendar;

import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.validation.BondValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DayCountCalculatorTest {

    private static final BigDecimal TOLERANCE = new BigDecimal("1E-30");

    private static void assertClose(BigDecimal expected, BigDecimal actual) {
        BigDecimal diff = expected.subtract(actual).abs();
        assertTrue(diff.compareTo(TOLERANCE) < 0,
                () -> "Expected " + expected + " but got " + actual + " (diff=" + diff + ")");
    }

    private static BigDecimal fraction(long numerator, long denominator) {
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), PrecisionPolicy.INTERNAL_MC);
    }

    @ParameterizedTest
    @EnumSource(DayCountConvention.class)
    void sameStartAndEndDateReturnsZeroAcrossAllConventions(DayCountConvention convention) {
        DayCountCalculator calc = DayCountCalculators.forConvention(convention);
        LocalDate date = LocalDate.of(2024, 2, 29);

        BigDecimal result = calc.yearFraction(
                date,
                date,
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2024, 7, 15),
                CouponFrequency.SEMI_ANNUAL
        );
        assertEquals(0, BigDecimal.ZERO.compareTo(result));
    }

    @ParameterizedTest
    @EnumSource(DayCountConvention.class)
    void endDateBeforeStartDateThrowsValidationException(DayCountConvention convention) {
        DayCountCalculator calc = DayCountCalculators.forConvention(convention);
        LocalDate start = LocalDate.of(2025, 3, 15);
        LocalDate end = LocalDate.of(2025, 3, 14);

        assertThrows(BondValidationException.class, () -> calc.yearFraction(
                start,
                end,
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 7, 15),
                CouponFrequency.SEMI_ANNUAL
        ));
    }

    @Test
    void actual360AndActual365FixedHandleLeapAndNonLeapSpans() {
        DayCountCalculator act360 = DayCountCalculators.forConvention(DayCountConvention.ACT_360);
        DayCountCalculator act365f = DayCountCalculators.forConvention(DayCountConvention.ACT_365F);

        // Full leap year: 366 actual days
        LocalDate leapStart = LocalDate.of(2024, 1, 1);
        LocalDate leapEnd = LocalDate.of(2025, 1, 1);
        assertClose(fraction(366, 360), act360.yearFraction(leapStart, leapEnd));
        assertClose(fraction(366, 365), act365f.yearFraction(leapStart, leapEnd));

        // 90-day commercial paper example: 2025-01-15 to 2025-04-15 (16 + 28 + 31 + 15 = 90 days)
        LocalDate s = LocalDate.of(2025, 1, 15);
        LocalDate e = LocalDate.of(2025, 4, 15);
        assertClose(new BigDecimal("0.25"), act360.yearFraction(s, e));
        assertClose(fraction(90, 365), act365f.yearFraction(s, e));
    }

    @Test
    void actualActualIsdaHandlesLeapYearsAndYearBoundaryCrossings() {
        DayCountCalculator isda = DayCountCalculators.forConvention(DayCountConvention.ACT_ACT_ISDA);

        // Pure leap year -> 366 / 366 = 1
        assertEquals(0, BigDecimal.ONE.compareTo(
                isda.yearFraction(LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1))));

        // Single day crossing 2023 -> 2024 (day belongs to 2023 non-leap year)
        assertClose(fraction(1, 365),
                isda.yearFraction(LocalDate.of(2023, 12, 31), LocalDate.of(2024, 1, 1)));

        // Single day crossing 2024 -> 2025 (day belongs to 2024 leap year)
        assertClose(fraction(1, 366),
                isda.yearFraction(LocalDate.of(2024, 12, 31), LocalDate.of(2025, 1, 1)));

        // Crossing 2023 (184 days) into 2024 leap year (182 days): 184/365 + 182/366
        BigDecimal expectedCross = fraction(184, 365).add(fraction(182, 366), PrecisionPolicy.INTERNAL_MC);
        assertClose(expectedCross,
                isda.yearFraction(LocalDate.of(2023, 7, 1), LocalDate.of(2024, 7, 1)));

        // Multi-year span 2023-06-15 to 2026-06-15:
        // 2023: 200 days (365), 2024: full year (1), 2025: full year (1), 2026: 165 days (365)
        // [2023-06-15, 2024-01-01) = 15+31+31+30+31+30+31 = 200 days
        // [2026-01-01, 2026-06-15) = 31+28+31+30+31+14 = 165 days
        BigDecimal expectedMulti = fraction(200, 365)
                .add(new BigDecimal("2"), PrecisionPolicy.INTERNAL_MC)
                .add(fraction(165, 365), PrecisionPolicy.INTERNAL_MC);
        assertClose(expectedMulti,
                isda.yearFraction(LocalDate.of(2023, 6, 15), LocalDate.of(2026, 6, 15)));

        // Interval spanning Dec 31 and Jan 1 with days on both sides: 2023-12-20 to 2024-01-10
        // 12 days in 2023 (365) + 9 days in 2024 (366)
        BigDecimal expectedYearCross = fraction(12, 365).add(fraction(9, 366), PrecisionPolicy.INTERNAL_MC);
        assertClose(expectedYearCross,
                isda.yearFraction(LocalDate.of(2023, 12, 20), LocalDate.of(2024, 1, 10)));

        // Leap day crossing inside leap year: 2024-02-28 to 2024-03-01 = 2/366
        assertClose(fraction(2, 366),
                isda.yearFraction(LocalDate.of(2024, 2, 28), LocalDate.of(2024, 3, 1)));
    }

    @Test
    void actualActualIcmaRequiresReferenceDatesAndHandlesRegularAndStubPeriods() {
        DayCountCalculator icma = DayCountCalculators.forConvention(DayCountConvention.ACT_ACT_ICMA);

        // Must reject 2-arg call without reference dates
        assertThrows(BondValidationException.class,
                () -> icma.yearFraction(LocalDate.of(2025, 1, 15), LocalDate.of(2025, 7, 15)));

        // Must reject null or invalid reference periods / zero-coupon frequency
        assertThrows(BondValidationException.class,
                () -> icma.yearFraction(LocalDate.of(2025, 1, 15), LocalDate.of(2025, 4, 15),
                        null, LocalDate.of(2025, 7, 15), CouponFrequency.SEMI_ANNUAL));
        assertThrows(BondValidationException.class,
                () -> icma.yearFraction(LocalDate.of(2025, 1, 15), LocalDate.of(2025, 4, 15),
                        LocalDate.of(2025, 7, 15), LocalDate.of(2025, 1, 15), CouponFrequency.SEMI_ANNUAL));
        assertThrows(BondValidationException.class,
                () -> icma.yearFraction(LocalDate.of(2025, 1, 15), LocalDate.of(2025, 4, 15),
                        LocalDate.of(2025, 1, 15), LocalDate.of(2025, 7, 15), CouponFrequency.ZERO_COUPON));

        // Full regular semi-annual period: exactly 1/2 = 0.5
        assertClose(new BigDecimal("0.5"), icma.yearFraction(
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 7, 15),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 7, 15),
                CouponFrequency.SEMI_ANNUAL
        ));

        // Leap year semi-annual accrual: [2024-01-15, 2024-04-15) = 91 days out of [2024-01-15, 2024-07-15) = 182 days
        // 91 / (2 * 182) = 0.25
        assertClose(new BigDecimal("0.25"), icma.yearFraction(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2024, 4, 15),
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2024, 7, 15),
                CouponFrequency.SEMI_ANNUAL
        ));

        // Short first stub: [2025-03-01, 2025-07-15) = 136 days inside notional [2025-01-15, 2025-07-15) = 181 days
        assertClose(fraction(136, 362), icma.yearFraction(
                LocalDate.of(2025, 3, 1),
                LocalDate.of(2025, 7, 15),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 7, 15),
                CouponFrequency.SEMI_ANNUAL
        ));

        // Long first stub: [2024-11-15, 2025-07-15) anchored at [2025-01-15, 2025-07-15)
        // Part 1: [2024-11-15, 2025-01-15) = 61 days in notional [2024-07-15, 2025-01-15) = 184 days -> 61 / 368
        // Part 2: [2025-01-15, 2025-07-15) = 181 days in [2025-01-15, 2025-07-15) = 181 days -> 0.5
        BigDecimal expectedLongStub = fraction(61, 368).add(new BigDecimal("0.5"), PrecisionPolicy.INTERNAL_MC);
        assertClose(expectedLongStub, icma.yearFraction(
                LocalDate.of(2024, 11, 15),
                LocalDate.of(2025, 7, 15),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 7, 15),
                CouponFrequency.SEMI_ANNUAL
        ));

        // Short last stub with leap year: [2024-01-15, 2024-04-15) inside notional [2024-01-15, 2024-07-15) = 182 days -> 91/364 = 0.25
        assertClose(new BigDecimal("0.25"), icma.yearFraction(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2024, 4, 15),
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2024, 7, 15),
                CouponFrequency.SEMI_ANNUAL
        ));

        // Long last stub crossing Feb 29, 2024: [2023-07-15, 2024-04-15) anchored at [2023-07-15, 2024-01-15)
        // Period 1: [2023-07-15, 2024-01-15) = 184/368 = 0.5
        // Period 2: [2024-01-15, 2024-04-15) inside [2024-01-15, 2024-07-15) (182 days) = 91/364 = 0.25
        assertClose(new BigDecimal("0.75"), icma.yearFraction(
                LocalDate.of(2023, 7, 15),
                LocalDate.of(2024, 4, 15),
                LocalDate.of(2023, 7, 15),
                LocalDate.of(2024, 1, 15),
                CouponFrequency.SEMI_ANNUAL
        ));

        // Long first stub crossing Feb 29, 2024: [2023-11-15, 2024-07-15) anchored at [2024-01-15, 2024-07-15)
        // Period 1: [2023-11-15, 2024-01-15) in [2023-07-15, 2024-01-15) -> 61/368
        // Period 2: [2024-01-15, 2024-07-15) -> 182/364 = 0.5
        assertClose(fraction(61, 368).add(new BigDecimal("0.5"), PrecisionPolicy.INTERNAL_MC), icma.yearFraction(
                LocalDate.of(2023, 11, 15),
                LocalDate.of(2024, 7, 15),
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2024, 7, 15),
                CouponFrequency.SEMI_ANNUAL
        ));
    }

    @Test
    void actualActualIcmaSupportsMonthlyQuarterlySemiannualAnnualAndPreventsFebDateDrift() {
        DayCountCalculator icma = DayCountCalculators.forConvention(DayCountConvention.ACT_ACT_ICMA);

        // Monthly regular period: [2024-02-01, 2024-03-01) -> 1/12
        assertClose(fraction(1, 12), icma.yearFraction(
                LocalDate.of(2024, 2, 1),
                LocalDate.of(2024, 3, 1),
                LocalDate.of(2024, 2, 1),
                LocalDate.of(2024, 3, 1),
                CouponFrequency.MONTHLY
        ));

        // Monthly non-EOM 30th-day long stub crossing Feb 29, 2024 without drifting to 29th in March:
        // [2024-01-30, 2024-03-30) anchored at [2024-01-30, 2024-02-29) -> Period 1 (1/12) + Period 2 [2024-02-29, 2024-03-30) (30 days / (12 * 30 days) = 1/12) = 1/6
        assertClose(fraction(1, 6), icma.yearFraction(
                LocalDate.of(2024, 1, 30),
                LocalDate.of(2024, 3, 30),
                LocalDate.of(2024, 1, 30),
                LocalDate.of(2024, 2, 29),
                CouponFrequency.MONTHLY
        ));

        // Quarterly regular period: [2024-01-15, 2024-04-15) -> 1/4 = 0.25
        assertClose(new BigDecimal("0.25"), icma.yearFraction(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2024, 4, 15),
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2024, 4, 15),
                CouponFrequency.QUARTERLY
        ));

        // Annual regular leap period: [2024-01-15, 2025-01-15) -> 366/366 = 1.0
        assertEquals(0, BigDecimal.ONE.compareTo(icma.yearFraction(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2025, 1, 15),
                CouponFrequency.ANNUAL
        )));

        // Annual short stub inside leap period: [2024-01-15, 2024-07-15) = 182 / (1 * 366)
        assertClose(fraction(182, 366), icma.yearFraction(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2024, 7, 15),
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2025, 1, 15),
                CouponFrequency.ANNUAL
        ));
    }

    @Test
    void thirty360UsAndThirtyE360HandleMonthEndAndFebruaryCasesDistinctly() {
        DayCountCalculator us = DayCountCalculators.forConvention(DayCountConvention.THIRTY_360_US);
        DayCountCalculator euro = DayCountCalculators.forConvention(DayCountConvention.THIRTY_E_360);

        // Case 1: D1 < 30, D2 == 31 (2025-01-15 to 2025-01-31)
        // US keeps D2 = 31 -> 16/360; Euro forces D2 = 30 -> 15/360
        LocalDate jan15 = LocalDate.of(2025, 1, 15);
        LocalDate jan31 = LocalDate.of(2025, 1, 31);
        assertClose(fraction(16, 360), us.yearFraction(jan15, jan31));
        assertClose(fraction(15, 360), euro.yearFraction(jan15, jan31));

        // Case 2: Jan 31 to Mar 31 -> both treat as D1=30, D2=30 -> 60/360
        LocalDate mar31 = LocalDate.of(2025, 3, 31);
        assertClose(fraction(60, 360), us.yearFraction(jan31, mar31));
        assertClose(fraction(60, 360), euro.yearFraction(jan31, mar31));

        // Case 3: Leap Feb 29 -> Non-leap Feb 28 (2024-02-29 to 2025-02-28)
        // US Feb EOM rule sets both D1=30 and D2=30 -> 360/360 = 1
        // Euro keeps D1=29, D2=28 -> 359/360
        LocalDate feb29 = LocalDate.of(2024, 2, 29);
        LocalDate feb28NextYear = LocalDate.of(2025, 2, 28);
        assertEquals(0, BigDecimal.ONE.compareTo(us.yearFraction(feb29, feb28NextYear)));
        assertClose(fraction(359, 360), euro.yearFraction(feb29, feb28NextYear));

        // Case 4: Feb 29 -> Mar 31 (2024-02-29 to 2024-03-31)
        // US sets D1=30, then D2=31 -> 30 because D1>=30 -> 30/360 = 1/12
        // Euro keeps D1=29, sets D2=30 -> 31/360
        LocalDate mar31Leap = LocalDate.of(2024, 3, 31);
        assertClose(fraction(30, 360), us.yearFraction(feb29, mar31Leap));
        assertClose(fraction(31, 360), euro.yearFraction(feb29, mar31Leap));

        // Case 5: Jan 31 -> Feb 28 (non-leap 2025-01-31 to 2025-02-28)
        // US: D1=31->30, D2=28 (start is not Feb) -> 28/360
        // Euro: D1=31->30, D2=28 -> 28/360
        LocalDate feb28 = LocalDate.of(2025, 2, 28);
        assertClose(fraction(28, 360), us.yearFraction(jan31, feb28));
        assertClose(fraction(28, 360), euro.yearFraction(jan31, feb28));

        // Case 6: Feb 28 -> Mar 31 (non-leap 2025-02-28 to 2025-03-31)
        // US: D1=28 (last day of Feb) -> 30, then D2=31 -> 30 (since D1>=30) -> 30/360
        // Euro: D1=28, D2=31 -> 30 -> 32/360
        assertClose(fraction(30, 360), us.yearFraction(feb28, mar31));
        assertClose(fraction(32, 360), euro.yearFraction(feb28, mar31));

        // Case 7: Feb 29 -> Aug 31 (leap 2024-02-29 to 2024-08-31)
        // US: D1=29 (last day of Feb) -> 30, D2=31 -> 30 -> 180/360 = 0.5
        // Euro: D1=29, D2=31 -> 30 -> 181/360
        LocalDate aug31Leap = LocalDate.of(2024, 8, 31);
        assertClose(new BigDecimal("0.5"), us.yearFraction(feb29, aug31Leap));
        assertClose(fraction(181, 360), euro.yearFraction(feb29, aug31Leap));

        // Case 8: Aug 30 -> Sep 30 (2025-08-30 to 2025-09-30) -> both 30/360
        LocalDate aug30 = LocalDate.of(2025, 8, 30);
        LocalDate sep30 = LocalDate.of(2025, 9, 30);
        assertClose(fraction(30, 360), us.yearFraction(aug30, sep30));
        assertClose(fraction(30, 360), euro.yearFraction(aug30, sep30));

        // Case 9: Jan 15 -> Feb 28 (2025-01-15 to 2025-02-28) -> both 43/360
        assertClose(fraction(43, 360), us.yearFraction(jan15, feb28));
        assertClose(fraction(43, 360), euro.yearFraction(jan15, feb28));

        // Case 10: Feb 28 (2023 non-leap) -> Feb 29 (2024 leap)
        // US: both last day of Feb -> D1=30, D2=30 -> 360/360 = 1.0
        // Euro: D1=28, D2=29 -> 361/360
        LocalDate feb28_2023 = LocalDate.of(2023, 2, 28);
        assertEquals(0, BigDecimal.ONE.compareTo(us.yearFraction(feb28_2023, feb29)));
        assertClose(fraction(361, 360), euro.yearFraction(feb28_2023, feb29));
    }
}
