package com.bondx.domain.pricing;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.model.RiskMetrics;
import com.bondx.domain.validation.BondValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiskMetricsCalculatorTest {

    private static final BigDecimal ANALYTICAL_TOL = new BigDecimal("1E-12");
    private static final BigDecimal FD_DURATION_TOL = new BigDecimal("1E-10");
    private static final BigDecimal FD_CONVEXITY_TOL = new BigDecimal("1E-7");

    private static void assertClose(BigDecimal expected, BigDecimal actual, BigDecimal tol) {
        BigDecimal diff = expected.subtract(actual).abs();
        assertTrue(diff.compareTo(tol) <= 0,
                () -> "Expected " + expected + " but got " + actual + " (diff=" + diff + ")");
    }

    @Test
    void conventionalCouponBondMatchesIndependentTermByTermDerivation() {
        // 2-year 6% semi-annual on 100 face, 30/360 US, YTM = 8% (r = 0.04, 1+r = 1.04)
        // Flows: CF = [3, 3, 3, 103] at T = [0.5, 1.0, 1.5, 2.0] years (k = 1, 2, 3, 4 periods)
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2027, 1, 15);
        BondSpec bond = BondSpec.regular(
                "RISK-CONV", new BigDecimal("100"), new BigDecimal("0.06"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                issue, maturity, false);
        BigDecimal yield = new BigDecimal("0.08");

        RiskMetrics metrics = RiskMetricsCalculator.calculate(bond, issue, yield);

        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        BigDecimal base = new BigDecimal("1.04");
        BigDecimal[] cfs = {new BigDecimal("3"), new BigDecimal("3"), new BigDecimal("3"), new BigDecimal("103")};
        BigDecimal[] years = {new BigDecimal("0.5"), new BigDecimal("1.0"), new BigDecimal("1.5"), new BigDecimal("2.0")};

        BigDecimal p = BigDecimal.ZERO;
        BigDecimal macNum = BigDecimal.ZERO;
        BigDecimal convNum = BigDecimal.ZERO;
        BigDecimal half = new BigDecimal("0.5");

        for (int i = 0; i < 4; i++) {
            BigDecimal pv = BigDecimalMathSupport.divide(cfs[i], base.pow(i + 1, mc));
            p = p.add(pv, mc);
            macNum = macNum.add(years[i].multiply(pv, mc), mc);
            BigDecimal convDenom = base.pow(i + 3, mc);
            BigDecimal convTerm = BigDecimalMathSupport.divide(
                    cfs[i].multiply(years[i], mc).multiply(years[i].add(half, mc), mc),
                    convDenom);
            convNum = convNum.add(convTerm, mc);
        }

        BigDecimal expectedMac = BigDecimalMathSupport.divide(macNum, p);
        BigDecimal expectedMod = BigDecimalMathSupport.divide(expectedMac, base);
        BigDecimal expectedDv01 = p.multiply(expectedMod, mc).multiply(new BigDecimal("0.0001"), mc);
        BigDecimal expectedConv = BigDecimalMathSupport.divide(convNum, p);

        assertClose(p, metrics.rawDirtyPrice(), ANALYTICAL_TOL);
        assertClose(expectedMac, metrics.rawMacaulayDuration(), ANALYTICAL_TOL);
        assertClose(expectedMod, metrics.rawModifiedDuration(), ANALYTICAL_TOL);
        assertClose(expectedDv01, metrics.rawDv01(), ANALYTICAL_TOL);
        assertClose(expectedConv, metrics.rawConvexity(), ANALYTICAL_TOL);
    }

    @Test
    void zeroCouponBondMatchesExactClosedFormDurationAndConvexity() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2030, 1, 15); // 5 years
        BigDecimal yield = new BigDecimal("0.06");

        // Semi-annual zero-coupon convention (f = 2)
        BondSpec zeroSemi = new BondSpec(
                "ZERO-SEMI", new BigDecimal("1000"), BigDecimal.ZERO,
                CouponFrequency.ZERO_COUPON, DayCountConvention.THIRTY_360_US,
                issue, null, maturity, null, null, false, CouponFrequency.SEMI_ANNUAL);
        RiskMetrics semiMetrics = RiskMetricsCalculator.calculate(zeroSemi, issue, yield);

        BigDecimal t = new BigDecimal("5");
        BigDecimal baseSemi = new BigDecimal("1.03");
        BigDecimal expectedModSemi = BigDecimalMathSupport.divide(t, baseSemi);
        BigDecimal expectedConvSemi = BigDecimalMathSupport.divide(
                t.multiply(new BigDecimal("5.5"), PrecisionPolicy.INTERNAL_MC),
                baseSemi.pow(2, PrecisionPolicy.INTERNAL_MC));

        assertEquals(0, new BigDecimal("5.00000000").compareTo(semiMetrics.macaulayDuration()));
        assertClose(expectedModSemi, semiMetrics.rawModifiedDuration(), ANALYTICAL_TOL);
        assertClose(expectedConvSemi, semiMetrics.rawConvexity(), ANALYTICAL_TOL);

        // Annual zero-coupon convention (f = 1)
        BondSpec zeroAnnual = new BondSpec(
                "ZERO-ANN", new BigDecimal("1000"), BigDecimal.ZERO,
                CouponFrequency.ZERO_COUPON, DayCountConvention.THIRTY_360_US,
                issue, null, maturity, null, null, false, CouponFrequency.ANNUAL);
        RiskMetrics annMetrics = RiskMetricsCalculator.calculate(zeroAnnual, issue, yield);

        BigDecimal baseAnn = new BigDecimal("1.06");
        BigDecimal expectedModAnn = BigDecimalMathSupport.divide(t, baseAnn);
        BigDecimal expectedConvAnn = BigDecimalMathSupport.divide(
                t.multiply(new BigDecimal("6.0"), PrecisionPolicy.INTERNAL_MC),
                baseAnn.pow(2, PrecisionPolicy.INTERNAL_MC));

        assertEquals(0, new BigDecimal("5.00000000").compareTo(annMetrics.macaulayDuration()));
        assertClose(expectedModAnn, annMetrics.rawModifiedDuration(), ANALYTICAL_TOL);
        assertClose(expectedConvAnn, annMetrics.rawConvexity(), ANALYTICAL_TOL);
    }

    @Test
    void parBondMatchesClosedFormAnnuityModifiedDuration() {
        // Closed-form par bond Modified Duration: D_Mod = (1 / y) * (1 - (1 + y/f)^(-N))
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2028, 1, 15); // 3 years -> 6 semi-annual periods
        BigDecimal couponAndYield = new BigDecimal("0.05");

        BondSpec parBond = BondSpec.regular(
                "RISK-PAR", new BigDecimal("100"), couponAndYield,
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                issue, maturity, false);

        RiskMetrics metrics = RiskMetricsCalculator.calculate(parBond, issue, couponAndYield);

        BigDecimal base = new BigDecimal("1.025");
        BigDecimal factorNeg6 = BigDecimalMathSupport.pow(base, new BigDecimal("-6"));
        BigDecimal expectedMod = BigDecimalMathSupport.divide(
                BigDecimal.ONE.subtract(factorNeg6, PrecisionPolicy.INTERNAL_MC),
                couponAndYield);
        BigDecimal expectedMac = expectedMod.multiply(base, PrecisionPolicy.INTERNAL_MC);

        assertEquals(new BigDecimal("100.000000"), metrics.dirtyPrice());
        assertClose(expectedMac, metrics.rawMacaulayDuration(), ANALYTICAL_TOL);
        assertClose(expectedMod, metrics.rawModifiedDuration(), ANALYTICAL_TOL);
    }

    @Test
    void negativeYieldProducesModifiedDurationGreaterThanMacaulayAndMatchesFiniteDifference() {
        BondSpec bond = BondSpec.regular(
                "RISK-NEG", new BigDecimal("100"), new BigDecimal("0.02"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 1, 15), LocalDate.of(2029, 1, 15), false);
        BigDecimal negYield = new BigDecimal("-0.015"); // 1 + y/2 = 0.9925 < 1

        RiskMetrics metrics = RiskMetricsCalculator.calculate(
                bond, LocalDate.of(2025, 4, 15), negYield);

        assertTrue(metrics.rawMacaulayDuration().compareTo(BigDecimal.ZERO) > 0);
        // Since 1 + y/f < 1, Modified Duration > Macaulay Duration
        assertTrue(metrics.rawModifiedDuration().compareTo(metrics.rawMacaulayDuration()) > 0);
        assertTrue(metrics.rawDv01().compareTo(BigDecimal.ZERO) > 0);
        assertTrue(metrics.rawConvexity().compareTo(BigDecimal.ZERO) > 0);

        assertFiniteDifferenceConsistency(bond, LocalDate.of(2025, 4, 15), negYield, metrics);
    }

    @Test
    void stubPeriodSchedulesMatchFiniteDifferenceSensitivities() {
        // Short first stub settled mid-stub (ACT/ACT ICMA)
        BondSpec shortFirst = new BondSpec(
                "RISK-SF", new BigDecimal("100"), new BigDecimal("0.06"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                LocalDate.of(2025, 3, 1), null, LocalDate.of(2028, 7, 15),
                LocalDate.of(2025, 7, 15), null, false, null);
        LocalDate midStub = LocalDate.of(2025, 5, 1);
        BigDecimal yield = new BigDecimal("0.055");

        RiskMetrics sfMetrics = RiskMetricsCalculator.calculate(shortFirst, midStub, yield);
        assertFiniteDifferenceConsistency(shortFirst, midStub, yield, sfMetrics);

        // Long last stub (30/360 US)
        BondSpec longLast = new BondSpec(
                "RISK-LL", new BigDecimal("100"), new BigDecimal("0.04"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 1, 15), null, LocalDate.of(2027, 10, 15),
                null, LocalDate.of(2027, 1, 15), false, null);
        LocalDate settle = LocalDate.of(2026, 4, 15);
        RiskMetrics llMetrics = RiskMetricsCalculator.calculate(longLast, settle, yield);
        assertFiniteDifferenceConsistency(longLast, settle, yield, llMetrics);
    }

    @ParameterizedTest
    @EnumSource(CouponFrequency.class)
    void allSupportedCouponFrequenciesMatchFiniteDifferenceDurationConvexityAndDv01(CouponFrequency frequency) {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2028, 1, 15);
        LocalDate settlement = LocalDate.of(2025, 3, 10);
        BigDecimal coupon = frequency.isZeroCoupon() ? BigDecimal.ZERO : new BigDecimal("0.05");
        BigDecimal yield = new BigDecimal("0.0625");

        BondSpec spec = new BondSpec(
                "FREQ-" + frequency.name(),
                new BigDecimal("1000"),
                coupon,
                frequency,
                DayCountConvention.ACT_365F,
                issue,
                issue,
                maturity,
                null,
                null,
                false,
                frequency.isZeroCoupon() ? CouponFrequency.SEMI_ANNUAL : null
        );

        RiskMetrics metrics = RiskMetricsCalculator.calculate(spec, settlement, yield);
        assertFiniteDifferenceConsistency(spec, settlement, yield, metrics);
        assertDv01RepricingConsistency(spec, settlement, yield, metrics);
    }

    @Test
    void rejectsInvalidCompoundingAndHandlesMaturityBoundaryCases() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2028, 1, 15);
        BondSpec bond = BondSpec.regular(
                "RISK-EDGE", new BigDecimal("100"), new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_365F,
                issue, maturity, false);

        // Invalid compounding factors 1 + y/2 <= 0
        assertThrows(BondValidationException.class,
                () -> RiskMetricsCalculator.calculate(bond, issue, new BigDecimal("-2.0")));
        assertThrows(BondValidationException.class,
                () -> RiskMetricsCalculator.calculate(bond, issue, new BigDecimal("-2.5")));

        // Settlement on or after maturity rejected
        assertThrows(BondValidationException.class,
                () -> RiskMetricsCalculator.calculate(bond, maturity, new BigDecimal("0.05")));
        assertThrows(BondValidationException.class,
                () -> RiskMetricsCalculator.calculate(bond, maturity.plusDays(1), new BigDecimal("0.05")));

        // 1 day before maturity succeeds cleanly with tiny positive duration and positive convexity
        LocalDate oneDayBefore = maturity.minusDays(1);
        RiskMetrics oneDayMetrics = RiskMetricsCalculator.calculate(bond, oneDayBefore, new BigDecimal("0.05"));
        assertTrue(oneDayMetrics.rawMacaulayDuration().compareTo(BigDecimal.ZERO) > 0);
        assertTrue(oneDayMetrics.rawMacaulayDuration().compareTo(new BigDecimal("0.01")) < 0);
        assertTrue(oneDayMetrics.rawDv01().compareTo(BigDecimal.ZERO) > 0);
        assertTrue(oneDayMetrics.rawConvexity().compareTo(BigDecimal.ZERO) > 0);
        assertFiniteDifferenceConsistency(bond, oneDayBefore, new BigDecimal("0.05"), oneDayMetrics);
    }

    private static void assertFiniteDifferenceConsistency(
            BondSpec spec,
            LocalDate settlement,
            BigDecimal yield,
            RiskMetrics metrics
    ) {
        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        BigDecimal p0 = metrics.rawDirtyPrice();

        // Central finite difference for Modified Duration = -(P(y+h) - P(y-h)) / (2 * h * P(y))
        BigDecimal hDur = new BigDecimal("1E-7");
        BigDecimal pUpDur = BondPricingEngine.price(spec, settlement, yield.add(hDur, mc)).rawDirtyPrice();
        BigDecimal pDownDur = BondPricingEngine.price(spec, settlement, yield.subtract(hDur, mc)).rawDirtyPrice();
        BigDecimal fdModDuration = BigDecimalMathSupport.divide(
                pDownDur.subtract(pUpDur, mc),
                new BigDecimal("2").multiply(hDur, mc).multiply(p0, mc));
        assertClose(fdModDuration, metrics.rawModifiedDuration(), FD_DURATION_TOL);

        // Central finite difference for Convexity = (P(y+h) - 2*P(y) + P(y-h)) / (P(y) * h^2)
        BigDecimal hConv = new BigDecimal("1E-5");
        BigDecimal pUpConv = BondPricingEngine.price(spec, settlement, yield.add(hConv, mc)).rawDirtyPrice();
        BigDecimal pDownConv = BondPricingEngine.price(spec, settlement, yield.subtract(hConv, mc)).rawDirtyPrice();
        BigDecimal secondDiff = pUpConv.add(pDownConv, mc)
                .subtract(new BigDecimal("2").multiply(p0, mc), mc);
        BigDecimal fdConvexity = BigDecimalMathSupport.divide(
                secondDiff,
                p0.multiply(hConv.multiply(hConv, mc), mc));
        assertClose(fdConvexity, metrics.rawConvexity(), FD_CONVEXITY_TOL);
    }

    private static void assertDv01RepricingConsistency(
            BondSpec spec,
            LocalDate settlement,
            BigDecimal yield,
            RiskMetrics metrics
    ) {
        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        BigDecimal bp = new BigDecimal("0.0001");
        BigDecimal pUp1bp = BondPricingEngine.price(spec, settlement, yield.add(bp, mc)).rawDirtyPrice();
        BigDecimal pDown1bp = BondPricingEngine.price(spec, settlement, yield.subtract(bp, mc)).rawDirtyPrice();

        // Central 1bp approximation matches linear DV01 to O(bp^3)
        BigDecimal centralDv01 = BigDecimalMathSupport.divide(
                pDown1bp.subtract(pUp1bp, mc),
                new BigDecimal("2"));
        assertClose(centralDv01, metrics.rawDv01(), new BigDecimal("1E-6"));

        // Second-order Taylor check: P(y) - P(y + 1bp) = DV01 - 0.5 * P * Conv * (1bp)^2 + O(P * T^3 * bp^3)
        // On a 1000-face ~3-year bond, the cubic term (1/6) * |P'''| * (1E-4)^3 is ~4.7E-9; scale bound to 1E-11 * faceValue.
        BigDecimal p0 = metrics.rawDirtyPrice();
        BigDecimal actualDrop = p0.subtract(pUp1bp, mc);
        BigDecimal convexityAdjustment = new BigDecimal("0.5")
                .multiply(p0, mc)
                .multiply(metrics.rawConvexity(), mc)
                .multiply(bp.multiply(bp, mc), mc);
        BigDecimal taylorDrop = metrics.rawDv01().subtract(convexityAdjustment, mc);
        BigDecimal cubicBound = spec.faceValue().multiply(new BigDecimal("1E-11"), mc);
        assertClose(actualDrop, taylorDrop, cubicBound);
    }
}
