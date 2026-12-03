package com.bondx.domain.pricing;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Immutable result returned by {@link YieldToMaturitySolver}.
 *
 * @param bondId identifier of the solved bond
 * @param settlementDate valuation settlement date
 * @param inputPriceType whether the caller supplied a {@code CLEAN} or {@code DIRTY} target price
 * @param targetDirtyPrice full-precision dirty price target used by the solver
 * @param converged true if stopping tolerance was reached within {@code maxIterations}
 * @param solvedYield annualized YTM rounded to {@link com.bondx.domain.math.PrecisionPolicy#YIELD_SCALE}
 *                    (null if bracketing failed before solving)
 * @param rawSolvedYield full-precision annualized YTM ({@link com.bondx.domain.math.PrecisionPolicy#INTERNAL_MC})
 * @param iterations number of solver iterations executed
 * @param repricingError absolute dirty-price residual {@code |P_dirty(rawSolvedYield) - targetDirtyPrice|}
 * @param newtonFallbackCount number of times safeguarded Newton-Raphson fell back to bisection
 * @param failureReason diagnostic message when {@code converged == false}, otherwise null
 */
public record YtmSolverResult(
        String bondId,
        LocalDate settlementDate,
        com.bondx.domain.model.PriceType inputPriceType,
        BigDecimal targetDirtyPrice,
        boolean converged,
        BigDecimal solvedYield,
        BigDecimal rawSolvedYield,
        int iterations,
        BigDecimal repricingError,
        int newtonFallbackCount,
        String failureReason
) {
}
