package com.bondx.domain.market;

import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.model.PriceType;
import com.bondx.domain.pricing.BondPriceQuote;
import com.bondx.domain.pricing.BondPricingEngine;
import com.bondx.domain.validation.BondValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarketYieldCalculatorTest {

    private static final Instant TS = Instant.parse("2025-04-15T12:00:00Z");
    private static final LocalDate ISSUE = LocalDate.of(2025, 1, 15);
    private static final LocalDate SETTLE = LocalDate.of(2025, 4, 15);
    private static final LocalDate MATURITY = LocalDate.of(2028, 1, 15);

    private static BondSpec sampleBond() {
        return BondSpec.regular(
                "CORP-2028",
                new BigDecimal("100"),
                new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_US,
                ISSUE,
                MATURITY,
                false
        );
    }

    @Test
    void directMarketYieldValuationDoesNotDoubleCountSpreadsAndMatchesBondPricingEngine() {
        BondSpec bond = sampleBond();
        // marketYield = 0.0625; referenceRate = 0.045, creditSpread = 0.015, liquiditySpread = 0.0025
        // DIRECT_MARKET_YIELD must price strictly at 0.0625, NOT 0.0625 + 0.015 + 0.0025!
        MarketDataSnapshot snapshot = new MarketDataSnapshot(
                "SNAP-DIR",
                TS,
                "CORP-2028",
                new BigDecimal("0.0625"),
                new BigDecimal("0.0450"),
                new BigDecimal("0.0150"),
                new BigDecimal("0.0025"),
                new BigDecimal("96.50"),
                PriceType.CLEAN,
                "USD",
                "TEST_FEED"
        );

        MarketValuationResult result = MarketYieldCalculator.valueBond(
                bond, SETTLE, snapshot, YieldSourceMode.DIRECT_MARKET_YIELD);
        BondPriceQuote expectedQuote = BondPricingEngine.price(bond, SETTLE, new BigDecimal("0.0625"));

        assertEquals(0, new BigDecimal("0.06250000").compareTo(result.valuationYield()));
        assertEquals(expectedQuote.dirtyPrice(), result.dirtyPrice());
        assertEquals(expectedQuote.cleanPrice(), result.cleanPrice());
        assertEquals(expectedQuote.accruedInterest(), result.accruedInterest());
        assertEquals(0, result.dirtyPrice().compareTo(result.cleanPrice().add(result.accruedInterest())));

        // Yield over reference rate = 0.0625 - 0.0450 = 0.0175
        assertEquals(0, new BigDecimal("0.01750000").compareTo(result.marketYieldMinusReferenceRate()));

        // Market price comparison uses CLEAN basis consistently
        assertEquals(PriceType.CLEAN, result.comparedPriceType());
        assertEquals(0, expectedQuote.rawCleanPrice().subtract(new BigDecimal("96.50"))
                .compareTo(result.rawTheoreticalMinusMarketPrice()));
    }

    @Test
    void derivedYieldCombinesReferenceCreditAndOptionalLiquiditySpreadAndHandlesDirtyComparison() {
        BondSpec bond = sampleBond();
        // referenceRate (0.04) + creditSpread (0.012) + liquiditySpread (0.003) = 0.055
        MarketDataSnapshot withLiq = new MarketDataSnapshot(
                "SNAP-DRV-1",
                TS,
                "CORP-2028",
                null,
                new BigDecimal("0.040"),
                new BigDecimal("0.012"),
                new BigDecimal("0.003"),
                new BigDecimal("100.00"),
                PriceType.DIRTY,
                "USD",
                "CURVE_BUILDER"
        );

        MarketValuationResult resWithLiq = MarketYieldCalculator.valueBond(
                bond, SETTLE, withLiq, YieldSourceMode.DERIVED_FROM_RATE_AND_SPREADS);
        BondPriceQuote expectedQuote = BondPricingEngine.price(bond, SETTLE, new BigDecimal("0.055"));

        assertEquals(0, new BigDecimal("0.05500000").compareTo(resWithLiq.valuationYield()));
        assertEquals(expectedQuote.dirtyPrice(), resWithLiq.dirtyPrice());
        assertEquals(PriceType.DIRTY, resWithLiq.comparedPriceType());
        assertEquals(0, expectedQuote.rawDirtyPrice().subtract(new BigDecimal("100.00"))
                .compareTo(resWithLiq.rawTheoreticalMinusMarketPrice()));
        assertEquals(0, new BigDecimal("0.01500000").compareTo(resWithLiq.marketYieldMinusReferenceRate()));

        // Without liquiditySpread (null = absent) -> derivedYield = 0.040 + 0.012 = 0.052
        MarketDataSnapshot withoutLiq = new MarketDataSnapshot(
                "SNAP-DRV-2",
                TS,
                "CORP-2028",
                null,
                new BigDecimal("0.040"),
                new BigDecimal("0.012"),
                null,
                null,
                null,
                "USD",
                "CURVE_BUILDER"
        );
        MarketValuationResult resNoLiq = MarketYieldCalculator.valueBond(
                bond, SETTLE, withoutLiq, YieldSourceMode.DERIVED_FROM_RATE_AND_SPREADS);
        assertEquals(0, new BigDecimal("0.05200000").compareTo(resNoLiq.valuationYield()));
        assertNull(resNoLiq.suppliedMarketPrice());
        assertNull(resNoLiq.theoreticalMinusMarketPrice());
        assertNull(resNoLiq.comparedPriceType());
    }

    @Test
    void leavesYieldDiffNullWhenReferenceRateAbsentAndRejectsInvalidYieldOrBondMismatch() {
        BondSpec bond = sampleBond();

        MarketDataSnapshot noRef = new MarketDataSnapshot(
                "SNAP-NOREF", TS, "CORP-2028", new BigDecimal("0.05"),
                null, null, null, null, null, "USD", "SRC");
        MarketValuationResult noRefResult = MarketYieldCalculator.valueBond(
                bond, SETTLE, noRef, YieldSourceMode.DIRECT_MARKET_YIELD);
        assertNull(noRefResult.marketYieldMinusReferenceRate());
        assertTrue(noRefResult.cleanPrice().compareTo(BigDecimal.ZERO) > 0);

        // Invalid yield violating 1 + y/2 > 0
        MarketDataSnapshot invalidYield = new MarketDataSnapshot(
                "SNAP-BADY", TS, "CORP-2028", new BigDecimal("-2.0"),
                null, null, null, null, null, "USD", "SRC");
        assertThrows(BondValidationException.class, () -> MarketYieldCalculator.valueBond(
                bond, SETTLE, invalidYield, YieldSourceMode.DIRECT_MARKET_YIELD));

        // Bond ID mismatch
        MarketDataSnapshot wrongBond = new MarketDataSnapshot(
                "SNAP-WRONG", TS, "OTHER-BOND", new BigDecimal("0.05"),
                null, null, null, null, null, "USD", "SRC");
        assertThrows(BondValidationException.class, () -> MarketYieldCalculator.valueBond(
                bond, SETTLE, wrongBond, YieldSourceMode.DIRECT_MARKET_YIELD));
    }
}
