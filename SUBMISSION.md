# BondX – Yubi Engineering Campus Challenge Submission

- Problem Number & Title: Problem 1 – High-Precision Bond Pricing Engine
- Candidate Name: HARI S
- Institution & Roll Identifier:College of Engineering Guindy, Roll no: 2023103551
- GitHub Repository Link: `https://github.com/Hari201105/BondX`
- Target Commit Hash: `[PENDING_FINAL_COMMIT — Branch feature/bondx-web uncommitted; base main f46cc7a]`

## 1. Problem Definition
Institutional bond pricing fails when IEEE-754 binary floating-point introduces rounding drift across compounding periods, irregular coupon stubs, or Yield-to-Maturity (YTM) root-finding. BondX solves Problem 1 by delivering deterministic, arbitrary-precision fixed-income valuation, YTM solving, analytical risk sensitivities, market-spread valuation, demand-elasticity scenario modeling, and fault-isolated batch processing via CLI, Docker, REST API, and a React analytics dashboard.

## 2. Solution Approach with Use Case
A treasury desk evaluates heterogeneous bullet portfolios (fixed-rate, zero-coupon, short/long first/last stubs, negative yields) across six day-count conventions (`ACT/360`, `ACT/365F`, `ACT/ACT ISDA`, `ACT/ACT ICMA`, `30/360 US`, `30E/360`). Internal calculations run in Java `BigDecimal` (`MathContext.DECIMAL128`, 34 digits, `HALF_EVEN`) backed by `ch.obermuhlner:big-math:2.3.2` for fractional exponents without `double`/`float`. Rounding applies only at output boundaries (`PRICE_SCALE=6`, `YIELD_SCALE=8`, `RISK_SCALE=8`, `ELASTICITY_SCALE=8`). Dirty price discounts strictly future flows (`paymentDate > settlementDate`) as $P_{\text{dirty}} = \sum_i CF_i (1+y/f)^{-k_i}$; accrued interest uses period day-count fractions; $P_{\text{clean}} = P_{\text{dirty}} - AI$.

`YieldToMaturitySolver` converts `CLEAN` targets to `DIRTY`, brackets inside $(-f + 10^{-9}, 100.0]$ ($1+y/f > 0$), and executes safeguarded Newton-Raphson with automatic bisection fallback whenever $|dP/dy| \le 10^{-18}$, iterates exit $(y_{\text{low}}, y_{\text{high}})$, or convergence stalls. `RiskMetricsCalculator` reuses pricing exponents ($T_i = k_i/f$) for Macaulay Duration, Modified Duration ($D_{\text{Mac}}/(1+y/f)$), positive DV01 ($P_{\text{dirty}} D_{\text{Mod}} \cdot 10^{-4}$), and Convexity ($\text{years}^2$). `MarketYieldCalculator` separates `DIRECT_MARKET_YIELD` from `DERIVED_FROM_RATE_AND_SPREADS` (`referenceRate + creditSpread + optional liquiditySpread`, preventing spread double-counting). `PriceElasticityCalculator` provides an **assumption-driven** isoelastic scenario model $Q(P)=Q_0(P/P_0)^{\varepsilon}$ with externally supplied $\varepsilon$ (no empirical demand estimation).

## 3. User Interface Design
The Vite/React/TypeScript dashboard (`frontend/`) preserves financial precision end-to-end: inputs remain decimal strings and Axios communicates via `lossless-json` (`LosslessNumber`/`parse`) so browser `JSON.parse()` never truncates decimals. Views cover **Overview** (currency-separated dirty totals without FX conversion, unweighted average yield with stated formula), **Portfolio** (JSON upload, sequential/parallel toggle, filter/sort table, exact JSON export), **Bond Calculator**, **Market Analysis** (spread valuation and elasticity scenarios), and **Risk Analytics** (backend-revalued `-200/+200 bps` yield-shock curves; `Recharts` converts coordinates to `Number` strictly for rendering).

## 4. System Architecture & Technical Approach
BondX enforces strict layering: `domain.*` (`math`, `model`, `calendar`, `schedule`, `validation`, `pricing`, `market`), stateless `BatchEvaluationService`, `io` (`BatchCliRunner`, `BondXJsonMapper` with `USE_BIG_DECIMAL_FOR_FLOATS` and `WRITE_BIGDECIMAL_AS_PLAIN`), and `api` (`/api/v1/health`, `/portfolio/evaluate`, `/bonds/evaluate`, `/bonds/price`, `/ytm`, `/risk`, `/market-valuation`, `/elasticity`). `BondXApplication` defaults to non-web CLI mode (`WebApplicationType.NONE`) preserving exit codes (`0`/`1`/`2`), while `--server` or profile `web` starts stateless Tomcat (`WebApplicationType.SERVLET`, CORS allowlisted for localhost Vite/React origins, no database).

## 5. Invariants, Concurrency & Edge Conditions
Invariants enforced via `BondInputValidator` and `MarketDataValidator` include `Dirty == Clean + Accrued`, `1 + y/f > 0`, `settlementDate < maturityDate`, zero `0` vs. `null` spread distinction, and non-clamped ICMA anchor periods (`ActualActualIcma`). Batch mode isolates invalid bonds (`RecordStatus.FAILED` with typed `BatchErrorCode`), preserves all duplicate `bondId` records in input order (`duplicateBondIds`), and maps single-bond REST failures cleanly (`400` malformed/structural, `422` domain, `500` unexpected). Sequential and `--parallel true` streams (`IntStream.range(...).parallel()`) share no mutable state and produce byte-for-byte identical JSON outputs.

## 6. Empirical Benchmarks & Performance Metrics
Measured on Windows (`NT 10.0.26200.0`, `Java 21.0.12`, 12 logical cores) via `BatchPerformanceBenchmarkTest` after 50-bond warmup (`PRICE + YTM + RISK` per synthetic 2–9y bond):
- **100 bonds:** `310.12 ms` seq (`322.5/s`) | `102.21 ms` par (`978.3/s`) | `48.05 MB` heap delta
- **1,000 bonds:** `2,264.49 ms` seq (`441.6/s`) | `846.50 ms` par (`1,181.3/s`) | `62.62 MB` heap delta
- **10,000 bonds:** `21,390.50 ms` seq (`467.5/s`) | `7,546.10 ms` par (`1,325.2/s`) | `124.32 MB` heap delta
Verified 10,000-bond sequential vs. parallel JSON byte-for-byte equality (`123/123` JUnit tests + `1/1` frontend unit test pass).

## 7. Trade-Off Analysis & Scalability Limits
Using `DECIMAL128` + `big-math` over `double` trades raw CPU speed for audit-grade financial accuracy. At 10× scale (100k+ bonds/batch), **proposed** bottlenecks are in-memory `List<BondEvaluationRequest>` JSON deserialization (`~124 MB` at 10k) and repeated `CashFlowScheduleGenerator` allocations per YTM/risk pass. Realistic **proposed** mitigations: streaming Jackson `JsonParser` / NDJSON batch processing, per-spec schedule/exponent caching during multi-metric passes, and horizontal stateless REST replicas.

## 8. AI Assistance Audit Log
ChatGPT and Antigravity assisted with architecture drafting, JUnit/REST/React scaffolding, and documentation. Human review verified every formula, boundary scale, and verification run, catching genuine AI flaws including `ActualActualIcma` stub date drift, `List.copyOf` null masking, `BondRestControllerTest` JDK 21 agent attach hang and `JsonNode` scale stripping, and cross-currency dirty sum mixing in `OverviewPage` (detailed in `AI_AUDIT_LOG.md`).
