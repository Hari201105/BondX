package com.bondx.io.model;

/**
 * Serialized per-record error block when a bond fails validation or calculation.
 */
public record ErrorOutput(
        BatchErrorCode code,
        String message
) {
}
