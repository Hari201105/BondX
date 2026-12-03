package com.bondx.io;

import com.bondx.io.model.BatchEvaluationResult;
import com.bondx.io.model.BatchExecutionStatus;
import com.bondx.service.BatchEvaluationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BatchCliRunnerTest {

    private final ObjectMapper mapper = BondXJsonMapper.create();
    private final BatchCliRunner cliRunner = new BatchCliRunner(
            new PortfolioReader(mapper),
            new ResultWriter(mapper),
            new BatchEvaluationService(),
            true
    );

    @Test
    void helpCommandSucceedsWithoutInputOrOutput() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int code = cliRunner.execute(
                new String[]{"--help"},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));

        assertEquals(0, code);
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("BondX High-Precision Bond Pricing Engine CLI"));
    }

    @Test
    void returnsNonZeroForMissingFlagsMissingInputFileAndInvalidJson(@TempDir Path tempDir) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        PrintStream outPs = new PrintStream(out, true, StandardCharsets.UTF_8);
        PrintStream errPs = new PrintStream(err, true, StandardCharsets.UTF_8);

        assertEquals(2, cliRunner.execute(new String[]{}, outPs, errPs));
        assertEquals(2, cliRunner.execute(new String[]{"--unknown"}, outPs, errPs));
        assertEquals(2, cliRunner.execute(new String[]{"--input", "a.json"}, outPs, errPs));

        Path missing = tempDir.resolve("does-not-exist.json");
        Path output = tempDir.resolve("out/res.json");
        assertEquals(1, cliRunner.execute(
                new String[]{"--input", missing.toString(), "--output", output.toString()}, outPs, errPs));

        Path malformed = tempDir.resolve("malformed.json");
        Files.writeString(malformed, "{ not valid json");
        assertEquals(1, cliRunner.execute(
                new String[]{"--input", malformed.toString(), "--output", output.toString()}, outPs, errPs));
    }

    @Test
    void createsOutputDirectoryAndCompletesNormallyWhenIndividualRecordsFail(@TempDir Path tempDir)
            throws Exception {
        Path input = tempDir.resolve("mixed.json");
        Files.writeString(input, """
                {
                  "schemaVersion": "1.0",
                  "batchId": "CLI-MIXED",
                  "bonds": [
                    {
                      "bondSpec": {
                        "bondId": "GOOD-1",
                        "faceValue": 100,
                        "couponRate": 0.05,
                        "couponFrequency": "ANNUAL",
                        "dayCountConvention": "ACT_365F",
                        "issueDate": "2025-01-15",
                        "maturityDate": "2028-01-15",
                        "endOfMonth": false
                      },
                      "settlementDate": "2025-01-15",
                      "yield": 0.05,
                      "calculations": ["PRICE"]
                    },
                    {
                      "bondSpec": {
                        "bondId": "BAD-1",
                        "faceValue": -50,
                        "couponRate": 0.05,
                        "couponFrequency": "ANNUAL",
                        "dayCountConvention": "ACT_365F",
                        "issueDate": "2025-01-15",
                        "maturityDate": "2028-01-15",
                        "endOfMonth": false
                      },
                      "settlementDate": "2025-01-15",
                      "yield": 0.05,
                      "calculations": ["PRICE"]
                    }
                  ]
                }
                """);

        Path output = tempDir.resolve("deep/nested/dir/results.json");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int code = cliRunner.execute(
                new String[]{"--input=" + input, "--output=" + output},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));

        assertEquals(0, code);
        assertTrue(Files.exists(output));
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("status=COMPLETED_WITH_FAILURES"));

        BatchEvaluationResult parsed = mapper.readValue(output.toFile(), BatchEvaluationResult.class);
        assertEquals(BatchExecutionStatus.COMPLETED_WITH_FAILURES, parsed.status());
        assertEquals(2, parsed.totalRecords());
        assertEquals(1, parsed.successfulRecords());
        assertEquals(1, parsed.failedRecords());
    }
}
