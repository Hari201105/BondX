package com.bondx.io.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

/**
 * Serialized Yield-to-Maturity solver output block for a bond evaluation record.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record YtmOutput(
        BigDecimal solvedYield,
        boolean converged,
        int iterations,
        BigDecimal repricingError,
        String failureReason
) {
}
