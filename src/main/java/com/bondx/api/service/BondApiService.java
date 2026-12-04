package com.bondx.api.service;

import com.bondx.api.dto.BondPriceRequest;
import com.bondx.api.dto.BondRiskRequest;
import com.bondx.api.dto.BondYtmRequest;
import com.bondx.api.dto.ElasticityEvaluationRequest;
import com.bondx.api.dto.MarketValuationRequest;
import com.bondx.api.exception.DomainValidationFailureException;
import com.bondx.api.exception.InvalidRequestStructureException;
import com.bondx.api.exception.UnexpectedCalculationFailureException;
import com.bondx.io.model.BatchEvaluationRequest;
import com.bondx.io.model.BatchEvaluationResult;
import com.bondx.io.model.BondEvaluationRequest;
import com.bondx.io.model.BondEvaluationResult;
import com.bondx.io.model.ElasticityOutput;
import com.bondx.io.model.ErrorOutput;
import com.bondx.io.model.MarketValuationOutput;
import com.bondx.io.model.PricingOutput;
import com.bondx.io.model.RecordStatus;
import com.bondx.io.model.RequestedCalculation;
import com.bondx.io.model.RiskOutput;
import com.bondx.io.model.YtmOutput;
import com.bondx.service.BatchEvaluationService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * Stateless REST facade adapting HTTP portfolio and single-bond evaluation requests directly
 * to {@link BatchEvaluationService} without duplicating any financial logic.
 */
@Service
public class BondApiService {

    private static final String UNEXPECTED_PREFIX = "Unexpected calculation error:";

    private final BatchEvaluationService batchEvaluationService;

    public BondApiService(BatchEvaluationService batchEvaluationService) {
        this.batchEvaluationService = Objects.requireNonNull(
                batchEvaluationService, "batchEvaluationService must not be null");
    }

    /**
     * Validates batch-level structure and delegates portfolio evaluation to {@link BatchEvaluationService}.
     */
    public BatchEvaluationResult evaluatePortfolio(BatchEvaluationRequest request, boolean parallel) {
        if (request == null) {
            throw new InvalidRequestStructureException("Batch evaluation request body must not be null");
        }
        if (request.schemaVersion() != null
                && !BatchEvaluationRequest.CURRENT_SCHEMA_VERSION.equals(request.schemaVersion())) {
            throw new InvalidRequestStructureException(
                    "Unsupported schemaVersion '" + request.schemaVersion()
                            + "'; expected '" + BatchEvaluationRequest.CURRENT_SCHEMA_VERSION + "'");
        }
        if (request.bonds() == null) {
            throw new InvalidRequestStructureException("Batch request must include a 'bonds' array");
        }
        return batchEvaluationService.evaluate(request, parallel);
    }

    /**
     * Evaluates a multi-block single-bond request and maps failures to REST HTTP error exceptions.
     */
    public BondEvaluationResult evaluateBond(BondEvaluationRequest request) {
        if (request == null) {
            throw new InvalidRequestStructureException("Bond evaluation request body must not be null");
        }
        String bondId = request.bondSpec() != null ? request.bondSpec().bondId() : null;
        if (request.bondSpec() == null) {
            throw new InvalidRequestStructureException("bondSpec must not be null", bondId);
        }
        if (request.settlementDate() == null) {
            throw new InvalidRequestStructureException("settlementDate must not be null", bondId);
        }
        if (request.calculations() == null || request.calculations().isEmpty()) {
            throw new InvalidRequestStructureException(
                    "At least one calculation must be requested in 'calculations'", bondId);
        }
        if (request.calculations().stream().anyMatch(Objects::isNull)) {
            throw new InvalidRequestStructureException("calculations must not contain null entries", bondId);
        }

        BondEvaluationResult result = batchEvaluationService.evaluateSingle(request);
        if (result.status() == RecordStatus.FAILED) {
            throw mapSingleFailure(result);
        }
        return result;
    }

    public PricingOutput price(BondPriceRequest request) {
        BondEvaluationRequest evalReq = new BondEvaluationRequest(
                request.bondSpec(),
                request.currency(),
                request.settlementDate(),
                request.yield(),
                null,
                request.priceType(),
                null,
                null,
                null,
                List.of(RequestedCalculation.PRICE)
        );
        return evaluateBond(evalReq).pricing();
    }

    public YtmOutput solveYtm(BondYtmRequest request) {
        BondEvaluationRequest evalReq = new BondEvaluationRequest(
                request.bondSpec(),
                null,
                request.settlementDate(),
                null,
                request.targetPrice(),
                request.priceType(),
                null,
                null,
                null,
                List.of(RequestedCalculation.YTM)
        );
        return evaluateBond(evalReq).ytm();
    }

    public RiskOutput calculateRisk(BondRiskRequest request) {
        BondEvaluationRequest evalReq = new BondEvaluationRequest(
                request.bondSpec(),
                null,
                request.settlementDate(),
                request.yield(),
                null,
                null,
                null,
                null,
                null,
                List.of(RequestedCalculation.RISK)
        );
        return evaluateBond(evalReq).risk();
    }

    public MarketValuationOutput evaluateMarketValuation(MarketValuationRequest request) {
        BondEvaluationRequest evalReq = new BondEvaluationRequest(
                request.bondSpec(),
                null,
                request.settlementDate(),
                null,
                null,
                null,
                request.marketData(),
                request.yieldSourceMode(),
                null,
                List.of(RequestedCalculation.MARKET_VALUATION)
        );
        return evaluateBond(evalReq).marketValuation();
    }

    public ElasticityOutput evaluateElasticity(ElasticityEvaluationRequest request) {
        BondEvaluationRequest evalReq = new BondEvaluationRequest(
                request.bondSpec(),
                null,
                request.settlementDate(),
                request.yield(),
                null,
                null,
                null,
                null,
                request.elasticity(),
                List.of(RequestedCalculation.ELASTICITY)
        );
        return evaluateBond(evalReq).elasticity();
    }

    private static RuntimeException mapSingleFailure(BondEvaluationResult result) {
        ErrorOutput err = result.error();
        if (err == null) {
            return new UnexpectedCalculationFailureException(result.bondId(), "Unknown failure");
        }
        if (err.message() != null && err.message().startsWith(UNEXPECTED_PREFIX)) {
            return new UnexpectedCalculationFailureException(result.bondId(), err.message());
        }
        return new DomainValidationFailureException(err.code(), result.bondId(), err.message());
    }
}
