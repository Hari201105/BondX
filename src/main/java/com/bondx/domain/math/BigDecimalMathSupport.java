package com.bondx.domain.math;

import ch.obermuhlner.math.big.BigDecimalMath;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Objects;

/**
 * Deterministic {@link BigDecimal} mathematical operations backed by {@link PrecisionPolicy#INTERNAL_MC}
 * and {@code ch.obermuhlner:big-math} for fractional powers.
 *
 * <p>No {@code double} or {@code float} conversions are performed anywhere in this class.
 */
public final class BigDecimalMathSupport {

    private BigDecimalMathSupport() {
    }

    /**
     * Raises {@code base} to {@code exponent} under {@link PrecisionPolicy#INTERNAL_MC}.
     *
     * <p>Integer exponents use JDK {@link BigDecimal#pow(int, MathContext)} directly. Non-integer
     * exponents require {@code base >= 0} and delegate to {@link BigDecimalMath#pow(BigDecimal, BigDecimal, MathContext)}.
     *
     * @param base the base value (must not be null)
     * @param exponent the exponent value (must not be null)
     * @return {@code base ^ exponent} computed in {@link PrecisionPolicy#INTERNAL_MC}
     * @throws ArithmeticException if {@code base == 0} and {@code exponent < 0}, or {@code base < 0} with non-integer exponent
     */
    public static BigDecimal pow(BigDecimal base, BigDecimal exponent) {
        Objects.requireNonNull(base, "base must not be null");
        Objects.requireNonNull(exponent, "exponent must not be null");

        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        int baseSign = base.compareTo(BigDecimal.ZERO);
        int expSign = exponent.compareTo(BigDecimal.ZERO);

        if (expSign == 0) {
            return BigDecimal.ONE;
        }
        if (baseSign == 0) {
            if (expSign < 0) {
                throw new ArithmeticException("Zero base cannot be raised to a negative exponent: " + exponent);
            }
            return BigDecimal.ZERO;
        }
        if (base.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ONE;
        }

        BigDecimal normalizedExp = exponent.stripTrailingZeros();
        if (normalizedExp.scale() <= 0) {
            try {
                int intExp = normalizedExp.intValueExact();
                return base.pow(intExp, mc);
            } catch (ArithmeticException ignored) {
                // Exponent exceeds 32-bit int range; fall through to BigDecimalMath if base > 0.
            }
        }

        if (baseSign < 0) {
            throw new ArithmeticException(
                    "Negative base cannot be raised to a non-integer or out-of-range exponent: base="
                            + base + ", exponent=" + exponent);
        }

        return BigDecimalMath.pow(base, exponent, mc);
    }

    /**
     * Computes a periodic compounding discount factor {@code (1 + periodicRate)^(-periods)}.
     *
     * @param periodicRate periodic yield {@code y / f}; must satisfy {@code 1 + periodicRate > 0}
     * @param periods number of coupon periods from settlement {@code t >= 0}
     * @return discount factor in {@link PrecisionPolicy#INTERNAL_MC}
     * @throws IllegalArgumentException if {@code 1 + periodicRate <= 0} or {@code periods < 0}
     */
    public static BigDecimal discountFactor(BigDecimal periodicRate, BigDecimal periods) {
        Objects.requireNonNull(periodicRate, "periodicRate must not be null");
        Objects.requireNonNull(periods, "periods must not be null");

        if (periods.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("periods must be non-negative, got: " + periods);
        }

        BigDecimal compoundingBase = BigDecimal.ONE.add(periodicRate, PrecisionPolicy.INTERNAL_MC);
        if (compoundingBase.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Compounding base (1 + periodicRate) must be strictly positive, got: " + compoundingBase);
        }

        return pow(compoundingBase, periods.negate());
    }

    /**
     * Divides {@code numerator} by {@code denominator} using {@link PrecisionPolicy#INTERNAL_MC}.
     *
     * @throws ArithmeticException if {@code denominator} is zero
     */
    public static BigDecimal divide(BigDecimal numerator, BigDecimal denominator) {
        Objects.requireNonNull(numerator, "numerator must not be null");
        Objects.requireNonNull(denominator, "denominator must not be null");
        if (denominator.compareTo(BigDecimal.ZERO) == 0) {
            throw new ArithmeticException("Division by zero");
        }
        return numerator.divide(denominator, PrecisionPolicy.INTERNAL_MC);
    }
}
