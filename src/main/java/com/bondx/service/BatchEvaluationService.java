package com.bondx.service;

import com.bondx.domain.market.MarketValuationResult;
import com.bondx.domain.market.MarketYieldCalculator;
import com.bondx.domain.market.PriceElasticityCalculator;
import com.bondx.domain.market.PriceElasticityRequest;
import com.bondx.domain.market.PriceElasticityResult;
import com.bondx.domain.market.ScenarioResult;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.PriceType;
import com.bondx.domain.model.RiskMetrics;
import com.bondx.domain.pricing.BondPriceQuote;
import com.bondx.domain.pricing.BondPricingEngine;
import com.bondx.domain.pricing.RiskMetricsCalculator;
import com.bondx.domain.pricing.YieldToMaturitySolver;
import com.bondx.domain.pricing.YtmSolverResult;
import com.bondx.domain.validation.BondInputValidator;
import com.bondx.domain.validation.BondValidationException;
import com.bondx.io.model.BatchErrorCode;
import com.bondx.io.model.BatchEvaluationRequest;
import com.bondx.io.model.BatchEvaluationResult;
import com.bondx.io.model.BatchExecutionStatus;
import com.bondx.io.model.BondEvaluationRequest;
import com.bondx.io.model.BondEvaluationResult;
import com.bondx.io.model.ElasticityInput;
import com.bondx.io.model.ElasticityOutput;
import com.bondx.io.model.MarketValuationOutput;
import com.bondx.io.model.PricingOutput;
import com.bondx.io.model.RecordStatus;
import com.bondx.io.model.RequestedCalculation;
import com.bondx.io.model.RiskOutput;
import com.bondx.io.model.YtmOutput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Stateless batch evaluation service orchestrating BondX pricing, YTM solving, risk analytics,
 * market valuation, and elasticity scenarios.
 *
 * <p><b>Duplicate Bond ID Policy:</b> All records in a batch are evaluated in exact input order
 * without silently skipping duplicates; repeated {@code bondId} values are reported in
 * {@link BatchEvaluationResult#duplicateBondIds()}.
 */
@Service
public class BatchEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(BatchEvaluationService.class);

    /**
     * Evaluates all records sequentially in deterministic input order.
     */
    public BatchEvaluationResult evaluate(BatchEvaluationRequest request) {
        return evaluate(request, false);
    }

    /**
     * Evaluates all records in {@code request}, optionally using deterministic ordered parallel streams.
     */
    public BatchEvaluationResult evaluate(BatchEvaluationRequest request, boolean parallel) {
        Objects.requireNonNull(request, "BatchEvaluationRequest must not be null");
        List<BondEvaluationRequest> bonds = Objects.requireNonNull(request.bonds(), "bonds must not be null");

        long startNanos = System.nanoTime();
        List<String> duplicateBondIds = detectDuplicateBondIds(bonds);

        IntStream indexStream = IntStream.range(0, bonds.size());
        if (parallel && bonds.size() > 1) {
            indexStream = indexStream.parallel();
        }
        List<BondEvaluationResult> results = indexStream
                .mapToObj(i -> evaluateSingle(i, bonds.get(i)))
                .toList();

        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;
        int successCount = (int) results.stream().filter(r -> r.status() == RecordStatus.SUCCESS).count();
        int failedCount = results.size() - successCount;

        BatchExecutionStatus status;
        if (results.isEmpty()) {
            status = BatchExecutionStatus.EMPTY;
        } else if (failedCount > 0) {
            status = BatchExecutionStatus.COMPLETED_WITH_FAILURES;
        } else {
            status = BatchExecutionStatus.COMPLETED;
        }

        return new BatchEvaluationResult(
                BatchEvaluationRequest.CURRENT_SCHEMA_VERSION,
                request.batchId(),
                Instant.now(),
                status,
                results.size(),
                successCount,
                failedCount,
                elapsedMillis,
                duplicateBondIds,
                results
        );
    }

    /**
     * Evaluates a single bond request through the same validation, calculation, and error
     * classification pipeline used for batch evaluation.
     */
    public BondEvaluationResult evaluateSingle(BondEvaluationRequest request) {
        return evaluateSingle(0, request);
    }

    private BondEvaluationResult evaluateSingle(int index, BondEvaluationRequest req) {
        String bondId = extractBondId(req);
        try {
            if (req == null) {
                return BondEvaluationResult.failed(
                        index, null, BatchErrorCode.UNSUPPORTED_REQUEST, "Bond evaluation record must not be null");
            }
            if (req.calculations() == null || req.calculations().isEmpty()) {
                return BondEvaluationResult.failed(
                        index, bondId, BatchErrorCode.UNSUPPORTED_REQUEST,
                        "At least one calculation must be requested in 'calculations'");
            }
            for (RequestedCalculation calc : req.calculations()) {
                if (calc == null) {
                    return BondEvaluationResult.failed(
                            index, bondId, BatchErrorCode.UNSUPPORTED_REQUEST,
                            "Null entry in requested calculations");
                }
            }
            Set<RequestedCalculation> requested = EnumSet.copyOf(req.calculations());

            BondSpec spec = req.bondSpec();
            try {
                BondInputValidator.validateBondSpec(spec);
            } catch (BondValidationException ex) {
                return BondEvaluationResult.failed(index, bondId, BatchErrorCode.INVALID_BOND_SPEC, ex.getMessage());
            }

            LocalDate settlementDate = req.settlementDate();
            try {
                BondInputValidator.validateSettlementDate(spec, settlementDate);
            } catch (BondValidationException ex) {
                return BondEvaluationResult.failed(
                        index, bondId, BatchErrorCode.INVALID_SETTLEMENT_DATE, ex.getMessage());
            }

            PricingOutput pricingOut = null;
            YtmOutput ytmOut = null;
            YtmSolverResult ytmRawResult = null;
            MarketValuationOutput marketOut = null;
            MarketValuationResult marketRawResult = null;
            RiskOutput riskOut = null;
            ElasticityOutput elasticityOut = null;

            if (requested.contains(RequestedCalculation.PRICE)) {
                if (req.yield() == null) {
                    return BondEvaluationResult.failed(
                            index, bondId, BatchErrorCode.INVALID_YIELD,
                            "yield is required when PRICE calculation is requested");
                }
                try {
                    BondInputValidator.validateYield(spec, req.yield());
                } catch (BondValidationException ex) {
                    return BondEvaluationResult.failed(index, bondId, BatchErrorCode.INVALID_YIELD, ex.getMessage());
                }
                BondPriceQuote quote;
                try {
                    quote = BondPricingEngine.price(spec, settlementDate, req.yield());
                } catch (BondValidationException ex) {
                    return BondEvaluationResult.failed(index, bondId, BatchErrorCode.INVALID_BOND_SPEC, ex.getMessage());
                }
                String resolvedCurrency = resolveCurrency(req);
                PriceType outputBasis = req.priceType() != null ? req.priceType() : PriceType.CLEAN;
                pricingOut = new PricingOutput(
                        quote.cleanPrice(),
                        quote.dirtyPrice(),
                        quote.accruedInterest(),
                        resolvedCurrency,
                        outputBasis
                );
            }

            if (requested.contains(RequestedCalculation.YTM)) {
                try {
                    BondInputValidator.validatePrice(req.targetPrice(), req.priceType());
                } catch (BondValidationException ex) {
                    return BondEvaluationResult.failed(index, bondId, BatchErrorCode.INVALID_PRICE, ex.getMessage());
                }
                try {
                    ytmRawResult = YieldToMaturitySolver.solve(
                            spec, settlementDate, req.targetPrice(), req.priceType());
                } catch (BondValidationException ex) {
                    return BondEvaluationResult.failed(index, bondId, BatchErrorCode.INVALID_BOND_SPEC, ex.getMessage());
                }
                ytmOut = new YtmOutput(
                        ytmRawResult.solvedYield(),
                        ytmRawResult.converged(),
                        ytmRawResult.iterations(),
                        ytmRawResult.repricingError(),
                        ytmRawResult.failureReason()
                );
            }

            if (requested.contains(RequestedCalculation.MARKET_VALUATION)) {
                if (req.marketData() == null || req.yieldSourceMode() == null) {
                    return BondEvaluationResult.failed(
                            index, bondId, BatchErrorCode.INVALID_MARKET_DATA,
                            "marketData and yieldSourceMode are required when MARKET_VALUATION is requested");
                }
                try {
                    marketRawResult = MarketYieldCalculator.valueBond(
                            spec, settlementDate, req.marketData(), req.yieldSourceMode());
                } catch (BondValidationException ex) {
                    BatchErrorCode code = ex.getMessage() != null && ex.getMessage().contains("annualYield")
                            ? BatchErrorCode.INVALID_YIELD
                            : BatchErrorCode.INVALID_MARKET_DATA;
                    return BondEvaluationResult.failed(index, bondId, code, ex.getMessage());
                }
                marketOut = new MarketValuationOutput(
                        marketRawResult.valuationYield(),
                        marketRawResult.yieldSourceMode(),
                        marketRawResult.dirtyPrice(),
                        marketRawResult.cleanPrice(),
                        marketRawResult.accruedInterest(),
                        marketRawResult.marketYieldMinusReferenceRate(),
                        marketRawResult.comparedPriceType(),
                        marketRawResult.suppliedMarketPrice(),
                        marketRawResult.theoreticalMinusMarketPrice()
                );
            }

            if (requested.contains(RequestedCalculation.RISK)) {
                BigDecimal riskYield = resolveRiskYield(req, ytmRawResult, marketRawResult);
                if (riskYield == null) {
                    return BondEvaluationResult.failed(
                            index, bondId, BatchErrorCode.INVALID_YIELD,
                            "yield (or converged YTM / marketValuation yield) is required for RISK calculation");
                }
                try {
                    BondInputValidator.validateYield(spec, riskYield);
                } catch (BondValidationException ex) {
                    return BondEvaluationResult.failed(index, bondId, BatchErrorCode.INVALID_YIELD, ex.getMessage());
                }
                RiskMetrics metrics;
                try {
                    metrics = RiskMetricsCalculator.calculate(spec, settlementDate, riskYield);
                } catch (BondValidationException ex) {
                    return BondEvaluationResult.failed(index, bondId, BatchErrorCode.INVALID_BOND_SPEC, ex.getMessage());
                }
                riskOut = new RiskOutput(
                        metrics.macaulayDuration(),
                        metrics.modifiedDuration(),
                        metrics.dv01(),
                        metrics.convexity()
                );
            }

            if (requested.contains(RequestedCalculation.ELASTICITY)) {
                ElasticityInput eIn = req.elasticity();
                if (eIn == null) {
                    return BondEvaluationResult.failed(
                            index, bondId, BatchErrorCode.UNSUPPORTED_REQUEST,
                            "elasticity configuration is required when ELASTICITY calculation is requested");
                }
                try {
                    PriceElasticityResult elRes = evaluateElasticity(spec, settlementDate, req, eIn);
                    elasticityOut = toElasticityOutput(elRes);
                } catch (BondValidationException ex) {
                    String msg = ex.getMessage() != null ? ex.getMessage() : "";
                    BatchErrorCode code;
                    if (msg.contains("annualYield") || msg.contains("baselineYield")) {
                        code = BatchErrorCode.INVALID_YIELD;
                    } else if (msg.contains("exclusively")) {
                        code = BatchErrorCode.UNSUPPORTED_REQUEST;
                    } else if (msg.contains("Price") || msg.contains("price")) {
                        code = BatchErrorCode.INVALID_PRICE;
                    } else {
                        code = BatchErrorCode.CALCULATION_ERROR;
                    }
                    return BondEvaluationResult.failed(index, bondId, code, ex.getMessage());
                }
            }

            return new BondEvaluationResult(
                    index,
                    spec.bondId(),
                    RecordStatus.SUCCESS,
                    pricingOut,
                    ytmOut,
                    riskOut,
                    marketOut,
                    elasticityOut,
                    null
            );
        } catch (ArithmeticException ex) {
            log.warn("Arithmetic calculation error at record index={} bondId={}: {}", index, bondId, ex.getMessage());
            return BondEvaluationResult.failed(index, bondId, BatchErrorCode.CALCULATION_ERROR, ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("Unexpected failure evaluating record index={} bondId={}", index, bondId, ex);
            return BondEvaluationResult.failed(
                    index, bondId, BatchErrorCode.CALCULATION_ERROR,
                    "Unexpected calculation error: " + ex.getClass().getSimpleName());
        }
    }

    private static BigDecimal resolveRiskYield(
            BondEvaluationRequest req,
            YtmSolverResult ytmResult,
            MarketValuationResult marketResult
    ) {
        if (req.yield() != null) {
            return req.yield();
        }
        if (ytmResult != null && ytmResult.converged()) {
            return ytmResult.rawSolvedYield();
        }
        if (marketResult != null) {
            return marketResult.rawValuationYield();
        }
        return null;
    }

    private static PriceElasticityResult evaluateElasticity(
            BondSpec spec,
            LocalDate settlementDate,
            BondEvaluationRequest req,
            ElasticityInput eIn
    ) {
        boolean hasPrices = eIn.scenarioPrices() != null;
        boolean hasYields = eIn.scenarioYields() != null;
        if (hasPrices == hasYields) {
            throw new BondValidationException(
                    "Elasticity configuration must supply either scenarioPrices or scenarioYields (exclusively)");
        }
        if (hasPrices) {
            return PriceElasticityCalculator.evaluate(new PriceElasticityRequest(
                    spec.bondId(),
                    eIn.priceBasis(),
                    eIn.baselinePrice(),
                    eIn.baselineDemand(),
                    eIn.elasticityCoefficient(),
                    eIn.scenarioPrices()
            ));
        }
        BigDecimal baseYield = eIn.baselineYield() != null ? eIn.baselineYield() : req.yield();
        if (baseYield == null) {
            throw new BondValidationException(
                    "baselineYield (or request yield) is required when scenarioYields are used for elasticity");
        }
        return PriceElasticityCalculator.evaluateYieldScenarios(
                spec,
                settlementDate,
                baseYield,
                eIn.scenarioYields(),
                eIn.priceBasis(),
                eIn.baselineDemand(),
                eIn.elasticityCoefficient()
        );
    }

    private static ElasticityOutput toElasticityOutput(PriceElasticityResult result) {
        return new ElasticityOutput(
                result.priceBasis(),
                result.elasticityCoefficient(),
                result.demandClassification(),
                result.modelDisclaimer(),
                toScenarioOutput(result.baseline()),
                result.scenarios().stream().map(BatchEvaluationService::toScenarioOutput).toList()
        );
    }

    private static ElasticityOutput.ScenarioOutput toScenarioOutput(ScenarioResult s) {
        return new ElasticityOutput.ScenarioOutput(
                s.scenarioPrice(),
                s.percentagePriceChange(),
                s.estimatedDemand(),
                s.percentageDemandChange(),
                s.estimatedRevenue(),
                s.revenueChange(),
                s.percentageRevenueChange()
        );
    }

    private static String resolveCurrency(BondEvaluationRequest req) {
        if (req.currency() != null && !req.currency().isBlank()) {
            return req.currency();
        }
        if (req.marketData() != null && req.marketData().currency() != null) {
            return req.marketData().currency();
        }
        return null;
    }

    private static String extractBondId(BondEvaluationRequest req) {
        if (req == null || req.bondSpec() == null) {
            return null;
        }
        return req.bondSpec().bondId();
    }

    private static List<String> detectDuplicateBondIds(List<BondEvaluationRequest> bonds) {
        Set<String> seen = new HashSet<>();
        Set<String> duplicates = new LinkedHashSet<>();
        for (BondEvaluationRequest req : bonds) {
            String id = extractBondId(req);
            if (id != null && !id.isBlank() && !seen.add(id)) {
                duplicates.add(id);
            }
        }
        return List.copyOf(duplicates);
    }
}
