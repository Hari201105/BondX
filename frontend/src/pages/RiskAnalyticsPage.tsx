import { useEffect, useState } from 'react';
import { Activity, Play } from 'lucide-react';
import {
  Bar,
  BarChart,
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
  BatchEvaluationResult,
  BondEvaluationResult,
  BondSpec,
  RiskOutput,
} from '../types/bondx';
import {
  EmptyState,
  ErrorBanner,
  KpiCard,
  LoadingIndicator,
  Panel,
} from '../components/UiPrimitives';
import { DEFAULT_CALCULATOR_BOND, sanitizeBondSpec } from '../utils/defaults';
import { formatDecimalAsPercent, isValidDecimalInput, toChartNumber } from '../utils/precision';

interface RiskAnalyticsPageProps {
  portfolioResult: BatchEvaluationResult | null;
  activeCalculatorContext: {
    spec: BondSpec;
    settlementDate: string;
    yieldStr: string;
    result: BondEvaluationResult;
  } | null;
}

interface CurvePoint {
  yieldLabel: string;
  yieldDecimal: string;
  cleanPrice: number;
  dirtyPrice: number;
  modifiedDuration: number;
  cleanPriceExact: string;
  dirtyPriceExact: string;
  dv01Exact: string;
}

const SHOCK_STEPS_BPS = [-200, -150, -100, -50, 0, 50, 100, 150, 200];

/**
 * Exact BigInt shift of baseYield + (bps / 10000) as a decimal string so yield shocks
 * sent to BondX backend never introduce JavaScript floating-point noise.
 */
function addBasisPointsExact(baseYield: string, bps: number): string {
  const s = baseYield.trim();
  const neg = s.startsWith('-');
  const [intPart, fracPart = ''] = s.replace(/^[+-]/, '').split('.');
  const scale = Math.max(fracPart.length, 4);
  const scaledBase = BigInt(intPart + fracPart.padEnd(scale, '0'));
  const signedBase = neg ? -scaledBase : scaledBase;
  const scaledShock = BigInt(bps) * 10n ** BigInt(scale - 4);
  let sum = signedBase + scaledShock;
  const outNeg = sum < 0n;
  if (outNeg) sum = -sum;
  const str = sum.toString().padStart(scale + 1, '0');
  const split = str.length - scale;
  return `${outNeg && sum !== 0n ? '-' : ''}${str.slice(0, split)}.${str.slice(split)}`;
}

export function RiskAnalyticsPage({
  portfolioResult,
  activeCalculatorContext,
}: RiskAnalyticsPageProps) {
  const [bondSpec, setBondSpec] = useState<BondSpec>(
    activeCalculatorContext?.spec ?? DEFAULT_CALCULATOR_BOND
  );
  const [settlementDate, setSettlementDate] = useState(
    activeCalculatorContext?.settlementDate ?? '2025-07-15'
  );
  const [baseYield, setBaseYield] = useState(activeCalculatorContext?.yieldStr ?? '0.05');

  const [riskOutput, setRiskOutput] = useState<RiskOutput | null>(
    activeCalculatorContext?.result.risk ?? null
  );
  const [curvePoints, setCurvePoints] = useState<CurvePoint[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<unknown>(null);

  useEffect(() => {
    if (activeCalculatorContext) {
      setBondSpec(activeCalculatorContext.spec);
      setSettlementDate(activeCalculatorContext.settlementDate);
      setBaseYield(activeCalculatorContext.yieldStr);
      if (activeCalculatorContext.result.risk) {
        setRiskOutput(activeCalculatorContext.result.risk);
      }
    }
  }, [activeCalculatorContext]);

  const runSensitivityCurve = async () => {
    if (!isValidDecimalInput(baseYield)) {
      setError(new Error('Base yield must be a valid decimal string.'));
      return;
    }

    setLoading(true);
    setError(null);
    const cleanSpec = sanitizeBondSpec(bondSpec);

    try {
      const shockedYields = SHOCK_STEPS_BPS.map((bps) => addBasisPointsExact(baseYield, bps));
      const { result: batchRes } = await bondxApi.evaluatePortfolio(
        {
          schemaVersion: '1.0',
          batchId: 'UI-YIELD-CURVE-SENSITIVITY',
          synthetic: true,
          bonds: shockedYields.map((y, idx) => ({
            bondSpec: { ...cleanSpec, bondId: `${cleanSpec.bondId}_${SHOCK_STEPS_BPS[idx]}bp` },
            settlementDate: settlementDate.trim(),
            yield: y,
            calculations: ['PRICE', 'RISK'],
          })),
        },
        true
      );

      const validPoints: CurvePoint[] = [];
      batchRes.results.forEach((res, idx) => {
        if (res.status === 'SUCCESS' && res.pricing && res.risk) {
          const yDec = shockedYields[idx];
          if (SHOCK_STEPS_BPS[idx] === 0) {
            setRiskOutput(res.risk);
          }
          validPoints.push({
            yieldLabel: formatDecimalAsPercent(yDec, 2),
            yieldDecimal: yDec,
            cleanPrice: toChartNumber(res.pricing.cleanPrice),
            dirtyPrice: toChartNumber(res.pricing.dirtyPrice),
            modifiedDuration: toChartNumber(res.risk.modifiedDuration),
            cleanPriceExact: res.pricing.cleanPrice,
            dirtyPriceExact: res.pricing.dirtyPrice,
            dv01Exact: res.risk.dv01,
          });
        }
      });

      if (validPoints.length === 0) {
        const firstErr = batchRes.results.find((r) => r.error)?.error;
        throw new Error(firstErr ? `${firstErr.code}: ${firstErr.message}` : 'No valid yield curve points returned.');
      }
      setCurvePoints(validPoints);
    } catch (err) {
      setError(err);
    } finally {
      setLoading(false);
    }
  };

  const portfolioRiskComparison =
    portfolioResult?.results
      .filter((r) => r.status === 'SUCCESS' && r.risk)
      .map((r) => ({
        bondId: r.bondId || `#${r.recordIndex}`,
        macaulayDuration: toChartNumber(r.risk?.macaulayDuration),
        modifiedDuration: toChartNumber(r.risk?.modifiedDuration),
        dv01: toChartNumber(r.risk?.dv01),
        convexity: toChartNumber(r.risk?.convexity),
      })) ?? [];

  return (
    <div className="space-y-6">
      <Panel
        title="Analytical Risk & Live Price-Yield Sensitivity"
        subtitle="Computes full-revaluation yield shocks (-200 bps to +200 bps) via BondX DECIMAL128 engine"
        action={
          <div className="flex flex-wrap items-center gap-2">
            <input
              type="text"
              value={bondSpec.bondId}
              onChange={(e) => setBondSpec({ ...bondSpec, bondId: e.target.value })}
              className="w-36 rounded-lg border border-slate-700 bg-[#0b0f17] px-2.5 py-1.5 font-mono text-xs text-slate-100"
              aria-label="Bond ID"
            />
            <input
              type="date"
              value={settlementDate}
              onChange={(e) => setSettlementDate(e.target.value)}
              className="rounded-lg border border-slate-700 bg-[#0b0f17] px-2.5 py-1.5 text-xs text-slate-100"
              aria-label="Settlement Date"
            />
            <input
              type="text"
              value={baseYield}
              onChange={(e) => setBaseYield(e.target.value)}
              placeholder="Base Yield (0.05)"
              className="w-28 rounded-lg border border-slate-700 bg-[#0b0f17] px-2.5 py-1.5 font-mono text-xs text-slate-100"
              aria-label="Base Yield"
            />
            <button
              type="button"
              disabled={loading}
              onClick={runSensitivityCurve}
              className="inline-flex items-center gap-1.5 rounded-lg bg-sky-500 px-3.5 py-1.5 text-xs font-semibold text-slate-950 hover:bg-sky-400 disabled:opacity-50"
            >
              <Play className="h-3.5 w-3.5" />
              Run Sensitivity Curve
            </button>
          </div>
        }
      >
        {loading && <LoadingIndicator label="Computing full-revaluation yield shocks on backend..." />}
        <ErrorBanner error={error} />

        {riskOutput ? (
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <KpiCard
              label="Macaulay Duration"
              value={`${riskOutput.macaulayDuration} yrs`}
              hint="PV-weighted cash-flow horizon"
              tone="sky"
            />
            <KpiCard
              label="Modified Duration"
              value={`${riskOutput.modifiedDuration} yrs`}
              hint="D_Mac / (1 + y/f)"
              tone="emerald"
            />
            <KpiCard
              label="DV01 (+1 bp)"
              value={riskOutput.dv01}
              hint="Positive price loss estimate"
              tone="amber"
            />
            <KpiCard
              label="Convexity"
              value={`${riskOutput.convexity} yrs²`}
              hint="Second-order curvature"
            />
          </div>
        ) : (
          <EmptyState
            title="Click Run Sensitivity Curve"
            description="Queries the BondX backend across -200 bps to +200 bps around your base yield for live Duration, DV01, Convexity, and Price-vs-Yield visualization."
            action={<Activity className="h-5 w-5 text-sky-400" />}
          />
        )}
      </Panel>

      {curvePoints.length > 0 && (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
          <Panel
            title="Price–Yield Convexity Curve (Full Engine Revaluation)"
            subtitle="Plotted from actual backend cleanPrice & dirtyPrice outputs"
          >
            <div className="h-64 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <LineChart data={curvePoints} margin={{ top: 8, right: 16, left: 0, bottom: 8 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#1f2937" />
                  <XAxis dataKey="yieldLabel" tick={{ fill: '#94a3b8', fontSize: 11 }} />
                  <YAxis domain={['auto', 'auto']} tick={{ fill: '#94a3b8', fontSize: 11 }} />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: '#0f172a',
                      borderColor: '#334155',
                      fontSize: '12px',
                    }}
                  />
                  <Line type="monotone" dataKey="dirtyPrice" name="Dirty Price" stroke="#38bdf8" strokeWidth={2} />
                  <Line type="monotone" dataKey="cleanPrice" name="Clean Price" stroke="#10b981" strokeWidth={2} />
                </LineChart>
              </ResponsiveContainer>
            </div>
          </Panel>

          <Panel
            title="Shock Schedule Exact Values"
            subtitle="Exact decimal strings returned by POST /api/v1/portfolio/evaluate"
          >
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead>
                  <tr className="border-b border-slate-800 text-slate-400">
                    <th className="py-2 pr-3">Yield</th>
                    <th className="py-2 pr-3 text-right">Clean Price</th>
                    <th className="py-2 pr-3 text-right">Dirty Price</th>
                    <th className="py-2 text-right">DV01</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60">
                  {curvePoints.map((pt) => (
                    <tr key={pt.yieldDecimal} className="hover:bg-slate-800/30">
                      <td className="py-2 pr-3 font-mono text-sky-300">{pt.yieldDecimal}</td>
                      <td className="py-2 pr-3 text-right font-mono tabular-nums text-slate-200">
                        {pt.cleanPriceExact}
                      </td>
                      <td className="py-2 pr-3 text-right font-mono tabular-nums text-slate-200">
                        {pt.dirtyPriceExact}
                      </td>
                      <td className="py-2 text-right font-mono tabular-nums text-emerald-300">
                        {pt.dv01Exact}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Panel>
        </div>
      )}

      {portfolioRiskComparison.length > 0 && (
        <Panel
          title="Portfolio Risk Comparison (Live Evaluated Bonds)"
          subtitle="Comparing Macaulay Duration, Modified Duration, and Convexity across evaluated portfolio records"
        >
          <div className="h-72 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={portfolioRiskComparison} margin={{ top: 8, right: 16, left: 0, bottom: 8 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#1f2937" />
                <XAxis dataKey="bondId" tick={{ fill: '#94a3b8', fontSize: 11 }} />
                <YAxis tick={{ fill: '#94a3b8', fontSize: 11 }} />
                <Tooltip
                  contentStyle={{
                    backgroundColor: '#0f172a',
                    borderColor: '#334155',
                    fontSize: '12px',
                  }}
                />
                <Bar dataKey="macaulayDuration" name="Macaulay Duration (yrs)" fill="#38bdf8" radius={[4, 4, 0, 0]} />
                <Bar dataKey="modifiedDuration" name="Modified Duration (yrs)" fill="#10b981" radius={[4, 4, 0, 0]} />
                <Bar dataKey="convexity" name="Convexity (yrs²)" fill="#f59e0b" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Panel>
      )}
    </div>
  );
}
