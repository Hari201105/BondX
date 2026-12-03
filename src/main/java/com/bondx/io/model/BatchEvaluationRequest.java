package com.bondx.io.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Top-level JSON batch evaluation input schema.
 */
public record BatchEvaluationRequest(
        String schemaVersion,
        String batchId,
        Boolean synthetic,
        String description,
        List<BondEvaluationRequest> bonds
) {
    public static final String CURRENT_SCHEMA_VERSION = "1.0";

    public BatchEvaluationRequest {
        bonds = bonds == null
                ? null
                : Collections.unmodifiableList(new ArrayList<>(bonds));
    }
}
