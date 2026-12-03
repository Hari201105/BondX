package com.bondx.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DomainModelTest {

    @Test
    void couponFrequencyMetadataMatchesMarketPeriods() {
        assertEquals(0, CouponFrequency.ZERO_COUPON.paymentsPerYear());
        assertTrue(CouponFrequency.ZERO_COUPON.isZeroCoupon());
        assertEquals(1, CouponFrequency.ANNUAL.paymentsPerYear());
        assertEquals(12, CouponFrequency.ANNUAL.monthsPerPeriod());
        assertEquals(2, CouponFrequency.SEMI_ANNUAL.paymentsPerYear());
        assertEquals(6, CouponFrequency.SEMI_ANNUAL.monthsPerPeriod());
        assertEquals(4, CouponFrequency.QUARTERLY.paymentsPerYear());
        assertEquals(3, CouponFrequency.QUARTERLY.monthsPerPeriod());
        assertEquals(12, CouponFrequency.MONTHLY.paymentsPerYear());
        assertEquals(1, CouponFrequency.MONTHLY.monthsPerPeriod());
        assertFalse(CouponFrequency.SEMI_ANNUAL.isZeroCoupon());
    }

    @Test
    void bondSpecRegularFactoryAndEffectiveDefaultsWorkAsExpected() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2030, 1, 15);
        BondSpec spec = BondSpec.regular(
                "BOND-001",
                new BigDecimal("1000"),
                new BigDecimal("0.055"),
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.ACT_ACT_ICMA,
                issue,
                maturity,
                false
        );

        assertEquals(issue, spec.effectiveDatedDate());
        assertEquals(CouponFrequency.SEMI_ANNUAL, spec.effectiveCompoundingFrequency());
        assertNull(spec.firstCouponDate());
        assertNull(spec.penultimateCouponDate());

        BondSpec zeroSpec = new BondSpec(
                "ZERO-001",
                new BigDecimal("100"),
                BigDecimal.ZERO,
                CouponFrequency.ZERO_COUPON,
                DayCountConvention.ACT_365F,
                issue,
                null,
                maturity,
                null,
                null,
                false,
                null
        );
        assertEquals(issue, zeroSpec.effectiveDatedDate());
        assertEquals(CouponFrequency.SEMI_ANNUAL, zeroSpec.effectiveCompoundingFrequency());
    }

    @Test
    void cashFlowComputesTotalAmountFromCouponAndPrincipal() {
        LocalDate start = LocalDate.of(2025, 1, 15);
        LocalDate end = LocalDate.of(2025, 7, 15);
        CashFlow flow = CashFlow.of(
                1,
                start,
                end,
                end,
                start,
                end,
                new BigDecimal("25.00"),
                new BigDecimal("1000.00"),
                false
        );

        assertEquals(0, new BigDecimal("1025.00").compareTo(flow.totalAmount()));
        assertFalse(flow.stubPeriod());
    }

    @Test
    void dayCountConventionAndPriceTypeExposeExpectedValues() {
        assertEquals(6, DayCountConvention.values().length);
        assertEquals("ACT/ACT ICMA", DayCountConvention.ACT_ACT_ICMA.code());
        assertEquals("30/360 US", DayCountConvention.THIRTY_360_US.code());
        assertEquals(2, PriceType.values().length);
        assertEquals(PriceType.CLEAN, PriceType.valueOf("CLEAN"));
        assertEquals(PriceType.DIRTY, PriceType.valueOf("DIRTY"));
    }
}
