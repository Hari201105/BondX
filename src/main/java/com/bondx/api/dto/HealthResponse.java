package com.bondx.api.dto;

import java.time.Instant;

/**
 * Service health response for {@code GET /api/v1/health}.
 */
public record HealthResponse(
        String status,
        String service,
        Instant timestamp
) {
}
