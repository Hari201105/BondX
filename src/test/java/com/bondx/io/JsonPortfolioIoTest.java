package com.bondx.io;

import com.bondx.io.model.BatchErrorCode;
import com.bondx.io.model.BatchEvaluationRequest;
import com.bondx.io.model.BatchEvaluationResult;
import com.bondx.io.model.BatchExecutionStatus;
import com.bondx.io.model.BondEvaluationResult;
import com.bondx.io.model.PricingOutput;
import com.bondx.io.model.RecordStatus;
import com.bondx.domain.model.PriceType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonPortfolioIoTest {

    private final ObjectMapper mapper = BondXJsonMapper.create();
    private final PortfolioReader reader = new PortfolioReader(mapper);
    private final ResultWriter writer = new ResultWriter(mapper);

    @Test
    void deserializesValidBatchPreservingHighPrecisionBigDecimalsAndNullOptionals(@TempDir Path tempDir)
            throws Exception {
        String highPrecRate = "0.051234567890123456789012345678901";
        String json = """
                {
                  "schemaVersion": "1.0",
                  "batchId": "BATCH-JSON-01",
                  "synthetic": true,
                  "bonds": [
                    {
                      "bondSpec": {
                        "bondId": "PREC-01",
                        "faceValue": 1000.12345678901234567890,
                        "couponRate": %s,
                        "couponFrequency": "SEMI_ANNUAL",
                        "dayCountConvention": "ACT_ACT_ICMA",
                        "issueDate": "2025-01-15",
                        "maturityDate": "2030-01-15",
                        "endOfMonth": false
                      },
                      "settlementDate": "2025-04-15",
                      "yield": 0.05,
                      "calculations": ["PRICE"]
                    }
                  ]
                }
                """.formatted(highPrecRate);

        Path input = tempDir.resolve("valid.json");
        Files.writeString(input, json);

        BatchEvaluationRequest req = reader.read(input);
        assertEquals("BATCH-JSON-01", req.batchId());
        assertEquals(1, req.bonds().size());
        assertEquals(0, new BigDecimal(highPrecRate).compareTo(req.bonds().get(0).bondSpec().couponRate()));
        assertEquals(new BigDecimal("1000.12345678901234567890"), req.bonds().get(0).bondSpec().faceValue());
        assertNull(req.bonds().get(0).bondSpec().firstCouponDate());
        assertNull(req.bonds().get(0).marketData());
    }

    @Test
    void rejectsMissingRequiredBatchFieldsUnsupportedSchemaAndInvalidEnums(@TempDir Path tempDir) throws Exception {
        Path missingBonds = tempDir.resolve("missing-bonds.json");
        Files.writeString(missingBonds, """
                { "schemaVersion": "1.0", "batchId": "B1" }
                """);
        assertThrows(BatchIoException.class, () -> reader.read(missingBonds));

        Path badSchema = tempDir.resolve("bad-schema.json");
        Files.writeString(badSchema, """
                { "schemaVersion": "9.9", "bonds": [] }
                """);
        assertThrows(BatchIoException.class, () -> reader.read(badSchema));

        Path badEnum = tempDir.resolve("bad-enum.json");
        Files.writeString(badEnum, """
                {
                  "schemaVersion": "1.0",
                  "bonds": [
                    {
                      "bondSpec": {
                        "bondId": "B1",
                        "faceValue": 100,
                        "couponRate": 0.05,
                        "couponFrequency": "BI_WEEKLY",
                        "dayCountConvention": "ACT_360",
                        "issueDate": "2025-01-15",
                        "maturityDate": "2028-01-15",
                        "endOfMonth": false
                      },
                      "settlementDate": "2025-04-15",
                      "calculations": ["PRICE"]
                    }
                  ]
                }
                """);
        assertThrows(BatchIoException.class, () -> reader.read(badEnum));
    }

    @Test
    void serializesSuccessfulAndFailedResultsOmittingNullUnrequestedBlocks(@TempDir Path tempDir) throws Exception {
        BondEvaluationResult success = new BondEvaluationResult(
                0,
                "OK-1",
                RecordStatus.SUCCESS,
                new PricingOutput(
                        new BigDecimal("99.500000"),
                        new BigDecimal("100.750000"),
                        new BigDecimal("1.250000"),
                        "USD",
                        PriceType.CLEAN
                ),
                null,
                null,
                null,
                null,
                null
        );
        BondEvaluationResult failed = BondEvaluationResult.failed(
                1, "BAD-2", BatchErrorCode.INVALID_BOND_SPEC, "faceValue must be strictly positive");

        BatchEvaluationResult batchResult = new BatchEvaluationResult(
                "1.0",
                "BATCH-OUT",
                Instant.parse("2025-04-15T12:00:00Z"),
                BatchExecutionStatus.COMPLETED_WITH_FAILURES,
                2,
                1,
                1,
                5L,
                List.of(),
                List.of(success, failed)
        );

        Path output = tempDir.resolve("nested/out/results.json");
        writer.write(output, batchResult);
        assertTrue(Files.exists(output));

        JsonNode root = mapper.readTree(output.toFile());
        JsonNode r0 = root.get("results").get(0);
        assertEquals("SUCCESS", r0.get("status").asText());
        assertTrue(r0.has("pricing"));
        assertFalse(r0.has("ytm"));
        assertFalse(r0.has("risk"));
        assertFalse(r0.has("marketValuation"));
        assertFalse(r0.has("elasticity"));
        assertFalse(r0.has("error"));

        JsonNode r1 = root.get("results").get(1);
        assertEquals("FAILED", r1.get("status").asText());
        assertEquals("INVALID_BOND_SPEC", r1.get("error").get("code").asText());
        assertFalse(r1.has("pricing"));
    }

    @Test
    void serializesThirtyDigitBigDecimalsAsPlainStringsWithoutDoubleTruncation(@TempDir Path tempDir)
            throws Exception {
        BigDecimal exact30 = new BigDecimal("100.123456789012345678901234567890");
        BigDecimal tiny30 = new BigDecimal("0.000000000000000000000000000001");
        BondEvaluationResult res = new BondEvaluationResult(
                0,
                "JSON-PREC",
                RecordStatus.SUCCESS,
                new PricingOutput(exact30, exact30, BigDecimal.ZERO, "USD", PriceType.CLEAN),
                new com.bondx.io.model.YtmOutput(
                        new BigDecimal("0.05000000"), true, 1, tiny30, null),
                null,
                null,
                null,
                null
        );
        BatchEvaluationResult batch = new BatchEvaluationResult(
                "1.0", "PREC", Instant.EPOCH, BatchExecutionStatus.COMPLETED,
                1, 1, 0, 1L, List.of(), List.of(res));

        Path out = tempDir.resolve("prec-out.json");
        writer.write(out, batch);
        String rawText = Files.readString(out);

        assertTrue(rawText.contains("100.123456789012345678901234567890"));
        assertTrue(rawText.contains("0.000000000000000000000000000001"));
    }
}
