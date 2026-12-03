package com.bondx.io.model;

import java.time.Instant;
import java.util.List;

/**
 * Top-level JSON batch evaluation output schema.
 */
public record BatchEvaluationResult(
        String schemaVersion,
        String batchId,
        Instant evaluatedAt,
        BatchExecutionStatus status,
        int totalRecords,
        int successfulRecords,
        int failedRecords,
        long executionTimeMillis,
        List<String> duplicateBondIds,
        List<BondEvaluationResult> results
) {
    public BatchEvaluationResult {
        duplicateBondIds = List.copyOf(duplicateBondIds);
        results = List.copyOf(results);
    }
}
