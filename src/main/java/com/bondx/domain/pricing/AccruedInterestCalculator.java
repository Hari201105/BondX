package com.bondx.domain.pricing;

import com.bondx.domain.calendar.DayCountCalculator;
import com.bondx.domain.calendar.DayCountCalculators;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CashFlow;
import com.bondx.domain.schedule.CashFlowScheduleGenerator;
import com.bondx.domain.validation.BondInputValidator;
import com.bondx.domain.validation.BondValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Calculates accrued interest from the active coupon period start date to {@code settlementDate}
 * using the bond's configured {@link com.bondx.domain.model.DayCountConvention}.
 */
public final class AccruedInterestCalculator {

    private AccruedInterestCalculator() {
    }

    /**
     * Computes full-precision accrued interest ({@link PrecisionPolicy#INTERNAL_MC}) for {@code spec}
     * settled on {@code settlementDate}.
     */
    public static BigDecimal calculate(BondSpec spec, LocalDate settlementDate) {
        BondInputValidator.validateSettlementDate(spec, settlementDate);
        if (spec.couponFrequency().isZeroCoupon()) {
            return BigDecimal.ZERO;
        }
        List<CashFlow> schedule = CashFlowScheduleGenerator.generate(spec);
        return calculate(spec, schedule, settlementDate);
    }

    /**
     * Computes full-precision accrued interest using a pre-generated schedule.
     */
    public static BigDecimal calculate(BondSpec spec, List<CashFlow> schedule, LocalDate settlementDate) {
        BondInputValidator.validateSettlementDate(spec, settlementDate);
        if (spec.couponFrequency().isZeroCoupon()) {
            return BigDecimal.ZERO;
        }

        CashFlow currentPeriod = schedule.stream()
                .filter(cf -> cf.paymentDate().isAfter(settlementDate))
                .findFirst()
                .orElseThrow(() -> new BondValidationException(
                        "No future cash flow found after settlementDate: " + settlementDate));

        // Settlement on datedDate or on a coupon date carries zero accrued interest
        if (settlementDate.equals(currentPeriod.accrualStartDate())) {
            return BigDecimal.ZERO;
        }

        DayCountCalculator dayCount = DayCountCalculators.forConvention(spec.dayCountConvention());
        BigDecimal dcf = dayCount.yearFraction(
                currentPeriod.accrualStartDate(),
                settlementDate,
                currentPeriod.referenceStartDate(),
                currentPeriod.referenceEndDate(),
                spec.couponFrequency()
        );

        return spec.faceValue()
                .multiply(spec.couponRate(), PrecisionPolicy.INTERNAL_MC)
                .multiply(dcf, PrecisionPolicy.INTERNAL_MC);
    }
}
