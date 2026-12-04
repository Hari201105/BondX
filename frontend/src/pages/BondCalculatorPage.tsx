import { useState } from 'react';
import { Calculator, Play, RotateCcw } from 'lucide-react';
import { bondxApi } from '../api/bondxApi';
import type {
  BondEvaluationResult,
  BondSpec,
  CouponFrequency,
  DayCountConvention,
  PriceType,
} from '../types/bondx';
import {
  ErrorBanner,
  LoadingIndicator,
  MetricRow,
  Panel,
  StatusPill,
} from '../components/UiPrimitives';
import {
  COUPON_FREQUENCIES,
  DAY_COUNT_CONVENTIONS,
  DEFAULT_CALCULATOR_BOND,
  PRICE_TYPES,
  sanitizeBondSpec,
} from '../utils/defaults';
import { isValidDecimalInput } from '../utils/precision';

interface BondCalculatorPageProps {
  onCalculated?: (spec: BondSpec, settlementDate: string, yieldStr: string, result: BondEvaluationResult) => void;
}

export function BondCalculatorPage({ onCalculated }: BondCalculatorPageProps) {
  const [spec, setSpec] = useState<BondSpec>(DEFAULT_CALCULATOR_BOND);
  const [settlementDate, setSettlementDate] = useState('2025-07-15');
  const [currency, setCurrency] = useState('USD');
  const [yieldInput, setYieldInput] = useState('0.05');
  const [targetPrice, setTargetPrice] = useState('100.00');
  const [priceType, setPriceType] = useState<PriceType>('CLEAN');

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [result, setResult] = useState<BondEvaluationResult | null>(null);
  const [lastMode, setLastMode] = useState<string>('');

  const updateSpec = <K extends keyof BondSpec>(key: K, val: BondSpec[K]) => {
    setSpec((prev) => ({ ...prev, [key]: val }));
  };

  const applyPreset = (preset: 'par' | 'zero' | 'stub') => {
    setError(null);
    if (preset === 'par') {
      setSpec(DEFAULT_CALCULATOR_BOND);
      setSettlementDate('2025-07-15');
      setCurrency('USD');
      setYieldInput('0.05');
      setTargetPrice('100.00');
      setPriceType('CLEAN');
    } else if (preset === 'zero') {
      setSpec({
        bondId: 'SYN-ZERO-2029',
        faceValue: '1000.00',
        couponRate: '0',
        couponFrequency: 'ZERO_COUPON',
        dayCountConvention: 'ACT_365F',
        issueDate: '2025-01-15',
        datedDate: '2025-01-15',
        maturityDate: '2029-01-15',
        firstCouponDate: '',
        penultimateCouponDate: '',
        endOfMonth: false,
        zeroCouponCompoundingFrequency: 'SEMI_ANNUAL',
      });
      setSettlementDate('2025-04-15');
      setCurrency('USD');
      setYieldInput('0.055');
      setTargetPrice('815.625914');
      setPriceType('CLEAN');
    } else {
      setSpec({
        bondId: 'SYN-STUB-2027',
        faceValue: '100.00',
        couponRate: '0.06',
        couponFrequency: 'SEMI_ANNUAL',
        dayCountConvention: 'ACT_ACT_ICMA',
        issueDate: '2025-03-01',
        datedDate: '2025-03-01',
        maturityDate: '2027-07-15',
        firstCouponDate: '2025-07-15',
        penultimateCouponDate: '',
        endOfMonth: false,
        zeroCouponCompoundingFrequency: 'SEMI_ANNUAL',
      });
      setSettlementDate('2025-05-01');
      setCurrency('GBP');
      setYieldInput('0.051');
      setTargetPrice('101.50');
      setPriceType('CLEAN');
    }
  };

  const validateNumericInputs = (mode: 'all' | 'price' | 'ytm' | 'risk'): string | null => {
    if (!spec.bondId.trim()) return 'Bond ID is required.';
    if (!isValidDecimalInput(spec.faceValue)) return 'Face value must be a valid decimal string.';
    if (!isValidDecimalInput(spec.couponRate)) return 'Coupon rate must be a valid decimal string.';
    if (!settlementDate.trim()) return 'Settlement date is required.';
    if ((mode === 'all' || mode === 'price' || mode === 'risk') && !isValidDecimalInput(yieldInput)) {
      return 'Annual yield must be a valid decimal string (e.g., 0.05 for 5%).';
    }
    if ((mode === 'all' || mode === 'ytm') && !isValidDecimalInput(targetPrice)) {
      return 'Target price must be a valid decimal string.';
    }
    return null;
  };

  const runCalculation = async (mode: 'all' | 'price' | 'ytm' | 'risk') => {
    const clientErr = validateNumericInputs(mode);
    if (clientErr) {
      setError(new Error(clientErr));
      return;
    }

    setLoading(true);
    setError(null);
    const cleanSpec = sanitizeBondSpec(spec);

    try {
      if (mode === 'price') {
        const pricing = await bondxApi.priceBond({
          bondSpec: cleanSpec,
          currency: currency.trim() || undefined,
          settlementDate: settlementDate.trim(),
          yield: yieldInput.trim(),
          priceType,
        });
        const next: BondEvaluationResult = {
          recordIndex: 0,
          bondId: cleanSpec.bondId,
          status: 'SUCCESS',
          pricing,
        };
        setResult(next);
        setLastMode('POST /api/v1/bonds/price');
      } else if (mode === 'ytm') {
        const ytm = await bondxApi.solveYtm({
          bondSpec: cleanSpec,
          settlementDate: settlementDate.trim(),
          targetPrice: targetPrice.trim(),
          priceType,
        });
        const next: BondEvaluationResult = {
          recordIndex: 0,
          bondId: cleanSpec.bondId,
          status: 'SUCCESS',
          ytm,
        };
        setResult(next);
        setLastMode('POST /api/v1/bonds/ytm');
      } else if (mode === 'risk') {
        const risk = await bondxApi.calculateRisk({
          bondSpec: cleanSpec,
          settlementDate: settlementDate.trim(),
          yield: yieldInput.trim(),
        });
        const next: BondEvaluationResult = {
          recordIndex: 0,
          bondId: cleanSpec.bondId,
          status: 'SUCCESS',
          risk,
        };
        setResult(next);
        setLastMode('POST /api/v1/bonds/risk');
      } else {
        const { result: full } = await bondxApi.evaluateBond({
          bondSpec: cleanSpec,
          currency: currency.trim() || undefined,
          settlementDate: settlementDate.trim(),
          yield: yieldInput.trim(),
          targetPrice: targetPrice.trim(),
          priceType,
          calculations: ['PRICE', 'YTM', 'RISK'],
        });
        setResult(full);
        setLastMode('POST /api/v1/bonds/evaluate');
        onCalculated?.(cleanSpec, settlementDate.trim(), yieldInput.trim(), full);
      }
    } catch (err) {
      setError(err);
    } finally {
      setLoading(false);
    }
  };

  const isZeroCoupon = spec.couponFrequency === 'ZERO_COUPON';

  return (
    <div className="grid grid-cols-1 gap-6 xl:grid-cols-12">
      <Panel
        title="Bond Specification & Valuation Inputs"
        subtitle="All decimal inputs are preserved as exact strings and serialized via lossless-json"
        className="xl:col-span-7"
        action={
          <div className="flex flex-wrap gap-1.5">
            <button
              type="button"
              onClick={() => applyPreset('par')}
              className="rounded border border-slate-700 bg-slate-800 px-2.5 py-1 text-[11px] text-slate-300 hover:bg-slate-700"
            >
              Par Preset
            </button>
            <button
              type="button"
              onClick={() => applyPreset('zero')}
              className="rounded border border-slate-700 bg-slate-800 px-2.5 py-1 text-[11px] text-slate-300 hover:bg-slate-700"
            >
              Zero-Coupon
            </button>
            <button
              type="button"
              onClick={() => applyPreset('stub')}
              className="rounded border border-slate-700 bg-slate-800 px-2.5 py-1 text-[11px] text-slate-300 hover:bg-slate-700"
            >
              First Stub
            </button>
          </div>
        }
      >
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <Field label="Bond ID">
            <input
              type="text"
              value={spec.bondId}
              onChange={(e) => updateSpec('bondId', e.target.value)}
              className={inputCls}
            />
          </Field>
          <Field label="Face Value (notional)">
            <input
              type="text"
              inputMode="decimal"
              value={spec.faceValue}
              onChange={(e) => updateSpec('faceValue', e.target.value)}
              className={`${inputCls} font-mono`}
            />
          </Field>
          <Field label="Annual Coupon Rate (decimal)">
            <input
              type="text"
              inputMode="decimal"
              value={spec.couponRate}
              onChange={(e) => updateSpec('couponRate', e.target.value)}
              placeholder="0.05 = 5%"
              className={`${inputCls} font-mono`}
            />
          </Field>

          <Field label="Coupon Frequency">
            <select
              value={spec.couponFrequency}
              onChange={(e) => updateSpec('couponFrequency', e.target.value as CouponFrequency)}
              className={inputCls}
            >
              {COUPON_FREQUENCIES.map((f) => (
                <option key={f.value} value={f.value}>
                  {f.label}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Day-Count Convention">
            <select
              value={spec.dayCountConvention}
              onChange={(e) => updateSpec('dayCountConvention', e.target.value as DayCountConvention)}
              className={inputCls}
            >
              {DAY_COUNT_CONVENTIONS.map((d) => (
                <option key={d.value} value={d.value}>
                  {d.label}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Currency (optional)">
            <input
              type="text"
              value={currency}
              maxLength={3}
              onChange={(e) => setCurrency(e.target.value.toUpperCase())}
              className={`${inputCls} font-mono uppercase`}
            />
          </Field>

          <Field label="Issue Date">
            <input
              type="date"
              value={spec.issueDate}
              onChange={(e) => updateSpec('issueDate', e.target.value)}
              className={inputCls}
            />
          </Field>
          <Field label="Dated Date (optional)">
            <input
              type="date"
              value={spec.datedDate ?? ''}
              onChange={(e) => updateSpec('datedDate', e.target.value)}
              className={inputCls}
            />
          </Field>
          <Field label="Maturity Date">
            <input
              type="date"
              value={spec.maturityDate}
              onChange={(e) => updateSpec('maturityDate', e.target.value)}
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
          <Field label="Annual Yield (for Price & Risk)">
            <input
              type="text"
              inputMode="decimal"
              value={yieldInput}
              onChange={(e) => setYieldInput(e.target.value)}
              placeholder="0.05 = 5%"
              className={`${inputCls} font-mono`}
            />
          </Field>
          <Field label="Target Price (for YTM)">
            <input
              type="text"
              inputMode="decimal"
              value={targetPrice}
              onChange={(e) => setTargetPrice(e.target.value)}
              className={`${inputCls} font-mono`}
            />
          </Field>

          <Field label="Price Type">
            <select
              value={priceType}
              onChange={(e) => setPriceType(e.target.value as PriceType)}
              className={inputCls}
            >
              {PRICE_TYPES.map((p) => (
                <option key={p} value={p}>
                  {p}
                </option>
              ))}
            </select>
          </Field>

          {isZeroCoupon ? (
            <Field label="Zero-Coupon Compounding">
              <select
                value={spec.zeroCouponCompoundingFrequency ?? 'SEMI_ANNUAL'}
                onChange={(e) =>
                  updateSpec('zeroCouponCompoundingFrequency', e.target.value as CouponFrequency)
                }
                className={inputCls}
              >
                {COUPON_FREQUENCIES.filter((f) => f.value !== 'ZERO_COUPON').map((f) => (
                  <option key={f.value} value={f.value}>
                    {f.label}
                  </option>
                ))}
              </select>
            </Field>
          ) : (
            <>
              <Field label="First Coupon Date (stub, opt.)">
                <input
                  type="date"
                  value={spec.firstCouponDate ?? ''}
                  onChange={(e) => updateSpec('firstCouponDate', e.target.value)}
                  className={inputCls}
                />
              </Field>
              <Field label="Penultimate Coupon (stub, opt.)">
                <input
                  type="date"
                  value={spec.penultimateCouponDate ?? ''}
                  onChange={(e) => updateSpec('penultimateCouponDate', e.target.value)}
                  className={inputCls}
                />
              </Field>
            </>
          )}
        </div>

        <div className="mt-4 flex flex-wrap items-center justify-between gap-4 border-t border-slate-800 pt-4">
          <label className="inline-flex cursor-pointer items-center gap-2 text-xs text-slate-300">
            <input
              type="checkbox"
              checked={spec.endOfMonth}
              onChange={(e) => updateSpec('endOfMonth', e.target.checked)}
              className="h-4 w-4 rounded border-slate-600 bg-slate-800 text-sky-500"
            />
            Preserve End-of-Month Schedule
          </label>

          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              disabled={loading}
              onClick={() => runCalculation('price')}
              className={secondaryBtnCls}
            >
              Price
            </button>
            <button
              type="button"
              disabled={loading}
              onClick={() => runCalculation('ytm')}
              className={secondaryBtnCls}
            >
              Solve YTM
            </button>
            <button
              type="button"
              disabled={loading}
              onClick={() => runCalculation('risk')}
              className={secondaryBtnCls}
            >
              Risk
            </button>
            <button
              type="button"
              disabled={loading}
              onClick={() => runCalculation('all')}
              className="inline-flex items-center gap-1.5 rounded-lg bg-sky-500 px-4 py-2 text-xs font-semibold text-slate-950 hover:bg-sky-400 disabled:opacity-50"
            >
              <Play className="h-3.5 w-3.5" />
              Calculate All
            </button>
          </div>
        </div>
      </Panel>

      <div className="space-y-4 xl:col-span-5">
        {loading && <LoadingIndicator />}
        <ErrorBanner error={error} />

        <Panel
          title="Backend Calculation Output"
          subtitle={lastMode ? `Endpoint: ${lastMode}` : 'Run an endpoint to view live DECIMAL128 results'}
          action={
            result ? (
              <div className="flex items-center gap-2">
                <StatusPill status={result.status} />
                <button
                  type="button"
                  onClick={() => {
                    setResult(null);
                    setError(null);
                  }}
                  className="text-xs text-slate-400 hover:text-slate-200"
                  title="Clear output"
                >
                  <RotateCcw className="h-3.5 w-3.5" />
                </button>
              </div>
            ) : null
          }
        >
          {!result ? (
            <div className="flex flex-col items-center py-10 text-center text-xs text-slate-400">
              <Calculator className="mb-2 h-8 w-8 text-slate-600" />
              Select an action (`Price`, `Solve YTM`, `Risk`, or `Calculate All`) to query the Java engine.
            </div>
          ) : (
            <div className="space-y-5">
              {result.pricing && (
                <div>
                  <h4 className="mb-1 text-[11px] font-semibold uppercase tracking-wider text-sky-400">
                    Pricing ({result.pricing.priceType})
                  </h4>
                  <MetricRow label="Clean Price" value={result.pricing.cleanPrice} />
                  <MetricRow label="Dirty Price" value={result.pricing.dirtyPrice} />
                  <MetricRow label="Accrued Interest" value={result.pricing.accruedInterest} />
                  <MetricRow label="Currency" value={result.pricing.currency ?? '—'} />
                </div>
              )}

              {result.ytm && (
                <div>
                  <h4 className="mb-1 text-[11px] font-semibold uppercase tracking-wider text-emerald-400">
                    Yield to Maturity
                  </h4>
                  <MetricRow label="Solved YTM (annualized)" value={result.ytm.solvedYield} />
                  <MetricRow label="Converged" value={String(result.ytm.converged)} />
                  <MetricRow label="Iterations" value={String(result.ytm.iterations)} />
                  <MetricRow label="Repricing Error" value={result.ytm.repricingError} />
                  {result.ytm.failureReason && (
                    <MetricRow label="Failure Reason" value={result.ytm.failureReason} mono={false} />
                  )}
                </div>
              )}

              {result.risk && (
                <div>
                  <h4 className="mb-1 text-[11px] font-semibold uppercase tracking-wider text-amber-400">
                    Risk Metrics
                  </h4>
                  <MetricRow label="Macaulay Duration (yrs)" value={result.risk.macaulayDuration} />
                  <MetricRow label="Modified Duration (yrs)" value={result.risk.modifiedDuration} />
                  <MetricRow label="DV01 (+1 bp price loss)" value={result.risk.dv01} />
                  <MetricRow label="Convexity (yrs²)" value={result.risk.convexity} />
                </div>
              )}
            </div>
          )}
        </Panel>
      </div>
    </div>
  );
}

const inputCls =
  'w-full rounded-lg border border-slate-700 bg-[#0b0f17] px-3 py-1.5 text-xs text-slate-100 placeholder-slate-500 focus:border-sky-500 focus:outline-none';

const secondaryBtnCls =
  'rounded-lg border border-slate-700 bg-slate-800 px-3 py-2 text-xs font-medium text-slate-200 hover:bg-slate-700 disabled:opacity-50';

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <label className="block space-y-1">
      <span className="block text-[11px] font-medium text-slate-400">{label}</span>
      {children}
    </label>
  );
}
