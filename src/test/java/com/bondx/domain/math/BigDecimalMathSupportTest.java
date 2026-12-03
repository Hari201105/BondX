package com.bondx.domain.math;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.math.MathContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BigDecimalMathSupportTest {

    private static final BigDecimal TOLERANCE_30_DIGITS = new BigDecimal("1E-30");

    @ParameterizedTest
    @CsvSource({
            "1.05, 0, 1",
            "1.05, 1, 1.05",
            "1.05, 2, 1.1025",
            "1.05, 4, 1.21550625",
            "2, 10, 1024",
            "2, -2, 0.25",
            "1.25, -3, 0.512",
            "-2, 3, -8",
            "-2, 4, 16",
            "0, 5, 0",
            "0, 0, 1"
    })
    void integerPowersMatchExactValues(String baseStr, String expStr, String expectedStr) {
        BigDecimal result = BigDecimalMathSupport.pow(new BigDecimal(baseStr), new BigDecimal(expStr));
        assertEquals(0, result.compareTo(new BigDecimal(expectedStr)),
                () -> "Expected " + expectedStr + " but got " + result);
    }

    @ParameterizedTest
    @CsvSource({
            "1.44, 0.5, 1.2",
            "1.21, 1.5, 1.331",
            "2.44140625, 0.25, 1.25",
            "2.44140625, 0.75, 1.953125",
            "2.44140625, -0.75, 0.512",
            "100, -0.5, 0.1"
    })
    void exactRationalFractionalPowersMatchIndependentAlgebraicReferences(
            String baseStr, String expStr, String expectedStr) {
        BigDecimal result = BigDecimalMathSupport.pow(new BigDecimal(baseStr), new BigDecimal(expStr));
        BigDecimal diff = result.subtract(new BigDecimal(expectedStr)).abs();
        assertTrue(diff.compareTo(TOLERANCE_30_DIGITS) < 0,
                () -> "Expected " + expectedStr + " within 1E-30 but got " + result + " (diff=" + diff + ")");
    }

    @Test
    void sqrtTwoMatchesIndependentThirtyFourDigitReference() {
        BigDecimal sqrt2 = BigDecimalMathSupport.pow(new BigDecimal("2"), new BigDecimal("0.5"));
        BigDecimal reference = new BigDecimal("1.414213562373095048801688724209698");
        BigDecimal diff = sqrt2.subtract(reference).abs();
        assertTrue(diff.compareTo(new BigDecimal("1E-32")) <= 0,
                () -> "sqrt(2) mismatch: got " + sqrt2 + ", diff=" + diff);
    }

    @Test
    void nonIntegerPowerIdentitiesHoldToHighPrecision() {
        MathContext mc = PrecisionPolicy.INTERNAL_MC;

        // Verify (1.05^2.5)^2 == 1.05^5
        BigDecimal base = new BigDecimal("1.05");
        BigDecimal halfFive = BigDecimalMathSupport.pow(base, new BigDecimal("2.5"));
        BigDecimal squared = halfFive.multiply(halfFive, mc);
        BigDecimal exactFifth = base.pow(5, mc);
        assertTrue(squared.subtract(exactFifth).abs().compareTo(TOLERANCE_30_DIGITS) < 0);

        // Verify (1.0325^-19.75)^4 == 1.0325^-79 (typical long-dated semi-annual bond stub discounting)
        BigDecimal bondFactor = new BigDecimal("1.0325");
        BigDecimal df = BigDecimalMathSupport.pow(bondFactor, new BigDecimal("-19.75"));
        BigDecimal dfPow4 = df.pow(4, mc);
        BigDecimal exactNeg79 = bondFactor.pow(-79, mc);
        assertTrue(dfPow4.subtract(exactNeg79).abs().compareTo(TOLERANCE_30_DIGITS) < 0);

        // Verify reciprocal identity: a^b * a^(-b) == 1
        BigDecimal pos = BigDecimalMathSupport.pow(new BigDecimal("1.04125"), new BigDecimal("13.3719"));
        BigDecimal neg = BigDecimalMathSupport.pow(new BigDecimal("1.04125"), new BigDecimal("-13.3719"));
        BigDecimal product = pos.multiply(neg, mc);
        assertTrue(product.subtract(BigDecimal.ONE).abs().compareTo(TOLERANCE_30_DIGITS) < 0);
    }

    @Test
    void discountFactorHandlesValidAndBoundaryRates() {
        BigDecimal dfZeroPeriods = BigDecimalMathSupport.discountFactor(new BigDecimal("0.03"), BigDecimal.ZERO);
        assertEquals(0, dfZeroPeriods.compareTo(BigDecimal.ONE));

        // Semi-annual 6% nominal yield (3% periodic) for 2 periods: 1 / 1.03^2
        BigDecimal dfTwoPeriods = BigDecimalMathSupport.discountFactor(new BigDecimal("0.03"), new BigDecimal("2"));
        BigDecimal expected = BigDecimal.ONE.divide(new BigDecimal("1.0609"), PrecisionPolicy.INTERNAL_MC);
        assertTrue(dfTwoPeriods.subtract(expected).abs().compareTo(TOLERANCE_30_DIGITS) < 0);

        // Negative periodic rate (-0.5% periodic) remains valid when 1 + r > 0
        BigDecimal dfNegativeRate = BigDecimalMathSupport.discountFactor(new BigDecimal("-0.005"), new BigDecimal("2"));
        assertTrue(dfNegativeRate.compareTo(BigDecimal.ONE) > 0);
    }

    @Test
    void rejectsInvalidExponentsAndZeroDivisions() {
        assertThrows(ArithmeticException.class,
                () -> BigDecimalMathSupport.pow(BigDecimal.ZERO, new BigDecimal("-1")));
        assertThrows(ArithmeticException.class,
                () -> BigDecimalMathSupport.pow(new BigDecimal("-1.5"), new BigDecimal("0.5")));
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalMathSupport.discountFactor(new BigDecimal("-1.0"), BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalMathSupport.discountFactor(new BigDecimal("0.05"), new BigDecimal("-0.5")));
        assertThrows(ArithmeticException.class,
                () -> BigDecimalMathSupport.divide(BigDecimal.TEN, BigDecimal.ZERO));
    }
}
