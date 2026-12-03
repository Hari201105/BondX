package com.bondx.domain.math;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PrecisionPolicyTest {

    @Test
    void internalContextIsDecimal128WithHalfEvenRounding() {
        assertEquals(34, PrecisionPolicy.INTERNAL_MC.getPrecision());
        assertEquals(RoundingMode.HALF_EVEN, PrecisionPolicy.INTERNAL_MC.getRoundingMode());
        assertEquals(MathContext.DECIMAL128, PrecisionPolicy.INTERNAL_MC);
    }

    @Test
    void outputRoundingUsesHalfEvenAndConfiguredScales() {
        // Half-even tie-breaking verification at scale 6: 0.0000025 -> 0.000002, 0.0000035 -> 0.000004
        assertEquals(new BigDecimal("100.000002"),
                PrecisionPolicy.roundPrice(new BigDecimal("100.0000025")));
        assertEquals(new BigDecimal("100.000004"),
                PrecisionPolicy.roundPrice(new BigDecimal("100.0000035")));

        assertEquals(new BigDecimal("0.05250000"),
                PrecisionPolicy.roundYield(new BigDecimal("0.052500005")));
        assertEquals(new BigDecimal("4.12345679"),
                PrecisionPolicy.roundRisk(new BigDecimal("4.123456789")));
        assertEquals(new BigDecimal("-1.25000000"),
                PrecisionPolicy.roundElasticity(new BigDecimal("-1.250000004")));
    }

    @Test
    void rejectsNullValuesOnRounding() {
        assertThrows(NullPointerException.class, () -> PrecisionPolicy.roundPrice(null));
        assertThrows(NullPointerException.class, () -> PrecisionPolicy.roundYield(null));
        assertThrows(NullPointerException.class, () -> PrecisionPolicy.roundRisk(null));
        assertThrows(NullPointerException.class, () -> PrecisionPolicy.roundElasticity(null));
    }
}
