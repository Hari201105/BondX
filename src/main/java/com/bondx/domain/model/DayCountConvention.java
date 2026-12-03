package com.bondx.domain.model;

/**
 * Supported fixed-income day-count conventions for accrual and year-fraction calculations.
 */
public enum DayCountConvention {

    ACT_360("ACT/360"),
    ACT_365F("ACT/365F"),
    ACT_ACT_ISDA("ACT/ACT ISDA"),
    ACT_ACT_ICMA("ACT/ACT ICMA"),
    THIRTY_360_US("30/360 US"),
    THIRTY_E_360("30E/360");

    private final String code;

    DayCountConvention(String code) {
        this.code = code;
    }

    /** Standard market notation label for this convention. */
    public String code() {
        return code;
    }
}
