package com.bondx.domain.validation;

import com.bondx.domain.math.BigDecimalMathSupport;
import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.PriceType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Validates bond specifications, settlement dates, yields, prices, and accrual intervals.
 */
public final class BondInputValidator {

    private BondInputValidator() {
    }

    /**
     * Validates all structural and boundary invariants of a {@link BondSpec}.
     *
     * @throws BondValidationException if any field is null, out of range, or chronologically inconsistent
     */
    public static void validateBondSpec(BondSpec spec) {
        if (spec == null) {
            throw new BondValidationException("BondSpec must not be null");
        }
        if (spec.bondId() == null || spec.bondId().isBlank()) {
            throw new BondValidationException("bondId must not be null or blank");
        }
        if (spec.faceValue() == null || spec.faceValue().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BondValidationException("faceValue must be strictly positive");
        }
        if (spec.couponRate() == null || spec.couponRate().compareTo(BigDecimal.ZERO) < 0) {
            throw new BondValidationException("couponRate must be non-negative");
        }
        if (spec.couponFrequency() == null) {
            throw new BondValidationException("couponFrequency must not be null");
        }
        if (spec.dayCountConvention() == null) {
            throw new BondValidationException("dayCountConvention must not be null");
        }
        if (spec.issueDate() == null) {
            throw new BondValidationException("issueDate must not be null");
        }
        if (spec.maturityDate() == null) {
            throw new BondValidationException("maturityDate must not be null");
        }

        LocalDate datedDate = spec.effectiveDatedDate();
        if (!spec.issueDate().isBefore(spec.maturityDate())) {
            throw new BondValidationException("issueDate must be strictly before maturityDate");
        }
        if (datedDate.isBefore(spec.issueDate())) {
            throw new BondValidationException("datedDate must not precede issueDate");
        }
        if (!datedDate.isBefore(spec.maturityDate())) {
            throw new BondValidationException("datedDate must be strictly before maturityDate");
        }

        if (spec.couponFrequency().isZeroCoupon()) {
            validateZeroCouponSpec(spec);
        } else {
            validateStubDates(spec, datedDate);
        }
    }

    private static void validateZeroCouponSpec(BondSpec spec) {
        if (spec.couponRate().compareTo(BigDecimal.ZERO) != 0) {
            throw new BondValidationException("Zero-coupon bond must have couponRate == 0");
        }
        if (spec.firstCouponDate() != null || spec.penultimateCouponDate() != null) {
            throw new BondValidationException("Zero-coupon bond must not specify stub coupon dates");
        }
        CouponFrequency zeroFreq = spec.zeroCouponCompoundingFrequency();
        if (zeroFreq != null && zeroFreq.isZeroCoupon()) {
            throw new BondValidationException(
                    "zeroCouponCompoundingFrequency must be a positive compounding frequency");
        }
    }

    private static void validateStubDates(BondSpec spec, LocalDate datedDate) {
        LocalDate first = spec.firstCouponDate();
        LocalDate penultimate = spec.penultimateCouponDate();

        if (first != null) {
            if (!first.isAfter(datedDate) || first.isAfter(spec.maturityDate())) {
                throw new BondValidationException(
                        "firstCouponDate must lie in (datedDate, maturityDate]");
            }
        }
        if (penultimate != null) {
            if (!penultimate.isAfter(datedDate) || !penultimate.isBefore(spec.maturityDate())) {
                throw new BondValidationException(
                        "penultimateCouponDate must lie strictly in (datedDate, maturityDate)");
            }
        }
        if (first != null && penultimate != null && penultimate.isBefore(first)) {
            throw new BondValidationException(
                    "penultimateCouponDate must not precede firstCouponDate");
        }
    }

    /**
     * Validates a settlement date against a {@link BondSpec}.
     *
     * @throws BondValidationException if settlement precedes datedDate or is on/after maturityDate
     */
    public static void validateSettlementDate(BondSpec spec, LocalDate settlementDate) {
        validateBondSpec(spec);
        if (settlementDate == null) {
            throw new BondValidationException("settlementDate must not be null");
        }
        LocalDate datedDate = spec.effectiveDatedDate();
        if (settlementDate.isBefore(datedDate)) {
            throw new BondValidationException("settlementDate must not precede datedDate");
        }
        if (!settlementDate.isBefore(spec.maturityDate())) {
            throw new BondValidationException("settlementDate must be strictly before maturityDate");
        }
    }

    /**
     * Validates that an annualized nominal yield keeps the periodic compounding factor strictly positive.
     *
     * @throws BondValidationException if {@code annualYield} is null or {@code 1 + annualYield / f <= 0}
     */
    public static void validateYield(BondSpec spec, BigDecimal annualYield) {
        validateBondSpec(spec);
        if (annualYield == null) {
            throw new BondValidationException("annualYield must not be null");
        }
        BigDecimal freq = BigDecimal.valueOf(spec.effectiveCompoundingFrequency().paymentsPerYear());
        BigDecimal periodicRate = BigDecimalMathSupport.divide(annualYield, freq);
        BigDecimal factor = BigDecimal.ONE.add(periodicRate, PrecisionPolicy.INTERNAL_MC);
        if (factor.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BondValidationException(
                    "annualYield yields non-positive periodic compounding factor: " + annualYield);
        }
    }

    /**
     * Validates a market price input and its explicit {@link PriceType}.
     *
     * @throws BondValidationException if {@code price <= 0} or {@code priceType} is null
     */
    public static void validatePrice(BigDecimal price, PriceType priceType) {
        if (priceType == null) {
            throw new BondValidationException("priceType must not be null");
        }
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BondValidationException("price must be strictly positive");
        }
    }

    /**
     * Validates an accrual date interval {@code [startDate, endDate]}.
     *
     * @throws BondValidationException if either date is null or {@code endDate < startDate}
     */
    public static void validateDateRange(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new BondValidationException("startDate and endDate must not be null");
        }
        if (endDate.isBefore(startDate)) {
            throw new BondValidationException(
                    "endDate (" + endDate + ") must not precede startDate (" + startDate + ")");
        }
    }
}
