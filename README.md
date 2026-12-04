# BondX — High-Precision Bond Pricing Engine & Analytics Dashboard

Deterministic, arbitrary-precision fixed-income pricing, YTM solving, risk analytics, market valuation, and scenario platform built for the **Yubi Engineering Campus Challenge (Problem 1 – High-Precision Bond Pricing Engine)**.

BondX exposes its **Java 21 / Spring Boot 3.4.1 (`BigDecimal DECIMAL128`)** financial engine through both a stateless **batch CLI / Docker runner** and a **REST API** consumed by a **React + TypeScript dashboard** using `lossless-json` so decimal values never undergo JavaScript IEEE-754 floating-point truncation.

---

## Problem Statement

**Problem 1 – High-Precision Bond Pricing Engine:** Institutional fixed-income systems require exact decimal arithmetic, strict financial day-count conventions, dynamic schedule construction (including irregular stub periods and zero-coupon instruments), monotonic Yield-to-Maturity (YTM) root-finding, consistent duration/DV01/convexity sensitivities, and fault-isolated batch processing without `double`/`float` rounding drift.

---

## Key Features

- **Exact `BigDecimal` (`DECIMAL128`) Valuation:** Zero `double` or `float` conversions anywhere in financial math (`MathContext.DECIMAL128`, 34 significant digits internally; `HALF_EVEN` boundary rounding to `PRICE_SCALE = 6`, `YIELD_SCALE = 8`, `RISK_SCALE = 8`, `ELASTICITY_SCALE = 8`).
- **Six Financial Day-Count Conventions:** `ACT_360`, `ACT_365F`, `ACT_ACT_ISDA`, `ACT_ACT_ICMA` (quasi-coupon anchor reference periods), `THIRTY_360_US` (SIA February EOM rules), and `THIRTY_E_360`.
- **Dynamic Cash-Flow Schedule & Clean/Dirty Pricing:** Regular, end-of-month (`endOfMonth`), zero-coupon, and short/long first or last stub schedules; settlement filtering (`paymentDate > settlementDate`); exact identity `Dirty Price = Clean Price + Accrued Interest`.
- **Deterministic YTM Solver:** Supports `CLEAN` and `DIRTY` target prices, brackets roots in `(-f, +infinity)` (including negative yields and >100% yields), and runs safeguarded Newton-Raphson with automatic bisection fallback.
- **Analytical Risk Metrics:** Macaulay Duration (years), Modified Duration (years), positive DV01 (+1 bp yield shock loss), and Convexity (years²) derived consistently from the pricing discounting exponents.
- **Market Valuation & Elasticity Scenarios:** Explicit `DIRECT_MARKET_YIELD` vs. `DERIVED_FROM_RATE_AND_SPREADS` (`referenceRate + creditSpread + optional liquiditySpread`, no spread double-counting) and an assumption-driven isoelastic scenario model $Q(P) = Q_0 (P/P_0)^{\varepsilon}$.
- **Dual-Mode Execution (CLI + REST API):** Defaults to non-web batch CLI mode (`java -jar target/bondx.jar --input ... --output ...`); activates embedded Tomcat REST API under `/api/v1` with `--server` or `--spring.profiles.active=web`.
- **Lossless React Dashboard (`frontend/`):** Dark fintech UI with Overview, Portfolio Batch Upload/Export, Single-Bond Calculator, Market & Elasticity Analysis, and live backend-revalued Risk Sensitivity Charts (`Recharts`), preserving decimal strings end-to-end via `lossless-json`.

---

## Technology Stack

| Layer | Technologies |
|---|---|
| **Backend Core** | Java 21, Spring Boot 3.4.1, Maven Wrapper 3.9.16, `ch.obermuhlner:big-math:2.3.2`, `java.time` |
| **REST & Serialization** | Spring Web MVC, Spring Boot Validation, Jackson (`USE_BIG_DECIMAL_FOR_FLOATS`, `WRITE_BIGDECIMAL_AS_PLAIN`) |
| **Backend Testing** | JUnit 5, Spring Boot Test (`MockMvc`), reproducible benchmark (`@Tag("benchmark")`) |
| **Frontend Dashboard** | React 18.3, Vite 6.4, TypeScript 5.6, Tailwind CSS 3.4, Recharts 2.15, Lucide React, Axios 1.7, `lossless-json` 4.3.4 |
| **Packaging & Tooling** | Multi-stage SHA-256-pinned Docker (`eclipse-temurin:21.0.5_11`), PowerShell & POSIX verification scripts |

---

## System Architecture

```mermaid
flowchart LR
    UI["React Dashboard (frontend/ :5175)\nString Form State + lossless-json"]
    CLI["CLI / Docker Runner\nBatchCliRunner + PortfolioReader"]
    API["REST Layer (com.bondx.api)\nPortfolioController + BondCalculationController\nApiExceptionHandler + WebCorsConfig"]
    SVC["Application Service\nBatchEvaluationService (seq / ordered parallel)"]
    ENG["Pricing, YTM & Risk Engine\nBondPricingEngine + YieldToMaturitySolver\nRiskMetricsCalculator + CashFlowScheduleGenerator"]
    MKT["Market & Elasticity Engine\nMarketYieldCalculator + PriceElasticityCalculator"]
    MATH["Precision & Calendar Core\nPrecisionPolicy (DECIMAL128) + BigDecimalMathSupport\n6 DayCountCalculators + BondInputValidator"]

    UI -->|"HTTP JSON /api/v1 (plain decimals)"| API
    CLI -->|"--input / --output JSON"| SVC
    API --> SVC
    SVC --> ENG
    SVC --> MKT
    ENG --> MATH
    MKT --> ENG
    MKT --> MATH
```

---

## End-to-End Execution Flow

1. **CLI Batch Mode (Default):** `BondXApplication` boots with `WebApplicationType.NONE` -> `BatchCliRunner` parses `--input`, `--output`, and `--parallel` -> `PortfolioReader` reads JSON via `BondXJsonMapper` -> `BatchEvaluationService` evaluates every record sequentially or via ordered parallel streams -> `ResultWriter` writes formatted JSON and exits (`0` on completed batch even with per-record errors, `1` on batch I/O/JSON errors, `2` on invalid CLI flags).
2. **REST Server + React Dashboard Mode:** `java -jar target/bondx.jar --server` activates the `web` profile (`WebApplicationType.SERVLET`, `bondx.cli.enabled=false`) -> React captures user decimal inputs as strings, serializes requests via `lossless-json` (`LosslessNumber`), calls `/api/v1/*`, parses exact plain decimal strings back without `JSON.parse()` number coercion, and displays results (or structured `400`/`422` `ApiErrorResponse` messages).

---

## Mathematical & Financial Conventions

1. **Yield Compounding:** Annual nominal yield $y$ compounded at coupon frequency $f$ (`ANNUAL=1`, `SEMI_ANNUAL=2`, `QUARTERLY=4`, `MONTHLY=12`, or `zeroCouponCompoundingFrequency` defaulting to `SEMI_ANNUAL` for zero-coupon bonds), requiring $1 + y/f > 0$.
2. **Dirty Price, Clean Price & Accrued Interest:** For strictly future cash flows (`paymentDate > settlementDate`), $P_{\text{dirty}}(y) = \sum_i CF_i (1 + y/f)^{-k_i}$, where $k_i$ is the settlement-relative period exponent normalized by the bond's day-count reference period; $P_{\text{clean}} = P_{\text{dirty}} - AI$. Settlement on `datedDate` or on a coupon date produces `Accrued Interest = 0`.
3. **Regular vs. Stub Coupons:** Regular coupons pay $F \cdot c / f$; short/long stubs pro-rate via $F \cdot c \cdot DCF(\text{accrualStart}, \text{accrualEnd}, \text{refStart}, \text{refEnd}, f)$.
4. **YTM Root-Finding & Safeguarded Fallback:** Clean target prices convert to dirty via accrued interest. Roots are bracketed inside $[-f + 10^{-9}, 100.0]$; stopping occurs when $|P(y) - P_{\text{target}}| \le \text{priceTol} \cdot (F/100)$ (`1E-12`) or half-bracket $\le \text{rateTol}$ (`1E-12`) within `maxIterations` (`200`). Safeguarded Newton-Raphson falls back to bisection when $|dP/dy| \le 10^{-18}$, a Newton iterate exits $(y_{\text{low}}, y_{\text{high}})$, or step convergence stalls.
5. **Risk Sensitivities (`RiskMetricsCalculator`):** With $T_i = k_i / f$ years and $PV_i = CF_i (1 + y/f)^{-k_i}$:
   - Macaulay Duration: $D_{\text{Mac}} = \frac{\sum_i T_i PV_i}{P_{\text{dirty}}}$ (years)
   - Modified Duration: $D_{\text{Mod}} = \frac{D_{\text{Mac}}}{1 + y/f}$ (years)
   - DV01: $P_{\text{dirty}} \cdot D_{\text{Mod}} \cdot 0.0001$ (positive estimated price loss for a +1 bp yield rise)
   - Convexity: $\frac{1}{P_{\text{dirty}}} \sum_i \frac{CF_i \cdot T_i (T_i + 1/f)}{(1 + y/f)^{k_i + 2}}$ (years²)
6. **Market Yield & Elasticity:** `DIRECT_MARKET_YIELD` uses `marketYield` directly; `DERIVED_FROM_RATE_AND_SPREADS` computes `referenceRate + creditSpread + (liquiditySpread if present)`. `PriceElasticityCalculator` models $Q(P) = Q_0 (P / P_0)^{\varepsilon}$ and revenue $P \cdot Q(P)$ as an **assumption-driven scenario model** with externally supplied $\varepsilon$ (not empirical demand estimation).

---

## Project Folder Structure

```text
bondx/
├── Dockerfile                        # Multi-stage SHA-256-pinned Temurin 21 runtime (CLI default, non-root)
├── pom.xml                           # Maven config (Spring Boot 3.4.1, big-math 2.3.2, Surefire agent)
├── mvnw / mvnw.cmd                   # Maven Wrapper 3.9.16
├── run-bondx.ps1                     # One-command Windows CLI runner (--sample / --input / --output)
├── run-bondx-dev.ps1                 # One-command Windows full-stack runner (backend :8080 + frontend :5175)
├── samples/
│   └── portfolio.json                # Synthetic 8-bond mixed sample batch (USD, EUR, GBP, INR)
├── tests/
│   ├── fixtures/evaluation-verify.json
│   └── scripts/verify-bondx.ps1      # End-to-end Windows verification (& verify-bondx.sh for POSIX)
├── src/
│   ├── main/
│   │   ├── java/com/bondx/
│   │   │   ├── BondXApplication.java         # Dual-mode bootstrap (CLI default vs --server / web profile)
│   │   │   ├── api/                          # REST controllers, DTOs, WebCorsConfig, ApiExceptionHandler
│   │   │   ├── domain/                       # calendar, market, math, model, pricing, schedule, validation
│   │   │   ├── io/                           # BatchCliRunner, BondXJsonMapper, PortfolioReader, ResultWriter, DTOs
│   │   │   └── service/BatchEvaluationService.java
│   │   └── resources/
│   │       ├── application.yml               # Default CLI configuration (web-application-type: none)
│   │       └── application-web.yml           # Web profile (servlet, cli.enabled=false, port 8080, CORS)
│   └── test/java/com/bondx/                  # 18 active test classes (123 tests) + @Tag("benchmark") suite
└── frontend/
    ├── .env / .env.example           # VITE_API_BASE_URL=http://localhost:8080/api/v1
    ├── vite.config.ts                # Port 5175 (strictPort: true)
    ├── src/
    │   ├── api/bondxApi.ts           # Axios text transport + lossless-json request/response serialization
    │   ├── components/UiPrimitives.tsx
    │   ├── pages/                    # OverviewPage, PortfolioPage, BondCalculatorPage, MarketAnalysisPage, RiskAnalyticsPage
    │   ├── types/bondx.ts
    │   └── utils/                    # precision.ts, portfolioSummary.ts (currency-grouped totals), defaults.ts
    └── tests/portfolioSummary.test.ts
```

---

## Prerequisites & Setup

- **Java 21+** (JDK 21.0.12 verified; ensure `JAVA_HOME` points to JDK 21+ when invoking `mvnw.cmd` directly)
- **Node.js 18+** & **npm** (tested with Node `v22.14.0` and npm `11.6.0`)
- **Docker** (optional, for containerized CLI or server runs)

### Environment Variables (`frontend/.env`)

Copy `frontend/.env.example` to `frontend/.env`:

```env
VITE_API_BASE_URL=http://localhost:8080/api/v1
```

---

## Quick Start & Execution Commands

### 1. One-Command Sample Portfolio Execution (CLI)

From the repository root (auto-detects JDK 21+ and builds `target/bondx.jar` if missing or stale):

```powershell
.\run-bondx.ps1 --sample
```

Custom batch input/output with ordered parallel execution:

```powershell
.\run-bondx.ps1 --input samples/portfolio.json --output output/results.json --parallel true
```

### 2. One-Command Full-Stack Dashboard (Backend + React UI)

Starts the backend REST server on `http://localhost:8080/api/v1` and Vite strictly on `http://localhost:5175`:

```powershell
.\run-bondx-dev.ps1
```

### 3. Manual Backend & Frontend Startup

```powershell
# Build backend JAR & run REST server
.\mvnw.cmd package -DskipTests
java -jar target/bondx.jar --server

# In a second terminal: start React frontend
cd frontend
npm install
npm run dev
```

Or run the CLI JAR directly:

```powershell
java -jar target/bondx.jar --help
java -jar target/bondx.jar --input samples/portfolio.json --output output/results.json
```

---

## Docker Build & Execution

[Dockerfile](Dockerfile) builds `target/bondx.jar` using SHA-256-pinned `eclipse-temurin:21.0.5_11` images, executes tests during image build, runs as non-root user `bondx`, and defaults to CLI batch evaluation of the bundled sample portfolio:

```powershell
# Build image
docker build -t bondx:1.0.0 .

# Run default bundled sample portfolio (offline container)
docker run --rm --network none bondx:1.0.0

# Mount host input/output directories
docker run --rm -v "${PWD}/samples:/data/in:ro" -v "${PWD}/output:/data/out" bondx:1.0.0 `
  --input /data/in/portfolio.json --output /data/out/results.json --parallel true

# Run backend REST server from container
docker run --rm -p 8080:8080 bondx:1.0.0 --server
```

*(Note: `Dockerfile` packages the Java backend/CLI; the React frontend runs separately via `frontend/` (`npm run dev` / `npm run build`).)*

---

## REST API Reference (`/api/v1`)

Activate the server via `java -jar target/bondx.jar --server` (or `--spring.profiles.active=web`). CORS permits `GET`, `POST`, `OPTIONS` from `http://localhost:5173`, `5174`, `5175`, and `3000`. All financial numbers use JSON plain decimal numbers (`BigDecimal` on backend; `lossless-json` in browser).

| Endpoint | Method | Request Body | Response Body |
|---|---|---|---|
| `/api/v1/health` | `GET` | — | `HealthResponse` (`status`, `service`, `timestamp`) |
| `/api/v1/portfolio/evaluate?parallel=false` | `POST` | `BatchEvaluationRequest` | `BatchEvaluationResult` (per-record failure isolation) |
| `/api/v1/bonds/evaluate` | `POST` | `BondEvaluationRequest` | `BondEvaluationResult` |
| `/api/v1/bonds/price` | `POST` | `BondPriceRequest` | `PricingOutput` |
| `/api/v1/bonds/ytm` | `POST` | `BondYtmRequest` | `YtmOutput` |
| `/api/v1/bonds/risk` | `POST` | `BondRiskRequest` | `RiskOutput` |
| `/api/v1/bonds/market-valuation` | `POST` | `MarketValuationRequest` | `MarketValuationOutput` |
| `/api/v1/bonds/elasticity` | `POST` | `ElasticityEvaluationRequest` | `ElasticityOutput` |

### Example Request & Observed Runtime Response

**`POST /api/v1/bonds/evaluate` Request:**

```json
{
  "bondSpec": {
    "bondId": "SYN-REG-PAR-2030",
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
  "targetPrice": 100.00,
  "priceType": "CLEAN",
  "calculations": ["PRICE", "YTM", "RISK"]
}
```

**`200 OK` Response (`BondEvaluationResult`, observed runtime values):**

```json
{
  "recordIndex": 0,
  "bondId": "SYN-REG-PAR-2030",
  "status": "SUCCESS",
  "pricing": {
    "cleanPrice": 100.000000,
    "dirtyPrice": 100.000000,
    "accruedInterest": 0.000000,
    "currency": "USD",
    "priceType": "CLEAN"
  },
  "ytm": {
    "solvedYield": 0.05000000,
    "converged": true,
    "iterations": 1,
    "repricingError": 0.00000000000000000000000000000001
  },
  "risk": {
    "macaulayDuration": 4.08506858,
    "modifiedDuration": 3.98543276,
    "dv01": 0.03985433,
    "convexity": 18.80159827
  }
}
```

**Error Mapping (`ApiErrorResponse`):**
- `400 Bad Request`: Malformed JSON / unknown JSON property (`MALFORMED_JSON`) or missing required structural fields / unsupported `schemaVersion` (`INVALID_REQUEST`).
- `422 Unprocessable Entity`: Domain validation failures on single-bond endpoints (`INVALID_BOND_SPEC`, `INVALID_SETTLEMENT_DATE`, `INVALID_MARKET_DATA`, `INVALID_YIELD`, `INVALID_PRICE`, `CALCULATION_ERROR`, `UNSUPPORTED_REQUEST`).
- `500 Internal Server Error`: Unexpected internal failures (`INTERNAL_ERROR`, no stack traces serialized).
- In `POST /api/v1/portfolio/evaluate`, invalid individual bonds remain isolated inside `results[]` with `status: "FAILED"` while valid records succeed.

---

## Sample Portfolio Execution

[samples/portfolio.json](samples/portfolio.json) is a **synthetic** 8-bond test batch covering par, zero-coupon, premium, discount, negative-yield, short first-stub, derived-yield market valuation + yield-shock elasticity, and an invalid `faceValue: -100` record across `USD`, `EUR`, `GBP`, and `INR`.

Running `.\run-bondx.ps1 --sample` (or loading it via the React dashboard) yields:
- `status=COMPLETED_WITH_FAILURES | total=8 | success=7 | failed=1`
- Currency-separated dirty totals shown in the Overview dashboard (`USD: 2005.070506`, `EUR: 195.605818`, `GBP: 102.866089`, `INR: 99.977145`, zero FX mixing)
- Byte-for-byte identical financial outputs between CLI `output/results.json` and `POST /api/v1/portfolio/evaluate`.

---

## Testing & Verification Commands

```powershell
# Backend JUnit 5 suite (123 tests across 18 test classes)
.\mvnw.cmd clean test

# Reproducible 100 / 1,000 / 10,000 bond benchmark + 10,000-bond parallel JSON equality
.\mvnw.cmd test "-Dtest.excludedGroups=none" "-Dgroups=benchmark"

# Packaged JAR end-to-end verification (Windows / POSIX)
.\tests\scripts\verify-bondx.ps1
./tests/scripts/verify-bondx.sh

# Frontend unit test & production TypeScript + Vite build
cd frontend
node --experimental-strip-types --test tests/portfolioSummary.test.ts
npm run build
```

---

## Measured Benchmarks & Test Environment

Executed via `BatchPerformanceBenchmarkTest` on **Microsoft Windows NT 10.0.26200.0**, **Java 21.0.12 (Java HotSpot 64-Bit Server VM)**, **12 logical CPU cores**, after a 50-bond JVM warmup, evaluating `PRICE` + `YTM` + `RISK` per synthetic 2–9 year bond:

| Batch Size | Sequential Time | Sequential Throughput | Ordered Parallel Time | Parallel Throughput | Measured Heap Delta |
|---|---|---|---|---|---|
| `100` | `310.12 ms` (`3.1012 ms/bond`) | `322.5 bonds/s` | `102.21 ms` (`1.0221 ms/bond`) | `978.3 bonds/s` | `48.05 MB` |
| `1,000` | `2,264.49 ms` (`2.2645 ms/bond`) | `441.6 bonds/s` | `846.50 ms` (`0.8465 ms/bond`) | `1,181.3 bonds/s` | `62.62 MB` |
| `10,000` | `21,390.50 ms` (`2.1391 ms/bond`) | `467.5 bonds/s` | `7,546.10 ms` (`0.7546 ms/bond`) | `1,325.2 bonds/s` | `124.32 MB` |

Verified on the `10,000`-bond workload that sequential and ordered-parallel JSON outputs are byte-for-byte identical after normalizing timestamp/duration metadata.

---

## Known Limitations & Future Improvements

- **Flat Yield Discounting:** Prices bonds against a single flat annualized yield rather than bootstrapping multi-tenor zero/forward curves.
- **Calendar Dates:** Scheduled dates use `java.time.LocalDate` without country-specific business-day holiday calendars.
- **In-Memory Batch Serialization:** Large batches deserialize into `List<BondEvaluationRequest>` in memory; streaming JSON (`JsonParser` / NDJSON) would lower peak heap for 100k+ bond workloads.
- **Docker Packaging Scope:** The Docker image runs the backend/CLI artifact; bundling the static React build behind Spring Boot or Nginx is straightforward future work.
- **Visualization Precision vs. Engine Precision:** `Recharts` coerces plot coordinates to `Number` strictly for rendering, while all inputs/outputs remain exact `lossless-json` / `BigDecimal` strings.
