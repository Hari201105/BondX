package com.bondx.domain.pricing;

import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.model.PriceType;
import com.bondx.domain.validation.BondValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YieldToMaturitySolverTest {

    private static final BigDecimal YIELD_TOL = new BigDecimal("1E-10");
    private static final BigDecimal PRICE_TOL = new BigDecimal("1E-8");

    private static void assertClose(BigDecimal expected, BigDecimal actual, BigDecimal tol) {
        BigDecimal diff = expected.subtract(actual).abs();
        assertTrue(diff.compareTo(tol) <= 0,
                () -> "Expected " + expected + " but got " + actual + " (diff=" + diff + ")");
    }

    @Test
    void solvesParBondYieldUsingBothBisectionAndSafeguardedNewton() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2030, 1, 15);
        BondSpec parBond = BondSpec.regular(
                "YTM-PAR", new BigDecimal("100"), new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                issue, maturity, false);

        YtmSolverResult bisection = YieldToMaturitySolver.solveWithBisection(
                parBond, issue, new BigDecimal("100"), PriceType.CLEAN);
        YtmSolverResult newton = YieldToMaturitySolver.solve(
                parBond, issue, new BigDecimal("100"), PriceType.CLEAN);

        assertTrue(bisection.converged());
        assertTrue(newton.converged());
        assertClose(new BigDecimal("0.05"), bisection.rawSolvedYield(), YIELD_TOL);
        assertClose(new BigDecimal("0.05"), newton.rawSolvedYield(), YIELD_TOL);
        assertTrue(newton.iterations() <= bisection.iterations());
        assertClose(BigDecimal.ZERO, newton.repricingError(), PRICE_TOL);
    }

    @Test
    void solvesPremiumAndDiscountBondsAndRepricesWithinTolerance() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2029, 1, 15);

        // Premium bond: 8% coupon, true yield = 4.75%
        BondSpec premiumSpec = BondSpec.regular(
                "YTM-PREM", new BigDecimal("1000"), new BigDecimal("0.08"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                issue, maturity, false);
        BigDecimal truePremYield = new BigDecimal("0.0475");
        BondPriceQuote premQuote = BondPricingEngine.price(premiumSpec, issue, truePremYield);

        YtmSolverResult premBisection = YieldToMaturitySolver.solveWithBisection(
                premiumSpec, issue, premQuote.rawCleanPrice(), PriceType.CLEAN);
        YtmSolverResult premNewton = YieldToMaturitySolver.solve(
                premiumSpec, issue, premQuote.rawCleanPrice(), PriceType.CLEAN);

        assertTrue(premBisection.converged());
        assertTrue(premNewton.converged());
        assertClose(truePremYield, premBisection.rawSolvedYield(), YIELD_TOL);
        assertClose(truePremYield, premNewton.rawSolvedYield(), YIELD_TOL);
        assertTrue(premNewton.iterations() < premBisection.iterations());

        // Discount bond: 3.5% coupon, true yield = 7.25%
        BondSpec discountSpec = BondSpec.regular(
                "YTM-DISC", new BigDecimal("100"), new BigDecimal("0.035"),
                CouponFrequency.ANNUAL, DayCountConvention.ACT_365F,
                issue, maturity, false);
        BigDecimal trueDiscYield = new BigDecimal("0.0725");
        BondPriceQuote discQuote = BondPricingEngine.price(discountSpec, issue, trueDiscYield);

        YtmSolverResult discSolvedRaw = YieldToMaturitySolver.solve(
                discountSpec, issue, discQuote.rawDirtyPrice(), PriceType.DIRTY);
        assertTrue(discSolvedRaw.converged());
        assertClose(trueDiscYield, discSolvedRaw.rawSolvedYield(), YIELD_TOL);

        // Rounded 6-decimal market quote also reprices back to the exact 6-decimal quote
        YtmSolverResult discSolvedRounded = YieldToMaturitySolver.solve(
                discountSpec, issue, discQuote.dirtyPrice(), PriceType.DIRTY);
        assertTrue(discSolvedRounded.converged());
        assertEquals(0, new BigDecimal("0.07250000").compareTo(discSolvedRounded.solvedYield()));
        BondPriceQuote repriced = BondPricingEngine.price(
                discountSpec, issue, discSolvedRounded.rawSolvedYield());
        assertEquals(0, discQuote.dirtyPrice().compareTo(repriced.dirtyPrice()));
    }

    @Test
    void solvesBondBetweenCouponDatesDistinguishingCleanAndDirtyPrices() {
        BondSpec bond = BondSpec.regular(
                "YTM-MID", new BigDecimal("100"), new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 1, 15), LocalDate.of(2028, 1, 15), false);
        LocalDate settlement = LocalDate.of(2025, 4, 15); // AI = 1.25
        BigDecimal expectedYield = new BigDecimal("0.0625");

        BondPriceQuote quote = BondPricingEngine.price(bond, settlement, expectedYield);

        YtmSolverResult fromClean = YieldToMaturitySolver.solve(
                bond, settlement, quote.rawCleanPrice(), PriceType.CLEAN);
        YtmSolverResult fromDirty = YieldToMaturitySolver.solve(
                bond, settlement, quote.rawDirtyPrice(), PriceType.DIRTY);

        assertTrue(fromClean.converged());
        assertTrue(fromDirty.converged());
        assertClose(expectedYield, fromClean.rawSolvedYield(), YIELD_TOL);
        assertClose(expectedYield, fromDirty.rawSolvedYield(), YIELD_TOL);

        // Passing clean numeric price labeled as DIRTY must NOT silently give the same yield
        YtmSolverResult mislabeledAsDirty = YieldToMaturitySolver.solve(
                bond, settlement, quote.rawCleanPrice(), PriceType.DIRTY);
        assertTrue(mislabeledAsDirty.rawSolvedYield().subtract(expectedYield).abs()
                .compareTo(new BigDecimal("0.001")) > 0);
    }

    @Test
    void solvesZeroCouponAndStubPeriodBonds() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2028, 1, 15);

        // Zero-coupon with annual compounding
        BondSpec zeroAnnual = new BondSpec(
                "YTM-ZERO", new BigDecimal("1000"), BigDecimal.ZERO,
                CouponFrequency.ZERO_COUPON, DayCountConvention.THIRTY_360_US,
                issue, null, maturity, null, null, false, CouponFrequency.ANNUAL);
        BigDecimal zeroYield = new BigDecimal("0.058");
        BondPriceQuote zeroQuote = BondPricingEngine.price(zeroAnnual, issue, zeroYield);

        YtmSolverResult zeroSolved = YieldToMaturitySolver.solve(
                zeroAnnual, issue, zeroQuote.rawCleanPrice(), PriceType.CLEAN);
        assertTrue(zeroSolved.converged());
        assertClose(zeroYield, zeroSolved.rawSolvedYield(), YIELD_TOL);

        // Short first stub settled mid-stub (ACT/ACT ICMA)
        BondSpec shortStub = new BondSpec(
                "YTM-STUB", new BigDecimal("100"), new BigDecimal("0.06"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                LocalDate.of(2025, 3, 1), null, LocalDate.of(2027, 7, 15),
                LocalDate.of(2025, 7, 15), null, false, null);
        LocalDate midStubSettle = LocalDate.of(2025, 5, 1);
        BigDecimal stubYield = new BigDecimal("0.049");
        BondPriceQuote stubQuote = BondPricingEngine.price(shortStub, midStubSettle, stubYield);

        YtmSolverResult stubSolved = YieldToMaturitySolver.solve(
                shortStub, midStubSettle, stubQuote.rawCleanPrice(), PriceType.CLEAN);
        assertTrue(stubSolved.converged());
        assertClose(stubYield, stubSolved.rawSolvedYield(), YIELD_TOL);
        BondPriceQuote stubRepriced = BondPricingEngine.price(
                shortStub, midStubSettle, stubSolved.rawSolvedYield());
        assertClose(stubQuote.rawCleanPrice(), stubRepriced.rawCleanPrice(), PRICE_TOL);
    }

    @Test
    void solvesValidNegativeYieldsAndZeroYieldWithinCompoundingBoundary() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2028, 1, 15);
        BondSpec bond = BondSpec.regular(
                "YTM-NEG", new BigDecimal("100"), new BigDecimal("0.02"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                issue, maturity, false);

        // Zero yield -> price == sum of cash flows = 106.00
        YtmSolverResult zeroSolved = YieldToMaturitySolver.solve(
                bond, issue, new BigDecimal("106.00"), PriceType.DIRTY);
        assertTrue(zeroSolved.converged());
        assertEquals(0, BigDecimal.ZERO.compareTo(zeroSolved.rawSolvedYield()));

        // Realistic negative yield (-1.25%)
        BigDecimal negYield = new BigDecimal("-0.0125");
        BondPriceQuote negQuote = BondPricingEngine.price(bond, issue, negYield);
        YtmSolverResult negSolved = YieldToMaturitySolver.solve(
                bond, issue, negQuote.rawCleanPrice(), PriceType.CLEAN);
        assertTrue(negSolved.converged());
        assertClose(negYield, negSolved.rawSolvedYield(), YIELD_TOL);

        // Deep valid negative yield (-1.20 annualized, where periodic base 1 + (-1.20/2) = 0.40 > 0)
        BigDecimal deepNegYield = new BigDecimal("-1.20");
        BondPriceQuote deepQuote = BondPricingEngine.price(bond, issue, deepNegYield);
        YtmSolverResult deepSolved = YieldToMaturitySolver.solve(
                bond, issue, deepQuote.rawDirtyPrice(), PriceType.DIRTY);
        assertTrue(deepSolved.converged());
        assertClose(deepNegYield, deepSolved.rawSolvedYield(), YIELD_TOL);
        assertTrue(BigDecimal.ONE.add(deepSolved.rawSolvedYield()
                .divide(new BigDecimal("2"), PrecisionPolicy.INTERNAL_MC)).compareTo(BigDecimal.ZERO) > 0);

        // Near negative compounding boundary (-1.99 annualized, periodic base 1 + y/2 = 0.005 > 0)
        BigDecimal nearBoundaryYield = new BigDecimal("-1.99");
        BondPriceQuote nearBoundaryQuote = BondPricingEngine.price(bond, issue, nearBoundaryYield);
        YtmSolverResult nearBoundarySolved = YieldToMaturitySolver.solve(
                bond, issue, nearBoundaryQuote.rawDirtyPrice(), PriceType.DIRTY);
        assertTrue(nearBoundarySolved.converged());
        assertClose(nearBoundaryYield, nearBoundarySolved.rawSolvedYield(), YIELD_TOL);

        // Valid high yield above 100% (175% annualized = 1.75)
        BigDecimal above100Yield = new BigDecimal("1.75");
        BondPriceQuote above100Quote = BondPricingEngine.price(bond, issue, above100Yield);
        YtmSolverResult above100Solved = YieldToMaturitySolver.solve(
                bond, issue, above100Quote.rawCleanPrice(), PriceType.CLEAN);
        assertTrue(above100Solved.converged());
        assertClose(above100Yield, above100Solved.rawSolvedYield(), YIELD_TOL);
    }

    @Test
    void handlesInvalidInputsUnreachablePricesAndMaxIterationNonConvergence() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2029, 1, 15);
        BondSpec bond = BondSpec.regular(
                "YTM-ERR", new BigDecimal("100"), new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                issue, maturity, false);

        // Invalid target prices / parameters throw BondValidationException
        assertThrows(BondValidationException.class,
                () -> YieldToMaturitySolver.solve(bond, issue, BigDecimal.ZERO, PriceType.CLEAN));
        assertThrows(BondValidationException.class,
                () -> YieldToMaturitySolver.solve(bond, issue, new BigDecimal("-10"), PriceType.DIRTY));
        assertThrows(BondValidationException.class,
                () -> YieldToMaturitySolver.solve(bond, issue, new BigDecimal("100"), null));
        assertThrows(BondValidationException.class,
                () -> YieldToMaturitySolver.solve(bond, issue, new BigDecimal("100"), PriceType.CLEAN,
                        PrecisionPolicy.YTM_RATE_TOLERANCE, PrecisionPolicy.YTM_PRICE_TOLERANCE, 0, true));

        // Unreachable tiny price (requires yield > 10,000%) returns converged = false cleanly
        YtmSolverResult tooLowPrice = YieldToMaturitySolver.solve(
                bond, issue, new BigDecimal("0.000001"), PriceType.DIRTY);
        assertFalse(tooLowPrice.converged());
        assertNull(tooLowPrice.solvedYield());
        assertNotNull(tooLowPrice.failureReason());

        // Unreachable astronomically huge price (exceeds -f + 1E-9 margin) returns converged = false cleanly
        YtmSolverResult tooHighPrice = YieldToMaturitySolver.solve(
                bond, issue, new BigDecimal("1E100"), PriceType.DIRTY);
        assertFalse(tooHighPrice.converged());
        assertNull(tooHighPrice.solvedYield());
        assertNotNull(tooHighPrice.failureReason());

        // Max iterations exhausted before convergence
        YtmSolverResult maxIterFail = YieldToMaturitySolver.solve(
                bond, issue, new BigDecimal("92.50"), PriceType.CLEAN,
                new BigDecimal("1E-12"), new BigDecimal("1E-12"), 2, false);
        assertFalse(maxIterFail.converged());
        assertEquals(2, maxIterFail.iterations());
        assertNotNull(maxIterFail.failureReason());
    }

    @Test
    void safeguardedNewtonFallsBackToBisectionCleanlyOnHighConvexitySteepCurve() {
        // 50-year semi-annual bond priced at 41% yield: bracket [0.40, 0.80] has midpoint 0.60 where
        // flat slope causes Newton tangent to overshoot below yLow=0.40, triggering bisection fallback.
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2075, 1, 15);
        BondSpec longBond = BondSpec.regular(
                "YTM-LONG", new BigDecimal("100"), new BigDecimal("0.03"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                issue, maturity, false);

        BigDecimal highYield = new BigDecimal("0.41");
        BondPriceQuote quote = BondPricingEngine.price(longBond, issue, highYield);

        YtmSolverResult solved = YieldToMaturitySolver.solve(
                longBond, issue, quote.rawCleanPrice(), PriceType.CLEAN);

        assertTrue(solved.converged());
        assertClose(highYield, solved.rawSolvedYield(), YIELD_TOL);
        assertTrue(solved.newtonFallbackCount() > 0,
                () -> "Expected safeguarded Newton fallback on steep high-convexity curve, got 0");
        assertClose(BigDecimal.ZERO, solved.repricingError(), PRICE_TOL);
    }
}
