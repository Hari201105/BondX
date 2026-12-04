import { useCallback, useEffect, useState } from 'react';
import {
  Activity,
  BarChart3,
  Calculator,
  FileSpreadsheet,
  LayoutDashboard,
  Menu,
  RefreshCw,
  ShieldCheck,
  TrendingUp,
  X,
} from 'lucide-react';
import { API_BASE_URL, bondxApi } from './api/bondxApi';
import { BondCalculatorPage } from './pages/BondCalculatorPage';
import { MarketAnalysisPage } from './pages/MarketAnalysisPage';
import { type NavTab, OverviewPage } from './pages/OverviewPage';
import { PortfolioPage } from './pages/PortfolioPage';
import { RiskAnalyticsPage } from './pages/RiskAnalyticsPage';
import type {
  BatchEvaluationRequest,
  BatchEvaluationResult,
  BondEvaluationResult,
  BondSpec,
} from './types/bondx';
import { samplePortfolioRaw } from './utils/defaults';
import { parseLossless } from './utils/precision';

const NAV_ITEMS: Array<{ id: NavTab; label: string; icon: typeof LayoutDashboard }> = [
  { id: 'overview', label: 'Overview', icon: LayoutDashboard },
  { id: 'portfolio', label: 'Portfolio', icon: FileSpreadsheet },
  { id: 'calculator', label: 'Bond Calculator', icon: Calculator },
  { id: 'market', label: 'Market Analysis', icon: TrendingUp },
  { id: 'risk', label: 'Risk Analytics', icon: BarChart3 },
];

export function App() {
  const [activeTab, setActiveTab] = useState<NavTab>('overview');
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  // Backend connectivity state
  const [healthStatus, setHealthStatus] = useState<'checking' | 'up' | 'down'>('checking');

  // Shared portfolio evaluation state across Overview, Portfolio, and Risk pages
  const [rawInputJson, setRawInputJson] = useState<string>(samplePortfolioRaw);
  const [parallel, setParallel] = useState<boolean>(false);
  const [portfolioRequest, setPortfolioRequest] = useState<BatchEvaluationRequest | null>(null);
  const [portfolioResult, setPortfolioResult] = useState<BatchEvaluationResult | null>(null);
  const [rawResultJson, setRawResultJson] = useState<string | null>(null);
  const [portfolioLoading, setPortfolioLoading] = useState(false);
  const [portfolioError, setPortfolioError] = useState<unknown>(null);

  // Latest single-bond calculator context for Risk Analytics page
  const [calcContext, setCalcContext] = useState<{
    spec: BondSpec;
    settlementDate: string;
    yieldStr: string;
    result: BondEvaluationResult;
  } | null>(null);

  const checkHealth = useCallback(async () => {
    setHealthStatus('checking');
    try {
      const res = await bondxApi.getHealth();
      setHealthStatus(res.status === 'UP' ? 'up' : 'down');
    } catch {
      setHealthStatus('down');
    }
  }, []);

  useEffect(() => {
    void checkHealth();
  }, [checkHealth]);

  const evaluateRawPortfolio = useCallback(
    async (rawJson: string, parallelMode: boolean) => {
      setPortfolioLoading(true);
      setPortfolioError(null);
      try {
        const parsedReq = parseLossless<BatchEvaluationRequest>(rawJson);
        setPortfolioRequest(parsedReq);
        const { result, rawJson: apiRaw } = await bondxApi.evaluatePortfolioRaw(rawJson, parallelMode);
        setPortfolioResult(result);
        setRawResultJson(apiRaw);
      } catch (err) {
        setPortfolioError(err);
      } finally {
        setPortfolioLoading(false);
      }
    },
    []
  );

  const handleLoadAndEvaluateSample = useCallback(() => {
    setRawInputJson(samplePortfolioRaw);
    void evaluateRawPortfolio(samplePortfolioRaw, parallel);
  }, [evaluateRawPortfolio, parallel]);

  const selectTab = (tab: NavTab) => {
    setActiveTab(tab);
    setMobileMenuOpen(false);
  };

  return (
    <div className="min-h-screen bg-[#0b0f17] text-slate-100 lg:flex">
      {/* Desktop & Mobile Sidebar */}
      <aside
        className={`${
          mobileMenuOpen ? 'fixed inset-0 z-40 flex' : 'hidden'
        } lg:sticky lg:top-0 lg:flex lg:h-screen lg:w-64 lg:shrink-0 lg:flex-col`}
      >
        <div className="flex h-full w-64 flex-col border-r border-slate-800 bg-[#0d1320]">
          <div className="flex items-center justify-between border-b border-slate-800 px-5 py-4">
            <div className="flex items-center gap-2.5">
              <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-sky-500/15 text-sky-400">
                <Activity className="h-4 w-4" />
              </div>
              <div>
                <div className="text-sm font-bold tracking-tight text-white">BondX</div>
                <div className="text-[10px] font-medium uppercase tracking-wider text-slate-400">
                  Fixed Income Engine
                </div>
              </div>
            </div>
            <button
              type="button"
              onClick={() => setMobileMenuOpen(false)}
              className="rounded p-1 text-slate-400 hover:bg-slate-800 lg:hidden"
            >
              <X className="h-4 w-4" />
            </button>
          </div>

          <nav className="flex-1 space-y-1 p-3">
            {NAV_ITEMS.map((item) => {
              const Icon = item.icon;
              const active = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => selectTab(item.id)}
                  className={`flex w-full items-center gap-3 rounded-lg px-3 py-2.5 text-left text-xs font-medium transition ${
                    active
                      ? 'bg-sky-500/15 text-sky-300 ring-1 ring-sky-500/30'
                      : 'text-slate-400 hover:bg-slate-800/60 hover:text-slate-200'
                  }`}
                >
                  <Icon className="h-4 w-4 shrink-0" />
                  <span>{item.label}</span>
                </button>
              );
            })}
          </nav>

          <div className="space-y-3 border-t border-slate-800 p-4 text-[11px]">
            <div className="flex items-center gap-2 text-emerald-300">
              <ShieldCheck className="h-3.5 w-3.5 shrink-0" />
              <span>DECIMAL128 + lossless-json</span>
            </div>
            <div className="rounded-lg border border-slate-800 bg-[#0b0f17] p-2.5">
              <div className="flex items-center justify-between">
                <span className="text-slate-400">Backend API</span>
                <button
                  type="button"
                  onClick={() => void checkHealth()}
                  className="text-slate-400 hover:text-slate-200"
                  title="Check GET /api/v1/health"
                >
                  <RefreshCw className={`h-3 w-3 ${healthStatus === 'checking' ? 'animate-spin' : ''}`} />
                </button>
              </div>
              <div className="mt-1 flex items-center gap-1.5">
                <span
                  className={`h-2 w-2 rounded-full ${
                    healthStatus === 'up'
                      ? 'bg-emerald-400'
                      : healthStatus === 'down'
                        ? 'bg-rose-400'
                        : 'bg-amber-400'
                  }`}
                />
                <span className="font-medium text-slate-200">
                  {healthStatus === 'up'
                    ? 'Connected'
                    : healthStatus === 'down'
                      ? 'Disconnected'
                      : 'Checking...'}
                </span>
              </div>
              <div className="mt-1 truncate font-mono text-[10px] text-slate-500" title={API_BASE_URL}>
                {API_BASE_URL}
              </div>
            </div>
          </div>
        </div>
        {mobileMenuOpen && (
          <div
            className="flex-1 bg-black/60 lg:hidden"
            onClick={() => setMobileMenuOpen(false)}
          />
        )}
      </aside>

      {/* Main Content */}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 flex items-center justify-between border-b border-slate-800 bg-[#0b0f17]/90 px-4 py-3 backdrop-blur sm:px-6">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              className="rounded-lg border border-slate-800 bg-slate-900 p-1.5 text-slate-300 lg:hidden"
              aria-label="Open navigation"
            >
              <Menu className="h-4 w-4" />
            </button>
            <div>
              <h2 className="text-sm font-semibold text-slate-100">
                {NAV_ITEMS.find((n) => n.id === activeTab)?.label}
              </h2>
              <p className="hidden text-[11px] text-slate-400 sm:block">
                Stateless Spring Boot REST interface · Exact BigDecimal valuation &amp; risk analytics
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2 text-[11px] text-slate-400">
            <span className="hidden rounded-md border border-slate-800 bg-[#111827] px-2.5 py-1 font-mono sm:inline">
              API: {healthStatus === 'up' ? 'UP' : healthStatus === 'down' ? 'OFFLINE' : '...'}
            </span>
          </div>
        </header>

        <main className="mx-auto w-full max-w-7xl flex-1 p-4 sm:p-6">
          {activeTab === 'overview' && (
            <OverviewPage
              portfolioResult={portfolioResult}
              portfolioRequest={portfolioRequest}
              loading={portfolioLoading}
              error={portfolioError}
              onEvaluateSample={handleLoadAndEvaluateSample}
              onNavigate={selectTab}
            />
          )}

          {activeTab === 'portfolio' && (
            <PortfolioPage
              rawInputJson={rawInputJson}
              portfolioResult={portfolioResult}
              rawResultJson={rawResultJson}
              parallel={parallel}
              loading={portfolioLoading}
              error={portfolioError}
              onParallelChange={setParallel}
              onLoadSample={handleLoadAndEvaluateSample}
              onEvaluateRaw={(raw, par) => void evaluateRawPortfolio(raw, par)}
              onRawInputChange={setRawInputJson}
            />
          )}

          {activeTab === 'calculator' && (
            <BondCalculatorPage
              onCalculated={(spec, settlementDate, yieldStr, result) =>
                setCalcContext({ spec, settlementDate, yieldStr, result })
              }
            />
          )}

          {activeTab === 'market' && <MarketAnalysisPage />}

          {activeTab === 'risk' && (
            <RiskAnalyticsPage
              portfolioResult={portfolioResult}
              activeCalculatorContext={calcContext}
            />
          )}
        </main>
      </div>
    </div>
  );
}

export default App;
