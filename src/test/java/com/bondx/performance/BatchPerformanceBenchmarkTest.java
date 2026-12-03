package com.bondx.performance;

import com.bondx.domain.model.BondSpec;
import com.bondx.domain.model.CouponFrequency;
import com.bondx.domain.model.DayCountConvention;
import com.bondx.domain.model.PriceType;
import com.bondx.io.BondXJsonMapper;
import com.bondx.io.model.BatchEvaluationRequest;
import com.bondx.io.model.BatchEvaluationResult;
import com.bondx.io.model.BondEvaluationRequest;
import com.bondx.io.model.RequestedCalculation;
import com.bondx.service.BatchEvaluationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Reproducible throughput &amp; latency benchmark for BondX batch evaluation at 100, 1,000, and 10,000 bonds.
 *
 * <p>Tagged {@code benchmark} so ordinary unit test runs remain fast. Execute explicitly with:
 * {@code .\mvnw.cmd test -Dtest.excludedGroups=none -Dgroups=benchmark}
 */
@Tag("benchmark")
class BatchPerformanceBenchmarkTest {

    private final BatchEvaluationService service = new BatchEvaluationService();

    @Test
    void benchmarkSequentialAndParallelBatchesAcrossSizes() {
        // JVM warmup
        BatchEvaluationRequest warmup = buildSyntheticBatch(50);
        service.evaluate(warmup, false);
        service.evaluate(warmup, true);

        int[] sizes = {100, 1_000, 10_000};
        for (int size : sizes) {
            BatchEvaluationRequest batch = buildSyntheticBatch(size);

            Runtime runtime = Runtime.getRuntime();
            System.gc();
            long memBefore = runtime.totalMemory() - runtime.freeMemory();
            long seqStart = System.nanoTime();
            BatchEvaluationResult seqRes = service.evaluate(batch, false);
            long seqElapsedNs = System.nanoTime() - seqStart;
            long memAfter = runtime.totalMemory() - runtime.freeMemory();

            assertEquals(size, seqRes.successfulRecords());
            double seqMs = seqElapsedNs / 1_000_000.0;
            double seqAvgMs = seqMs / size;
            double seqThroughput = size / (seqElapsedNs / 1_000_000_000.0);
            double memDeltaMb = Math.max(0L, memAfter - memBefore) / (1024.0 * 1024.0);

            long parStart = System.nanoTime();
            BatchEvaluationResult parRes = service.evaluate(batch, true);
            long parElapsedNs = System.nanoTime() - parStart;

            assertEquals(size, parRes.successfulRecords());
            double parMs = parElapsedNs / 1_000_000.0;
            double parAvgMs = parMs / size;
            double parThroughput = size / (parElapsedNs / 1_000_000_000.0);

            System.out.printf(
                    "BENCHMARK size=%d | seq: %.2f ms (%.4f ms/bond, %.1f bonds/s) | par: %.2f ms (%.4f ms/bond, %.1f bonds/s) | heapDelta=%.2f MB%n",
                    size, seqMs, seqAvgMs, seqThroughput, parMs, parAvgMs, parThroughput, memDeltaMb
            );

            if (size == 10_000) {
                ObjectMapper mapper = BondXJsonMapper.create();
                String seqJson = normalizeTiming(mapper, seqRes);
                String parJson = normalizeTiming(mapper, parRes);
                assertEquals(seqJson, parJson, "10,000-bond parallel JSON output must match sequential output identically");
                System.out.println("VERIFIED: 10,000-bond sequential and parallel serialized JSON outputs are byte-for-byte identical.");
            }
        }
    }

    private static String normalizeTiming(ObjectMapper mapper, BatchEvaluationResult result) {
        try {
            BatchEvaluationResult normalized = new BatchEvaluationResult(
                    result.schemaVersion(),
                    result.batchId(),
                    Instant.EPOCH,
                    result.status(),
                    result.totalRecords(),
                    result.successfulRecords(),
                    result.failedRecords(),
                    0L,
                    result.duplicateBondIds(),
                    result.results()
            );
            return mapper.writeValueAsString(normalized);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize benchmark result", ex);
        }
    }

    private static BatchEvaluationRequest buildSyntheticBatch(int count) {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate settle = LocalDate.of(2025, 4, 15);
        CouponFrequency[] freqs = {CouponFrequency.ANNUAL, CouponFrequency.SEMI_ANNUAL, CouponFrequency.QUARTERLY};
        DayCountConvention[] convs = {
                DayCountConvention.ACT_ACT_ICMA, DayCountConvention.THIRTY_360_US, DayCountConvention.ACT_365F
        };

        List<BondEvaluationRequest> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int years = 2 + (i % 8);
            BigDecimal coupon = new BigDecimal("0.04")
                    .add(new BigDecimal("0.005").multiply(BigDecimal.valueOf(i % 5)));
            BigDecimal yield = new BigDecimal("0.045")
                    .add(new BigDecimal("0.004").multiply(BigDecimal.valueOf(i % 7)));
            BondSpec spec = BondSpec.regular(
                    "BENCH-" + i,
                    new BigDecimal("100"),
                    coupon,
                    freqs[i % freqs.length],
                    convs[i % convs.length],
                    issue,
                    issue.plusYears(years),
                    false
            );
            list.add(new BondEvaluationRequest(
                    spec,
                    "USD",
                    settle,
                    yield,
                    new BigDecimal("99.50"),
                    PriceType.CLEAN,
                    null,
                    null,
                    null,
                    List.of(RequestedCalculation.PRICE, RequestedCalculation.YTM, RequestedCalculation.RISK)
            ));
        }
        return new BatchEvaluationRequest("1.0", "BENCH-" + count, true, "synthetic benchmark", list);
    }
}
