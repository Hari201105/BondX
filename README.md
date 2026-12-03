# BondX – High-Precision Bond Pricing Engine

Deterministic, arbitrary-precision fixed-income pricing engine built in **Java 21**, **Spring Boot 3.4.1**, **Maven**, **`BigDecimal` (`DECIMAL128`)**, and **`java.time`** for the Yubi Engineering Campus Challenge (Problem 1).

## Implemented Modules (Phases 1–8)

- **Precision & BigDecimal Math (`com.bondx.domain.math`):**
  - `PrecisionPolicy`: Internal `MathContext.DECIMAL128` (34 significant digits, `RoundingMode.HALF_EVEN`) with boundary-only output rounding (`PRICE_SCALE = 6`, `YIELD_SCALE = 8`, `RISK_SCALE = 8`, `ELASTICITY_SCALE = 8`).
  - `BigDecimalMathSupport`: Pure `BigDecimal` exponentiation and discounting backed by `ch.obermuhlner:big-math:2.3.2` (zero `double`/`float` conversions).
- **Domain Models & Validation (`com.bondx.domain.model`, `com.bondx.domain.validation`):**
  - Immutable records/enums: `BondSpec`, `CashFlow`, `CouponFrequency`, `DayCountConvention`, `PriceType`, `RiskMetrics`.
  - Strict domain checks via `BondInputValidator` and `BondValidationException`.
- **Day-Count Engine (`com.bondx.domain.calendar`):**
  - `ACT/360`, `ACT/365F`, `ACT/ACT ISDA`, `ACT/ACT ICMA` (with explicit notional quasi-coupon reference periods), `30/360 US` (with February end-of-month rules), and `30E/360`.
- **Schedule Generation, Valuation & Risk (`com.bondx.domain.schedule`, `com.bondx.domain.pricing`):**
  - `CashFlowScheduleGenerator`: Dynamic regular, end-of-month, zero-coupon, and short/long first and last stub schedules.
  - `AccruedInterestCalculator` & `BondPricingEngine`: Settlement-date filtering (`paymentDate > settlementDate`), accrued interest, periodic discounted cash-flow Dirty Price, analytical derivative `dP/dy`, and Clean/Dirty price conversions preserving `Dirty Price = Clean Price + Accrued Interest`.
  - `YieldToMaturitySolver` & `YtmSolverResult`: Explicit `CLEAN`/`DIRTY` target handling, monotonic root bracketing in `(-f, +infinity)`, pure bisection mode, and safeguarded Newton-Raphson with automatic bisection fallback.
  - `RiskMetricsCalculator`: Computes Macaulay Duration (years), Modified Duration (years), DV01 (positive estimated price loss for a +1 bp yield rise), and Convexity (years²) using consistent dirty-price discounting.
- **Market Data & Price Elasticity (`com.bondx.domain.market`):**
  - `MarketDataSnapshot`, `MarketDataValidator`, `YieldSourceMode`, `MarketYieldCalculator`, `MarketValuationResult`: Explicit selection between `DIRECT_MARKET_YIELD` and `DERIVED_FROM_RATE_AND_SPREADS` (`referenceRate + creditSpread + optional liquiditySpread`), delegating all pricing to `BondPricingEngine`.
  - `PriceElasticityCalculator`: Assumption-driven isoelastic scenario model $Q(P) = Q_0 (P/P_0)^{\varepsilon}$ on one consistent `PriceType` basis (`CLEAN` or `DIRTY`).
- **Batch Processing & CLI (`com.bondx.service`, `com.bondx.io`):**
  - `BatchEvaluationService`, `PortfolioReader`, `ResultWriter`, `BatchCliRunner`: Precision-preserving Jackson JSON batch evaluation (`USE_BIG_DECIMAL_FOR_FLOATS`, `WRITE_BIGDECIMAL_AS_PLAIN`), deterministic input ordering, duplicate `bondId` reporting, and per-record error isolation.

## Financial Conventions & Documented Assumptions

1. **Yield Compounding:** Nominal annual yield $y$ compounded at the bond's coupon frequency $f$ (`ANNUAL=1`, `SEMI_ANNUAL=2`, `QUARTERLY=4`, `MONTHLY=12`), requiring $1 + y/f > 0$.
2. **Zero-Coupon Yield Convention:** Defaults to `SEMI_ANNUAL` ($f_z = 2$) unless overridden by `BondSpec.zeroCouponCompoundingFrequency`. Zero accrued interest; single redemption cash flow at maturity.
3. **Regular vs. Stub Coupons:** Regular coupons pay $F \cdot c / f$; irregular stubs pro-rate via $F \cdot c \cdot DCF(\text{accrualStart}, \text{accrualEnd}, \text{refStart}, \text{refEnd}, f)$.
4. **Settlement Treatment:** Cash flows on or before `settlementDate` are excluded. Settlement on `datedDate` or on a coupon date yields `Accrued Interest = 0`.
5. **YTM Stopping Criteria & Fallback:** Bracketed inside $[-f + 10^{-9}, 100.0]$; terminates when $|P(y) - P_{\text{target}}| \le \text{priceTol} \cdot (F / 100)$ (`1E-12` default) or bracket half-width $\le \text{rateTol}$ (`1E-12` default) within `maxIterations` (`200` default). Safeguarded Newton-Raphson falls back to bisection whenever $|dP/dy| \le 10^{-18}$, a Newton step exits $(y_{\text{low}}, y_{\text{high}})$, or descent is slower than bisection.
6. **Market Yield Construction:** `DIRECT_MARKET_YIELD` uses `marketYield` directly; `DERIVED_FROM_RATE_AND_SPREADS` computes `referenceRate + creditSpread + (liquiditySpread if present)`. Credit and liquidity spreads must be non-negative and are never added to an already supplied `marketYield`. Missing optional inputs remain `null` rather than substituting zero.
7. **Price Elasticity Scenario Model:** `Q(P) = Q0 * (P / P0)^epsilon` is an assumption-driven scenario model with externally supplied `epsilon` (it does not estimate historical market demand). Fractional demand is kept at `DECIMAL128` precision internally and rounded to `ELASTICITY_SCALE = 8` at the output boundary.
8. **Duplicate Bond ID Policy:** Duplicate `bondId` records in a batch are all evaluated in input order (never silently skipped) and flagged in `duplicateBondIds`.
9. **Calendar Dates:** Scheduled dates use calendar `LocalDate` values without country-specific holiday shifting.

## CLI Usage & Sample Execution

### Windows One-Command Execution (`run-bondx.ps1`)

Works from the repository root or any other working directory (auto-detects Java 21+ and builds `target/bondx.jar` if missing or stale):

```powershell
.\run-bondx.ps1 --sample
.\run-bondx.ps1 --input samples/portfolio.json --output output/results.json --parallel true
```

### Docker One-Command Execution

Multi-stage SHA-256-pinned `eclipse-temurin:21.0.5_11` build running as non-root `bondx` with no runtime network access:

```powershell
docker build -t bondx:1.0.0 .
docker run --rm bondx:1.0.0
```

Mounting host input/output directories:

```powershell
docker run --rm -v "${PWD}/samples:/data/in:ro" -v "${PWD}/output:/data/out" bondx:1.0.0 --input /data/in/portfolio.json --output /data/out/results.json
```

### Verification Assets (`tests/`)

See [tests/README.md](tests/README.md) for the end-to-end verification suite:

```powershell
.\tests\scripts\verify-bondx.ps1
```

### Build & Run Tests Directly

```powershell
# Ensure JAVA_HOME points to JDK 21+ (if your default JAVA_HOME differs)
.\mvnw.cmd clean test
```

### Build Executable JAR & Run Sample Portfolio

```powershell
.\mvnw.cmd package -DskipTests
java -jar target/bondx.jar --help
java -jar target/bondx.jar --input samples/portfolio.json --output output/results.json
```

Optional parallel mode:

```powershell
java -jar target/bondx.jar --input samples/portfolio.json --output output/results.json --parallel true
```

> **Synthetic Data Disclaimer:** All sample data under [samples/](samples/README.md) (`samples/portfolio.json`) and benchmark workloads are **synthetic** inputs created solely for validation and demonstration.

## JSON Input & Output Schema (v1.0)

- **Input (`BatchEvaluationRequest`):**
  - `schemaVersion` (`"1.0"`), `batchId`, `synthetic`, `description`, `bonds[]`
  - Each `BondEvaluationRequest` contains: `bondSpec`, optional `currency`, `settlementDate`, optional `yield`, optional `targetPrice` + `priceType` (`CLEAN`/`DIRTY`), optional `marketData` + `yieldSourceMode` (`DIRECT_MARKET_YIELD`/`DERIVED_FROM_RATE_AND_SPREADS`), optional `elasticity` (`priceBasis`, `baselineDemand`, `elasticityCoefficient`, and either `baselinePrice`+`scenarioPrices` or `baselineYield`+`scenarioYields`), and `calculations[]` (`PRICE`, `YTM`, `RISK`, `MARKET_VALUATION`, `ELASTICITY`).
- **Output (`BatchEvaluationResult`):**
  - `schemaVersion`, `batchId`, `evaluatedAt`, `status` (`COMPLETED`, `COMPLETED_WITH_FAILURES`, `EMPTY`), `totalRecords`, `successfulRecords`, `failedRecords`, `executionTimeMillis`, `duplicateBondIds[]`, `results[]`
  - Each `BondEvaluationResult` preserves `recordIndex` and `bondId`; `SUCCESS` records include only requested calculation blocks (`pricing`, `ytm`, `risk`, `marketValuation`, `elasticity`).

## Error-Handling Behavior

- **Batch-Level Failures (Non-Zero Exit):** Missing CLI arguments return exit code `2`; missing/unreadable input files, malformed JSON, or unsupported `schemaVersion` return exit code `1`.
- **Per-Record Isolation (Exit Code `0`):** Individual invalid bond records do not halt the batch. Failed records receive `status: "FAILED"` and an `error` object with a concise message (no raw stack traces in JSON) and a stable code: `INVALID_BOND_SPEC`, `INVALID_SETTLEMENT_DATE`, `INVALID_MARKET_DATA`, `INVALID_YIELD`, `INVALID_PRICE`, `CALCULATION_ERROR`, or `UNSUPPORTED_REQUEST`.

## Performance Benchmark Methodology & Measured Results

Executed via `BatchPerformanceBenchmarkTest` (`.\mvnw.cmd test "-Dtest.excludedGroups=none" "-Dgroups=benchmark"`) on Windows with **Java 21.0.12 (64-Bit Server VM)**, **12 logical CPU cores**, after a 50-bond JVM warmup, computing `PRICE` + `YTM` + `RISK` per bond across 2–9 year `ANNUAL`/`SEMI_ANNUAL`/`QUARTERLY` synthetic bonds:

| Batch Size | Sequential Time | Sequential Throughput | Ordered Parallel Time | Parallel Throughput | Measured Heap Delta |
|---|---|---|---|---|---|
| `100` | `290.88 ms` (`2.9088 ms/bond`) | `343.8 bonds/s` | `88.07 ms` (`0.8807 ms/bond`) | `1,135.4 bonds/s` | `100.05 MB` |
| `1,000` | `2,702.66 ms` (`2.7027 ms/bond`) | `370.0 bonds/s` | `916.23 ms` (`0.9162 ms/bond`) | `1,091.4 bonds/s` | `141.62 MB` |
| `10,000` | `46,409.18 ms` (`4.6409 ms/bond`) | `215.5 bonds/s` | `9,266.39 ms` (`0.9266 ms/bond`) | `1,079.2 bonds/s` | `182.05 MB` |
