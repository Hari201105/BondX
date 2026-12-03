package com.bondx.domain.pricing;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CashFlow;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.RiskMetrics;
import com.bondx.domain.schedule.CashFlowScheduleGenerator;
import com.bondx.domain.validation.BondInputValidator;
import com.bondx.domain.validation.BondValidationException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.List;

/**
 * Calculates analytical bond risk sensitivities (Macaulay Duration, Modified Duration, DV01,
 * and Convexity) consistently with {@link BondPricingEngine} discounting conventions.
 *
 * <p>Let {@code k_i} denote the settlement-relative exponent in compounding periods returned by
 * {@link BondPricingEngine#periodExponents}, and {@code T_i = k_i / f} the corresponding time in
 * years for compounding frequency {@code f}. With {@code PV_i = CF_i / (1 + y/f)^{k_i}} and
 * {@code P_dirty = sum(PV_i)}:
 * <ul>
 *   <li>{@code D_Mac = sum(T_i * PV_i) / P_dirty} (years)</li>
 *   <li>{@code D_Mod = D_Mac / (1 + y/f)} (years)</li>
 *   <li>{@code DV01 = P_dirty * D_Mod * 0.0001} (positive estimated price loss for +1 bp yield rise)</li>
 *   <li>{@code Convexity = (1 / P_dirty) * sum(CF_i * T_i * (T_i + 1/f) / (1 + y/f)^{k_i + 2})} (years^2)</li>
 * </ul>
 */
public final class RiskMetricsCalculator {

    private static final BigDecimal BASIS_POINT = new BigDecimal("0.0001");

    private RiskMetricsCalculator() {
    }

    /**
     * Computes analytical risk metrics for {@code spec} settled on {@code settlementDate} at
     * {@code annualYield}.
     */
    public static RiskMetrics calculate(BondSpec spec, LocalDate settlementDate, BigDecimal annualYield) {
        BondInputValidator.validateSettlementDate(spec, settlementDate);
        BondInputValidator.validateYield(spec, annualYield);

        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        List<CashFlow> futureFlows = CashFlowScheduleGenerator.futureCashFlows(spec, settlementDate);
        if (futureFlows.isEmpty()) {
            throw new BondValidationException("No future cash flows remain after settlementDate: " + settlementDate);
        }

        List<BigDecimal> periodExponents = BondPricingEngine.periodExponents(spec, futureFlows, settlementDate);
        CouponFrequency compFreq = spec.effectiveCompoundingFrequency();
        BigDecimal freq = BigDecimal.valueOf(compFreq.paymentsPerYear());
        BigDecimal periodicRate = BigDecimalMathSupport.divide(annualYield, freq);
        BigDecimal compoundingBase = BigDecimal.ONE.add(periodicRate, mc);
        if (compoundingBase.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BondValidationException(
                    "Compounding factor (1 + y/f) must be strictly positive, got: " + compoundingBase);
        }

        BigDecimal oneOverFreq = BigDecimalMathSupport.divide(BigDecimal.ONE, freq);
        BigDecimal compoundingBaseSquared = compoundingBase.multiply(compoundingBase, mc);

        BigDecimal rawDirtyPrice = BigDecimal.ZERO;
        BigDecimal macWeightedSum = BigDecimal.ZERO;
        BigDecimal convexityWeightedSum = BigDecimal.ZERO;

        for (int i = 0; i < futureFlows.size(); i++) {
            CashFlow cf = futureFlows.get(i);
            BigDecimal k = periodExponents.get(i);
            BigDecimal tYears = BigDecimalMathSupport.divide(k, freq);

            BigDecimal df = BigDecimalMathSupport.discountFactor(periodicRate, k);
            BigDecimal pv = cf.totalAmount().multiply(df, mc);

            rawDirtyPrice = rawDirtyPrice.add(pv, mc);
            macWeightedSum = macWeightedSum.add(tYears.multiply(pv, mc), mc);

            BigDecimal tPlusStep = tYears.add(oneOverFreq, mc);
            BigDecimal convWeight = tYears.multiply(tPlusStep, mc);
            convexityWeightedSum = convexityWeightedSum.add(pv.multiply(convWeight, mc), mc);
        }

        if (rawDirtyPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BondValidationException("Dirty price must be strictly positive to compute risk metrics");
        }

        BigDecimal rawMacDuration = BigDecimalMathSupport.divide(macWeightedSum, rawDirtyPrice);
        BigDecimal rawModDuration = BigDecimalMathSupport.divide(rawMacDuration, compoundingBase);
        BigDecimal rawDv01 = rawDirtyPrice
                .multiply(rawModDuration, mc)
                .multiply(BASIS_POINT, mc);
        BigDecimal convDenominator = rawDirtyPrice.multiply(compoundingBaseSquared, mc);
        BigDecimal rawConvexity = BigDecimalMathSupport.divide(convexityWeightedSum, convDenominator);

        return new RiskMetrics(
                spec.bondId(),
                settlementDate,
                PrecisionPolicy.roundYield(annualYield),
                PrecisionPolicy.roundPrice(rawDirtyPrice),
                PrecisionPolicy.roundRisk(rawMacDuration),
                PrecisionPolicy.roundRisk(rawModDuration),
                PrecisionPolicy.roundRisk(rawDv01),
                PrecisionPolicy.roundRisk(rawConvexity),
                rawDirtyPrice,
                rawMacDuration,
                rawModDuration,
                rawDv01,
                rawConvexity
        );
    }
}
