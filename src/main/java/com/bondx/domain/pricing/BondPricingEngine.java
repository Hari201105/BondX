package com.bondx.domain.pricing;

import com.bondx.domain.calendar.DayCountCalculator;
import com.bondx.domain.calendar.DayCountCalculators;
import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CashFlow;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.PriceType;
import com.bondx.domain.schedule.CashFlowScheduleGenerator;
import com.bondx.domain.validation.BondInputValidator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * High-precision discounted cash-flow bond pricing engine and Clean/Dirty price converter.
 *
 * <p>Pricing convention:
 * <ul>
 *   <li>Only strictly future cash flows ({@code paymentDate > settlementDate}) are included.</li>
 *   <li>Annualized yield {@code y} is compounded at {@link BondSpec#effectiveCompoundingFrequency()}
 *       ({@code f} payments/year, periodic rate {@code y / f}).</li>
 *   <li>Time exponents {@code t_i} are measured in compounding periods from {@code settlementDate},
 *       using the bond's day-count convention for fractional/stub periods.</li>
 *   <li>{@code Dirty Price = Clean Price + Accrued Interest}.</li>
 * </ul>
 */
public final class BondPricingEngine {

    private BondPricingEngine() {
    }

    /**
     * Prices {@code spec} as of {@code settlementDate} at {@code annualYield}.
     */
    public static BondPriceQuote price(BondSpec spec, LocalDate settlementDate, BigDecimal annualYield) {
        BondInputValidator.validateSettlementDate(spec, settlementDate);
        BondInputValidator.validateYield(spec, annualYield);

        List<CashFlow> fullSchedule = CashFlowScheduleGenerator.generate(spec);
        List<CashFlow> futureFlows = fullSchedule.stream()
                .filter(cf -> cf.paymentDate().isAfter(settlementDate))
                .toList();

        BigDecimal rawAccrued = AccruedInterestCalculator.calculate(spec, fullSchedule, settlementDate);
        BigDecimal rawDirty = dirtyPriceRaw(spec, futureFlows, settlementDate, annualYield);
        BigDecimal rawClean = rawDirty.subtract(rawAccrued, PrecisionPolicy.INTERNAL_MC);

        BigDecimal roundedDirty = PrecisionPolicy.roundPrice(rawDirty);
        BigDecimal roundedAccrued = PrecisionPolicy.roundPrice(rawAccrued);
        // Derive clean from rounded dirty - rounded accrued so Dirty == Clean + Accrued holds exactly at PRICE_SCALE
        BigDecimal roundedClean = roundedDirty.subtract(roundedAccrued);

        return new BondPriceQuote(
                spec.bondId(),
                settlementDate,
                PrecisionPolicy.roundYield(annualYield),
                roundedDirty,
                roundedClean,
                roundedAccrued,
                rawDirty,
                rawClean,
                rawAccrued,
                futureFlows.size()
        );
    }

    /**
     * Computes full-precision Dirty Price from pre-filtered future cash flows ({@code paymentDate > settlementDate}).
     */
    public static BigDecimal dirtyPriceRaw(
            BondSpec spec,
            List<CashFlow> futureFlows,
            LocalDate settlementDate,
            BigDecimal annualYield
    ) {
        BondInputValidator.validateSettlementDate(spec, settlementDate);
        BondInputValidator.validateYield(spec, annualYield);
        Objects.requireNonNull(futureFlows, "futureFlows must not be null");

        List<BigDecimal> exponents = periodExponents(spec, futureFlows, settlementDate);
        return dirtyPriceFromExponents(annualYield, spec.effectiveCompoundingFrequency(), futureFlows, exponents);
    }

    /**
     * Computes full-precision Dirty Price from pre-computed cash flows and period exponents.
     */
    public static BigDecimal dirtyPriceFromExponents(
            BigDecimal annualYield,
            CouponFrequency compFreq,
            List<CashFlow> futureFlows,
            List<BigDecimal> exponents
    ) {
        return dirtyPriceAndDerivative(annualYield, compFreq, futureFlows, exponents).dirtyPrice();
    }

    /**
     * Computes both Dirty Price {@code P(y)} and its first derivative {@code dP/dy} with respect to
     * annualized yield {@code y} using consistent period exponents {@code t_i}.
     *
     * <p>For {@code P(y) = sum(CF_i * (1 + y/f)^(-t_i))}, the derivative is:
     * {@code dP/dy = -(1 / (f * (1 + y/f))) * sum(t_i * PV(CF_i))}.
     */
    public static PriceAndDerivative dirtyPriceAndDerivative(
            BigDecimal annualYield,
            CouponFrequency compFreq,
            List<CashFlow> futureFlows,
            List<BigDecimal> exponents
    ) {
        Objects.requireNonNull(annualYield, "annualYield must not be null");
        Objects.requireNonNull(compFreq, "compFreq must not be null");
        Objects.requireNonNull(futureFlows, "futureFlows must not be null");
        Objects.requireNonNull(exponents, "exponents must not be null");

        BigDecimal freq = BigDecimal.valueOf(compFreq.paymentsPerYear());
        BigDecimal periodicRate = BigDecimalMathSupport.divide(annualYield, freq);
        BigDecimal compoundingBase = BigDecimal.ONE.add(periodicRate, PrecisionPolicy.INTERNAL_MC);
        if (compoundingBase.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Compounding base (1 + y/f) must be strictly positive, got: " + compoundingBase);
        }

        BigDecimal pvSum = BigDecimal.ZERO;
        BigDecimal weightedPvSum = BigDecimal.ZERO;

        for (int i = 0; i < futureFlows.size(); i++) {
            CashFlow cf = futureFlows.get(i);
            BigDecimal t = exponents.get(i);
            BigDecimal df = BigDecimalMathSupport.discountFactor(periodicRate, t);
            BigDecimal pv = cf.totalAmount().multiply(df, PrecisionPolicy.INTERNAL_MC);

            pvSum = pvSum.add(pv, PrecisionPolicy.INTERNAL_MC);
            weightedPvSum = weightedPvSum.add(t.multiply(pv, PrecisionPolicy.INTERNAL_MC), PrecisionPolicy.INTERNAL_MC);
        }

        BigDecimal denom = freq.multiply(compoundingBase, PrecisionPolicy.INTERNAL_MC);
        BigDecimal derivative = BigDecimalMathSupport.divide(weightedPvSum, denom).negate();
        return new PriceAndDerivative(pvSum, derivative);
    }

    /** Full-precision Dirty Price and first derivative {@code dP/dy}. */
    public record PriceAndDerivative(BigDecimal dirtyPrice, BigDecimal derivative) {
    }

    /**
     * Computes discounting time exponents {@code t_i} (in compounding periods from {@code settlementDate})
     * for each future cash flow, ensuring consistent conventions across Pricing, YTM, Duration, and Convexity.
     */
    public static List<BigDecimal> periodExponents(
            BondSpec spec,
            List<CashFlow> futureFlows,
            LocalDate settlementDate
    ) {
        Objects.requireNonNull(futureFlows, "futureFlows must not be null");
        if (futureFlows.isEmpty()) {
            return List.of();
        }

        DayCountCalculator dayCount = DayCountCalculators.forConvention(spec.dayCountConvention());
        CouponFrequency compFreq = spec.effectiveCompoundingFrequency();

        if (spec.couponFrequency().isZeroCoupon()) {
            LocalDate maturity = spec.maturityDate();
            LocalDate notionalRefStart = maturity.minusMonths(compFreq.monthsPerPeriod());
            if (spec.endOfMonth()) {
                notionalRefStart = notionalRefStart.withDayOfMonth(notionalRefStart.lengthOfMonth());
            }
            BigDecimal dcfToMaturity = dayCount.yearFraction(
                    settlementDate,
                    maturity,
                    notionalRefStart,
                    maturity,
                    compFreq
            );
            BigDecimal periods = BigDecimal.valueOf(compFreq.paymentsPerYear())
                    .multiply(dcfToMaturity, PrecisionPolicy.INTERNAL_MC);
            return List.of(periods);
        }

        List<BigDecimal> exponents = new ArrayList<>(futureFlows.size());
        CashFlow first = futureFlows.get(0);

        BigDecimal t0;
        if (settlementDate.equals(first.accrualStartDate()) && !first.stubPeriod()) {
            t0 = BigDecimal.ONE;
        } else {
            BigDecimal dcfRef0 = dayCount.yearFraction(
                    first.referenceStartDate(),
                    first.referenceEndDate(),
                    first.referenceStartDate(),
                    first.referenceEndDate(),
                    compFreq
            );
            BigDecimal dcfRemain = dayCount.yearFraction(
                    settlementDate,
                    first.accrualEndDate(),
                    first.referenceStartDate(),
                    first.referenceEndDate(),
                    compFreq
            );
            t0 = BigDecimalMathSupport.divide(dcfRemain, dcfRef0);
        }
        exponents.add(t0);

        BigDecimal running = t0;
        for (int i = 1; i < futureFlows.size(); i++) {
            CashFlow cf = futureFlows.get(i);
            BigDecimal step;
            if (!cf.stubPeriod()) {
                step = BigDecimal.ONE;
            } else {
                BigDecimal dcfStub = dayCount.yearFraction(
                        cf.accrualStartDate(),
                        cf.accrualEndDate(),
                        cf.referenceStartDate(),
                        cf.referenceEndDate(),
                        compFreq
                );
                BigDecimal dcfRefI = dayCount.yearFraction(
                        cf.referenceStartDate(),
                        cf.referenceEndDate(),
                        cf.referenceStartDate(),
                        cf.referenceEndDate(),
                        compFreq
                );
                step = BigDecimalMathSupport.divide(dcfStub, dcfRefI);
            }
            running = running.add(step, PrecisionPolicy.INTERNAL_MC);
            exponents.add(running);
        }

        return Collections.unmodifiableList(exponents);
    }

    /** Converts a Dirty Price to Clean Price: {@code Clean = Dirty - Accrued}. */
    public static BigDecimal toCleanPrice(BigDecimal dirtyPrice, BigDecimal accruedInterest) {
        Objects.requireNonNull(dirtyPrice, "dirtyPrice must not be null");
        Objects.requireNonNull(accruedInterest, "accruedInterest must not be null");
        return dirtyPrice.subtract(accruedInterest, PrecisionPolicy.INTERNAL_MC);
    }

    /** Converts a Clean Price to Dirty Price: {@code Dirty = Clean + Accrued}. */
    public static BigDecimal toDirtyPrice(BigDecimal cleanPrice, BigDecimal accruedInterest) {
        Objects.requireNonNull(cleanPrice, "cleanPrice must not be null");
        Objects.requireNonNull(accruedInterest, "accruedInterest must not be null");
        return cleanPrice.add(accruedInterest, PrecisionPolicy.INTERNAL_MC);
    }

    /** Converts a price between {@link PriceType#CLEAN} and {@link PriceType#DIRTY}. */
    public static BigDecimal convertPrice(
            BigDecimal price,
            PriceType fromType,
            PriceType toType,
            BigDecimal accruedInterest
    ) {
        Objects.requireNonNull(price, "price must not be null");
        Objects.requireNonNull(fromType, "fromType must not be null");
        Objects.requireNonNull(toType, "toType must not be null");
        Objects.requireNonNull(accruedInterest, "accruedInterest must not be null");

        if (fromType == toType) {
            return price;
        }
        return fromType == PriceType.CLEAN
                ? toDirtyPrice(price, accruedInterest)
                : toCleanPrice(price, accruedInterest);
    }
}
