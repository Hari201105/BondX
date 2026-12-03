# BondX – Yubi Engineering Campus Challenge Submission

## Problem & Solution
Fixed-income pricing requires exact decimal arithmetic, consistent day-count conventions, deterministic Yield-to-Maturity (YTM) root-finding, and resilient batch execution. BondX is a single-module **Java 21 / Spring Boot 3.4.1** high-precision bond pricing engine built with **`BigDecimal` (`DECIMAL128`)**, **`java.time`**, **`ch.obermuhlner:big-math:2.3.2`**, **Jackson**, and **Docker**, eliminating IEEE-754 `double`/`float` rounding drift across valuation, risk, and batch analytics.

## Architecture & Module Responsibilities
- `domain.math` (`PrecisionPolicy`, `BigDecimalMathSupport`): Centralizes 34-digit `DECIMAL128` (`HALF_EVEN`) internal math and fractional powers without `double`/`float`.
- `domain.model` & `domain.validation` (`BondSpec`, `CashFlow`, `CouponFrequency`, `DayCountConvention`, `PriceType`, `RiskMetrics`, `BondInputValidator`): Immutable records and strict domain validation.
- `domain.calendar` (`DayCountCalculator` + 6 implementations): `ACT/360`, `ACT/365F`, `ACT/ACT ISDA`, `ACT/ACT ICMA`, `30/360 US`, and `30E/360`.
- `domain.schedule` (`CashFlowScheduleGenerator`): Generates regular, end-of-month, zero-coupon, and short/long first and last stub schedules.
- `domain.pricing` (`AccruedInterestCalculator`, `BondPricingEngine`, `YieldToMaturitySolver`, `RiskMetricsCalculator`): Discounted cash-flow valuation, YTM solving, and risk sensitivities.
- `domain.market` (`MarketDataSnapshot`, `MarketDataValidator`, `MarketYieldCalculator`, `PriceElasticityCalculator`): Explicit direct/derived market yield valuation and isoelastic demand scenario modeling.
- `service` & `io` (`BatchEvaluationService`, `BondXJsonMapper`, `PortfolioReader`, `ResultWriter`, `BatchCliRunner`): Non-web JSON batch CLI.

## Financial Mathematics & Precision Policy
Internal calculations execute at 34 significant digits (`MathContext.DECIMAL128`); boundary rounding (`HALF_EVEN`) applies only at outputs (`PRICE_SCALE = 6`, `YIELD_SCALE = 8`, `RISK_SCALE = 8`, `ELASTICITY_SCALE = 8`). Future cash flows (`paymentDate > settlementDate`) are discounted as $P_{\text{dirty}}(y) = \sum_i CF_i (1 + y/f)^{-k_i}$, where $k_i$ is the settlement-relative period exponent normalized by the convention's reference period, and $P_{\text{clean}} = P_{\text{dirty}} - AI$.

All six day-count conventions are implemented without `double` conversions: `ACT/ACT ICMA` requires explicit reference dates/frequency and partitions multi-period stubs across drift-free quasi-coupon periods; `30/360 US` implements SIA February end-of-month rules, distinguished from `30E/360`.

`YieldToMaturitySolver` converts `CLEAN` targets to `DIRTY` via accrued interest, brackets roots strictly inside $(-f + 10^{-9}, 100.0]$ (`1 + y/f > 0`), and supports bisection plus safeguarded Newton-Raphson with automatic bisection fallback. `RiskMetricsCalculator` computes Macaulay Duration ($T_i = k_i/f$ years), Modified Duration ($D_{\text{Mac}}/(1+y/f)$), positive DV01 ($P_{\text{dirty}} \cdot D_{\text{Mod}} \cdot 10^{-4}$ for a +1 bp yield rise), and Convexity ($\text{years}^2$).

## Market Data & Elasticity Assumptions
`MarketYieldCalculator` distinguishes `DIRECT_MARKET_YIELD` (uses `marketYield` directly without double-counting spreads) from `DERIVED_FROM_RATE_AND_SPREADS` (`referenceRate + creditSpread + optional liquiditySpread`). Absent optional fields remain `null` rather than substituting zero. Valuation uses a **flat yield input** per bond rather than a multi-tenor yield curve.

`PriceElasticityCalculator` evaluates $Q(P) = Q_0 (P / P_0)^{\varepsilon}$ and revenue ($P \times Q$) on one consistent `PriceType` basis (`CLEAN` or `DIRTY`). This is an **assumption-driven scenario model** using an externally supplied $\varepsilon$ coefficient—not an empirically trained historical demand model.

## Validation, Determinism & Error Handling
Invalid bond specs, settlement dates (`>= maturityDate`), yields (`1 + y/f <= 0`), negative spreads, or invalid ISO-4217 currencies raise `BondValidationException`. In batch mode, invalid records never halt valid records; failures are isolated with `status: "FAILED"` and stable codes (`INVALID_BOND_SPEC`, `INVALID_SETTLEMENT_DATE`, `INVALID_MARKET_DATA`, `INVALID_YIELD`, `INVALID_PRICE`, `CALCULATION_ERROR`, `UNSUPPORTED_REQUEST`). Duplicate `bondId` entries are all evaluated in exact input order and flagged in `duplicateBondIds`. Sequential and `--parallel true` modes produce byte-for-byte identical JSON results on 10,000-bond batches (excluding timestamp/duration metadata).

## Benchmark Results
Measured on Windows (Java `21.0.12`, 12 logical cores) after 50-bond warmup (`PRICE` + `YTM` + `RISK` per synthetic bond):
- **100 bonds:** `290.88 ms` seq (`343.8/s`) | `88.07 ms` par (`1,135.4/s`)
- **1,000 bonds:** `2,702.66 ms` seq (`370.0/s`) | `916.23 ms` par (`1,091.4/s`)
- **10,000 bonds:** `46,409.18 ms` seq (`215.5/s`) | `9,266.39 ms` par (`1,079.2/s`)

Single-machine measurements demonstrate local throughput only and are not cross-hardware guarantees.

## Trade-Offs & Limitations
- Flat yield discounting (no multi-tenor curve bootstrap/interpolation).
- Calendar `LocalDate` schedules without country holiday shifting.
- JSON batch I/O loads portfolios in memory (no streaming parser or CSV adapter yet).

## Build & Run
- **Maven Tests:** `.\mvnw.cmd clean test` (108 JUnit 5 tests)
- **Windows One-Command Sample:** `.\run-bondx.ps1 --sample`
- **Docker One-Command Sample:** `docker build -t bondx:1.0.0 . && docker run --rm bondx:1.0.0`
