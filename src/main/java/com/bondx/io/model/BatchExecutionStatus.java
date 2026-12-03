package com.bondx.io.model;

/**
 * Overall batch execution status.
 */
public enum BatchExecutionStatus {
    /** All records succeeded. */
    COMPLETED,
    /** Batch completed, with at least one failed record. */
    COMPLETED_WITH_FAILURES,
    /** Input batch contained zero bond records. */
    EMPTY
}
