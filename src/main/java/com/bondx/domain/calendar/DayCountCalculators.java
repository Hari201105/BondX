package com.bondx.domain.calendar;

import com.bondx.domain.model.DayCountConvention;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Registry resolving {@link DayCountConvention} enum values to stateless {@link DayCountCalculator} instances.
 */
public final class DayCountCalculators {

    private static final Map<DayCountConvention, DayCountCalculator> CALCULATORS = buildRegistry();

    private DayCountCalculators() {
    }

    private static Map<DayCountConvention, DayCountCalculator> buildRegistry() {
        EnumMap<DayCountConvention, DayCountCalculator> map = new EnumMap<>(DayCountConvention.class);
        map.put(DayCountConvention.ACT_360, new Actual360());
        map.put(DayCountConvention.ACT_365F, new Actual365Fixed());
        map.put(DayCountConvention.ACT_ACT_ISDA, new ActualActualIsda());
        map.put(DayCountConvention.ACT_ACT_ICMA, new ActualActualIcma());
        map.put(DayCountConvention.THIRTY_360_US, new Thirty360Us());
        map.put(DayCountConvention.THIRTY_E_360, new ThirtyE360());
        return Map.copyOf(map);
    }

    /** Returns the calculator for the given {@link DayCountConvention}. */
    public static DayCountCalculator forConvention(DayCountConvention convention) {
        Objects.requireNonNull(convention, "convention must not be null");
        return CALCULATORS.get(convention);
    }
}
