package com.bondx.api;

import com.bondx.domain.market.DemandClassification;
import com.bondx.domain.market.YieldSourceMode;
import com.bondx.domain.model.PriceType;
import com.bondx.io.BatchCliRunner;
import com.bondx.io.BondXJsonMapper;
import com.bondx.io.model.BatchEvaluationResult;
import com.bondx.io.model.BatchExecutionStatus;
import com.bondx.io.model.BondEvaluationResult;
import com.bondx.io.model.ElasticityOutput;
import com.bondx.io.model.MarketValuationOutput;
import com.bondx.io.model.PricingOutput;
import com.bondx.io.model.RiskOutput;
import com.bondx.io.model.YtmOutput;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.main.web-application-type=servlet",
        "bondx.cli.enabled=false"
})
@ActiveProfiles("web")
@AutoConfigureMockMvc
class BondRestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BatchCliRunner batchCliRunner;

    private final ObjectMapper mapper = BondXJsonMapper.create();

    @Test
    void healthEndpointReturnsUp() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("UP")))
                .andExpect(jsonPath("$.service", is("bondx")))
                .andExpect(jsonPath("$.timestamp", notNullValue()));
    }

    @Test
    void portfolioEvaluationMatchesCliFinancialResultsForSamplePortfolio(@TempDir Path tempDir) throws Exception {
        Path samplePath = Path.of("samples/portfolio.json");
        String sampleJson = Files.readString(samplePath, StandardCharsets.UTF_8);

        MvcResult mvcResult = mockMvc.perform(post("/api/v1/portfolio/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sampleJson))
                .andExpect(status().isOk())
                .andReturn();

        String apiResponseBody = mvcResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        BatchEvaluationResult apiResult = mapper.readValue(apiResponseBody, BatchEvaluationResult.class);

        assertEquals("1.0", apiResult.schemaVersion());
        assertEquals("SYNTHETIC-SAMPLE-PORTFOLIO-001", apiResult.batchId());
        assertEquals(BatchExecutionStatus.COMPLETED_WITH_FAILURES, apiResult.status());
        assertEquals(8, apiResult.totalRecords());
        assertEquals(7, apiResult.successfulRecords());
        assertEquals(1, apiResult.failedRecords());

        Path cliOutPath = tempDir.resolve("cli-results.json");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int cliExit = batchCliRunner.execute(
                new String[]{"--input", samplePath.toString(), "--output", cliOutPath.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(0, cliExit);

        BatchEvaluationResult cliResult = mapper.readValue(
                Files.readString(cliOutPath, StandardCharsets.UTF_8), BatchEvaluationResult.class);

        assertEquals(cliResult.status(), apiResult.status());
        assertEquals(cliResult.totalRecords(), apiResult.totalRecords());
        assertEquals(cliResult.successfulRecords(), apiResult.successfulRecords());
        assertEquals(cliResult.failedRecords(), apiResult.failedRecords());
        assertEquals(cliResult.duplicateBondIds(), apiResult.duplicateBondIds());
        assertEquals(cliResult.results(), apiResult.results());
    }

    @Test
    void singleBondPricingEndpointCalculatesParBondAccurately() throws Exception {
        String request = """
                {
                  "bondSpec": {
                    "bondId": "REST-PAR-2030",
                    "faceValue": 100.00,
                    "couponRate": 0.05,
                    "couponFrequency": "SEMI_ANNUAL",
                    "dayCountConvention": "ACT_ACT_ICMA",
                    "issueDate": "2025-01-15",
                    "datedDate": "2025-01-15",
                    "maturityDate": "2030-01-15",
                    "endOfMonth": false
                  },
                  "currency": "USD",
                  "settlementDate": "2025-07-15",
                  "yield": 0.05,
                  "priceType": "CLEAN"
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/bonds/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andReturn();

        String rawBody = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        PricingOutput quote = mapper.readValue(rawBody, PricingOutput.class);
        assertEquals(new BigDecimal("100.000000"), quote.cleanPrice());
        assertEquals(new BigDecimal("100.000000"), quote.dirtyPrice());
        assertEquals(new BigDecimal("0.000000"), quote.accruedInterest());
        assertEquals("USD", quote.currency());
        assertEquals(PriceType.CLEAN, quote.priceType());
        assertTrue(rawBody.contains("100.000000"));
    }

    @Test
    void singleBondYtmEndpointSolvesYield() throws Exception {
        String request = """
                {
                  "bondSpec": {
                    "bondId": "REST-YTM-2030",
                    "faceValue": 100.00,
                    "couponRate": 0.05,
                    "couponFrequency": "SEMI_ANNUAL",
                    "dayCountConvention": "ACT_ACT_ICMA",
                    "issueDate": "2025-01-15",
                    "datedDate": "2025-01-15",
                    "maturityDate": "2030-01-15",
                    "endOfMonth": false
                  },
                  "settlementDate": "2025-07-15",
                  "targetPrice": 100.00,
                  "priceType": "CLEAN"
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/bonds/ytm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andReturn();

        String rawBody = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        YtmOutput ytm = mapper.readValue(rawBody, YtmOutput.class);
        assertEquals(new BigDecimal("0.05000000"), ytm.solvedYield());
        assertTrue(ytm.converged());
        assertTrue(rawBody.contains("0.05000000"));
    }

    @Test
    void singleBondRiskEndpointComputesAnalyticalRiskMetrics() throws Exception {
        String request = """
                {
                  "bondSpec": {
                    "bondId": "REST-ZERO-2029",
                    "faceValue": 1000.00,
                    "couponRate": 0,
                    "couponFrequency": "ZERO_COUPON",
                    "dayCountConvention": "THIRTY_360_US",
                    "issueDate": "2025-01-15",
                    "maturityDate": "2029-01-15",
                    "endOfMonth": false,
                    "zeroCouponCompoundingFrequency": "ANNUAL"
                  },
                  "settlementDate": "2025-01-15",
                  "yield": 0.06
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/bonds/risk")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andReturn();

        String rawBody = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        RiskOutput risk = mapper.readValue(rawBody, RiskOutput.class);
        assertEquals(new BigDecimal("4.00000000"), risk.macaulayDuration());
        assertEquals(new BigDecimal("3.77358491"), risk.modifiedDuration());
        assertTrue(risk.dv01().compareTo(BigDecimal.ZERO) > 0);
        assertTrue(risk.convexity().compareTo(BigDecimal.ZERO) > 0);
        assertTrue(rawBody.contains("4.00000000"));
    }

    @Test
    void singleBondMarketValuationEndpointComputesDerivedSpreadValuation() throws Exception {
        String request = """
                {
                  "bondSpec": {
                    "bondId": "REST-MKT-2029",
                    "faceValue": 100.00,
                    "couponRate": 0.065,
                    "couponFrequency": "SEMI_ANNUAL",
                    "dayCountConvention": "ACT_ACT_ISDA",
                    "issueDate": "2025-01-15",
                    "datedDate": "2025-01-15",
                    "maturityDate": "2029-01-15",
                    "endOfMonth": false
                  },
                  "settlementDate": "2025-04-15",
                  "marketData": {
                    "snapshotId": "REST-SNAP-01",
                    "timestamp": "2025-04-15T09:30:00Z",
                    "bondId": "REST-MKT-2029",
                    "referenceRate": 0.055,
                    "creditSpread": 0.0125,
                    "liquiditySpread": 0.0025,
                    "marketPrice": 98.40,
                    "marketPriceType": "CLEAN",
                    "currency": "INR",
                    "dataSource": "SYNTHETIC_FEED"
                  },
                  "yieldSourceMode": "DERIVED_FROM_RATE_AND_SPREADS"
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/bonds/market-valuation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andReturn();

        String rawBody = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        MarketValuationOutput mkt = mapper.readValue(rawBody, MarketValuationOutput.class);
        assertEquals(new BigDecimal("0.07000000"), mkt.valuationYield());
        assertEquals(YieldSourceMode.DERIVED_FROM_RATE_AND_SPREADS, mkt.yieldSourceMode());
        assertEquals(new BigDecimal("0.01500000"), mkt.marketYieldMinusReferenceRate());
        assertEquals(PriceType.CLEAN, mkt.comparedPriceType());
        assertEquals(
                mkt.dirtyPrice(),
                mkt.cleanPrice().add(mkt.accruedInterest()));
        assertTrue(rawBody.contains("0.07000000"));
    }

    @Test
    void singleBondElasticityEndpointComputesScenarios() throws Exception {
        String request = """
                {
                  "bondSpec": {
                    "bondId": "REST-ELAST-2029",
                    "faceValue": 100.00,
                    "couponRate": 0.065,
                    "couponFrequency": "SEMI_ANNUAL",
                    "dayCountConvention": "ACT_ACT_ISDA",
                    "issueDate": "2025-01-15",
                    "datedDate": "2025-01-15",
                    "maturityDate": "2029-01-15",
                    "endOfMonth": false
                  },
                  "settlementDate": "2025-04-15",
                  "elasticity": {
                    "priceBasis": "CLEAN",
                    "baselinePrice": 100.00,
                    "baselineDemand": 500.00,
                    "elasticityCoefficient": -1.0,
                    "scenarioPrices": [95.00, 105.00]
                  }
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/bonds/elasticity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andReturn();

        String rawBody = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        ElasticityOutput elast = mapper.readValue(rawBody, ElasticityOutput.class);
        assertEquals(DemandClassification.UNIT_ELASTIC, elast.demandClassification());
        assertEquals(2, elast.scenarios().size());
        assertEquals(new BigDecimal("50000.000000"), elast.scenarios().get(0).estimatedRevenue());
        assertTrue(rawBody.contains("50000.000000"));
    }

    @Test
    void singleBondMultiEvaluateEndpointSupportsCombinedCalculations() throws Exception {
        String request = """
                {
                  "bondSpec": {
                    "bondId": "REST-MULTI-2030",
                    "faceValue": 100.00,
                    "couponRate": 0.05,
                    "couponFrequency": "SEMI_ANNUAL",
                    "dayCountConvention": "ACT_ACT_ICMA",
                    "issueDate": "2025-01-15",
                    "maturityDate": "2030-01-15",
                    "endOfMonth": false
                  },
                  "currency": "USD",
                  "settlementDate": "2025-07-15",
                  "yield": 0.05,
                  "targetPrice": 100.00,
                  "priceType": "CLEAN",
                  "calculations": ["PRICE", "YTM", "RISK"]
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/bonds/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andReturn();

        BondEvaluationResult parsed = mapper.readValue(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), BondEvaluationResult.class);
        assertEquals(new BigDecimal("100.000000"), parsed.pricing().cleanPrice());
        assertEquals(new BigDecimal("0.05000000"), parsed.ytm().solvedYield());
        assertTrue(parsed.risk().macaulayDuration().compareTo(BigDecimal.ZERO) > 0);
    }

    @Test
    void invalidFaceValueReturnsUnprocessableEntityWithStructuredError() throws Exception {
        String request = """
                {
                  "bondSpec": {
                    "bondId": "BAD-FACE-01",
                    "faceValue": -100.00,
                    "couponRate": 0.05,
                    "couponFrequency": "SEMI_ANNUAL",
                    "dayCountConvention": "THIRTY_360_US",
                    "issueDate": "2025-01-15",
                    "maturityDate": "2028-01-15",
                    "endOfMonth": false
                  },
                  "settlementDate": "2025-04-15",
                  "yield": 0.05
                }
                """;

        mockMvc.perform(post("/api/v1/bonds/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status", is(422)))
                .andExpect(jsonPath("$.errorCode", is("INVALID_BOND_SPEC")))
                .andExpect(jsonPath("$.bondId", is("BAD-FACE-01")))
                .andExpect(jsonPath("$.path", is("/api/v1/bonds/price")))
                .andExpect(jsonPath("$.message", containsString("faceValue")))
                .andExpect(jsonPath("$.timestamp", notNullValue()));
    }

    @Test
    void malformedJsonAndMissingStructureReturnBadRequestWithoutStackTrace() throws Exception {
        MvcResult malformed = mockMvc.perform(post("/api/v1/bonds/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"bondSpec\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("MALFORMED_JSON")))
                .andExpect(jsonPath("$.path", is("/api/v1/bonds/price")))
                .andReturn();
        assertFalse(malformed.getResponse().getContentAsString().contains("Exception"));

        mockMvc.perform(post("/api/v1/bonds/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("INVALID_REQUEST")))
                .andExpect(jsonPath("$.path", is("/api/v1/bonds/price")));

        mockMvc.perform(post("/api/v1/portfolio/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"schemaVersion\":\"2.0\",\"bonds\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("INVALID_REQUEST")));
    }

    @Test
    void preservesHighPrecisionBigDecimalWithoutDoubleTruncationOrScientificNotation() throws Exception {
        String request = """
                {
                  "bondSpec": {
                    "bondId": "BIGDEC-PREC-01",
                    "faceValue": 10000000000000001.25,
                    "couponRate": 0,
                    "couponFrequency": "ZERO_COUPON",
                    "dayCountConvention": "ACT_365F",
                    "issueDate": "2025-01-15",
                    "maturityDate": "2026-01-15",
                    "endOfMonth": false,
                    "zeroCouponCompoundingFrequency": "ANNUAL"
                  },
                  "currency": "USD",
                  "settlementDate": "2025-01-15",
                  "yield": 0.00000000
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/bonds/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andReturn();

        String rawBody = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertFalse(rawBody.contains("E+"), "BigDecimal output must use plain notation: " + rawBody);
        assertFalse(rawBody.contains("e+"), "BigDecimal output must use plain notation: " + rawBody);
        assertTrue(rawBody.contains("10000000000000001.250000"),
                "Exact 23-digit decimal notional must survive without IEEE-754 double rounding: " + rawBody);
    }

    @Test
    void corsAllowsReactDevOriginsAndRejectsUnapprovedOrigins() throws Exception {
        for (String origin : new String[]{
                "http://localhost:5173",
                "http://localhost:5174",
                "http://localhost:5175"
        }) {
            mockMvc.perform(options("/api/v1/bonds/price")
                            .header("Origin", origin)
                            .header("Access-Control-Request-Method", "POST")
                            .header("Access-Control-Request-Headers", "Content-Type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", origin));
        }

        mockMvc.perform(get("/api/v1/health")
                        .header("Origin", "http://localhost:3000"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));

        mockMvc.perform(get("/api/v1/health")
                        .header("Origin", "http://unauthorized.example.com"))
                .andExpect(status().isForbidden());
    }
}
