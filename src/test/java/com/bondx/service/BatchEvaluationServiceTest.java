package com.bondx.service;

import com.bondx.domain.market.MarketDataSnapshot;
import com.bondx.domain.market.YieldSourceMode;
import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.model.PriceType;
import com.bondx.io.model.BatchErrorCode;
import com.bondx.io.model.BatchEvaluationRequest;
import com.bondx.io.model.BatchEvaluationResult;
import com.bondx.io.model.BatchExecutionStatus;
import com.bondx.io.model.BondEvaluationRequest;
import com.bondx.io.model.BondEvaluationResult;
import com.bondx.io.model.ElasticityInput;
import com.bondx.io.model.RecordStatus;
import com.bondx.io.model.RequestedCalculation;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BatchEvaluationServiceTest {

    private static final LocalDate ISSUE = LocalDate.of(2025, 1, 15);
    private static final LocalDate SETTLE = LocalDate.of(2025, 7, 15);
    private static final LocalDate MATURITY = LocalDate.of(2029, 1, 15);

    private final BatchEvaluationService service = new BatchEvaluationService();

    private static BondSpec validBond(String id) {
        return BondSpec.regular(
                id,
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
    void evaluatesEmptyAndSingleBondBatchesCorrectly() {
        BatchEvaluationResult empty = service.evaluate(new BatchEvaluationRequest(
                "1.0", "EMPTY", true, "empty", List.of()));
        assertEquals(BatchExecutionStatus.EMPTY, empty.status());
        assertEquals(0, empty.totalRecords());
        assertTrue(empty.results().isEmpty());

        BondEvaluationRequest singleReq = new BondEvaluationRequest(
                validBond("SINGLE-1"),
                "USD",
                SETTLE,
                new BigDecimal("0.05"),
                null,
                null,
                null,
                null,
                null,
                List.of(RequestedCalculation.PRICE)
        );
        BatchEvaluationResult singleRes = service.evaluate(new BatchEvaluationRequest(
                "1.0", "SINGLE", true, "single", List.of(singleReq)));
        assertEquals(BatchExecutionStatus.COMPLETED, singleRes.status());
        assertEquals(1, singleRes.successfulRecords());
        assertEquals(0, singleRes.failedRecords());

        BondEvaluationResult r0 = singleRes.results().get(0);
        assertEquals(RecordStatus.SUCCESS, r0.status());
        assertEquals(new BigDecimal("100.000000"), r0.pricing().cleanPrice());
        assertNull(r0.ytm());
        assertNull(r0.risk());
        assertNull(r0.marketValuation());
        assertNull(r0.elasticity());
    }

    @Test
    void preservesOrderHandlesDuplicateIdsAndIsolatesPerRecordErrors() {
        // Record 0: Valid YTM + RISK (RISK uses solved YTM!)
        BondEvaluationRequest r0 = new BondEvaluationRequest(
                validBond("B-1"), "USD", SETTLE, null,
                new BigDecimal("100.00"), PriceType.CLEAN,
                null, null, null,
                List.of(RequestedCalculation.YTM, RequestedCalculation.RISK)
        );
        // Record 1: Invalid bond spec (face <= 0) -> INVALID_BOND_SPEC
        BondEvaluationRequest r1 = new BondEvaluationRequest(
                BondSpec.regular("BAD-SPEC", BigDecimal.ZERO, new BigDecimal("0.05"),
                        CouponFrequency.ANNUAL, DayCountConvention.ACT_360, ISSUE, MATURITY, false),
                "USD", SETTLE, new BigDecimal("0.05"),
                null, null, null, null, null, List.of(RequestedCalculation.PRICE)
        );
        // Record 2: Invalid settlement date (>= maturity) -> INVALID_SETTLEMENT_DATE
        BondEvaluationRequest r2 = new BondEvaluationRequest(
                validBond("BAD-SETTLE"), "USD", MATURITY, new BigDecimal("0.05"),
                null, null, null, null, null, List.of(RequestedCalculation.PRICE)
        );
        // Record 3: Duplicate bondId B-1 with different settlement & MARKET_VALUATION + ELASTICITY
        MarketDataSnapshot mkt = new MarketDataSnapshot(
                "S1", Instant.parse("2025-07-15T10:00:00Z"), "B-1",
                new BigDecimal("0.055"), new BigDecimal("0.04"), new BigDecimal("0.015"),
                null, new BigDecimal("98.00"), PriceType.CLEAN, "USD", "SYN");
        BondEvaluationRequest r3 = new BondEvaluationRequest(
                validBond("B-1"), "USD", SETTLE, null,
                null, null, mkt, YieldSourceMode.DIRECT_MARKET_YIELD,
                new ElasticityInput(PriceType.CLEAN, new BigDecimal("100"), null,
                        new BigDecimal("500"), new BigDecimal("-1"),
                        List.of(new BigDecimal("80"), new BigDecimal("125")), null),
                List.of(RequestedCalculation.MARKET_VALUATION, RequestedCalculation.ELASTICITY)
        );
        // Record 4: Invalid yield (1 + y/2 <= 0) -> INVALID_YIELD
        BondEvaluationRequest r4 = new BondEvaluationRequest(
                validBond("BAD-YLD"), "USD", SETTLE, new BigDecimal("-2.0"),
                null, null, null, null, null, List.of(RequestedCalculation.PRICE)
        );
        // Record 5: Missing targetPrice when YTM requested -> INVALID_PRICE
        BondEvaluationRequest r5 = new BondEvaluationRequest(
                validBond("BAD-PRC"), "USD", SETTLE, null,
                null, PriceType.CLEAN, null, null, null, List.of(RequestedCalculation.YTM)
        );
        // Record 6: Missing calculations -> UNSUPPORTED_REQUEST
        BondEvaluationRequest r6 = new BondEvaluationRequest(
                validBond("NO-CALC"), "USD", SETTLE, new BigDecimal("0.05"),
                null, null, null, null, null, List.of()
        );
        // Record 7: Missing marketData -> INVALID_MARKET_DATA
        BondEvaluationRequest r7 = new BondEvaluationRequest(
                validBond("BAD-MKT"), "USD", SETTLE, new BigDecimal("0.05"),
                null, null, null, YieldSourceMode.DIRECT_MARKET_YIELD, null,
                List.of(RequestedCalculation.MARKET_VALUATION)
        );

        BatchEvaluationRequest batch = new BatchEvaluationRequest(
                "1.0", "MIXED", true, "mixed test",
                List.of(r0, r1, r2, r3, r4, r5, r6, r7));

        BatchEvaluationResult seq = service.evaluate(batch, false);
        BatchEvaluationResult par = service.evaluate(batch, true);

        assertEquals(BatchExecutionStatus.COMPLETED_WITH_FAILURES, seq.status());
        assertEquals(8, seq.totalRecords());
        assertEquals(2, seq.successfulRecords());
        assertEquals(6, seq.failedRecords());
        assertEquals(List.of("B-1"), seq.duplicateBondIds());

        // Check input order & error codes
        assertEquals(RecordStatus.SUCCESS, seq.results().get(0).status());
        assertEquals(0, new BigDecimal("0.05000000").compareTo(seq.results().get(0).ytm().solvedYield()));
        assertNotNull(seq.results().get(0).risk());

        assertEquals(BatchErrorCode.INVALID_BOND_SPEC, seq.results().get(1).error().code());
        assertEquals(BatchErrorCode.INVALID_SETTLEMENT_DATE, seq.results().get(2).error().code());
        assertEquals(RecordStatus.SUCCESS, seq.results().get(3).status());
        assertEquals(BatchErrorCode.INVALID_YIELD, seq.results().get(4).error().code());
        assertEquals(BatchErrorCode.INVALID_PRICE, seq.results().get(5).error().code());
        assertEquals(BatchErrorCode.UNSUPPORTED_REQUEST, seq.results().get(6).error().code());
        assertEquals(BatchErrorCode.INVALID_MARKET_DATA, seq.results().get(7).error().code());

        // Parallel execution yields identical ordered results
        for (int i = 0; i < seq.results().size(); i++) {
            assertEquals(seq.results().get(i).recordIndex(), par.results().get(i).recordIndex());
            assertEquals(seq.results().get(i).bondId(), par.results().get(i).bondId());
            assertEquals(seq.results().get(i).status(), par.results().get(i).status());
        }
    }

    @Test
    void sampleParBondScheduleEstablishesSettlementOnCouponDateAndErrorMapperIsolatesCalculationErrors()
            throws Exception {
        // Verify samples/portfolio.json record 0 (SYN-REG-PAR-2030) has 2025-07-15 as an exact coupon date
        var mapper = com.bondx.io.BondXJsonMapper.create();
        var reader = new com.bondx.io.PortfolioReader(mapper);
        BatchEvaluationRequest sampleBatch = reader.read(java.nio.file.Path.of("samples/portfolio.json"));
        BondEvaluationRequest parReq = sampleBatch.bonds().get(0);
        var schedule = com.bondx.domain.schedule.CashFlowScheduleGenerator.generate(parReq.bondSpec());
        assertEquals(parReq.settlementDate(), schedule.get(0).paymentDate());
        assertEquals(parReq.settlementDate(), schedule.get(1).accrualStartDate());

        // Verify runtime/calculation errors are NEVER misclassified as INVALID_BOND_SPEC
        BondEvaluationRequest invalidElasticityYield = new BondEvaluationRequest(
                validBond("EL-BAD-YLD"), "USD", SETTLE, null,
                null, null, null, null,
                new ElasticityInput(PriceType.CLEAN, null, new BigDecimal("-2.0"),
                        new BigDecimal("100"), new BigDecimal("-1"), null, List.of(new BigDecimal("0.05"))),
                List.of(RequestedCalculation.ELASTICITY)
        );
        BondEvaluationRequest misalignedStub = new BondEvaluationRequest(
                new BondSpec("MIS-STUB", new BigDecimal("100"), new BigDecimal("0.05"),
                        CouponFrequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA,
                        ISSUE, ISSUE, MATURITY, LocalDate.of(2025, 4, 15), null, false, null),
                "USD", SETTLE, new BigDecimal("0.05"),
                null, null, null, null, null, List.of(RequestedCalculation.PRICE)
        );
        BondEvaluationRequest arithmeticOverflow = new BondEvaluationRequest(
                validBond("OVF-ELAST"), "USD", SETTLE, new BigDecimal("0.05"),
                null, null, null, null,
                new ElasticityInput(PriceType.CLEAN, new BigDecimal("100"), null,
                        new BigDecimal("100"), new BigDecimal("1000000000"),
                        List.of(new BigDecimal("1000000")), null),
                List.of(RequestedCalculation.ELASTICITY)
        );
        BondEvaluationRequest badElasticityDemand = new BondEvaluationRequest(
                validBond("BAD-DEM"), "USD", SETTLE, new BigDecimal("0.05"),
                null, null, null, null,
                new ElasticityInput(PriceType.CLEAN, new BigDecimal("100"), null,
                        new BigDecimal("-5"), new BigDecimal("-1"),
                        List.of(new BigDecimal("105")), null),
                List.of(RequestedCalculation.ELASTICITY)
        );

        BatchEvaluationResult errRes = service.evaluate(new BatchEvaluationRequest(
                "1.0", "ERR-CLASS", true, "error classification",
                List.of(invalidElasticityYield, misalignedStub, arithmeticOverflow, badElasticityDemand)));

        assertEquals(BatchErrorCode.INVALID_YIELD, errRes.results().get(0).error().code());
        assertEquals(BatchErrorCode.INVALID_BOND_SPEC, errRes.results().get(1).error().code());
        assertEquals(BatchErrorCode.CALCULATION_ERROR, errRes.results().get(2).error().code());
        assertEquals(BatchErrorCode.CALCULATION_ERROR, errRes.results().get(3).error().code());
    }
}
