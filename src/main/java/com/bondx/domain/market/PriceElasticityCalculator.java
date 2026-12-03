package com.bondx.domain.market;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.PriceType;
import com.bondx.domain.pricing.BondPriceQuote;
import com.bondx.domain.pricing.BondPricingEngine;
import com.bondx.domain.validation.BondInputValidator;
import com.bondx.domain.validation.BondValidationException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Assumption-driven isoelastic demand-versus-price scenario calculator:
 * {@code Q(P) = Q0 * (P / P0)^epsilon}.
 *
 * <p>This module implements a scenario model with an externally supplied {@code epsilon}
 * coefficient; it does not estimate or calibrate demand from historical market observations.
 * Fractional demand estimates are kept at full {@link PrecisionPolicy#INTERNAL_MC} precision
 * internally and rounded only at the output boundary ({@link PrecisionPolicy#ELASTICITY_SCALE}).
 */
public final class PriceElasticityCalculator {

    public static final String SCENARIO_MODEL_DISCLAIMER =
            "Assumption-driven isoelastic scenario model Q(P) = Q0 * (P / P0)^epsilon using an "
                    + "externally supplied elasticity coefficient; does not claim empirical estimation "
                    + "from historical market demand observations.";

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private PriceElasticityCalculator() {
    }

    /**
     * Evaluates demand and revenue across all supplied scenario prices against {@code baselinePrice}
     * on one consistent {@link PriceType} basis.
     */
    public static PriceElasticityResult evaluate(PriceElasticityRequest request) {
        validateRequest(request);

        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        BigDecimal p0 = request.baselinePrice();
        BigDecimal q0 = request.baselineDemand();
        BigDecimal epsilon = request.elasticityCoefficient();
        BigDecimal baseRevenue = p0.multiply(q0, mc);

        ScenarioResult baseline = evaluateSingleScenario(p0, p0, q0, baseRevenue, epsilon, mc);

        List<ScenarioResult> scenarioResults = new ArrayList<>(request.scenarioPrices().size());
        for (BigDecimal scenarioPrice : request.scenarioPrices()) {
            scenarioResults.add(evaluateSingleScenario(
                    scenarioPrice, p0, q0, baseRevenue, epsilon, mc));
        }

        return new PriceElasticityResult(
                request.bondId(),
                request.priceBasis(),
                PrecisionPolicy.roundElasticity(epsilon),
                DemandClassification.fromCoefficient(epsilon),
                SCENARIO_MODEL_DISCLAIMER,
                baseline,
                scenarioResults
        );
    }

    /**
     * Evaluates demand scenarios directly from theoretical {@link BondPricingEngine} prices across
     * {@code baselineYield} and {@code scenarioYields} using one consistent {@link PriceType} basis.
     */
    public static PriceElasticityResult evaluateYieldScenarios(
            BondSpec spec,
            LocalDate settlementDate,
            BigDecimal baselineYield,
            List<BigDecimal> scenarioYields,
            PriceType priceBasis,
            BigDecimal baselineDemand,
            BigDecimal elasticityCoefficient
    ) {
        BondInputValidator.validateSettlementDate(spec, settlementDate);
        if (priceBasis == null) {
            throw new BondValidationException("priceBasis must not be null");
        }
        if (scenarioYields == null || scenarioYields.isEmpty()) {
            throw new BondValidationException("scenarioYields must not be null or empty");
        }

        BondPriceQuote baseQuote = BondPricingEngine.price(spec, settlementDate, baselineYield);
        BigDecimal p0 = selectRawPrice(baseQuote, priceBasis);

        List<BigDecimal> scenarioPrices = new ArrayList<>(scenarioYields.size());
        for (BigDecimal yield : scenarioYields) {
            BondPriceQuote quote = BondPricingEngine.price(spec, settlementDate, yield);
            scenarioPrices.add(selectRawPrice(quote, priceBasis));
        }

        return evaluate(new PriceElasticityRequest(
                spec.bondId(),
                priceBasis,
                p0,
                baselineDemand,
                elasticityCoefficient,
                scenarioPrices
        ));
    }

    private static BigDecimal selectRawPrice(BondPriceQuote quote, PriceType basis) {
        BigDecimal price = basis == PriceType.CLEAN ? quote.rawCleanPrice() : quote.rawDirtyPrice();
        if (price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BondValidationException(
                    "Theoretical " + basis + " price must be strictly positive for elasticity analysis, got: " + price);
        }
        return price;
    }

    private static ScenarioResult evaluateSingleScenario(
            BigDecimal price,
            BigDecimal p0,
            BigDecimal q0,
            BigDecimal baseRevenue,
            BigDecimal epsilon,
            MathContext mc
    ) {
        BigDecimal rawPctPriceChange = BigDecimalMathSupport.divide(price.subtract(p0, mc), p0)
                .multiply(HUNDRED, mc);

        BigDecimal rawDemand;
        BigDecimal rawPctDemandChange;
        BigDecimal rawRevenue;
        BigDecimal rawRevenueChange;
        BigDecimal rawPctRevenueChange;

        if (q0.compareTo(BigDecimal.ZERO) == 0) {
            rawDemand = BigDecimal.ZERO;
            rawPctDemandChange = BigDecimal.ZERO;
            rawRevenue = BigDecimal.ZERO;
            rawRevenueChange = BigDecimal.ZERO;
            rawPctRevenueChange = BigDecimal.ZERO;
        } else {
            BigDecimal priceRatio = BigDecimalMathSupport.divide(price, p0);
            BigDecimal demandFactor = BigDecimalMathSupport.pow(priceRatio, epsilon);
            rawDemand = q0.multiply(demandFactor, mc);
            rawPctDemandChange = BigDecimalMathSupport.divide(rawDemand.subtract(q0, mc), q0)
                    .multiply(HUNDRED, mc);
            rawRevenue = price.multiply(rawDemand, mc);
            rawRevenueChange = rawRevenue.subtract(baseRevenue, mc);
            rawPctRevenueChange = BigDecimalMathSupport.divide(rawRevenueChange, baseRevenue)
                    .multiply(HUNDRED, mc);
        }

        return new ScenarioResult(
                PrecisionPolicy.roundPrice(price),
                PrecisionPolicy.roundElasticity(rawPctPriceChange),
                PrecisionPolicy.roundElasticity(rawDemand),
                PrecisionPolicy.roundElasticity(rawPctDemandChange),
                PrecisionPolicy.roundPrice(rawRevenue),
                PrecisionPolicy.roundPrice(rawRevenueChange),
                PrecisionPolicy.roundElasticity(rawPctRevenueChange),
                price,
                rawDemand,
                rawRevenue,
                rawPctPriceChange,
                rawPctDemandChange,
                rawRevenueChange,
                rawPctRevenueChange
        );
    }

    private static void validateRequest(PriceElasticityRequest request) {
        if (request == null) {
            throw new BondValidationException("PriceElasticityRequest must not be null");
        }
        if (request.bondId() == null || request.bondId().isBlank()) {
            throw new BondValidationException("bondId must not be null or blank");
        }
        if (request.priceBasis() == null) {
            throw new BondValidationException("priceBasis (CLEAN or DIRTY) must not be null");
        }
        if (request.baselinePrice() == null || request.baselinePrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BondValidationException("baselinePrice (P0) must be strictly positive");
        }
        if (request.baselineDemand() == null || request.baselineDemand().compareTo(BigDecimal.ZERO) < 0) {
            throw new BondValidationException("baselineDemand (Q0) must be non-negative");
        }
        if (request.elasticityCoefficient() == null) {
            throw new BondValidationException("elasticityCoefficient (epsilon) must be supplied explicitly");
        }
        if (request.scenarioPrices() == null || request.scenarioPrices().isEmpty()) {
            throw new BondValidationException("scenarioPrices must not be null or empty");
        }
        for (BigDecimal price : request.scenarioPrices()) {
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BondValidationException(
                        "Every scenarioPrice (P) must be strictly positive, got: " + price);
            }
        }
    }
}
