package com.bondx.domain.model;

/**
 * Identifies whether a quoted or input bond price includes accrued interest.
 */
public enum PriceType {
    /** Quoted price excluding accrued interest. */
    CLEAN,
    /** Settlement (full) price including accrued interest. */
    DIRTY
}
