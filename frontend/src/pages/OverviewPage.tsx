import { AlertCircle, CheckCircle2, Coins, FileJson, Layers, Play, TrendingUp } from 'lucide-react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import type { BatchEvaluationRequest, BatchEvaluationResult } from '../types/bondx';
import {
  EmptyState,
  ErrorBanner,
  KpiCard,
  LoadingIndicator,
  Panel,
  StatusPill,
} from '../components/UiPrimitives';
import { computePortfolioSummary } from '../utils/portfolioSummary';
import {
  formatDecimalAsPercent,
  toChartNumber,
} from '../utils/precision';

export type NavTab = 'overview' | 'portfolio' | 'calculator' | 'market' | 'risk';

interface OverviewPageProps {
  portfolioResult: BatchEvaluationResult | null;
  portfolioRequest: BatchEvaluationRequest | null;
  loading: boolean;
  error: unknown;
  onEvaluateSample: () => void;
  onNavigate: (tab: NavTab) => void;
}

export function OverviewPage({
  portfolioResult,
  portfolioRequest,
  loading,
  error,
  onEvaluateSample,
  onNavigate,
}: OverviewPageProps) {
  if (!portfolioResult) {
    return (
      <div className="space-y-6">
        {loading && <LoadingIndicator />}
        <ErrorBanner error={error} />
        <EmptyState
          title="No Portfolio Evaluated Yet"
          description="Load and evaluate the synthetic sample portfolio (samples/portfolio.json) via POST /api/v1/portfolio/evaluate or upload a custom batch JSON on the Portfolio page."
          action={
            <div className="flex flex-wrap justify-center gap-3">
              <button
                type="button"
                onClick={onEvaluateSample}
                disabled={loading}
                className="inline-flex items-center gap-2 rounded-lg bg-sky-500 px-4 py-2 text-xs font-semibold text-slate-950 transition hover:bg-sky-400 disabled:opacity-50"
              >
                <Play className="h-3.5 w-3.5" />
                Load &amp; Evaluate Sample Portfolio
              </button>
              <button
                type="button"
                onClick={() => onNavigate('calculator')}
                className="inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-slate-800/80 px-4 py-2 text-xs font-semibold text-slate-200 transition hover:bg-slate-700"
              >
                Open Bond Calculator
              </button>
            </div>
          }
        />
      </div>
    );
  }

  const successRows = portfolioResult.results.filter((r) => r.status === 'SUCCESS');
  const summary = computePortfolioSummary(portfolioResult, portfolioRequest);

  const chartData = successRows.map((r) => ({
    bondId: r.bondId || `#${r.recordIndex}`,
    dirtyPrice: toChartNumber(r.pricing?.dirtyPrice ?? r.marketValuation?.dirtyPrice),
    modifiedDuration: toChartNumber(r.risk?.modifiedDuration),
  }));

  return (
    <div className="space-y-6">
      {loading && <LoadingIndicator />}
      <ErrorBanner error={error} />

      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2.5">
            <h1 className="text-lg font-semibold text-slate-100">
              Batch {portfolioResult.batchId || 'Portfolio Overview'}
            </h1>
            <StatusPill status={portfolioResult.status} />
          </div>
          <p className="mt-0.5 text-xs text-slate-400">
            Evaluated at {portfolioResult.evaluatedAt} · Schema v{portfolioResult.schemaVersion} ·{' '}
            {String(portfolioResult.executionTimeMillis)} ms backend execution
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={onEvaluateSample}
            disabled={loading}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-800 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-slate-700 disabled:opacity-50"
          >
            <Play className="h-3.5 w-3.5 text-sky-400" />
            Re-run Sample
          </button>
          <button
            type="button"
            onClick={() => onNavigate('portfolio')}
            className="inline-flex items-center gap-1.5 rounded-lg bg-sky-500 px-3 py-1.5 text-xs font-semibold text-slate-950 hover:bg-sky-400"
          >
            <FileJson className="h-3.5 w-3.5" />
            Manage Portfolio
          </button>
        </div>
      </div>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <KpiCard
          label="Total Bonds"
          value={String(summary.totalBonds)}
          hint="Submitted records (all currencies)"
          icon={<Layers className="h-4 w-4 text-sky-400" />}
        />
        <KpiCard
          label="Successful"
          value={String(summary.successfulBonds)}
          hint="Engine evaluated"
          tone="emerald"
          icon={<CheckCircle2 className="h-4 w-4 text-emerald-400" />}
        />
        <KpiCard
          label="Failed (Isolated)"
          value={String(summary.failedBonds)}
          hint="Invalid / domain errors"
          tone={summary.failedBonds > 0 ? 'rose' : 'default'}
          icon={<AlertCircle className="h-4 w-4 text-rose-400" />}
        />
        <KpiCard
          label="Average Yield (Simple Mean)"
          value={summary.averageYield ? formatDecimalAsPercent(summary.averageYield, 4) : '—'}
          hint={
            summary.averageYield
              ? `Raw: ${summary.averageYield} · ${summary.yieldMethodDescription}`
              : summary.yieldMethodDescription
          }
          tone="sky"
          icon={<TrendingUp className="h-4 w-4 text-sky-400" />}
        />
      </div>

      <Panel
        title="Dirty Value by Currency (No FX Conversion)"
        subtitle="Exact BigDecimal sums grouped strictly by bond currency — cross-currency monetary totals are never combined"
        action={<Coins className="h-4 w-4 text-amber-400" />}
      >
        {summary.currencyDirtyTotals.length === 0 ? (
          <p className="text-xs text-slate-400">No priced dirty values available in evaluated results.</p>
        ) : (
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {summary.currencyDirtyTotals.map((group) => (
              <div
                key={group.currency}
                className="rounded-lg border border-slate-800 bg-[#0b0f17] p-3.5"
              >
                <div className="flex items-center justify-between text-xs">
                  <span className="rounded bg-amber-500/15 px-2 py-0.5 font-mono font-semibold text-amber-300">
                    {group.currency}
                  </span>
                  <span className="text-slate-400">
                    {group.bondCount} {group.bondCount === 1 ? 'bond' : 'bonds'}
                  </span>
                </div>
                <div className="mt-2 font-mono text-lg font-semibold tabular-nums text-slate-100 break-all">
                  {group.dirtyTotal}
                </div>
              </div>
            ))}
          </div>
        )}
      </Panel>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
        <Panel
          title="Portfolio Risk Summary"
          subtitle="Unweighted means across risk-evaluated bonds (no cross-currency monetary sums)"
        >
          <div className="space-y-3 text-sm">
            <div className="flex justify-between border-b border-slate-800 pb-2">
              <span className="text-slate-400">Avg Macaulay Duration</span>
              <span className="font-mono font-semibold text-slate-100 tabular-nums">
                {summary.averageMacaulayDuration ? `${summary.averageMacaulayDuration} yrs` : '—'}
              </span>
            </div>
            <div className="flex justify-between border-b border-slate-800 pb-2">
              <span className="text-slate-400">Avg Modified Duration</span>
              <span className="font-mono font-semibold text-slate-100 tabular-nums">
                {summary.averageModifiedDuration ? `${summary.averageModifiedDuration} yrs` : '—'}
              </span>
            </div>
            <div className="flex justify-between border-b border-slate-800 pb-2">
              <span className="text-slate-400">Avg Convexity</span>
              <span className="font-mono font-semibold text-slate-100 tabular-nums">
                {summary.averageConvexity ? `${summary.averageConvexity} yrs²` : '—'}
              </span>
            </div>
            <div className="flex justify-between">
              <span className="text-slate-400">Risk-Evaluated Bonds</span>
              <span className="font-mono font-semibold text-emerald-300 tabular-nums">
                {summary.riskSampleCount}
              </span>
            </div>
          </div>
          <p className="mt-4 text-[11px] text-slate-500">
            Note: Durations and convexity are unitless/time-based unweighted means across {summary.riskSampleCount} evaluated bond(s); per-bond DV01 appears in the table below.
          </p>
        </Panel>

        <Panel
          title="Dirty Price & Modified Duration by Bond"
          subtitle="Visualized from live API results (chart values approximated to Number for plotting only)"
          className="lg:col-span-2"
        >
          <div className="h-64 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={chartData} margin={{ top: 8, right: 12, left: 0, bottom: 8 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#1f2937" />
                <XAxis dataKey="bondId" tick={{ fill: '#94a3b8', fontSize: 11 }} />
                <YAxis yAxisId="left" tick={{ fill: '#94a3b8', fontSize: 11 }} />
                <YAxis yAxisId="right" orientation="right" tick={{ fill: '#38bdf8', fontSize: 11 }} />
                <Tooltip
                  contentStyle={{
                    backgroundColor: '#0f172a',
                    borderColor: '#334155',
                    fontSize: '12px',
                  }}
                />
                <Bar yAxisId="left" dataKey="dirtyPrice" name="Dirty Price" fill="#38bdf8" radius={[4, 4, 0, 0]} />
                <Bar yAxisId="right" dataKey="modifiedDuration" name="Mod. Duration (yrs)" fill="#10b981" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Panel>
      </div>

      <Panel
        title="Recent Evaluation Results"
        subtitle="Exact decimal strings returned by BondX REST API"
        action={
          <button
            type="button"
            onClick={() => onNavigate('portfolio')}
            className="text-xs font-medium text-sky-400 hover:text-sky-300"
          >
            Inspect All Records →
          </button>
        }
      >
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead>
              <tr className="border-b border-slate-800 text-slate-400">
                <th className="py-2.5 pr-4">#</th>
                <th className="py-2.5 pr-4">Bond ID</th>
                <th className="py-2.5 pr-4">Status</th>
                <th className="py-2.5 pr-4 text-right">Clean Price</th>
                <th className="py-2.5 pr-4 text-right">Dirty Price</th>
                <th className="py-2.5 pr-4 text-right">Solved / Mkt Yield</th>
                <th className="py-2.5 pr-4 text-right">Mod Duration</th>
                <th className="py-2.5 text-right">DV01</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/60">
              {portfolioResult.results.map((row) => (
                <tr key={`${row.recordIndex}-${row.bondId}`} className="hover:bg-slate-800/30">
                  <td className="py-2.5 pr-4 font-mono text-slate-500">{String(row.recordIndex)}</td>
                  <td className="py-2.5 pr-4 font-medium text-slate-200">{row.bondId || '—'}</td>
                  <td className="py-2.5 pr-4">
                    <StatusPill status={row.status} />
                  </td>
                  <td className="py-2.5 pr-4 text-right font-mono tabular-nums text-slate-200">
                    {row.pricing?.cleanPrice ?? row.marketValuation?.cleanPrice ?? '—'}
                  </td>
                  <td className="py-2.5 pr-4 text-right font-mono tabular-nums text-slate-200">
                    {row.pricing?.dirtyPrice ?? row.marketValuation?.dirtyPrice ?? '—'}
                  </td>
                  <td className="py-2.5 pr-4 text-right font-mono tabular-nums text-sky-300">
                    {row.ytm?.solvedYield ?? row.marketValuation?.valuationYield ?? '—'}
                  </td>
                  <td className="py-2.5 pr-4 text-right font-mono tabular-nums text-slate-200">
                    {row.risk?.modifiedDuration ?? '—'}
                  </td>
                  <td className="py-2.5 text-right font-mono tabular-nums text-emerald-300">
                    {row.risk?.dv01 ?? row.error?.code ?? '—'}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Panel>
    </div>
  );
}
