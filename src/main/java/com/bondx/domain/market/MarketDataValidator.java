package com.bondx.domain.market;

import com.bondx.domain.validation.BondValidationException;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.regex.Pattern;

/**
 * Validates {@link MarketDataSnapshot} instances and distinguishes missing data from genuine zero values.
 */
public final class MarketDataValidator {

    private static final Pattern ISO_CURRENCY_PATTERN = Pattern.compile("^[A-Z]{3}$");

    private MarketDataValidator() {
    }

    /**
     * Validates a standard market snapshot requiring an explicit {@code marketYield}.
     */
    public static void validate(MarketDataSnapshot snapshot) {
        validateForMode(snapshot, YieldSourceMode.DIRECT_MARKET_YIELD);
    }

    /**
     * Validates {@code snapshot} under the requested {@link YieldSourceMode}.
     *
     * @throws BondValidationException if required fields are missing, currency is invalid, spreads are negative,
     *                                 or a market price is supplied without a positive value and {@code PriceType}
     */
    public static void validateForMode(MarketDataSnapshot snapshot, YieldSourceMode mode) {
        if (snapshot == null) {
            throw new BondValidationException("MarketDataSnapshot must not be null");
        }
        if (mode == null) {
            throw new BondValidationException("YieldSourceMode must not be null");
        }
        if (isBlank(snapshot.snapshotId())) {
            throw new BondValidationException("snapshotId must not be null or blank");
        }
        if (snapshot.timestamp() == null) {
            throw new BondValidationException("timestamp must not be null");
        }
        if (isBlank(snapshot.bondId())) {
            throw new BondValidationException("bondId must not be null or blank");
        }
        validateCurrency(snapshot.currency());
        if (isBlank(snapshot.dataSource())) {
            throw new BondValidationException("dataSource must not be null or blank");
        }

        if (snapshot.creditSpread() != null && snapshot.creditSpread().compareTo(BigDecimal.ZERO) < 0) {
            throw new BondValidationException(
                    "creditSpread must be non-negative, got: " + snapshot.creditSpread());
        }
        if (snapshot.liquiditySpread() != null && snapshot.liquiditySpread().compareTo(BigDecimal.ZERO) < 0) {
            throw new BondValidationException(
                    "liquiditySpread must be non-negative, got: " + snapshot.liquiditySpread());
        }

        if (snapshot.marketPrice() != null) {
            if (snapshot.marketPrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BondValidationException(
                        "marketPrice must be strictly positive when supplied, got: " + snapshot.marketPrice());
            }
            if (snapshot.marketPriceType() == null) {
                throw new BondValidationException(
                        "marketPriceType (CLEAN or DIRTY) must be specified whenever marketPrice is supplied");
            }
        } else if (snapshot.marketPriceType() != null) {
            throw new BondValidationException(
                    "marketPriceType must not be set when marketPrice is absent");
        }

        if (mode == YieldSourceMode.DIRECT_MARKET_YIELD && snapshot.marketYield() == null) {
            throw new BondValidationException(
                    "marketYield is required for DIRECT_MARKET_YIELD mode");
        }
        if (mode == YieldSourceMode.DERIVED_FROM_RATE_AND_SPREADS) {
            if (snapshot.referenceRate() == null) {
                throw new BondValidationException(
                        "referenceRate is required for DERIVED_FROM_RATE_AND_SPREADS mode");
            }
            if (snapshot.creditSpread() == null) {
                throw new BondValidationException(
                        "creditSpread is required for DERIVED_FROM_RATE_AND_SPREADS mode");
            }
        }
    }

    private static void validateCurrency(String currency) {
        if (currency == null || !ISO_CURRENCY_PATTERN.matcher(currency).matches()) {
            throw new BondValidationException(
                    "currency must be a 3-letter uppercase ISO-4217 code, got: " + currency);
        }
        try {
            Currency.getInstance(currency);
        } catch (IllegalArgumentException ex) {
            throw new BondValidationException("Unknown ISO-4217 currency code: " + currency, ex);
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
