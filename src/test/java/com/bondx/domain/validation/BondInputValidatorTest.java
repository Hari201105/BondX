package com.bondx.domain.validation;

import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.model.PriceType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BondInputValidatorTest {

    private static final LocalDate ISSUE = LocalDate.of(2025, 1, 15);
    private static final LocalDate MATURITY = LocalDate.of(2030, 1, 15);

    private static BondSpec validRegularBond() {
        return BondSpec.regular(
                "BOND-VALID",
                new BigDecimal("100"),
                new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.ACT_ACT_ICMA,
                ISSUE,
                MATURITY,
                false
        );
    }

    @Test
    void acceptsValidRegularStubAndZeroCouponBonds() {
        BondSpec regular = validRegularBond();
        assertDoesNotThrow(() -> BondInputValidator.validateBondSpec(regular));
        assertDoesNotThrow(() -> BondInputValidator.validateSettlementDate(regular, ISSUE));
        assertDoesNotThrow(() -> BondInputValidator.validateSettlementDate(regular, LocalDate.of(2027, 6, 1)));
        assertDoesNotThrow(() -> BondInputValidator.validateYield(regular, new BigDecimal("0.05")));
        assertDoesNotThrow(() -> BondInputValidator.validateYield(regular, new BigDecimal("-0.01")));
        assertDoesNotThrow(() -> BondInputValidator.validatePrice(new BigDecimal("98.5"), PriceType.CLEAN));

        BondSpec withStubs = new BondSpec(
                "BOND-STUB",
                new BigDecimal("1000"),
                new BigDecimal("0.04"),
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_US,
                ISSUE,
                ISSUE,
                MATURITY,
                LocalDate.of(2025, 4, 15),
                LocalDate.of(2029, 10, 15),
                false,
                null
        );
        assertDoesNotThrow(() -> BondInputValidator.validateBondSpec(withStubs));

        BondSpec zero = new BondSpec(
                "BOND-ZERO",
                new BigDecimal("100"),
                BigDecimal.ZERO,
                CouponFrequency.ZERO_COUPON,
                DayCountConvention.ACT_365F,
                ISSUE,
                ISSUE,
                MATURITY,
                null,
                null,
                false,
                CouponFrequency.ANNUAL
        );
        assertDoesNotThrow(() -> BondInputValidator.validateBondSpec(zero));
    }

    @Test
    void rejectsInvalidBondSpecFields() {
        assertThrows(BondValidationException.class, () -> BondInputValidator.validateBondSpec(null));

        assertThrows(BondValidationException.class, () -> BondInputValidator.validateBondSpec(
                BondSpec.regular(" ", new BigDecimal("100"), new BigDecimal("0.05"),
                        CouponFrequency.ANNUAL, DayCountConvention.ACT_360, ISSUE, MATURITY, false)));

        assertThrows(BondValidationException.class, () -> BondInputValidator.validateBondSpec(
                BondSpec.regular("B1", BigDecimal.ZERO, new BigDecimal("0.05"),
                        CouponFrequency.ANNUAL, DayCountConvention.ACT_360, ISSUE, MATURITY, false)));

        assertThrows(BondValidationException.class, () -> BondInputValidator.validateBondSpec(
                BondSpec.regular("B1", new BigDecimal("100"), new BigDecimal("-0.001"),
                        CouponFrequency.ANNUAL, DayCountConvention.ACT_360, ISSUE, MATURITY, false)));

        // Issue >= Maturity
        assertThrows(BondValidationException.class, () -> BondInputValidator.validateBondSpec(
                BondSpec.regular("B1", new BigDecimal("100"), new BigDecimal("0.05"),
                        CouponFrequency.ANNUAL, DayCountConvention.ACT_360, MATURITY, ISSUE, false)));

        // DatedDate before IssueDate
        assertThrows(BondValidationException.class, () -> BondInputValidator.validateBondSpec(
                new BondSpec("B1", new BigDecimal("100"), new BigDecimal("0.05"),
                        CouponFrequency.ANNUAL, DayCountConvention.ACT_360,
                        ISSUE, ISSUE.minusDays(1), MATURITY, null, null, false, null)));
    }

    @Test
    void rejectsInvalidStubsAndZeroCouponConfigurations() {
        // Zero coupon with non-zero coupon rate
        assertThrows(BondValidationException.class, () -> BondInputValidator.validateBondSpec(
                new BondSpec("Z1", new BigDecimal("100"), new BigDecimal("0.01"),
                        CouponFrequency.ZERO_COUPON, DayCountConvention.ACT_365F,
                        ISSUE, ISSUE, MATURITY, null, null, false, null)));

        // Zero coupon with compounding frequency ZERO_COUPON
        assertThrows(BondValidationException.class, () -> BondInputValidator.validateBondSpec(
                new BondSpec("Z2", new BigDecimal("100"), BigDecimal.ZERO,
                        CouponFrequency.ZERO_COUPON, DayCountConvention.ACT_365F,
                        ISSUE, ISSUE, MATURITY, null, null, false, CouponFrequency.ZERO_COUPON)));

        // Penultimate coupon before first coupon
        assertThrows(BondValidationException.class, () -> BondInputValidator.validateBondSpec(
                new BondSpec("S1", new BigDecimal("100"), new BigDecimal("0.05"),
                        CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                        ISSUE, ISSUE, MATURITY,
                        LocalDate.of(2026, 1, 15), LocalDate.of(2025, 7, 15), false, null)));
    }

    @Test
    void rejectsInvalidSettlementYieldPriceAndDateRanges() {
        BondSpec bond = validRegularBond();

        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validateSettlementDate(bond, ISSUE.minusDays(1)));
        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validateSettlementDate(bond, MATURITY));
        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validateSettlementDate(bond, MATURITY.plusDays(1)));

        // Semi-annual yield: -1.99 valid (1 + y/2 = 0.005 > 0), <= -2.0 rejected
        assertDoesNotThrow(
                () -> BondInputValidator.validateYield(bond, new BigDecimal("-1.99")));
        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validateYield(bond, new BigDecimal("-2.0")));
        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validateYield(bond, new BigDecimal("-2.5")));

        // Annual yield: -0.99 valid, <= -1.0 rejected
        BondSpec annualBond = BondSpec.regular("B-ANN", new BigDecimal("100"), new BigDecimal("0.04"),
                CouponFrequency.ANNUAL, DayCountConvention.ACT_365F, ISSUE, MATURITY, false);
        assertDoesNotThrow(() -> BondInputValidator.validateYield(annualBond, new BigDecimal("-0.99")));
        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validateYield(annualBond, new BigDecimal("-1.0")));

        // Quarterly yield: -3.99 valid, <= -4.0 rejected
        BondSpec qBond = BondSpec.regular("B-QTR", new BigDecimal("100"), new BigDecimal("0.04"),
                CouponFrequency.QUARTERLY, DayCountConvention.ACT_360, ISSUE, MATURITY, false);
        assertDoesNotThrow(() -> BondInputValidator.validateYield(qBond, new BigDecimal("-3.99")));
        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validateYield(qBond, new BigDecimal("-4.0")));

        // Settlement boundary with datedDate > issueDate
        LocalDate delayedDated = ISSUE.plusDays(15);
        BondSpec delayedBond = new BondSpec("B-DELAY", new BigDecimal("100"), new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                ISSUE, delayedDated, MATURITY, null, null, false, null);
        assertDoesNotThrow(() -> BondInputValidator.validateSettlementDate(delayedBond, delayedDated));
        assertDoesNotThrow(() -> BondInputValidator.validateSettlementDate(delayedBond, MATURITY.minusDays(1)));
        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validateSettlementDate(delayedBond, delayedDated.minusDays(1)));

        // Zero-coupon rejects stub dates
        assertThrows(BondValidationException.class, () -> BondInputValidator.validateBondSpec(
                new BondSpec("Z3", new BigDecimal("100"), BigDecimal.ZERO,
                        CouponFrequency.ZERO_COUPON, DayCountConvention.ACT_365F,
                        ISSUE, ISSUE, MATURITY, ISSUE.plusMonths(6), null, false, null)));

        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validatePrice(BigDecimal.ZERO, PriceType.CLEAN));
        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validatePrice(new BigDecimal("100"), null));

        assertThrows(BondValidationException.class,
                () -> BondInputValidator.validateDateRange(LocalDate.of(2025, 5, 1), LocalDate.of(2025, 4, 30)));
        assertDoesNotThrow(
                () -> BondInputValidator.validateDateRange(LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 1)));
    }
}
