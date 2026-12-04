import type { ReactNode } from 'react';
import { AlertTriangle, CheckCircle2, Info, Loader2 } from 'lucide-react';
import { BondXApiError } from '../api/bondxApi';

export function Panel({
  title,
  subtitle,
  action,
  children,
  className = '',
}: {
  title?: string;
  subtitle?: string;
  action?: ReactNode;
  children: ReactNode;
  className?: string;
}) {
  return (
    <section className={`rounded-xl border border-slate-800 bg-[#111827] shadow-lg ${className}`}>
      {(title || action) && (
        <header className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800/80 px-5 py-3.5">
          <div>
            {title && <h2 className="text-sm font-semibold tracking-wide text-slate-100">{title}</h2>}
            {subtitle && <p className="mt-0.5 text-xs text-slate-400">{subtitle}</p>}
          </div>
          {action && <div className="flex items-center gap-2">{action}</div>}
        </header>
      )}
      <div className="p-5">{children}</div>
    </section>
  );
}

export function KpiCard({
  label,
  value,
  hint,
  tone = 'default',
  icon,
}: {
  label: string;
  value: string;
  hint?: string;
  tone?: 'default' | 'emerald' | 'rose' | 'sky' | 'amber';
  icon?: ReactNode;
}) {
  const toneText: Record<string, string> = {
    default: 'text-slate-100',
    emerald: 'text-emerald-400',
    rose: 'text-rose-400',
    sky: 'text-sky-400',
    amber: 'text-amber-400',
  };
  return (
    <div className="rounded-xl border border-slate-800 bg-[#111827] p-4 shadow">
      <div className="flex items-center justify-between text-xs font-medium text-slate-400">
        <span>{label}</span>
        {icon}
      </div>
      <div className={`mt-2 font-mono text-xl font-semibold tabular-nums break-all ${toneText[tone]}`}>
        {value}
      </div>
      {hint && <div className="mt-1 text-xs text-slate-500">{hint}</div>}
    </div>
  );
}

export function ErrorBanner({ error, title = 'API / Validation Error' }: { error: unknown; title?: string }) {
  if (!error) return null;
  let code = 'ERROR';
  let message = 'An unexpected error occurred';
  let bondId: string | undefined;

  if (error instanceof BondXApiError) {
    code = error.errorCode;
    message = error.message;
    bondId = error.bondId;
  } else if (error instanceof Error) {
    message = error.message;
  } else {
    message = String(error);
  }

  return (
    <div className="flex items-start gap-3 rounded-lg border border-rose-500/40 bg-rose-950/30 px-4 py-3 text-sm text-rose-200">
      <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-rose-400" />
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-center gap-2 font-semibold">
          <span>{title}</span>
          <span className="rounded bg-rose-500/20 px-1.5 py-0.5 font-mono text-xs text-rose-300">
            {code}
          </span>
          {bondId && (
            <span className="rounded bg-slate-800 px-1.5 py-0.5 font-mono text-xs text-slate-300">
              {bondId}
            </span>
          )}
        </div>
        <p className="mt-1 break-words text-xs text-rose-200/90">{message}</p>
      </div>
    </div>
  );
}

export function StatusPill({ status }: { status: 'SUCCESS' | 'FAILED' | 'COMPLETED' | 'COMPLETED_WITH_FAILURES' | 'EMPTY' | string }) {
  const styles: Record<string, string> = {
    SUCCESS: 'border-emerald-500/30 bg-emerald-500/15 text-emerald-300',
    COMPLETED: 'border-emerald-500/30 bg-emerald-500/15 text-emerald-300',
    FAILED: 'border-rose-500/30 bg-rose-500/15 text-rose-300',
    COMPLETED_WITH_FAILURES: 'border-amber-500/30 bg-amber-500/15 text-amber-300',
    EMPTY: 'border-slate-600 bg-slate-800 text-slate-300',
  };
  return (
    <span
      className={`inline-flex items-center gap-1 rounded-full border px-2 py-0.5 text-[11px] font-medium ${
        styles[status] || 'border-slate-700 bg-slate-800 text-slate-300'
      }`}
    >
      {status === 'SUCCESS' || status === 'COMPLETED' ? (
        <CheckCircle2 className="h-3 w-3" />
      ) : null}
      {status}
    </span>
  );
}

export function EmptyState({
  title,
  description,
  action,
}: {
  title: string;
  description: string;
  action?: ReactNode;
}) {
  return (
    <div className="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-700 bg-slate-900/30 px-6 py-12 text-center">
      <Info className="h-8 w-8 text-slate-500" />
      <h3 className="mt-3 text-sm font-semibold text-slate-200">{title}</h3>
      <p className="mt-1 max-w-md text-xs text-slate-400">{description}</p>
      {action && <div className="mt-4">{action}</div>}
    </div>
  );
}

export function LoadingIndicator({ label = 'Evaluating via BondX DECIMAL128 engine...' }: { label?: string }) {
  return (
    <div className="flex items-center gap-2 rounded-lg border border-sky-500/30 bg-sky-950/25 px-3.5 py-2.5 text-xs text-sky-200">
      <Loader2 className="h-4 w-4 animate-spin text-sky-400" />
      <span>{label}</span>
    </div>
  );
}

export function MetricRow({ label, value, mono = true }: { label: string; value?: string | null; mono?: boolean }) {
  return (
    <div className="flex items-center justify-between gap-4 border-b border-slate-800/60 py-2 last:border-b-0">
      <span className="text-xs text-slate-400">{label}</span>
      <span className={`text-sm font-medium text-slate-100 ${mono ? 'font-mono tabular-nums' : ''}`}>
        {value ?? '—'}
      </span>
    </div>
  );
}
