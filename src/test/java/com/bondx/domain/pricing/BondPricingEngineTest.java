package com.bondx.domain.pricing;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.model.PriceType;
import com.bondx.domain.validation.BondValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BondPricingEngineTest {

    private static final BigDecimal HIGH_TOLERANCE = new BigDecimal("1E-12");

    private static void assertClose(BigDecimal expected, BigDecimal actual, BigDecimal tol) {
        BigDecimal diff = expected.subtract(actual).abs();
        assertTrue(diff.compareTo(tol) <= 0,
                () -> "Expected " + expected + " but got " + actual + " (diff=" + diff + ")");
    }

    @ParameterizedTest
    @EnumSource(DayCountConvention.class)
    void couponDateParBondPricesExactlyAtFaceValueAcrossAllConventions(DayCountConvention convention) {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2028, 1, 15);
        BondSpec parBond = BondSpec.regular(
                "PAR-" + convention.name(),
                new BigDecimal("100"),
                new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL,
                convention,
                issue,
                maturity,
                false
        );

        // Settle on coupon date 2025-07-15 -> 5 remaining coupons, AI == 0, Clean == Dirty == 100
        BondPriceQuote quote = BondPricingEngine.price(
                parBond, LocalDate.of(2025, 7, 15), new BigDecimal("0.05"));

        assertEquals(5, quote.remainingCashFlowCount());
        assertEquals(0, new BigDecimal("0.000000").compareTo(quote.accruedInterest()));
        assertEquals(0, new BigDecimal("100.000000").compareTo(quote.dirtyPrice()));
        assertEquals(0, new BigDecimal("100.000000").compareTo(quote.cleanPrice()));
    }

    @Test
    void premiumBondMatchesIndependentClosedFormAnnuityFormula() {
        // 8% semi-annual bullet bond, Face=1000, 2 years (4 periods), YTM=6% (r=0.03), settled on issue
        // Exact price = 1000 + (40 - 30) * (1 - 1.03^-4) / 0.03 = 1037.1709840281037...
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2027, 1, 15);
        BondSpec premium = BondSpec.regular(
                "PREM-01",
                new BigDecimal("1000"),
                new BigDecimal("0.08"),
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.ACT_ACT_ICMA,
                issue,
                maturity,
                false
        );

        BondPriceQuote quote = BondPricingEngine.price(premium, issue, new BigDecimal("0.06"));

        BigDecimal factorNeg4 = BigDecimalMathSupport.pow(new BigDecimal("1.03"), new BigDecimal("-4"));
        BigDecimal expectedRaw = new BigDecimal("1000").add(
                new BigDecimal("10")
                        .multiply(BigDecimal.ONE.subtract(factorNeg4, PrecisionPolicy.INTERNAL_MC), PrecisionPolicy.INTERNAL_MC)
                        .divide(new BigDecimal("0.03"), PrecisionPolicy.INTERNAL_MC),
                PrecisionPolicy.INTERNAL_MC
        );

        assertClose(expectedRaw, quote.rawDirtyPrice(), HIGH_TOLERANCE);
        assertEquals(new BigDecimal("1037.170984"), quote.dirtyPrice());
        assertEquals(new BigDecimal("1037.170984"), quote.cleanPrice());
        assertEquals(new BigDecimal("0.000000"), quote.accruedInterest());
        assertEquals(quote.dirtyPrice(), quote.cleanPrice().add(quote.accruedInterest()));
    }

    @Test
    void discountBondBetweenCouponDatesComputesExactAccruedAndDirtyCleanPrices() {
        // 4% semi-annual on 100 face, 30/360 US, 2025-01-15 to 2026-01-15, settled 2025-04-15 (exact midpoint)
        // YTM = 6% (periodic r = 0.03), t_0 = 0.5, t_1 = 1.5
        // AI = 100 * 0.04 * 90/360 = 1.00
        // Dirty = 2 / 1.03^0.5 + 102 / 1.03^1.5 = (2*1.03 + 102) / (1.03 * sqrt(1.03))
        BondSpec discount = BondSpec.regular(
                "DISC-01",
                new BigDecimal("100"),
                new BigDecimal("0.04"),
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 1, 15),
                false
        );

        BondPriceQuote quote = BondPricingEngine.price(
                discount, LocalDate.of(2025, 4, 15), new BigDecimal("0.06"));

        BigDecimal sqrt103 = BigDecimalMathSupport.pow(new BigDecimal("1.03"), new BigDecimal("0.5"));
        BigDecimal expectedDirty = new BigDecimal("104.06")
                .divide(new BigDecimal("1.03").multiply(sqrt103, PrecisionPolicy.INTERNAL_MC), PrecisionPolicy.INTERNAL_MC);
        BigDecimal expectedClean = expectedDirty.subtract(BigDecimal.ONE, PrecisionPolicy.INTERNAL_MC);

        assertEquals(2, quote.remainingCashFlowCount());
        assertEquals(new BigDecimal("1.000000"), quote.accruedInterest());
        assertClose(expectedDirty, quote.rawDirtyPrice(), HIGH_TOLERANCE);
        assertClose(expectedClean, quote.rawCleanPrice(), HIGH_TOLERANCE);
        assertTrue(quote.cleanPrice().compareTo(new BigDecimal("100")) < 0);
        assertEquals(0, quote.dirtyPrice().compareTo(quote.cleanPrice().add(quote.accruedInterest())));
    }

    @Test
    void zeroCouponBondRespectsConfiguredCompoundingFrequencyAndZeroAccrued() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2027, 1, 15);

        // Default semi-annual compounding: 1000 / 1.025^4 = 905.95064385...
        BondSpec zeroSemi = new BondSpec(
                "ZERO-SEMI", new BigDecimal("1000"), BigDecimal.ZERO,
                CouponFrequency.ZERO_COUPON, DayCountConvention.THIRTY_360_US,
                issue, null, maturity, null, null, false, null);
        BondPriceQuote semiQuote = BondPricingEngine.price(zeroSemi, issue, new BigDecimal("0.05"));

        BigDecimal expectedSemi = BigDecimalMathSupport.divide(
                new BigDecimal("1000"),
                new BigDecimal("1.025").pow(4, PrecisionPolicy.INTERNAL_MC));
        assertClose(expectedSemi, semiQuote.rawDirtyPrice(), HIGH_TOLERANCE);
        assertEquals(new BigDecimal("0.000000"), semiQuote.accruedInterest());
        assertEquals(semiQuote.dirtyPrice(), semiQuote.cleanPrice());

        // Annual compounding: 1000 / 1.05^2 = 907.029478458...
        BondSpec zeroAnnual = new BondSpec(
                "ZERO-ANN", new BigDecimal("1000"), BigDecimal.ZERO,
                CouponFrequency.ZERO_COUPON, DayCountConvention.THIRTY_360_US,
                issue, null, maturity, null, null, false, CouponFrequency.ANNUAL);
        BondPriceQuote annQuote = BondPricingEngine.price(zeroAnnual, issue, new BigDecimal("0.05"));

        BigDecimal expectedAnn = BigDecimalMathSupport.divide(
                new BigDecimal("1000"),
                new BigDecimal("1.1025"));
        assertClose(expectedAnn, annQuote.rawDirtyPrice(), HIGH_TOLERANCE);
        assertEquals(new BigDecimal("907.029478"), annQuote.dirtyPrice());
    }

    @Test
    void stubPeriodBondComputesConsistentAccruedAndDiscountedPresentValue() {
        // Short first stub [2025-04-15, 2025-07-15] (90/180 = 0.5 semi-annual periods) + 1 regular [2025-07-15, 2026-01-15]
        // Face = 100, 6% semi-annual, 30/360 US -> stub coupon = 1.50, regular coupon = 3.00, principal = 100
        // Settle 2025-05-30 -> 45 days accrued (AI = 0.75), 45 days remaining to 2025-07-15 (t_0 = 0.25 periods, t_1 = 1.25 periods)
        // At YTM = 8% (periodic r = 0.04): Dirty = 1.50 / 1.04^0.25 + 103 / 1.04^1.25
        BondSpec shortFirst = new BondSpec(
                "STUB-SF", new BigDecimal("100"), new BigDecimal("0.06"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 4, 15), null, LocalDate.of(2026, 1, 15),
                LocalDate.of(2025, 7, 15), null, false, null);

        BondPriceQuote quote = BondPricingEngine.price(
                shortFirst, LocalDate.of(2025, 5, 30), new BigDecimal("0.08"));

        BigDecimal df0 = BigDecimalMathSupport.pow(new BigDecimal("1.04"), new BigDecimal("-0.25"));
        BigDecimal df1 = BigDecimalMathSupport.pow(new BigDecimal("1.04"), new BigDecimal("-1.25"));
        BigDecimal expectedDirty = new BigDecimal("1.5").multiply(df0, PrecisionPolicy.INTERNAL_MC)
                .add(new BigDecimal("103").multiply(df1, PrecisionPolicy.INTERNAL_MC), PrecisionPolicy.INTERNAL_MC);

        assertEquals(new BigDecimal("0.750000"), quote.accruedInterest());
        assertClose(expectedDirty, quote.rawDirtyPrice(), HIGH_TOLERANCE);
        assertEquals(0, quote.dirtyPrice().compareTo(quote.cleanPrice().add(quote.accruedInterest())));

        // Long last stub: 2025-01-15 to 2026-04-15, penultimate 2025-07-15 (9-month last stub = 1.5 semi-annual periods)
        // Coupon = 6% -> regular 3.00, long last stub = 4.50, settle 2025-07-15 -> AI = 0, t_0 = 1.5
        BondSpec longLast = new BondSpec(
                "STUB-LL", new BigDecimal("100"), new BigDecimal("0.06"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 1, 15), null, LocalDate.of(2026, 4, 15),
                null, LocalDate.of(2025, 7, 15), false, null);
        BondPriceQuote llQuote = BondPricingEngine.price(
                longLast, LocalDate.of(2025, 7, 15), new BigDecimal("0.06"));
        BigDecimal expectedLlDirty = new BigDecimal("104.5")
                .multiply(BigDecimalMathSupport.pow(new BigDecimal("1.03"), new BigDecimal("-1.5")), PrecisionPolicy.INTERNAL_MC);
        assertEquals(1, llQuote.remainingCashFlowCount());
        assertEquals(new BigDecimal("0.000000"), llQuote.accruedInterest());
        assertClose(expectedLlDirty, llQuote.rawDirtyPrice(), HIGH_TOLERANCE);
    }

    @Test
    void negativeYieldsWithinBoundaryPriceAboveFaceAndInvalidYieldsAreRejected() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2027, 1, 15);
        BondSpec semiBond = BondSpec.regular(
                "NEG-YLD", new BigDecimal("100"), new BigDecimal("0.04"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                issue, maturity, false);

        // YTM = -1% (periodic r = -0.005, 1 + r = 0.995 > 0)
        BondPriceQuote quote = BondPricingEngine.price(semiBond, issue, new BigDecimal("-0.01"));
        assertTrue(quote.dirtyPrice().compareTo(new BigDecimal("108")) > 0);
        assertEquals(0, quote.dirtyPrice().compareTo(quote.cleanPrice().add(quote.accruedInterest())));

        // Near boundary (-1.99, periodic 1 + r = 0.005 > 0) succeeds; -2.0 fails
        BondPriceQuote extremeValid = BondPricingEngine.price(semiBond, issue, new BigDecimal("-1.99"));
        assertTrue(extremeValid.dirtyPrice().compareTo(BigDecimal.ZERO) > 0);

        assertThrows(BondValidationException.class,
                () -> BondPricingEngine.price(semiBond, issue, new BigDecimal("-2.0")));
    }

    @Test
    void cleanDirtyPriceConversionsPreserveIdentity() {
        BigDecimal clean = new BigDecimal("98.546956");
        BigDecimal accrued = new BigDecimal("1.000000");

        BigDecimal dirty = BondPricingEngine.convertPrice(clean, PriceType.CLEAN, PriceType.DIRTY, accrued);
        assertEquals(0, new BigDecimal("99.546956").compareTo(dirty));

        BigDecimal backToClean = BondPricingEngine.convertPrice(dirty, PriceType.DIRTY, PriceType.CLEAN, accrued);
        assertEquals(0, clean.compareTo(backToClean));

        assertEquals(0, clean.compareTo(
                BondPricingEngine.convertPrice(clean, PriceType.CLEAN, PriceType.CLEAN, accrued)));
    }

    @Test
    void accruedInterestMatchesAllSixConventionsAndResetsOnCouponDates() {
        LocalDate issue = LocalDate.of(2024, 1, 15);
        LocalDate maturity = LocalDate.of(2025, 7, 15);
        LocalDate settleBetween = LocalDate.of(2024, 4, 15); // 91 actual days (leap 2024), 90 30/360 days
        LocalDate couponDate = LocalDate.of(2024, 7, 15);

        // 100 face, 6% semi-annual -> 6.00 annual coupon
        // ACT/360: 6 * 91 / 360 = 546 / 360 = 91 / 60
        assertClose(new BigDecimal("546").divide(new BigDecimal("360"), PrecisionPolicy.INTERNAL_MC),
                AccruedInterestCalculator.calculate(BondSpec.regular("A360", new BigDecimal("100"),
                        new BigDecimal("0.06"), CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_360,
                        issue, maturity, false), settleBetween), HIGH_TOLERANCE);

        // ACT/365F: 6 * 91 / 365 = 546 / 365
        assertClose(new BigDecimal("546").divide(new BigDecimal("365"), PrecisionPolicy.INTERNAL_MC),
                AccruedInterestCalculator.calculate(BondSpec.regular("A365F", new BigDecimal("100"),
                        new BigDecimal("0.06"), CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_365F,
                        issue, maturity, false), settleBetween), HIGH_TOLERANCE);

        // ACT/ACT ISDA (in leap 2024): 6 * 91 / 366 = 546 / 366
        assertClose(new BigDecimal("546").divide(new BigDecimal("366"), PrecisionPolicy.INTERNAL_MC),
                AccruedInterestCalculator.calculate(BondSpec.regular("ISDA", new BigDecimal("100"),
                        new BigDecimal("0.06"), CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ISDA,
                        issue, maturity, false), settleBetween), HIGH_TOLERANCE);

        // ACT/ACT ICMA (ref [2024-01-15, 2024-07-15) = 182 days): 6 * 91 / (2 * 182) = 1.50
        assertClose(new BigDecimal("1.5"),
                AccruedInterestCalculator.calculate(BondSpec.regular("ICMA", new BigDecimal("100"),
                        new BigDecimal("0.06"), CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                        issue, maturity, false), settleBetween), HIGH_TOLERANCE);

        // 30/360 US: 6 * 90 / 360 = 1.50
        assertClose(new BigDecimal("1.5"),
                AccruedInterestCalculator.calculate(BondSpec.regular("US30", new BigDecimal("100"),
                        new BigDecimal("0.06"), CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                        issue, maturity, false), settleBetween), HIGH_TOLERANCE);

        // 30E/360: 6 * 90 / 360 = 1.50 (differentiated case: 2024-02-29 to 2024-05-31 -> US 91/360 vs Euro 91/360? Better: 2024-01-15 to 2024-03-31 -> US 76/360 vs Euro 75/360)
        assertClose(new BigDecimal("1.5"),
                AccruedInterestCalculator.calculate(BondSpec.regular("E360", new BigDecimal("100"),
                        new BigDecimal("0.06"), CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_E_360,
                        issue, maturity, false), settleBetween), HIGH_TOLERANCE);

        // Differentiate 30/360 US vs 30E/360 on accrued interest at 2024-03-31 (76 vs 75 days from 2024-01-15)
        LocalDate mar31 = LocalDate.of(2024, 3, 31);
        assertClose(new BigDecimal("6").multiply(new BigDecimal("76"), PrecisionPolicy.INTERNAL_MC)
                        .divide(new BigDecimal("360"), PrecisionPolicy.INTERNAL_MC),
                AccruedInterestCalculator.calculate(BondSpec.regular("US-DIFF", new BigDecimal("100"),
                        new BigDecimal("0.06"), CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                        issue, maturity, false), mar31), HIGH_TOLERANCE);
        assertClose(new BigDecimal("1.25"), // 6 * 75 / 360
                AccruedInterestCalculator.calculate(BondSpec.regular("E-DIFF", new BigDecimal("100"),
                        new BigDecimal("0.06"), CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_E_360,
                        issue, maturity, false), mar31), HIGH_TOLERANCE);

        // Accrued interest resets to zero on coupon date across conventions
        for (DayCountConvention conv : DayCountConvention.values()) {
            assertEquals(0, BigDecimal.ZERO.compareTo(
                    AccruedInterestCalculator.calculate(BondSpec.regular("RST-" + conv.name(), new BigDecimal("100"),
                            new BigDecimal("0.06"), CouponFrequency.SEMI_ANNUAL, conv, issue, maturity, false),
                            couponDate)));
        }
    }

    @Test
    void workedBenchmarksBetweenDatesAndIrregularFirstStubMatchIndependentCalculations() {
        // Benchmark A: Regular bond between coupon dates
        // Face = 100, Coupon = 5% semi-annual, 30/360 US, 2025-01-15 -> 2026-07-15, settle 2025-04-15, YTM = 6%
        // Remaining flows: 2.50 at t=0.5, 2.50 at t=1.5, 102.50 at t=2.5; r = 0.03
        // AI = 100 * 0.05 * 90 / 360 = 1.25
        BondSpec midBond = BondSpec.regular(
                "BENCH-MID", new BigDecimal("100"), new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 1, 15), LocalDate.of(2026, 7, 15), false);
        BondPriceQuote midQuote = BondPricingEngine.price(
                midBond, LocalDate.of(2025, 4, 15), new BigDecimal("0.06"));

        BigDecimal r03 = new BigDecimal("1.03");
        BigDecimal midExpectedDirty = new BigDecimal("2.5").multiply(BigDecimalMathSupport.pow(r03, new BigDecimal("-0.5")), PrecisionPolicy.INTERNAL_MC)
                .add(new BigDecimal("2.5").multiply(BigDecimalMathSupport.pow(r03, new BigDecimal("-1.5")), PrecisionPolicy.INTERNAL_MC), PrecisionPolicy.INTERNAL_MC)
                .add(new BigDecimal("102.5").multiply(BigDecimalMathSupport.pow(r03, new BigDecimal("-2.5")), PrecisionPolicy.INTERNAL_MC), PrecisionPolicy.INTERNAL_MC);
        assertEquals(3, midQuote.remainingCashFlowCount());
        assertEquals(new BigDecimal("1.250000"), midQuote.accruedInterest());
        assertClose(midExpectedDirty, midQuote.rawDirtyPrice(), HIGH_TOLERANCE);
        assertEquals(0, midQuote.dirtyPrice().compareTo(midQuote.cleanPrice().add(midQuote.accruedInterest())));

        // Benchmark B: Irregular short first stub settled BETWEEN datedDate and firstCouponDate (ACT/ACT ICMA)
        // Face = 100, Coupon = 6% semi-annual, dated = 2025-03-01, firstCoupon = 2025-07-15, maturity = 2026-07-15
        // Notional ref for stub = [2025-01-15, 2025-07-15) (181 days)
        // Settle = 2025-05-01 (61 days after 2025-03-01, 75 days remaining to 2025-07-15), YTM = 5% (r = 0.025)
        // Stub coupon = 100 * 0.06 * 136 / 362; AI = 100 * 0.06 * 61 / 362
        // Exponents: t0 = 75 / 181, t1 = 1 + 75/181 = 256/181, t2 = 2 + 75/181 = 437/181
        BondSpec stubMidBond = new BondSpec(
                "BENCH-STUB-MID", new BigDecimal("100"), new BigDecimal("0.06"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                LocalDate.of(2025, 3, 1), null, LocalDate.of(2026, 7, 15),
                LocalDate.of(2025, 7, 15), null, false, null);
        BondPriceQuote stubQuote = BondPricingEngine.price(
                stubMidBond, LocalDate.of(2025, 5, 1), new BigDecimal("0.05"));

        BigDecimal cf0 = new BigDecimal("6").multiply(new BigDecimal("136"), PrecisionPolicy.INTERNAL_MC)
                .divide(new BigDecimal("362"), PrecisionPolicy.INTERNAL_MC);
        BigDecimal expectedStubAi = new BigDecimal("6").multiply(new BigDecimal("61"), PrecisionPolicy.INTERNAL_MC)
                .divide(new BigDecimal("362"), PrecisionPolicy.INTERNAL_MC);
        BigDecimal t0 = new BigDecimal("75").divide(new BigDecimal("181"), PrecisionPolicy.INTERNAL_MC);
        BigDecimal t1 = t0.add(BigDecimal.ONE, PrecisionPolicy.INTERNAL_MC);
        BigDecimal t2 = t1.add(BigDecimal.ONE, PrecisionPolicy.INTERNAL_MC);
        BigDecimal r025 = new BigDecimal("1.025");
        BigDecimal expectedStubDirty = cf0.multiply(BigDecimalMathSupport.pow(r025, t0.negate()), PrecisionPolicy.INTERNAL_MC)
                .add(new BigDecimal("3").multiply(BigDecimalMathSupport.pow(r025, t1.negate()), PrecisionPolicy.INTERNAL_MC), PrecisionPolicy.INTERNAL_MC)
                .add(new BigDecimal("103").multiply(BigDecimalMathSupport.pow(r025, t2.negate()), PrecisionPolicy.INTERNAL_MC), PrecisionPolicy.INTERNAL_MC);

        assertEquals(3, stubQuote.remainingCashFlowCount());
        assertClose(expectedStubAi, stubQuote.rawAccruedInterest(), HIGH_TOLERANCE);
        assertClose(expectedStubDirty, stubQuote.rawDirtyPrice(), HIGH_TOLERANCE);
        assertEquals(0, stubQuote.dirtyPrice().compareTo(stubQuote.cleanPrice().add(stubQuote.accruedInterest())));
    }
}
