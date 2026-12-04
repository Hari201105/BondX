import { useMemo, useRef, useState } from 'react';
import {
  ArrowUpDown,
  Download,
  FileUp,
  Play,
  Search,
  Sparkles,
} from 'lucide-react';
import type { BatchEvaluationResult, BondEvaluationResult } from '../types/bondx';
import {
  EmptyState,
  ErrorBanner,
  LoadingIndicator,
  MetricRow,
  Panel,
  StatusPill,
} from '../components/UiPrimitives';
import { toChartNumber } from '../utils/precision';

interface PortfolioPageProps {
  rawInputJson: string;
  portfolioResult: BatchEvaluationResult | null;
  rawResultJson: string | null;
  parallel: boolean;
  loading: boolean;
  error: unknown;
  onParallelChange: (val: boolean) => void;
  onLoadSample: () => void;
  onEvaluateRaw: (rawJson: string, parallelMode: boolean) => void;
  onRawInputChange: (rawJson: string) => void;
}

type SortKey = 'recordIndex' | 'bondId' | 'status' | 'cleanPrice' | 'dirtyPrice' | 'dv01';

export function PortfolioPage({
  rawInputJson,
  portfolioResult,
  rawResultJson,
  parallel,
  loading,
  error,
  onParallelChange,
  onLoadSample,
  onEvaluateRaw,
  onRawInputChange,
}: PortfolioPageProps) {
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'SUCCESS' | 'FAILED'>('ALL');
  const [sortKey, setSortKey] = useState<SortKey>('recordIndex');
  const [sortAsc, setSortAsc] = useState(true);
  const [selectedRecord, setSelectedRecord] = useState<BondEvaluationResult | null>(null);
  const [fileName, setFileName] = useState<string>('samples/portfolio.json');

  const handleFileUpload = (file: File | undefined) => {
    if (!file) return;
    setFileName(file.name);
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        onRawInputChange(reader.result);
        onEvaluateRaw(reader.result, parallel);
      }
    };
    reader.readAsText(file);
  };

  const handleExport = () => {
    if (!rawResultJson) return;
    const blob = new Blob([rawResultJson], { type: 'application/json;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${portfolioResult?.batchId || 'bondx-results'}.json`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const filteredAndSorted = useMemo(() => {
    if (!portfolioResult) return [];
    const q = search.trim().toLowerCase();
    const list = portfolioResult.results.filter((r) => {
      if (statusFilter !== 'ALL' && r.status !== statusFilter) return false;
      if (!q) return true;
      return (
        (r.bondId ?? '').toLowerCase().includes(q) ||
        (r.error?.code ?? '').toLowerCase().includes(q) ||
        (r.error?.message ?? '').toLowerCase().includes(q)
      );
    });
    return [...list].sort((a, b) => {
      let cmp = 0;
      switch (sortKey) {
        case 'recordIndex':
          cmp = Number(a.recordIndex) - Number(b.recordIndex);
          break;
        case 'bondId':
          cmp = (a.bondId ?? '').localeCompare(b.bondId ?? '');
          break;
        case 'status':
          cmp = a.status.localeCompare(b.status);
          break;
        case 'cleanPrice':
          cmp =
            toChartNumber(a.pricing?.cleanPrice ?? a.marketValuation?.cleanPrice) -
            toChartNumber(b.pricing?.cleanPrice ?? b.marketValuation?.cleanPrice);
          break;
        case 'dirtyPrice':
          cmp =
            toChartNumber(a.pricing?.dirtyPrice ?? a.marketValuation?.dirtyPrice) -
            toChartNumber(b.pricing?.dirtyPrice ?? b.marketValuation?.dirtyPrice);
          break;
        case 'dv01':
          cmp = toChartNumber(a.risk?.dv01) - toChartNumber(b.risk?.dv01);
          break;
      }
      return sortAsc ? cmp : -cmp;
    });
  }, [portfolioResult, search, statusFilter, sortKey, sortAsc]);

  const toggleSort = (key: SortKey) => {
    if (sortKey === key) {
      setSortAsc(!sortAsc);
    } else {
      setSortKey(key);
      setSortAsc(true);
    }
  };

  return (
    <div className="space-y-6">
      <Panel
        title="Batch Portfolio Evaluation"
        subtitle="Uploads raw JSON via lossless-json directly to POST /api/v1/portfolio/evaluate"
        action={
          <div className="flex flex-wrap items-center gap-2">
            <input
              ref={fileInputRef}
              type="file"
              accept=".json,application/json"
              className="hidden"
              onChange={(e) => handleFileUpload(e.target.files?.[0])}
            />
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-800 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-slate-700"
            >
              <FileUp className="h-3.5 w-3.5 text-sky-400" />
              Upload JSON
            </button>
            <button
              type="button"
              onClick={() => {
                setFileName('samples/portfolio.json');
                onLoadSample();
              }}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-800 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-slate-700"
            >
              <Sparkles className="h-3.5 w-3.5 text-amber-400" />
              Load Sample Portfolio
            </button>
            <button
              type="button"
              onClick={handleExport}
              disabled={!rawResultJson}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-800 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-slate-700 disabled:opacity-40"
            >
              <Download className="h-3.5 w-3.5 text-emerald-400" />
              Export Results JSON
            </button>
          </div>
        }
      >
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-4 text-xs text-slate-300">
            <span className="rounded bg-slate-800 px-2 py-1 font-mono text-slate-300">
              Source: {fileName}
            </span>
            <label className="inline-flex cursor-pointer items-center gap-2">
              <input
                type="checkbox"
                checked={parallel}
                onChange={(e) => onParallelChange(e.target.checked)}
                className="h-4 w-4 rounded border-slate-600 bg-slate-800 text-sky-500"
              />
              <span>Ordered Parallel Execution (`--parallel true`)</span>
            </label>
          </div>
          <button
            type="button"
            onClick={() => onEvaluateRaw(rawInputJson, parallel)}
            disabled={loading || !rawInputJson.trim()}
            className="inline-flex items-center gap-2 rounded-lg bg-sky-500 px-4 py-2 text-xs font-semibold text-slate-950 transition hover:bg-sky-400 disabled:opacity-50"
          >
            <Play className="h-3.5 w-3.5" />
            Evaluate Portfolio
          </button>
        </div>

        <details className="mt-4 rounded-lg border border-slate-800 bg-slate-950/60 p-3">
          <summary className="cursor-pointer text-xs font-medium text-slate-400 hover:text-slate-200">
            Inspect / Edit Raw Portfolio JSON Payload (lossless decimal strings)
          </summary>
          <textarea
            value={rawInputJson}
            onChange={(e) => onRawInputChange(e.target.value)}
            rows={10}
            spellCheck={false}
            className="mt-3 w-full rounded-lg border border-slate-800 bg-[#0b0f17] p-3 font-mono text-xs text-slate-200 focus:border-sky-500 focus:outline-none"
          />
        </details>
      </Panel>

      {loading && <LoadingIndicator label="Running batch evaluation on BondX engine..." />}
      <ErrorBanner error={error} />

      {!portfolioResult && !loading && (
        <EmptyState
          title="Ready to Evaluate a Bond Portfolio"
          description="Upload a BatchEvaluationRequest JSON file or click Load Sample Portfolio & Evaluate Portfolio."
        />
      )}

      {portfolioResult && (
        <div className="grid grid-cols-1 gap-6 xl:grid-cols-3">
          <Panel
            title={`Results (${filteredAndSorted.length} of ${portfolioResult.results.length})`}
            subtitle={`Status: ${portfolioResult.status} · Time: ${String(portfolioResult.executionTimeMillis)} ms${
              portfolioResult.duplicateBondIds.length > 0
                ? ` · Duplicate IDs: ${portfolioResult.duplicateBondIds.join(', ')}`
                : ''
            }`}
            className="xl:col-span-2"
            action={
              <div className="flex flex-wrap items-center gap-2">
                <div className="relative">
                  <Search className="pointer-events-none absolute left-2.5 top-2 h-3.5 w-3.5 text-slate-500" />
                  <input
                    type="text"
                    placeholder="Filter bondId or error..."
                    value={search}
                    onChange={(e) => setSearch(e.target.value)}
                    className="rounded-lg border border-slate-700 bg-slate-900 py-1.5 pl-8 pr-3 text-xs text-slate-200 placeholder-slate-500 focus:border-sky-500 focus:outline-none"
                  />
                </div>
                <select
                  value={statusFilter}
                  onChange={(e) => setStatusFilter(e.target.value as 'ALL' | 'SUCCESS' | 'FAILED')}
                  className="rounded-lg border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs text-slate-200"
                >
                  <option value="ALL">All Statuses</option>
                  <option value="SUCCESS">SUCCESS Only</option>
                  <option value="FAILED">FAILED Only</option>
                </select>
              </div>
            }
          >
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead>
                  <tr className="border-b border-slate-800 text-slate-400">
                    {(
                      [
                        ['recordIndex', '#'],
                        ['bondId', 'Bond ID'],
                        ['status', 'Status'],
                        ['cleanPrice', 'Clean Price'],
                        ['dirtyPrice', 'Dirty Price'],
                        ['dv01', 'DV01'],
                      ] as Array<[SortKey, string]>
                    ).map(([key, label]) => (
                      <th key={key} className="py-2 pr-3">
                        <button
                          type="button"
                          onClick={() => toggleSort(key)}
                          className="inline-flex items-center gap-1 hover:text-slate-200"
                        >
                          {label}
                          <ArrowUpDown className="h-3 w-3 opacity-60" />
                        </button>
                      </th>
                    ))}
                    <th className="py-2">YTM / Error</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60">
                  {filteredAndSorted.map((row) => {
                    const active = selectedRecord?.recordIndex === row.recordIndex;
                    return (
                      <tr
                        key={`${row.recordIndex}-${row.bondId}`}
                        onClick={() => setSelectedRecord(row)}
                        className={`cursor-pointer transition ${
                          active ? 'bg-sky-500/10' : 'hover:bg-slate-800/40'
                        }`}
                      >
                        <td className="py-2.5 pr-3 font-mono text-slate-500">{String(row.recordIndex)}</td>
                        <td className="py-2.5 pr-3 font-medium text-slate-100">{row.bondId || '—'}</td>
                        <td className="py-2.5 pr-3">
                          <StatusPill status={row.status} />
                        </td>
                        <td className="py-2.5 pr-3 font-mono tabular-nums text-slate-200">
                          {row.pricing?.cleanPrice ?? row.marketValuation?.cleanPrice ?? '—'}
                        </td>
                        <td className="py-2.5 pr-3 font-mono tabular-nums text-slate-200">
                          {row.pricing?.dirtyPrice ?? row.marketValuation?.dirtyPrice ?? '—'}
                        </td>
                        <td className="py-2.5 pr-3 font-mono tabular-nums text-emerald-300">
                          {row.risk?.dv01 ?? '—'}
                        </td>
                        <td className="py-2.5 font-mono text-slate-300">
                          {row.ytm?.solvedYield
                            ? `YTM ${row.ytm.solvedYield}`
                            : row.error
                              ? `${row.error.code}`
                              : '—'}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </Panel>

          <Panel
            title={selectedRecord ? `Record #${selectedRecord.recordIndex} Details` : 'Record Inspector'}
            subtitle="Click any row to inspect full DECIMAL128 output or isolated validation error"
          >
            {!selectedRecord ? (
              <p className="text-xs text-slate-400">
                Select a bond row from the table to inspect pricing, YTM convergence, analytical risk, market valuation, elasticity scenarios, or validation errors.
              </p>
            ) : (
              <div className="space-y-4">
                <div className="flex items-center justify-between">
                  <span className="font-mono text-sm font-semibold text-slate-100">
                    {selectedRecord.bondId || 'Unnamed Record'}
                  </span>
                  <StatusPill status={selectedRecord.status} />
                </div>

                {selectedRecord.error && (
                  <div className="rounded-lg border border-rose-500/40 bg-rose-950/30 p-3 text-xs text-rose-200">
                    <div className="font-mono font-semibold text-rose-300">
                      {selectedRecord.error.code}
                    </div>
                    <div className="mt-1">{selectedRecord.error.message}</div>
                  </div>
                )}

                {selectedRecord.pricing && (
                  <div>
                    <h4 className="mb-1 text-[11px] font-semibold uppercase tracking-wider text-sky-400">
                      Pricing
                    </h4>
                    <MetricRow label="Clean Price" value={selectedRecord.pricing.cleanPrice} />
                    <MetricRow label="Dirty Price" value={selectedRecord.pricing.dirtyPrice} />
                    <MetricRow label="Accrued Interest" value={selectedRecord.pricing.accruedInterest} />
                    <MetricRow label="Currency" value={selectedRecord.pricing.currency ?? '—'} />
                    <MetricRow label="Price Type" value={selectedRecord.pricing.priceType} />
                  </div>
                )}

                {selectedRecord.ytm && (
                  <div>
                    <h4 className="mb-1 text-[11px] font-semibold uppercase tracking-wider text-sky-400">
                      Yield to Maturity
                    </h4>
                    <MetricRow label="Solved Yield" value={selectedRecord.ytm.solvedYield} />
                    <MetricRow label="Converged" value={String(selectedRecord.ytm.converged)} />
                    <MetricRow label="Iterations" value={String(selectedRecord.ytm.iterations)} />
                    <MetricRow label="Repricing Error" value={selectedRecord.ytm.repricingError} />
                  </div>
                )}

                {selectedRecord.risk && (
                  <div>
                    <h4 className="mb-1 text-[11px] font-semibold uppercase tracking-wider text-sky-400">
                      Risk Metrics
                    </h4>
                    <MetricRow label="Macaulay Duration (yrs)" value={selectedRecord.risk.macaulayDuration} />
                    <MetricRow label="Modified Duration (yrs)" value={selectedRecord.risk.modifiedDuration} />
                    <MetricRow label="DV01 (+1 bp)" value={selectedRecord.risk.dv01} />
                    <MetricRow label="Convexity (yrs²)" value={selectedRecord.risk.convexity} />
                  </div>
                )}

                {selectedRecord.marketValuation && (
                  <div>
                    <h4 className="mb-1 text-[11px] font-semibold uppercase tracking-wider text-sky-400">
                      Market Valuation
                    </h4>
                    <MetricRow label="Mode" value={selectedRecord.marketValuation.yieldSourceMode} />
                    <MetricRow label="Valuation Yield" value={selectedRecord.marketValuation.valuationYield} />
                    <MetricRow label="Clean Price" value={selectedRecord.marketValuation.cleanPrice} />
                    <MetricRow label="Dirty Price" value={selectedRecord.marketValuation.dirtyPrice} />
                    <MetricRow
                      label="Model − Market Price"
                      value={selectedRecord.marketValuation.theoreticalMinusMarketPrice}
                    />
                  </div>
                )}

                {selectedRecord.elasticity && (
                  <div>
                    <h4 className="mb-1 text-[11px] font-semibold uppercase tracking-wider text-amber-400">
                      Elasticity Scenario (Assumption-Driven)
                    </h4>
                    <MetricRow
                      label="Classification"
                      value={selectedRecord.elasticity.demandClassification}
                    />
                    <MetricRow
                      label="Elasticity Coeff"
                      value={selectedRecord.elasticity.elasticityCoefficient}
                    />
                    <MetricRow
                      label="Scenarios Evaluated"
                      value={String(selectedRecord.elasticity.scenarios.length)}
                    />
                  </div>
                )}
              </div>
            )}
          </Panel>
        </div>
      )}
    </div>
  );
}
