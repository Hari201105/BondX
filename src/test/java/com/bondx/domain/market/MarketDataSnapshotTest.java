package com.bondx.domain.market;

import com.bondx.domain.model.PriceType;
import com.bondx.domain.validation.BondValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MarketDataSnapshotTest {

    private static final Instant TS = Instant.parse("2025-04-15T10:30:00Z");

    @Test
    void acceptsValidSnapshotsWithZeroSpreadAndAbsentOptionalFields() {
        MarketDataSnapshot full = new MarketDataSnapshot(
                "SNAP-001",
                TS,
                "BOND-001",
                new BigDecimal("0.055"),
                new BigDecimal("0.042"),
                BigDecimal.ZERO,
                null,
                new BigDecimal("99.25"),
                PriceType.CLEAN,
                "USD",
                "BLOOMBERG_SNAPSHOT"
        );
        assertDoesNotThrow(() -> MarketDataValidator.validate(full));
        assertEquals(0, BigDecimal.ZERO.compareTo(full.creditSpread()));
        assertNull(full.liquiditySpread());
        assertEquals(TS, full.timestamp());

        MarketDataSnapshot minimalWithoutOptionalPrice = new MarketDataSnapshot(
                "SNAP-002",
                TS,
                "BOND-001",
                new BigDecimal("0.055"),
                null,
                null,
                null,
                null,
                null,
                "INR",
                "CCIL_EOD"
        );
        assertDoesNotThrow(() -> MarketDataValidator.validate(minimalWithoutOptionalPrice));
        assertNull(minimalWithoutOptionalPrice.marketPrice());
        assertNull(minimalWithoutOptionalPrice.referenceRate());
    }

    @Test
    void rejectsMissingRequiredFieldsInvalidCurrencyAndNegativeSpreads() {
        // Missing required marketYield in direct mode
        MarketDataSnapshot missingYield = new MarketDataSnapshot(
                "SNAP-003", TS, "BOND-001", null,
                new BigDecimal("0.04"), new BigDecimal("0.01"), null,
                null, null, "USD", "SRC");
        assertThrows(BondValidationException.class, () -> MarketDataValidator.validate(missingYield));
        assertDoesNotThrow(() -> MarketDataValidator.validateForMode(
                missingYield, YieldSourceMode.DERIVED_FROM_RATE_AND_SPREADS));

        // Negative credit spread
        MarketDataSnapshot negCredit = new MarketDataSnapshot(
                "SNAP-004", TS, "BOND-001", new BigDecimal("0.05"),
                new BigDecimal("0.04"), new BigDecimal("-0.001"), null,
                null, null, "USD", "SRC");
        assertThrows(BondValidationException.class, () -> MarketDataValidator.validate(negCredit));

        // Negative liquidity spread
        MarketDataSnapshot negLiq = new MarketDataSnapshot(
                "SNAP-005", TS, "BOND-001", new BigDecimal("0.05"),
                new BigDecimal("0.04"), BigDecimal.ZERO, new BigDecimal("-0.0005"),
                null, null, "USD", "SRC");
        assertThrows(BondValidationException.class, () -> MarketDataValidator.validate(negLiq));

        // Invalid currency codes
        MarketDataSnapshot lowerCaseCurrency = new MarketDataSnapshot(
                "SNAP-006", TS, "BOND-001", new BigDecimal("0.05"),
                null, null, null, null, null, "usd", "SRC");
        assertThrows(BondValidationException.class, () -> MarketDataValidator.validate(lowerCaseCurrency));

        MarketDataSnapshot unknownCurrency = new MarketDataSnapshot(
                "SNAP-007", TS, "BOND-001", new BigDecimal("0.05"),
                null, null, null, null, null, "ZZZ", "SRC");
        assertThrows(BondValidationException.class, () -> MarketDataValidator.validate(unknownCurrency));

        // Blank bondId / snapshotId / missing timestamp
        assertThrows(BondValidationException.class, () -> MarketDataValidator.validate(
                new MarketDataSnapshot(" ", TS, "BOND-001", new BigDecimal("0.05"),
                        null, null, null, null, null, "USD", "SRC")));
        assertThrows(BondValidationException.class, () -> MarketDataValidator.validate(
                new MarketDataSnapshot("S1", null, "BOND-001", new BigDecimal("0.05"),
                        null, null, null, null, null, "USD", "SRC")));
        assertThrows(BondValidationException.class, () -> MarketDataValidator.validate(
                new MarketDataSnapshot("S1", TS, "", new BigDecimal("0.05"),
                        null, null, null, null, null, "USD", "SRC")));

        // Market price without PriceType or non-positive market price
        assertThrows(BondValidationException.class, () -> MarketDataValidator.validate(
                new MarketDataSnapshot("S1", TS, "B1", new BigDecimal("0.05"),
                        null, null, null, new BigDecimal("100"), null, "USD", "SRC")));
        assertThrows(BondValidationException.class, () -> MarketDataValidator.validate(
                new MarketDataSnapshot("S1", TS, "B1", new BigDecimal("0.05"),
                        null, null, null, BigDecimal.ZERO, PriceType.CLEAN, "USD", "SRC")));
    }
}
