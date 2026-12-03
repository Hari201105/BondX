package com.bondx.domain.schedule;

import com.bondx.domain.calendar.DayCountCalculator;
import com.bondx.domain.calendar.DayCountCalculators;
import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CashFlow;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.validation.BondInputValidator;
import com.bondx.domain.validation.BondValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Generates deterministic coupon and principal cash-flow schedules from {@link BondSpec}.
 *
 * <p>Supports {@code ANNUAL}, {@code SEMI_ANNUAL}, {@code QUARTERLY}, {@code MONTHLY}, and
 * {@code ZERO_COUPON} instruments, including end-of-month rolling and short/long first and last
 * stub periods. Regular coupons pay {@code faceValue * couponRate / paymentsPerYear}; irregular
 * stub periods pay {@code faceValue * couponRate * DCF(accrualStart, accrualEnd, refStart, refEnd, f)}.
 */
public final class CashFlowScheduleGenerator {

    private CashFlowScheduleGenerator() {
    }

    /**
     * Generates the full chronological cash-flow schedule from {@code datedDate} to {@code maturityDate}.
     */
    public static List<CashFlow> generate(BondSpec spec) {
        BondInputValidator.validateBondSpec(spec);

        if (spec.couponFrequency().isZeroCoupon()) {
            return generateZeroCouponSchedule(spec);
        }
        return generateCouponSchedule(spec);
    }

    /**
     * Generates only the strictly future cash flows ({@code paymentDate > settlementDate}).
     */
    public static List<CashFlow> futureCashFlows(BondSpec spec, LocalDate settlementDate) {
        BondInputValidator.validateSettlementDate(spec, settlementDate);
        return generate(spec).stream()
                .filter(cf -> cf.paymentDate().isAfter(settlementDate))
                .toList();
    }

    private static List<CashFlow> generateZeroCouponSchedule(BondSpec spec) {
        LocalDate datedDate = spec.effectiveDatedDate();
        LocalDate maturityDate = spec.maturityDate();
        CashFlow redemption = CashFlow.of(
                1,
                datedDate,
                maturityDate,
                maturityDate,
                datedDate,
                maturityDate,
                BigDecimal.ZERO,
                spec.faceValue(),
                false
        );
        return List.of(redemption);
    }

    private static List<CashFlow> generateCouponSchedule(BondSpec spec) {
        LocalDate datedDate = spec.effectiveDatedDate();
        LocalDate maturityDate = spec.maturityDate();
        CouponFrequency freq = spec.couponFrequency();
        int months = freq.monthsPerPeriod();
        boolean eom = spec.endOfMonth();

        LocalDate explicitFirst = spec.firstCouponDate();
        LocalDate explicitPenultimate = spec.penultimateCouponDate();

        List<PeriodSpec> periods = buildPeriods(datedDate, maturityDate, explicitFirst, explicitPenultimate, months, eom);

        DayCountCalculator dayCount = DayCountCalculators.forConvention(spec.dayCountConvention());
        BigDecimal regularCoupon = BigDecimalMathSupport.divide(
                spec.faceValue().multiply(spec.couponRate(), PrecisionPolicy.INTERNAL_MC),
                BigDecimal.valueOf(freq.paymentsPerYear())
        );

        List<CashFlow> cashFlows = new ArrayList<>(periods.size());
        for (int i = 0; i < periods.size(); i++) {
            PeriodSpec p = periods.get(i);
            BigDecimal couponAmount;
            if (!p.stub()) {
                couponAmount = regularCoupon;
            } else {
                BigDecimal stubDcf = dayCount.yearFraction(
                        p.accrualStart(),
                        p.accrualEnd(),
                        p.refStart(),
                        p.refEnd(),
                        freq
                );
                couponAmount = spec.faceValue()
                        .multiply(spec.couponRate(), PrecisionPolicy.INTERNAL_MC)
                        .multiply(stubDcf, PrecisionPolicy.INTERNAL_MC);
            }

            boolean isMaturity = (i == periods.size() - 1);
            BigDecimal principalAmount = isMaturity ? spec.faceValue() : BigDecimal.ZERO;

            cashFlows.add(CashFlow.of(
                    i + 1,
                    p.accrualStart(),
                    p.accrualEnd(),
                    p.accrualEnd(),
                    p.refStart(),
                    p.refEnd(),
                    couponAmount,
                    principalAmount,
                    p.stub()
            ));
        }

        return Collections.unmodifiableList(cashFlows);
    }

    private static List<PeriodSpec> buildPeriods(
            LocalDate datedDate,
            LocalDate maturityDate,
            LocalDate explicitFirst,
            LocalDate explicitPenultimate,
            int months,
            boolean eom
    ) {
        List<PeriodSpec> periods = new ArrayList<>();

        // Single-period bond where firstCouponDate == maturityDate
        if (explicitFirst != null && explicitFirst.equals(maturityDate)) {
            if (explicitPenultimate != null) {
                throw new BondValidationException(
                        "penultimateCouponDate cannot be set when firstCouponDate equals maturityDate");
            }
            LocalDate notionalPrev = stepMonths(maturityDate, -months, eom);
            boolean stub = !datedDate.equals(notionalPrev);
            periods.add(new PeriodSpec(datedDate, maturityDate, notionalPrev, maturityDate, stub));
            return periods;
        }

        // Two-stub bond with zero regular interior periods (firstCouponDate == penultimateCouponDate)
        if (explicitFirst != null && explicitFirst.equals(explicitPenultimate)) {
            LocalDate notionalPrev = stepMonths(explicitFirst, -months, eom);
            boolean firstStub = !datedDate.equals(notionalPrev);
            periods.add(new PeriodSpec(datedDate, explicitFirst, notionalPrev, explicitFirst, firstStub));

            LocalDate notionalNext = stepMonths(explicitPenultimate, months, eom);
            boolean lastStub = !maturityDate.equals(notionalNext);
            periods.add(new PeriodSpec(explicitPenultimate, maturityDate, explicitPenultimate, notionalNext, lastStub));
            return periods;
        }

        LocalDate gridEndAnchor = explicitPenultimate != null ? explicitPenultimate : maturityDate;
        LocalDate gridStartTarget = explicitFirst != null ? explicitFirst : datedDate;

        // Walk backward from gridEndAnchor to collect regular coupon dates strictly inside (gridStartTarget, gridEndAnchor]
        List<LocalDate> backwardDates = new ArrayList<>();
        backwardDates.add(gridEndAnchor);

        int step = 1;
        LocalDate candidate = stepMonths(gridEndAnchor, -1L * months, eom);
        while (candidate.isAfter(gridStartTarget)) {
            backwardDates.add(candidate);
            step++;
            candidate = stepMonths(gridEndAnchor, -1L * step * months, eom);
        }

        if (explicitFirst != null && !candidate.equals(explicitFirst)) {
            throw new BondValidationException(
                    "firstCouponDate (" + explicitFirst + ") does not align with regular schedule from "
                            + gridEndAnchor + "; specify penultimateCouponDate if both front and back stubs exist");
        }

        // Handle first period: either [datedDate, explicitFirst] or [datedDate, last backward date]
        if (explicitFirst != null) {
            LocalDate notionalPrev = stepMonths(explicitFirst, -months, eom);
            boolean firstStub = !datedDate.equals(notionalPrev);
            periods.add(new PeriodSpec(datedDate, explicitFirst, notionalPrev, explicitFirst, firstStub));

            // Add regular periods from explicitFirst up to gridEndAnchor
            for (int i = backwardDates.size() - 1; i >= 0; i--) {
                LocalDate periodStart = (i == backwardDates.size() - 1) ? explicitFirst : backwardDates.get(i + 1);
                LocalDate periodEnd = backwardDates.get(i);
                periods.add(new PeriodSpec(periodStart, periodEnd, periodStart, periodEnd, false));
            }
        } else {
            // candidate <= datedDate
            boolean firstStub = !candidate.equals(datedDate);
            LocalDate firstEnd = backwardDates.get(backwardDates.size() - 1);
            periods.add(new PeriodSpec(datedDate, firstEnd, candidate, firstEnd, firstStub));

            for (int i = backwardDates.size() - 2; i >= 0; i--) {
                LocalDate periodStart = backwardDates.get(i + 1);
                LocalDate periodEnd = backwardDates.get(i);
                periods.add(new PeriodSpec(periodStart, periodEnd, periodStart, periodEnd, false));
            }
        }

        // Handle explicit back stub [penultimateCouponDate, maturityDate]
        if (explicitPenultimate != null) {
            LocalDate notionalNext = stepMonths(explicitPenultimate, months, eom);
            boolean lastStub = !maturityDate.equals(notionalNext);
            periods.add(new PeriodSpec(explicitPenultimate, maturityDate, explicitPenultimate, notionalNext, lastStub));
        }

        return periods;
    }

    private static LocalDate stepMonths(LocalDate anchor, long months, boolean eom) {
        LocalDate shifted = anchor.plusMonths(months);
        if (eom) {
            return shifted.withDayOfMonth(shifted.lengthOfMonth());
        }
        return shifted;
    }

    private record PeriodSpec(
            LocalDate accrualStart,
            LocalDate accrualEnd,
            LocalDate refStart,
            LocalDate refEnd,
            boolean stub
    ) {
    }
}
