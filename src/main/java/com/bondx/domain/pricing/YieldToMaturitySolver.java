package com.bondx.domain.pricing;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CashFlow;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.PriceType;
import com.bondx.domain.schedule.CashFlowScheduleGenerator;
import com.bondx.domain.validation.BondInputValidator;
import com.bondx.domain.validation.BondValidationException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.List;

/**
 * Deterministic Yield-to-Maturity (YTM) solver using {@link BondPricingEngine} and {@link BigDecimal}.
 *
 * <p><b>Price Type Handling:</b> Explicitly accepts {@link PriceType#CLEAN} or {@link PriceType#DIRTY}.
 * Clean target prices are converted to dirty prices via {@code targetDirty = targetClean + accruedInterest}
 * before solving.
 *
 * <p><b>Algorithm &amp; Stopping Criteria:</b>
 * <ol>
 *   <li>Brackets the root inside the strictly valid compounding domain {@code (-f, +infinity)} where
 *       {@code 1 + y/f > 0}, supporting negative yields down to {@code -f + 1E-9} and positive yields
 *       up to {@code 100.0} (10,000% annualized).</li>
 *   <li>Stops when either {@code |P(y) - targetDirtyPrice| <= priceTol * (faceValue / 100)}
 *       or the bracket half-width satisfies {@code (yHigh - yLow) / 2 <= rateTolerance}.</li>
 *   <li>Supports both pure deterministic bisection and safeguarded Newton-Raphson (which falls back
 *       to bisection whenever {@code dP/dy} is near zero, a Newton step exits the open bracket
 *       {@code (yLow, yHigh)}, or Newton converges slower than bisection).</li>
 * </ol>
 */
public final class YieldToMaturitySolver {

    public static final int DEFAULT_MAX_ITERATIONS = 200;

    private static final BigDecimal TWO = new BigDecimal("2");
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal MIN_BOUNDARY_MARGIN = new BigDecimal("1E-9");
    private static final BigDecimal MAX_UPPER_YIELD = new BigDecimal("100");
    private static final BigDecimal INITIAL_HIGH_YIELD = new BigDecimal("0.10");
    private static final BigDecimal DERIVATIVE_MIN_ABS = new BigDecimal("1E-18");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private YieldToMaturitySolver() {
    }

    /**
     * Solves annualized YTM using safeguarded Newton-Raphson (bisection-bracketed) with default
     * {@link PrecisionPolicy} tolerances and {@link #DEFAULT_MAX_ITERATIONS}.
     */
    public static YtmSolverResult solve(
            BondSpec spec,
            LocalDate settlementDate,
            BigDecimal targetPrice,
            PriceType priceType
    ) {
        return solve(
                spec,
                settlementDate,
                targetPrice,
                priceType,
                PrecisionPolicy.YTM_RATE_TOLERANCE,
                PrecisionPolicy.YTM_PRICE_TOLERANCE,
                DEFAULT_MAX_ITERATIONS,
                true
        );
    }

    /**
     * Solves annualized YTM using pure deterministic bisection with default tolerances.
     */
    public static YtmSolverResult solveWithBisection(
            BondSpec spec,
            LocalDate settlementDate,
            BigDecimal targetPrice,
            PriceType priceType
    ) {
        return solve(
                spec,
                settlementDate,
                targetPrice,
                priceType,
                PrecisionPolicy.YTM_RATE_TOLERANCE,
                PrecisionPolicy.YTM_PRICE_TOLERANCE,
                DEFAULT_MAX_ITERATIONS,
                false
        );
    }

    /**
     * Solves annualized YTM with explicit tolerance, iteration budget, and solver mode.
     */
    public static YtmSolverResult solve(
            BondSpec spec,
            LocalDate settlementDate,
            BigDecimal targetPrice,
            PriceType priceType,
            BigDecimal rateTolerance,
            BigDecimal priceTolerance,
            int maxIterations,
            boolean useSafeguardedNewton
    ) {
        BondInputValidator.validateSettlementDate(spec, settlementDate);
        BondInputValidator.validatePrice(targetPrice, priceType);
        validateSolverParams(rateTolerance, priceTolerance, maxIterations);

        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        List<CashFlow> fullSchedule = CashFlowScheduleGenerator.generate(spec);
        List<CashFlow> futureFlows = fullSchedule.stream()
                .filter(cf -> cf.paymentDate().isAfter(settlementDate))
                .toList();

        BigDecimal accrued = AccruedInterestCalculator.calculate(spec, fullSchedule, settlementDate);
        BigDecimal targetDirty = BondPricingEngine.convertPrice(
                targetPrice, priceType, PriceType.DIRTY, accrued);

        if (targetDirty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BondValidationException("Converted target dirty price must be positive");
        }

        CouponFrequency compFreq = spec.effectiveCompoundingFrequency();
        List<BigDecimal> exponents = BondPricingEngine.periodExponents(spec, futureFlows, settlementDate);
        BigDecimal scaledPriceTol = priceTolerance.multiply(
                BigDecimalMathSupport.divide(spec.faceValue(), HUNDRED), mc);

        // Step 1: Check yield = 0 to partition positive vs negative yield domain
        BigDecimal priceAtZero = BondPricingEngine.dirtyPriceFromExponents(
                BigDecimal.ZERO, compFreq, futureFlows, exponents);
        BigDecimal residualAtZero = priceAtZero.subtract(targetDirty, mc);

        if (residualAtZero.abs().compareTo(scaledPriceTol) <= 0) {
            return convergedResult(spec, settlementDate, priceType, targetDirty,
                    BigDecimal.ZERO, 0, residualAtZero.abs(), 0);
        }

        // Step 2: Establish monotonic bracket [yLow, yHigh] inside (-f, +infinity) with P(yLow) >= target >= P(yHigh)
        Bracket bracket = findBracket(
                spec, compFreq, futureFlows, exponents, targetDirty, residualAtZero, scaledPriceTol);
        if (!bracket.found()) {
            return new YtmSolverResult(
                    spec.bondId(),
                    settlementDate,
                    priceType,
                    targetDirty,
                    false,
                    null,
                    null,
                    0,
                    null,
                    0,
                    bracket.reason()
            );
        }

        if (bracket.exactYield() != null) {
            BigDecimal err = BondPricingEngine.dirtyPriceFromExponents(
                    bracket.exactYield(), compFreq, futureFlows, exponents)
                    .subtract(targetDirty, mc).abs();
            return convergedResult(spec, settlementDate, priceType, targetDirty,
                    bracket.exactYield(), 0, err, 0);
        }

        if (!useSafeguardedNewton) {
            return runBisection(
                    spec, settlementDate, priceType, targetDirty,
                    compFreq, futureFlows, exponents,
                    bracket.yLow(), bracket.yHigh(),
                    rateTolerance, scaledPriceTol, maxIterations
            );
        }

        return runSafeguardedNewton(
                spec, settlementDate, priceType, targetDirty,
                compFreq, futureFlows, exponents,
                bracket.yLow(), bracket.yHigh(),
                rateTolerance, scaledPriceTol, maxIterations
        );
    }

    private static YtmSolverResult runBisection(
            BondSpec spec,
            LocalDate settlementDate,
            PriceType priceType,
            BigDecimal targetDirty,
            CouponFrequency compFreq,
            List<CashFlow> futureFlows,
            List<BigDecimal> exponents,
            BigDecimal yLow,
            BigDecimal yHigh,
            BigDecimal rateTolerance,
            BigDecimal scaledPriceTol,
            int maxIterations
    ) {
        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        BigDecimal low = yLow;
        BigDecimal high = yHigh;
        BigDecimal bestY = low.add(high, mc).multiply(HALF, mc);
        BigDecimal bestErr = null;

        for (int iter = 1; iter <= maxIterations; iter++) {
            bestY = low.add(high, mc).multiply(HALF, mc);
            BigDecimal price = BondPricingEngine.dirtyPriceFromExponents(bestY, compFreq, futureFlows, exponents);
            BigDecimal g = price.subtract(targetDirty, mc);
            bestErr = g.abs();

            BigDecimal halfWidth = high.subtract(low, mc).multiply(HALF, mc);
            if (bestErr.compareTo(scaledPriceTol) <= 0 || halfWidth.compareTo(rateTolerance) <= 0) {
                return convergedResult(spec, settlementDate, priceType, targetDirty, bestY, iter, bestErr, 0);
            }

            // P(y) is strictly decreasing: g > 0 means P(mid) > target, so true yield > mid
            if (g.compareTo(BigDecimal.ZERO) > 0) {
                low = bestY;
            } else {
                high = bestY;
            }
        }

        return nonConvergedResult(spec, settlementDate, priceType, targetDirty,
                bestY, maxIterations, bestErr, 0);
    }

    private static YtmSolverResult runSafeguardedNewton(
            BondSpec spec,
            LocalDate settlementDate,
            PriceType priceType,
            BigDecimal targetDirty,
            CouponFrequency compFreq,
            List<CashFlow> futureFlows,
            List<BigDecimal> exponents,
            BigDecimal yLow,
            BigDecimal yHigh,
            BigDecimal rateTolerance,
            BigDecimal scaledPriceTol,
            int maxIterations
    ) {
        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        BigDecimal low = yLow;
        BigDecimal high = yHigh;
        BigDecimal y = low.add(high, mc).multiply(HALF, mc);
        BigDecimal prevStep = high.subtract(low, mc);
        int fallbacks = 0;

        for (int iter = 1; iter <= maxIterations; iter++) {
            BondPricingEngine.PriceAndDerivative eval = BondPricingEngine.dirtyPriceAndDerivative(
                    y, compFreq, futureFlows, exponents);
            BigDecimal g = eval.dirtyPrice().subtract(targetDirty, mc);
            BigDecimal absErr = g.abs();

            // Tighten monotonic bracket
            if (g.compareTo(BigDecimal.ZERO) > 0) {
                low = y;
            } else if (g.compareTo(BigDecimal.ZERO) < 0) {
                high = y;
            } else {
                return convergedResult(spec, settlementDate, priceType, targetDirty,
                        y, iter, BigDecimal.ZERO, fallbacks);
            }

            BigDecimal bracketWidth = high.subtract(low, mc);
            if (absErr.compareTo(scaledPriceTol) <= 0 || bracketWidth.compareTo(rateTolerance) <= 0) {
                return convergedResult(spec, settlementDate, priceType, targetDirty,
                        y, iter, absErr, fallbacks);
            }

            BigDecimal dpDy = eval.derivative();
            BigDecimal nextY = null;
            boolean usedBisection = false;

            if (dpDy.abs().compareTo(DERIVATIVE_MIN_ABS) > 0 && dpDy.compareTo(BigDecimal.ZERO) < 0) {
                BigDecimal step = BigDecimalMathSupport.divide(g, dpDy);
                BigDecimal candidate = y.subtract(step, mc);
                boolean insideBracket = candidate.compareTo(low) > 0 && candidate.compareTo(high) < 0;
                // Safeguard against slow Newton steps (step must decrease faster than half the previous step)
                boolean sufficientDescent = TWO.multiply(g.abs(), mc)
                        .compareTo(prevStep.multiply(dpDy.abs(), mc)) <= 0;

                if (insideBracket && sufficientDescent) {
                    nextY = candidate;
                    prevStep = candidate.subtract(y, mc).abs();
                } else {
                    usedBisection = true;
                }
            } else {
                usedBisection = true;
            }

            if (usedBisection) {
                fallbacks++;
                prevStep = bracketWidth.multiply(HALF, mc);
                nextY = low.add(high, mc).multiply(HALF, mc);
            }

            // If Newton step itself is already within rateTolerance, verify price at nextY before accepting
            if (nextY.subtract(y, mc).abs().compareTo(rateTolerance) <= 0) {
                BigDecimal finalErr = BondPricingEngine.dirtyPriceFromExponents(
                        nextY, compFreq, futureFlows, exponents)
                        .subtract(targetDirty, mc).abs();
                if (finalErr.compareTo(scaledPriceTol) <= 0
                        || bracketWidth.multiply(HALF, mc).compareTo(rateTolerance) <= 0) {
                    return convergedResult(spec, settlementDate, priceType, targetDirty,
                            nextY, iter, finalErr, fallbacks);
                }
            }

            y = nextY;
        }

        BigDecimal finalErr = BondPricingEngine.dirtyPriceFromExponents(y, compFreq, futureFlows, exponents)
                .subtract(targetDirty, mc).abs();
        return nonConvergedResult(spec, settlementDate, priceType, targetDirty,
                y, maxIterations, finalErr, fallbacks);
    }

    private static Bracket findBracket(
            BondSpec spec,
            CouponFrequency compFreq,
            List<CashFlow> futureFlows,
            List<BigDecimal> exponents,
            BigDecimal targetDirty,
            BigDecimal residualAtZero,
            BigDecimal scaledPriceTol
    ) {
        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        BigDecimal freq = BigDecimal.valueOf(compFreq.paymentsPerYear());

        if (residualAtZero.compareTo(BigDecimal.ZERO) > 0) {
            // P(0) > target -> root lies in (0, +infinity)
            BigDecimal low = BigDecimal.ZERO;
            BigDecimal high = INITIAL_HIGH_YIELD;
            while (high.compareTo(MAX_UPPER_YIELD) <= 0) {
                BigDecimal priceHigh = BondPricingEngine.dirtyPriceFromExponents(
                        high, compFreq, futureFlows, exponents);
                BigDecimal resHigh = priceHigh.subtract(targetDirty, mc);
                if (resHigh.abs().compareTo(scaledPriceTol) <= 0) {
                    return Bracket.exact(high);
                }
                if (resHigh.compareTo(BigDecimal.ZERO) < 0) {
                    return Bracket.range(low, high);
                }
                low = high;
                high = high.multiply(TWO, mc);
            }
            return Bracket.failed("Target dirty price (" + targetDirty
                    + ") is unreachable below maximum annualized yield (" + MAX_UPPER_YIELD + ")");
        }

        // P(0) < target -> root lies in (-f, 0). Probe -0.05 first for realistic negative yields before stepping toward -f.
        BigDecimal high = BigDecimal.ZERO;
        BigDecimal minValidYield = freq.negate().add(MIN_BOUNDARY_MARGIN, mc);
        BigDecimal probeLow = new BigDecimal("-0.05");
        if (probeLow.compareTo(minValidYield) > 0) {
            BigDecimal priceProbe = BondPricingEngine.dirtyPriceFromExponents(
                    probeLow, compFreq, futureFlows, exponents);
            BigDecimal resProbe = priceProbe.subtract(targetDirty, mc);
            if (resProbe.abs().compareTo(scaledPriceTol) <= 0) {
                return Bracket.exact(probeLow);
            }
            if (resProbe.compareTo(BigDecimal.ZERO) > 0) {
                return Bracket.range(probeLow, high);
            }
            high = probeLow;
        }

        BigDecimal margin = freq.add(high, mc).multiply(HALF, mc);

        while (true) {
            BigDecimal low = freq.negate().add(margin, mc);
            if (low.compareTo(minValidYield) < 0) {
                low = minValidYield;
            }
            BigDecimal priceLow = BondPricingEngine.dirtyPriceFromExponents(
                    low, compFreq, futureFlows, exponents);
            BigDecimal resLow = priceLow.subtract(targetDirty, mc);
            if (resLow.abs().compareTo(scaledPriceTol) <= 0) {
                return Bracket.exact(low);
            }
            if (resLow.compareTo(BigDecimal.ZERO) > 0) {
                return Bracket.range(low, high);
            }
            if (low.compareTo(minValidYield) <= 0) {
                return Bracket.failed("Target dirty price (" + targetDirty
                        + ") is unreachable above minimum compounding boundary (" + minValidYield + ")");
            }
            high = low;
            margin = margin.multiply(HALF, mc);
        }
    }

    private static YtmSolverResult convergedResult(
            BondSpec spec,
            LocalDate settlementDate,
            PriceType priceType,
            BigDecimal targetDirty,
            BigDecimal rawYield,
            int iterations,
            BigDecimal repricingError,
            int fallbacks
    ) {
        return new YtmSolverResult(
                spec.bondId(),
                settlementDate,
                priceType,
                targetDirty,
                true,
                PrecisionPolicy.roundYield(rawYield),
                rawYield,
                iterations,
                repricingError,
                fallbacks,
                null
        );
    }

    private static YtmSolverResult nonConvergedResult(
            BondSpec spec,
            LocalDate settlementDate,
            PriceType priceType,
            BigDecimal targetDirty,
            BigDecimal rawYield,
            int maxIterations,
            BigDecimal repricingError,
            int fallbacks
    ) {
        return new YtmSolverResult(
                spec.bondId(),
                settlementDate,
                priceType,
                targetDirty,
                false,
                PrecisionPolicy.roundYield(rawYield),
                rawYield,
                maxIterations,
                repricingError,
                fallbacks,
                "Solver did not converge within maxIterations=" + maxIterations
        );
    }

    private static void validateSolverParams(
            BigDecimal rateTolerance,
            BigDecimal priceTolerance,
            int maxIterations
    ) {
        if (rateTolerance == null || rateTolerance.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BondValidationException("rateTolerance must be strictly positive");
        }
        if (priceTolerance == null || priceTolerance.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BondValidationException("priceTolerance must be strictly positive");
        }
        if (maxIterations <= 0) {
            throw new BondValidationException("maxIterations must be strictly positive");
        }
    }

    private record Bracket(boolean found, BigDecimal yLow, BigDecimal yHigh, BigDecimal exactYield, String reason) {
        static Bracket range(BigDecimal low, BigDecimal high) {
            return new Bracket(true, low, high, null, null);
        }

        static Bracket exact(BigDecimal exactYield) {
            return new Bracket(true, null, null, exactYield, null);
        }

        static Bracket failed(String reason) {
            return new Bracket(false, null, null, null, reason);
        }
    }
}
