import { useState } from 'react';
import { AlertCircle, Play, TrendingDown } from 'lucide-react';
import {
  CartesianGrid,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { bondxApi } from '../api/bondxApi';
import type {
  ElasticityOutput,
  MarketValuationOutput,
  PriceType,
  YieldSourceMode,
} from '../types/bondx';
import {
  ErrorBanner,
  LoadingIndicator,
  MetricRow,
  Panel,
} from '../components/UiPrimitives';
import {
  DEFAULT_MARKET_BOND,
  DEFAULT_MARKET_SNAPSHOT,
  PRICE_TYPES,
  YIELD_SOURCE_MODES,
  sanitizeBondSpec,
} from '../utils/defaults';
import { isValidDecimalInput, toChartNumber } from '../utils/precision';

export function MarketAnalysisPage() {
  const [spec, setSpec] = useState(DEFAULT_MARKET_BOND);
  const [settlementDate, setSettlementDate] = useState('2025-04-15');

  // Market data inputs (strings)
  const [snapshotId, setSnapshotId] = useState(DEFAULT_MARKET_SNAPSHOT.snapshotId);
  const [timestamp, setTimestamp] = useState(DEFAULT_MARKET_SNAPSHOT.timestamp);
  const [currency, setCurrency] = useState(DEFAULT_MARKET_SNAPSHOT.currency);
  const [dataSource, setDataSource] = useState(DEFAULT_MARKET_SNAPSHOT.dataSource);
  const [yieldSourceMode, setYieldSourceMode] = useState<YieldSourceMode>('DERIVED_FROM_RATE_AND_SPREADS');
  const [marketYield, setMarketYield] = useState(DEFAULT_MARKET_SNAPSHOT.marketYield ?? '0.0700');
  const [referenceRate, setReferenceRate] = useState(DEFAULT_MARKET_SNAPSHOT.referenceRate ?? '0.055');
  const [creditSpread, setCreditSpread] = useState(DEFAULT_MARKET_SNAPSHOT.creditSpread ?? '0.0125');
  const [liquiditySpread, setLiquiditySpread] = useState(DEFAULT_MARKET_SNAPSHOT.liquiditySpread ?? '0.0025');
  const [marketPrice, setMarketPrice] = useState(DEFAULT_MARKET_SNAPSHOT.marketPrice ?? '98.40');
  const [marketPriceType, setMarketPriceType] = useState<PriceType>('CLEAN');

  // Elasticity inputs (strings)
  const [priceBasis, setPriceBasis] = useState<PriceType>('CLEAN');
  const [scenarioMode, setScenarioMode] = useState<'YIELD' | 'PRICE'>('YIELD');
  const [baselineYield, setBaselineYield] = useState('0.0700');
  const [scenarioYieldsCsv, setScenarioYieldsCsv] = useState('0.0600, 0.0650, 0.0700, 0.0750, 0.0800');
  const [baselinePrice, setBaselinePrice] = useState('98.40');
  const [scenarioPricesCsv, setScenarioPricesCsv] = useState('94.00, 96.00, 98.40, 101.00, 104.00');
  const [baselineDemand, setBaselineDemand] = useState('10000.00');
  const [elasticityCoefficient, setElasticityCoefficient] = useState('-1.35');

  const [loadingMkt, setLoadingMkt] = useState(false);
  const [mktError, setMktError] = useState<unknown>(null);
  const [mktResult, setMktResult] = useState<MarketValuationOutput | null>(null);

  const [loadingElast, setLoadingElast] = useState(false);
  const [elastError, setElastError] = useState<unknown>(null);
  const [elastResult, setElastResult] = useState<ElasticityOutput | null>(null);

  const runMarketValuation = async () => {
    setLoadingMkt(true);
    setMktError(null);
    const cleanSpec = sanitizeBondSpec(spec);

    try {
      const hasMarketPrice = Boolean(marketPrice.trim());
      const res = await bondxApi.evaluateMarketValuation({
        bondSpec: cleanSpec,
        settlementDate: settlementDate.trim(),
        yieldSourceMode,
        marketData: {
          snapshotId: snapshotId.trim(),
          timestamp: timestamp.trim(),
          bondId: cleanSpec.bondId,
          marketYield:
            yieldSourceMode === 'DIRECT_MARKET_YIELD' || marketYield.trim()
              ? marketYield.trim() || undefined
              : undefined,
          referenceRate: referenceRate.trim() || undefined,
          creditSpread: creditSpread.trim() || undefined,
          liquiditySpread: liquiditySpread.trim() || undefined,
          marketPrice: hasMarketPrice ? marketPrice.trim() : undefined,
          marketPriceType: hasMarketPrice ? marketPriceType : undefined,
          currency: currency.trim(),
          dataSource: dataSource.trim(),
        },
      });
      setMktResult(res);
    } catch (err) {
      setMktError(err);
    } finally {
      setLoadingMkt(false);
    }
  };

  const runElasticity = async () => {
    setElastError(null);
    const listStr = scenarioMode === 'YIELD' ? scenarioYieldsCsv : scenarioPricesCsv;
    const scenarios = listStr
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);

    if (scenarios.length === 0 || scenarios.some((s) => !isValidDecimalInput(s))) {
      setElastError(new Error('Scenario values must be a comma-separated list of valid decimals.'));
      return;
    }
    if (!isValidDecimalInput(baselineDemand) || !isValidDecimalInput(elasticityCoefficient)) {
      setElastError(new Error('Baseline demand and elasticity coefficient must be valid decimals.'));
      return;
    }

    setLoadingElast(true);
    const cleanSpec = sanitizeBondSpec(spec);
    try {
      const res = await bondxApi.evaluateElasticity({
        bondSpec: cleanSpec,
        settlementDate: settlementDate.trim(),
        elasticity:
          scenarioMode === 'YIELD'
            ? {
                priceBasis,
                baselineYield: baselineYield.trim(),
                baselineDemand: baselineDemand.trim(),
                elasticityCoefficient: elasticityCoefficient.trim(),
                scenarioYields: scenarios,
              }
            : {
                priceBasis,
                baselinePrice: baselinePrice.trim(),
                baselineDemand: baselineDemand.trim(),
                elasticityCoefficient: elasticityCoefficient.trim(),
                scenarioPrices: scenarios,
              },
      });
      setElastResult(res);
    } catch (err) {
      setElastError(err);
    } finally {
      setLoadingElast(false);
    }
  };

  const elasticityChartData =
    elastResult?.scenarios.map((s) => ({
      price: toChartNumber(s.scenarioPrice),
      demand: toChartNumber(s.estimatedDemand),
      revenue: toChartNumber(s.estimatedRevenue),
    })) ?? [];

  return (
    <div className="space-y-6">
      <Panel
        title="Market Data & Yield Valuation"
        subtitle="Delegates spread construction and clean/dirty comparison to POST /api/v1/bonds/market-valuation"
        action={
          <button
            type="button"
            disabled={loadingMkt}
            onClick={runMarketValuation}
            className="inline-flex items-center gap-1.5 rounded-lg bg-sky-500 px-3.5 py-1.5 text-xs font-semibold text-slate-950 hover:bg-sky-400 disabled:opacity-50"
          >
            <Play className="h-3.5 w-3.5" />
            Run Market Valuation
          </button>
        }
      >
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <Field label="Bond ID">
            <input
              type="text"
              value={spec.bondId}
              onChange={(e) => setSpec({ ...spec, bondId: e.target.value })}
              className={inputCls}
            />
          </Field>
          <Field label="Settlement Date">
            <input
              type="date"
              value={settlementDate}
              onChange={(e) => setSettlementDate(e.target.value)}
              className={inputCls}
            />
          </Field>
          <Field label="Yield Source Mode">
            <select
              value={yieldSourceMode}
              onChange={(e) => setYieldSourceMode(e.target.value as YieldSourceMode)}
              className={inputCls}
            >
              {YIELD_SOURCE_MODES.map((m) => (
                <option key={m.value} value={m.value}>
                  {m.label}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Snapshot ID">
            <input
              type="text"
              value={snapshotId}
              onChange={(e) => setSnapshotId(e.target.value)}
              className={inputCls}
            />
          </Field>

          <Field label="Reference Rate (decimal)">
            <input
              type="text"
              value={referenceRate}
              onChange={(e) => setReferenceRate(e.target.value)}
              className={`${inputCls} font-mono`}
            />
          </Field>
          <Field label="Credit Spread (decimal)">
            <input
              type="text"
              value={creditSpread}
              onChange={(e) => setCreditSpread(e.target.value)}
              className={`${inputCls} font-mono`}
            />
          </Field>
          <Field label="Liquidity Spread (optional)">
            <input
              type="text"
              value={liquiditySpread}
              onChange={(e) => setLiquiditySpread(e.target.value)}
              placeholder="leave blank if null"
              className={`${inputCls} font-mono`}
            />
          </Field>
          <Field label="Direct Market Yield">
            <input
              type="text"
              value={marketYield}
              onChange={(e) => setMarketYield(e.target.value)}
              className={`${inputCls} font-mono`}
            />
          </Field>

          <Field label="Observed Market Price (optional)">
            <input
              type="text"
              value={marketPrice}
              onChange={(e) => setMarketPrice(e.target.value)}
              className={`${inputCls} font-mono`}
            />
          </Field>
          <Field label="Observed Price Type">
            <select
              value={marketPriceType}
              onChange={(e) => setMarketPriceType(e.target.value as PriceType)}
              className={inputCls}
            >
              {PRICE_TYPES.map((p) => (
                <option key={p} value={p}>
                  {p}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Currency (ISO-4217)">
            <input
              type="text"
              value={currency}
              maxLength={3}
              onChange={(e) => setCurrency(e.target.value.toUpperCase())}
              className={`${inputCls} font-mono uppercase`}
            />
          </Field>
          <Field label="Data Source / Timestamp">
            <div className="grid grid-cols-2 gap-2">
              <input
                type="text"
                value={dataSource}
                onChange={(e) => setDataSource(e.target.value)}
                className={inputCls}
              />
              <input
                type="text"
                value={timestamp}
                onChange={(e) => setTimestamp(e.target.value)}
                className={`${inputCls} font-mono`}
              />
            </div>
          </Field>
        </div>

        <div className="mt-4 space-y-3">
          {loadingMkt && <LoadingIndicator label="Running market valuation..." />}
          <ErrorBanner error={mktError} />
          {mktResult && (
            <div className="grid grid-cols-1 gap-4 rounded-lg border border-slate-800 bg-[#0b0f17] p-4 sm:grid-cols-2">
              <div>
                <MetricRow label="Yield Source Mode" value={mktResult.yieldSourceMode} mono={false} />
                <MetricRow label="Valuation Yield" value={mktResult.valuationYield} />
                <MetricRow label="Spread over Reference" value={mktResult.marketYieldMinusReferenceRate} />
                <MetricRow label="Accrued Interest" value={mktResult.accruedInterest} />
              </div>
              <div>
                <MetricRow label="Theoretical Clean Price" value={mktResult.cleanPrice} />
                <MetricRow label="Theoretical Dirty Price" value={mktResult.dirtyPrice} />
                <MetricRow label="Supplied Market Price" value={mktResult.suppliedMarketPrice} />
                <MetricRow
                  label={`Model − Market (${mktResult.comparedPriceType ?? 'N/A'})`}
                  value={mktResult.theoreticalMinusMarketPrice}
                />
              </div>
            </div>
          )}
        </div>
      </Panel>

      <Panel
        title="Price Elasticity Scenario Analysis"
        subtitle="POST /api/v1/bonds/elasticity — Isoelastic demand model Q(P) = Q₀ · (P / P₀)^ε"
        action={
          <button
            type="button"
            disabled={loadingElast}
            onClick={runElasticity}
            className="inline-flex items-center gap-1.5 rounded-lg bg-amber-500 px-3.5 py-1.5 text-xs font-semibold text-slate-950 hover:bg-amber-400 disabled:opacity-50"
          >
            <TrendingDown className="h-3.5 w-3.5" />
            Evaluate Scenarios
          </button>
        }
      >
        <div className="mb-4 flex items-start gap-2.5 rounded-lg border border-amber-500/30 bg-amber-950/20 px-3.5 py-2.5 text-xs text-amber-200">
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-amber-400" />
          <span>
            <strong>Assumption-Based Scenario Model:</strong> Elasticity results project theoretical demand and notional revenue from the user-supplied elasticity coefficient (ε) and do not estimate empirical market demand.
          </span>
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <Field label="Scenario Input Mode">
            <select
              value={scenarioMode}
              onChange={(e) => setScenarioMode(e.target.value as 'YIELD' | 'PRICE')}
              className={inputCls}
            >
              <option value="YIELD">Yield Scenarios (via BondPricingEngine)</option>
              <option value="PRICE">Direct Price Scenarios</option>
            </select>
          </Field>
          <Field label="Price Basis">
            <select
              value={priceBasis}
              onChange={(e) => setPriceBasis(e.target.value as PriceType)}
              className={inputCls}
            >
              {PRICE_TYPES.map((p) => (
                <option key={p} value={p}>
                  {p}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Baseline Demand (Q₀)">
            <input
              type="text"
              value={baselineDemand}
              onChange={(e) => setBaselineDemand(e.target.value)}
              className={`${inputCls} font-mono`}
            />
          </Field>
          <Field label="Elasticity Coefficient (ε)">
            <input
              type="text"
              value={elasticityCoefficient}
              onChange={(e) => setElasticityCoefficient(e.target.value)}
              className={`${inputCls} font-mono`}
            />
          </Field>

          {scenarioMode === 'YIELD' ? (
            <>
              <Field label="Baseline Yield">
                <input
                  type="text"
                  value={baselineYield}
                  onChange={(e) => setBaselineYield(e.target.value)}
                  className={`${inputCls} font-mono`}
                />
              </Field>
              <div className="sm:col-span-3">
                <Field label="Scenario Yields (comma-separated decimals)">
                  <input
                    type="text"
                    value={scenarioYieldsCsv}
                    onChange={(e) => setScenarioYieldsCsv(e.target.value)}
                    className={`${inputCls} font-mono`}
                  />
                </Field>
              </div>
            </>
          ) : (
            <>
              <Field label="Baseline Price (P₀)">
                <input
                  type="text"
                  value={baselinePrice}
                  onChange={(e) => setBaselinePrice(e.target.value)}
                  className={`${inputCls} font-mono`}
                />
              </Field>
              <div className="sm:col-span-3">
                <Field label="Scenario Prices (comma-separated decimals)">
                  <input
                    type="text"
                    value={scenarioPricesCsv}
                    onChange={(e) => setScenarioPricesCsv(e.target.value)}
                    className={`${inputCls} font-mono`}
                  />
                </Field>
              </div>
            </>
          )}
        </div>

        <div className="mt-4 space-y-4">
          {loadingElast && <LoadingIndicator label="Evaluating elasticity scenarios..." />}
          <ErrorBanner error={elastError} />

          {elastResult && (
            <>
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-slate-800 bg-[#0b0f17] px-4 py-3 text-xs">
                <div className="flex flex-wrap items-center gap-3">
                  <span className="text-slate-400">Classification:</span>
                  <span className="rounded-full border border-amber-500/30 bg-amber-500/15 px-2.5 py-0.5 font-semibold text-amber-300">
                    {elastResult.demandClassification}
                  </span>
                  <span className="text-slate-400">
                    ε = <strong className="font-mono text-slate-100">{elastResult.elasticityCoefficient}</strong>
                  </span>
                  <span className="text-slate-400">
                    Basis: <strong className="text-slate-200">{elastResult.priceBasis}</strong>
                  </span>
                </div>
                <span className="text-[11px] text-slate-400">{elastResult.modelDisclaimer}</span>
              </div>

              <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead>
                      <tr className="border-b border-slate-800 text-slate-400">
                        <th className="py-2 pr-3">Price</th>
                        <th className="py-2 pr-3 text-right">% Price Δ</th>
                        <th className="py-2 pr-3 text-right">Demand</th>
                        <th className="py-2 pr-3 text-right">Est. Revenue</th>
                        <th className="py-2 text-right">% Rev Δ</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-800/60">
                      {elastResult.scenarios.map((s, idx) => (
                        <tr key={idx} className="hover:bg-slate-800/30">
                          <td className="py-2 pr-3 font-mono tabular-nums text-slate-100">{s.scenarioPrice}</td>
                          <td className="py-2 pr-3 text-right font-mono tabular-nums text-slate-300">
                            {s.percentagePriceChange}%
                          </td>
                          <td className="py-2 pr-3 text-right font-mono tabular-nums text-sky-300">
                            {s.estimatedDemand}
                          </td>
                          <td className="py-2 pr-3 text-right font-mono tabular-nums text-emerald-300">
                            {s.estimatedRevenue}
                          </td>
                          <td className="py-2 text-right font-mono tabular-nums text-slate-300">
                            {s.percentageRevenueChange}%
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>

                <div className="h-60 w-full">
                  <ResponsiveContainer width="100%" height="100%">
                    <LineChart data={elasticityChartData} margin={{ top: 8, right: 16, left: 0, bottom: 8 }}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#1f2937" />
                      <XAxis dataKey="price" tick={{ fill: '#94a3b8', fontSize: 11 }} />
                      <YAxis yAxisId="left" tick={{ fill: '#38bdf8', fontSize: 11 }} />
                      <YAxis yAxisId="right" orientation="right" tick={{ fill: '#10b981', fontSize: 11 }} />
                      <Tooltip
                        contentStyle={{
                          backgroundColor: '#0f172a',
                          borderColor: '#334155',
                          fontSize: '12px',
                        }}
                      />
                      <Line yAxisId="left" type="monotone" dataKey="demand" name="Est. Demand" stroke="#38bdf8" strokeWidth={2} />
                      <Line yAxisId="right" type="monotone" dataKey="revenue" name="Est. Revenue" stroke="#10b981" strokeWidth={2} />
                    </LineChart>
                  </ResponsiveContainer>
                </div>
              </div>
            </>
          )}
        </div>
      </Panel>
    </div>
  );
}

const inputCls =
  'w-full rounded-lg border border-slate-700 bg-[#0b0f17] px-3 py-1.5 text-xs text-slate-100 placeholder-slate-500 focus:border-sky-500 focus:outline-none';

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <label className="block space-y-1">
      <span className="block text-[11px] font-medium text-slate-400">{label}</span>
      {children}
    </label>
  );
}
