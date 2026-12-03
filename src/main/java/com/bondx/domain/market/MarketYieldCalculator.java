package com.bondx.domain.market;

import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.PriceType;
import com.bondx.domain.pricing.BondPriceQuote;
import com.bondx.domain.pricing.BondPricingEngine;
import com.bondx.domain.validation.BondInputValidator;
import com.bondx.domain.validation.BondValidationException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Integrates {@link MarketDataSnapshot} inputs with {@link BondPricingEngine} using explicit
 * yield-construction rules so spreads are never double-counted.
 */
public final class MarketYieldCalculator {

    private MarketYieldCalculator() {
    }

    /**
     * Resolves the valuation yield from {@code snapshot} under {@code mode} without duplicating spreads.
     *
     * <ul>
     *   <li>{@link YieldSourceMode#DIRECT_MARKET_YIELD}: returns {@code snapshot.marketYield()} directly.</li>
     *   <li>{@link YieldSourceMode#DERIVED_FROM_RATE_AND_SPREADS}: returns
     *       {@code referenceRate + creditSpread + (liquiditySpread if non-null)}.</li>
     * </ul>
     */
    public static BigDecimal resolveYield(MarketDataSnapshot snapshot, YieldSourceMode mode) {
        MarketDataValidator.validateForMode(snapshot, mode);
        if (mode == YieldSourceMode.DIRECT_MARKET_YIELD) {
            return snapshot.marketYield();
        }
        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        BigDecimal derived = snapshot.referenceRate().add(snapshot.creditSpread(), mc);
        if (snapshot.liquiditySpread() != null) {
            derived = derived.add(snapshot.liquiditySpread(), mc);
        }
        return derived;
    }

    /**
     * Values {@code spec} as of {@code settlementDate} using {@code snapshot} and explicit {@code mode},
     * delegating all discounting and accrual math to {@link BondPricingEngine}.
     */
    public static MarketValuationResult valueBond(
            BondSpec spec,
            LocalDate settlementDate,
            MarketDataSnapshot snapshot,
            YieldSourceMode mode
    ) {
        BondInputValidator.validateSettlementDate(spec, settlementDate);
        MarketDataValidator.validateForMode(snapshot, mode);

        if (!Objects.equals(spec.bondId(), snapshot.bondId())) {
            throw new BondValidationException(
                    "Bond ID mismatch: spec=" + spec.bondId() + ", snapshot=" + snapshot.bondId());
        }

        MathContext mc = PrecisionPolicy.INTERNAL_MC;
        BigDecimal rawValuationYield = resolveYield(snapshot, mode);
        BondPriceQuote quote = BondPricingEngine.price(spec, settlementDate, rawValuationYield);

        BigDecimal yieldDiffOverRef = null;
        if (snapshot.referenceRate() != null) {
            BigDecimal baseYieldForSpread = (mode == YieldSourceMode.DIRECT_MARKET_YIELD)
                    ? snapshot.marketYield()
                    : rawValuationYield;
            yieldDiffOverRef = PrecisionPolicy.roundYield(
                    baseYieldForSpread.subtract(snapshot.referenceRate(), mc));
        }

        PriceType comparedType = null;
        BigDecimal suppliedMarketPrice = null;
        BigDecimal roundedPriceDiff = null;
        BigDecimal rawPriceDiff = null;

        if (snapshot.marketPrice() != null) {
            comparedType = snapshot.marketPriceType();
            suppliedMarketPrice = snapshot.marketPrice();
            BigDecimal theoretical = comparedType == PriceType.CLEAN
                    ? quote.rawCleanPrice()
                    : quote.rawDirtyPrice();
            rawPriceDiff = theoretical.subtract(suppliedMarketPrice, mc);
            roundedPriceDiff = PrecisionPolicy.roundPrice(rawPriceDiff);
        }

        return new MarketValuationResult(
                snapshot.snapshotId(),
                snapshot.timestamp(),
                spec.bondId(),
                snapshot.currency(),
                settlementDate,
                mode,
                PrecisionPolicy.roundYield(rawValuationYield),
                rawValuationYield,
                quote.dirtyPrice(),
                quote.cleanPrice(),
                quote.accruedInterest(),
                quote.rawDirtyPrice(),
                quote.rawCleanPrice(),
                quote.rawAccruedInterest(),
                yieldDiffOverRef,
                comparedType,
                suppliedMarketPrice,
                roundedPriceDiff,
                rawPriceDiff
        );
    }
}
