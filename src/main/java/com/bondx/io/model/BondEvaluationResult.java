package com.bondx.io.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Per-bond evaluation result in a batch output, preserving input order and omitting unrequested blocks.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BondEvaluationResult(
        int recordIndex,
        String bondId,
        RecordStatus status,
        PricingOutput pricing,
        YtmOutput ytm,
        RiskOutput risk,
        MarketValuationOutput marketValuation,
        ElasticityOutput elasticity,
        ErrorOutput error
) {
    public static BondEvaluationResult failed(int recordIndex, String bondId, BatchErrorCode code, String message) {
        return new BondEvaluationResult(
                recordIndex,
                bondId,
                RecordStatus.FAILED,
                null,
                null,
                null,
                null,
                null,
                new ErrorOutput(code, message)
        );
    }
}
