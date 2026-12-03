package com.bondx.service;

import com.bondx.BondXApplication;
import com.bondx.io.BatchCliRunner;
import com.bondx.io.model.BatchEvaluationResult;
import com.bondx.io.model.BatchExecutionStatus;
import com.bondx.io.model.BondEvaluationResult;
import com.bondx.io.model.RecordStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BatchIntegrationTest {

    @Test
    void endToEndJsonBatchMatchesIndependentlyDerivedFinancialValues(@TempDir Path tempDir) throws Exception {
        // Bond 0: 5% semi-annual par bond, ACT/ACT ICMA, 2025-01-15 -> 2028-01-15, settle 2025-07-15, yield=5%
        //         Expected: clean=100.000000, dirty=100.000000, accrued=0.000000
        // Bond 1: 4-year zero-coupon on 1000 face, 30/360 US, annual compounding (f=1), yield=6%, settle 2025-01-15
        //         Expected: dirty=clean=1000/1.06^4 = 792.093663, D_Mac = 4.00000000, D_Mod = 4/1.06 = 3.77358491
        // Bond 2: Invalid bond (maturity <= issue) -> FAILED
        Path input = tempDir.resolve("integration-input.json");
        Files.writeString(input, """
                {
                  "schemaVersion": "1.0",
                  "batchId": "INT-TEST-01",
                  "synthetic": true,
                  "bonds": [
                    {
                      "bondSpec": {
                        "bondId": "INT-PAR",
                        "faceValue": 100.00,
                        "couponRate": 0.05,
                        "couponFrequency": "SEMI_ANNUAL",
                        "dayCountConvention": "ACT_ACT_ICMA",
                        "issueDate": "2025-01-15",
                        "maturityDate": "2028-01-15",
                        "endOfMonth": false
                      },
                      "currency": "USD",
                      "settlementDate": "2025-07-15",
                      "yield": 0.05,
                      "targetPrice": 100.00,
                      "priceType": "CLEAN",
                      "calculations": ["PRICE", "YTM", "RISK"]
                    },
                    {
                      "bondSpec": {
                        "bondId": "INT-ZERO",
                        "faceValue": 1000.00,
                        "couponRate": 0,
                        "couponFrequency": "ZERO_COUPON",
                        "dayCountConvention": "THIRTY_360_US",
                        "issueDate": "2025-01-15",
                        "maturityDate": "2029-01-15",
                        "endOfMonth": false,
                        "zeroCouponCompoundingFrequency": "ANNUAL"
                      },
                      "currency": "USD",
                      "settlementDate": "2025-01-15",
                      "yield": 0.06,
                      "calculations": ["PRICE", "RISK"]
                    },
                    {
                      "bondSpec": {
                        "bondId": "INT-BAD",
                        "faceValue": 100.00,
                        "couponRate": 0.05,
                        "couponFrequency": "ANNUAL",
                        "dayCountConvention": "ACT_360",
                        "issueDate": "2028-01-15",
                        "maturityDate": "2025-01-15",
                        "endOfMonth": false
                      },
                      "settlementDate": "2025-04-15",
                      "yield": 0.05,
                      "calculations": ["PRICE"]
                    }
                  ]
                }
                """);

        Path output = tempDir.resolve("integration-output.json");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(BondXApplication.class)
                .properties("bondx.cli.enabled=false")
                .run()) {
            BatchCliRunner batchCliRunner = context.getBean(BatchCliRunner.class);
            ObjectMapper objectMapper = context.getBean(ObjectMapper.class);

            int exit = batchCliRunner.execute(
                    new String[]{"--input", input.toString(), "--output", output.toString()},
                    new PrintStream(out, true, StandardCharsets.UTF_8),
                    new PrintStream(err, true, StandardCharsets.UTF_8));

            assertEquals(0, exit);
            BatchEvaluationResult result = objectMapper.readValue(output.toFile(), BatchEvaluationResult.class);
            assertEquals(BatchExecutionStatus.COMPLETED_WITH_FAILURES, result.status());
            assertEquals(3, result.totalRecords());

            BondEvaluationResult par = result.results().get(0);
            assertEquals(RecordStatus.SUCCESS, par.status());
            assertEquals(new BigDecimal("100.000000"), par.pricing().cleanPrice());
            assertEquals(new BigDecimal("100.000000"), par.pricing().dirtyPrice());
            assertEquals(new BigDecimal("0.000000"), par.pricing().accruedInterest());
            assertEquals(0, new BigDecimal("0.05000000").compareTo(par.ytm().solvedYield()));
            assertTrue(par.ytm().converged());

            BondEvaluationResult zero = result.results().get(1);
            assertEquals(RecordStatus.SUCCESS, zero.status());
            assertEquals(new BigDecimal("792.093663"), zero.pricing().dirtyPrice());
            assertEquals(new BigDecimal("4.00000000"), zero.risk().macaulayDuration());
            assertEquals(new BigDecimal("3.77358491"), zero.risk().modifiedDuration());

            BondEvaluationResult bad = result.results().get(2);
            assertEquals(RecordStatus.FAILED, bad.status());
        }
    }
}
