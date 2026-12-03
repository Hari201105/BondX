package com.bondx.domain.market;

import com.bondx.domain.math.PrecisionPolicy;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.model.PriceType;
import com.bondx.domain.pricing.BondPriceQuote;
import com.bondx.domain.pricing.BondPricingEngine;
import com.bondx.domain.validation.BondValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PriceElasticityCalculatorTest {

    private static final BigDecimal HIGH_TOL = new BigDecimal("1E-25");

    private static void assertClose(BigDecimal expected, BigDecimal actual, BigDecimal tol) {
        BigDecimal diff = expected.subtract(actual).abs();
        assertTrue(diff.compareTo(tol) <= 0,
                () -> "Expected " + expected + " but got " + actual + " (diff=" + diff + ")");
    }

    @Test
    void elasticDemandMatchesIndependentRationalPowersAndShowsRevenueDropOnPriceIncrease() {
        // P0 = 100, Q0 = 1728, epsilon = -1.5 (ELASTIC)
        // Scenario 1: P = 144 (+44%) -> (144/100)^(-1.5) = 1.2^(-3) = 1 / 1.728 -> Q = 1000 exact!
        // Revenue0 = 172800, Revenue1 = 144000 (drops by 28800 = -16.66666667%)
        // Scenario 2: P = 64 (-36%) -> (0.64)^(-1.5) = 0.8^(-3) = 1 / 0.512 -> Q = 1728 / 0.512 = 3375 exact!
        PriceElasticityRequest request = new PriceElasticityRequest(
                "BOND-ELAST",
                PriceType.CLEAN,
                new BigDecimal("100"),
                new BigDecimal("1728"),
                new BigDecimal("-1.5"),
                List.of(new BigDecimal("144"), new BigDecimal("64"))
        );

        PriceElasticityResult result = PriceElasticityCalculator.evaluate(request);

        assertEquals(DemandClassification.ELASTIC, result.demandClassification());
        assertEquals(PriceType.CLEAN, result.priceBasis());
        assertTrue(result.modelDisclaimer().contains("does not claim empirical estimation"));

        // Baseline check
        assertEquals(0, new BigDecimal("1728").compareTo(result.baseline().estimatedDemand()));
        assertEquals(0, new BigDecimal("172800").compareTo(result.baseline().estimatedRevenue()));
        assertEquals(0, BigDecimal.ZERO.compareTo(result.baseline().percentagePriceChange()));
        assertEquals(0, BigDecimal.ZERO.compareTo(result.baseline().percentageDemandChange()));

        // Price increase (elastic -> demand drops more than price rises -> revenue falls)
        ScenarioResult up = result.scenarios().get(0);
        assertClose(new BigDecimal("1000"), up.rawEstimatedDemand(), HIGH_TOL);
        assertClose(new BigDecimal("144000"), up.rawEstimatedRevenue(), HIGH_TOL);
        assertClose(new BigDecimal("-28800"), up.rawRevenueChange(), HIGH_TOL);
        assertEquals(0, new BigDecimal("44.00000000").compareTo(up.percentagePriceChange()));

        // Price decrease (elastic -> demand surges -> revenue increases)
        ScenarioResult down = result.scenarios().get(1);
        assertClose(new BigDecimal("3375"), down.rawEstimatedDemand(), HIGH_TOL);
        assertClose(new BigDecimal("216000"), down.rawEstimatedRevenue(), HIGH_TOL);
        assertClose(new BigDecimal("43200"), down.rawRevenueChange(), HIGH_TOL);
    }

    @Test
    void unitElasticDemandKeepsRevenueStrictlyConstantAcrossPrices() {
        PriceElasticityRequest request = new PriceElasticityRequest(
                "BOND-UNIT",
                PriceType.DIRTY,
                new BigDecimal("100"),
                new BigDecimal("500"),
                new BigDecimal("-1"),
                List.of(new BigDecimal("80"), new BigDecimal("100"), new BigDecimal("125"))
        );

        PriceElasticityResult result = PriceElasticityCalculator.evaluate(request);

        assertEquals(DemandClassification.UNIT_ELASTIC, result.demandClassification());
        for (ScenarioResult s : result.scenarios()) {
            assertClose(new BigDecimal("50000"), s.rawEstimatedRevenue(), HIGH_TOL);
            assertClose(BigDecimal.ZERO, s.rawRevenueChange(), HIGH_TOL);
        }
        assertClose(new BigDecimal("625"), result.scenarios().get(0).rawEstimatedDemand(), HIGH_TOL);
        assertClose(new BigDecimal("400"), result.scenarios().get(2).rawEstimatedDemand(), HIGH_TOL);
    }

    @Test
    void inelasticDemandRaisesRevenueOnPriceIncreaseAndPreservesFractionalPrecision() {
        // P0 = 100, Q0 = 1000, epsilon = -0.5 (INELASTIC)
        // P = 121 (+21%) -> (1.21)^(-0.5) = 1 / 1.1 -> Q = 1000 / 1.1 = 909.09090909...
        // Revenue = 121 * 1000 / 1.1 = 110000 (increases from 100000 by +10000!)
        PriceElasticityRequest request = new PriceElasticityRequest(
                "BOND-INELAST",
                PriceType.CLEAN,
                new BigDecimal("100"),
                new BigDecimal("1000"),
                new BigDecimal("-0.5"),
                List.of(new BigDecimal("121"), new BigDecimal("81"))
        );

        PriceElasticityResult result = PriceElasticityCalculator.evaluate(request);

        assertEquals(DemandClassification.INELASTIC, result.demandClassification());
        ScenarioResult up = result.scenarios().get(0);
        BigDecimal expectedDemandUp = new BigDecimal("1000").divide(new BigDecimal("1.1"), PrecisionPolicy.INTERNAL_MC);
        assertClose(expectedDemandUp, up.rawEstimatedDemand(), HIGH_TOL);
        assertEquals(new BigDecimal("909.09090909"), up.estimatedDemand());
        assertClose(new BigDecimal("110000"), up.rawEstimatedRevenue(), HIGH_TOL);
        assertClose(new BigDecimal("10000"), up.rawRevenueChange(), HIGH_TOL);

        // P = 81 (-19%) -> (0.81)^(-0.5) = 1 / 0.9 -> Q = 1000 / 0.9, Revenue = 90000 (revenue falls)
        ScenarioResult down = result.scenarios().get(1);
        assertClose(new BigDecimal("90000"), down.rawEstimatedRevenue(), HIGH_TOL);
        assertClose(new BigDecimal("-10000"), down.rawRevenueChange(), HIGH_TOL);
    }

    @Test
    void handlesZeroBaselineDemandAndExtremePriceRatios() {
        // Zero baseline demand -> 0 demand, 0 revenue, 0% changes without divide-by-zero
        PriceElasticityResult zeroDemand = PriceElasticityCalculator.evaluate(new PriceElasticityRequest(
                "BOND-Z", PriceType.CLEAN,
                new BigDecimal("100"), BigDecimal.ZERO, new BigDecimal("-1.2"),
                List.of(new BigDecimal("95"), new BigDecimal("105"))));

        for (ScenarioResult s : zeroDemand.scenarios()) {
            assertEquals(0, BigDecimal.ZERO.compareTo(s.estimatedDemand()));
            assertEquals(0, BigDecimal.ZERO.compareTo(s.estimatedRevenue()));
            assertEquals(0, BigDecimal.ZERO.compareTo(s.percentageDemandChange()));
            assertEquals(0, BigDecimal.ZERO.compareTo(s.revenueChange()));
        }

        // Large (100x) and small (0.01x) scenario price ratios with epsilon = -1.5
        // 100^(-1.5) = 0.001, 0.01^(-1.5) = 1000
        PriceElasticityResult extremeRatios = PriceElasticityCalculator.evaluate(new PriceElasticityRequest(
                "BOND-EXT", PriceType.DIRTY,
                new BigDecimal("100"), new BigDecimal("1000"), new BigDecimal("-1.5"),
                List.of(new BigDecimal("10000"), new BigDecimal("1"))));

        assertClose(new BigDecimal("1"), extremeRatios.scenarios().get(0).rawEstimatedDemand(), HIGH_TOL);
        assertClose(new BigDecimal("1000000"), extremeRatios.scenarios().get(1).rawEstimatedDemand(), HIGH_TOL);
    }

    @Test
    void yieldScenariosUseBondPricingEngineTheoreticalPricesOnConsistentCleanOrDirtyBasis() {
        BondSpec bond = BondSpec.regular(
                "BOND-THY", new BigDecimal("100"), new BigDecimal("0.05"),
                CouponFrequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US,
                LocalDate.of(2025, 1, 15), LocalDate.of(2029, 1, 15), false);
        LocalDate settle = LocalDate.of(2025, 4, 15);
        BigDecimal baseYield = new BigDecimal("0.05");
        List<BigDecimal> shockYields = List.of(new BigDecimal("0.04"), new BigDecimal("0.06"));

        PriceElasticityResult cleanBasis = PriceElasticityCalculator.evaluateYieldScenarios(
                bond, settle, baseYield, shockYields, PriceType.CLEAN,
                new BigDecimal("1000"), new BigDecimal("-1.25"));
        PriceElasticityResult dirtyBasis = PriceElasticityCalculator.evaluateYieldScenarios(
                bond, settle, baseYield, shockYields, PriceType.DIRTY,
                new BigDecimal("1000"), new BigDecimal("-1.25"));

        BondPriceQuote expectedBase = BondPricingEngine.price(bond, settle, baseYield);
        assertEquals(PriceType.CLEAN, cleanBasis.priceBasis());
        assertEquals(expectedBase.cleanPrice(), cleanBasis.baseline().scenarioPrice());

        assertEquals(PriceType.DIRTY, dirtyBasis.priceBasis());
        assertEquals(expectedBase.dirtyPrice(), dirtyBasis.baseline().scenarioPrice());

        // Yield drop (5% -> 4%) raises price -> downward-sloping demand falls (< 1000)
        assertTrue(cleanBasis.scenarios().get(0).rawScenarioPrice()
                .compareTo(cleanBasis.baseline().rawScenarioPrice()) > 0);
        assertTrue(cleanBasis.scenarios().get(0).rawEstimatedDemand()
                .compareTo(new BigDecimal("1000")) < 0);

        // Yield rise (5% -> 6%) lowers price -> demand rises (> 1000)
        assertTrue(cleanBasis.scenarios().get(1).rawScenarioPrice()
                .compareTo(cleanBasis.baseline().rawScenarioPrice()) < 0);
        assertTrue(cleanBasis.scenarios().get(1).rawEstimatedDemand()
                .compareTo(new BigDecimal("1000")) > 0);
    }

    @Test
    void rejectsInvalidPricesDemandAndMissingElasticityCoefficient() {
        // Missing elasticity coefficient
        assertThrows(BondValidationException.class, () -> PriceElasticityCalculator.evaluate(
                new PriceElasticityRequest("B1", PriceType.CLEAN,
                        new BigDecimal("100"), new BigDecimal("10"), null, List.of(new BigDecimal("105")))));

        // Non-positive baseline price
        assertThrows(BondValidationException.class, () -> PriceElasticityCalculator.evaluate(
                new PriceElasticityRequest("B1", PriceType.CLEAN,
                        BigDecimal.ZERO, new BigDecimal("10"), new BigDecimal("-1"), List.of(new BigDecimal("105")))));

        // Negative baseline demand
        assertThrows(BondValidationException.class, () -> PriceElasticityCalculator.evaluate(
                new PriceElasticityRequest("B1", PriceType.CLEAN,
                        new BigDecimal("100"), new BigDecimal("-1"), new BigDecimal("-1"), List.of(new BigDecimal("105")))));

        // Non-positive or null scenario price
        assertThrows(BondValidationException.class, () -> PriceElasticityCalculator.evaluate(
                new PriceElasticityRequest("B1", PriceType.CLEAN,
                        new BigDecimal("100"), new BigDecimal("10"), new BigDecimal("-1"), List.of(BigDecimal.ZERO))));
        assertThrows(BondValidationException.class, () -> PriceElasticityCalculator.evaluate(
                new PriceElasticityRequest("B1", PriceType.CLEAN,
                        new BigDecimal("100"), new BigDecimal("10"), new BigDecimal("-1"),
                        Arrays.asList(new BigDecimal("95"), null))));

        // Missing priceBasis
        assertThrows(BondValidationException.class, () -> PriceElasticityCalculator.evaluate(
                new PriceElasticityRequest("B1", null,
                        new BigDecimal("100"), new BigDecimal("10"), new BigDecimal("-1"), List.of(new BigDecimal("105")))));
    }
}
