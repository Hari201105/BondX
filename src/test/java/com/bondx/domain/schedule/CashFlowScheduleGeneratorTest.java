package com.bondx.domain.schedule;

import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CashFlow;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.validation.BondValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CashFlowScheduleGeneratorTest {

    private static final BigDecimal TOLERANCE = new BigDecimal("1E-12");

    private static void assertClose(BigDecimal expected, BigDecimal actual) {
        BigDecimal diff = expected.subtract(actual).abs();
        assertTrue(diff.compareTo(TOLERANCE) < 0,
                () -> "Expected " + expected + " but got " + actual + " (diff=" + diff + ")");
    }

    @Test
    void generatesRegularSchedulesAcrossAllCouponFrequencies() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2027, 1, 15);

        // Annual: 2 flows, 50 coupon each on 1000 face at 5%
        List<CashFlow> annual = CashFlowScheduleGenerator.generate(BondSpec.regular(
                "ANN", new BigDecimal("1000"), new BigDecimal("0.05"),
                CouponFrequency.ANNUAL, DayCountConvention.ACT_ACT_ICMA, issue, maturity, false));
        assertEquals(2, annual.size());
        assertClose(new BigDecimal("50"), annual.get(0).couponAmount());
        assertClose(new BigDecimal("1050"), annual.get(1).totalAmount());
        assertFalse(annual.get(0).stubPeriod());

        // Semi-annual: 4 flows, 25 coupon each
        List<CashFlow> semi = CashFlowScheduleGenerator.generate(BondSpec.regular(
                "SEMI", new BigDecimal("1000"), new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA, issue, maturity, false));
        assertEquals(4, semi.size());
        assertClose(new BigDecimal("25"), semi.get(0).couponAmount());
        assertEquals(LocalDate.of(2025, 7, 15), semi.get(0).paymentDate());

        // Quarterly: 8 flows, 12.5 coupon each
        List<CashFlow> qtr = CashFlowScheduleGenerator.generate(BondSpec.regular(
                "QTR", new BigDecimal("1000"), new BigDecimal("0.05"),
                CouponFrequency.QUARTERLY, DayCountConvention.THIRTY_360_US, issue, maturity, false));
        assertEquals(8, qtr.size());
        assertClose(new BigDecimal("12.5"), qtr.get(0).couponAmount());

        // Monthly: 24 flows, 1000 * 0.06 / 12 = 5 each
        List<CashFlow> monthly = CashFlowScheduleGenerator.generate(BondSpec.regular(
                "MON", new BigDecimal("1000"), new BigDecimal("0.06"),
                CouponFrequency.MONTHLY, DayCountConvention.THIRTY_360_US, issue, maturity, false));
        assertEquals(24, monthly.size());
        assertClose(new BigDecimal("5"), monthly.get(0).couponAmount());
        assertClose(new BigDecimal("1005"), monthly.get(23).totalAmount());
    }

    @Test
    void generatesZeroCouponAndEndOfMonthSchedulesCorrectly() {
        BondSpec zero = new BondSpec(
                "ZERO", new BigDecimal("100"), BigDecimal.ZERO,
                CouponFrequency.ZERO_COUPON, DayCountConvention.ACT_365F,
                LocalDate.of(2025, 1, 15), null, LocalDate.of(2030, 1, 15),
                null, null, false, null
        );
        List<CashFlow> zeroFlows = CashFlowScheduleGenerator.generate(zero);
        assertEquals(1, zeroFlows.size());
        assertEquals(0, BigDecimal.ZERO.compareTo(zeroFlows.get(0).couponAmount()));
        assertEquals(0, new BigDecimal("100").compareTo(zeroFlows.get(0).principalAmount()));

        // EOM schedule from leap Feb 29, 2024 to Feb 28, 2026 (semi-annual -> Aug 31, Feb 28)
        BondSpec eomBond = BondSpec.regular(
                "EOM", new BigDecimal("100"), new BigDecimal("0.04"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2024, 2, 29), LocalDate.of(2026, 2, 28), true);
        List<CashFlow> eomFlows = CashFlowScheduleGenerator.generate(eomBond);
        assertEquals(4, eomFlows.size());
        assertEquals(LocalDate.of(2024, 8, 31), eomFlows.get(0).paymentDate());
        assertEquals(LocalDate.of(2025, 2, 28), eomFlows.get(1).paymentDate());
        assertEquals(LocalDate.of(2025, 8, 31), eomFlows.get(2).paymentDate());
        assertEquals(LocalDate.of(2026, 2, 28), eomFlows.get(3).paymentDate());
        assertFalse(eomFlows.get(0).stubPeriod());
    }

    @Test
    void generatesShortAndLongFirstAndLastStubPeriods() {
        // Short first stub: dated 2025-03-01, firstCoupon 2025-07-15, maturity 2026-07-15, ACT/ACT ICMA, 6% semi-annual on 100
        // Short stub DCF = 136 / (2 * 181), stub coupon = 100 * 0.06 * 136 / 362
        BondSpec shortFirst = new BondSpec(
                "SF", new BigDecimal("100"), new BigDecimal("0.06"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                LocalDate.of(2025, 3, 1), null, LocalDate.of(2026, 7, 15),
                LocalDate.of(2025, 7, 15), null, false, null
        );
        List<CashFlow> sfFlows = CashFlowScheduleGenerator.generate(shortFirst);
        assertEquals(3, sfFlows.size());
        assertTrue(sfFlows.get(0).stubPeriod());
        assertFalse(sfFlows.get(1).stubPeriod());
        BigDecimal expectedSfCoupon = new BigDecimal("6")
                .multiply(new BigDecimal("136"), PrecisionPolicy.INTERNAL_MC)
                .divide(new BigDecimal("362"), PrecisionPolicy.INTERNAL_MC);
        assertClose(expectedSfCoupon, sfFlows.get(0).couponAmount());
        assertClose(new BigDecimal("3"), sfFlows.get(1).couponAmount());

        // Long first stub: dated 2024-11-15, firstCoupon 2025-07-15, maturity 2026-07-15, ACT/ACT ICMA, 6% on 100
        // Stub DCF = 61 / 368 + 0.5
        BondSpec longFirst = new BondSpec(
                "LF", new BigDecimal("100"), new BigDecimal("0.06"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                LocalDate.of(2024, 11, 15), null, LocalDate.of(2026, 7, 15),
                LocalDate.of(2025, 7, 15), null, false, null
        );
        List<CashFlow> lfFlows = CashFlowScheduleGenerator.generate(longFirst);
        assertEquals(3, lfFlows.size());
        assertTrue(lfFlows.get(0).stubPeriod());
        BigDecimal expectedLfDcf = new BigDecimal("61")
                .divide(new BigDecimal("368"), PrecisionPolicy.INTERNAL_MC)
                .add(new BigDecimal("0.5"), PrecisionPolicy.INTERNAL_MC);
        assertClose(new BigDecimal("6").multiply(expectedLfDcf, PrecisionPolicy.INTERNAL_MC),
                lfFlows.get(0).couponAmount());

        // Short last stub: 2025-01-15 to 2026-04-15 with penultimate 2026-01-15, 30/360 US, 4% semi-annual on 100
        BondSpec shortLast = new BondSpec(
                "SL", new BigDecimal("100"), new BigDecimal("0.04"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 1, 15), null, LocalDate.of(2026, 4, 15),
                null, LocalDate.of(2026, 1, 15), false, null
        );
        List<CashFlow> slFlows = CashFlowScheduleGenerator.generate(shortLast);
        assertEquals(3, slFlows.size());
        assertFalse(slFlows.get(0).stubPeriod());
        assertFalse(slFlows.get(1).stubPeriod());
        assertTrue(slFlows.get(2).stubPeriod());
        assertClose(new BigDecimal("1"), slFlows.get(2).couponAmount());
        assertClose(new BigDecimal("101"), slFlows.get(2).totalAmount());

        // Long last stub: 2025-01-15 to 2026-10-15 with penultimate 2026-01-15, 30/360 US, 4% semi-annual on 100 (9 months -> 3.0 coupon)
        BondSpec longLast = new BondSpec(
                "LL", new BigDecimal("100"), new BigDecimal("0.04"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 1, 15), null, LocalDate.of(2026, 10, 15),
                null, LocalDate.of(2026, 1, 15), false, null
        );
        List<CashFlow> llFlows = CashFlowScheduleGenerator.generate(longLast);
        assertEquals(3, llFlows.size());
        assertTrue(llFlows.get(2).stubPeriod());
        assertClose(new BigDecimal("3"), llFlows.get(2).couponAmount());
        assertClose(new BigDecimal("103"), llFlows.get(2).totalAmount());
    }

    @Test
    void futureCashFlowsExcludesCouponsOnOrBeforeSettlementAndRejectsMisalignedStubs() {
        BondSpec bond = BondSpec.regular(
                "FUT", new BigDecimal("100"), new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                LocalDate.of(2025, 1, 15), LocalDate.of(2027, 1, 15), false);

        // Settle ON coupon date 2025-07-15 -> excludes 2025-07-15, leaving 3 remaining coupons
        List<CashFlow> futureOnCoupon = CashFlowScheduleGenerator.futureCashFlows(bond, LocalDate.of(2025, 7, 15));
        assertEquals(3, futureOnCoupon.size());
        assertEquals(LocalDate.of(2026, 1, 15), futureOnCoupon.get(0).paymentDate());

        // Misaligned firstCouponDate without penultimateCouponDate
        BondSpec misaligned = new BondSpec(
                "MIS", new BigDecimal("100"), new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                LocalDate.of(2025, 1, 15), null, LocalDate.of(2027, 1, 15),
                LocalDate.of(2025, 4, 15), null, false, null
        );
        assertThrows(BondValidationException.class, () -> CashFlowScheduleGenerator.generate(misaligned));
    }

    @Test
    void scheduleContiguityAndSinglePrincipalAtMaturityHoldAcrossStubAndRegularBonds() {
        BondSpec twoStubBond = new BondSpec(
                "TWO-STUB", new BigDecimal("1000"), new BigDecimal("0.06"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 1, 15), null, LocalDate.of(2025, 7, 15),
                LocalDate.of(2025, 4, 15), LocalDate.of(2025, 4, 15), false, null
        );
        List<CashFlow> twoStubFlows = CashFlowScheduleGenerator.generate(twoStubBond);
        assertEquals(2, twoStubFlows.size());
        assertScheduleInvariants(twoStubBond, twoStubFlows);
        assertTrue(twoStubFlows.get(0).stubPeriod());
        assertTrue(twoStubFlows.get(1).stubPeriod());
        assertClose(new BigDecimal("15"), twoStubFlows.get(0).couponAmount());
        assertClose(new BigDecimal("1015"), twoStubFlows.get(1).totalAmount());

        BondSpec multiRegular = BondSpec.regular(
                "REG-INV", new BigDecimal("500"), new BigDecimal("0.045"),
                CouponFrequency.QUARTERLY, DayCountConvention.ACT_ACT_ISDA,
                LocalDate.of(2024, 2, 29), LocalDate.of(2026, 2, 28), true);
        assertScheduleInvariants(multiRegular, CashFlowScheduleGenerator.generate(multiRegular));
    }

    private static void assertScheduleInvariants(BondSpec spec, List<CashFlow> flows) {
        assertFalse(flows.isEmpty());
        assertEquals(spec.effectiveDatedDate(), flows.get(0).accrualStartDate());
        assertEquals(spec.maturityDate(), flows.get(flows.size() - 1).accrualEndDate());

        for (int i = 0; i < flows.size(); i++) {
            CashFlow cf = flows.get(i);
            assertEquals(i + 1, cf.periodIndex());
            assertTrue(cf.accrualStartDate().isBefore(cf.accrualEndDate()));
            assertEquals(cf.accrualEndDate(), cf.paymentDate());
            if (i > 0) {
                assertEquals(flows.get(i - 1).accrualEndDate(), cf.accrualStartDate());
            }
            if (i < flows.size() - 1) {
                assertEquals(0, BigDecimal.ZERO.compareTo(cf.principalAmount()));
            } else {
                assertEquals(0, spec.faceValue().compareTo(cf.principalAmount()));
            }
        }
    }
}
