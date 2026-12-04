import type { BatchEvaluationRequest, BatchEvaluationResult } from '../types/bondx.ts';
import { averageExactDecimals, sumExactDecimals } from './precision.ts';

export interface CurrencyDirtyTotal {
  currency: string;
  bondCount: number;
  dirtyTotal: string;
}

export interface PortfolioSummary {
  totalBonds: number;
  successfulBonds: number;
  failedBonds: number;
  currencyDirtyTotals: CurrencyDirtyTotal[];
  averageYield: string | null;
  yieldSampleCount: number;
  yieldMethodDescription: string;
  averageMacaulayDuration: string | null;
  averageModifiedDuration: string | null;
  averageConvexity: string | null;
  riskSampleCount: number;
}

/**
 * Computes Overview KPIs from backend BatchEvaluationResult without cross-currency monetary
 * aggregation or FX conversion. All sums and averages use exact BigInt decimal scaling.
 */
export function computePortfolioSummary(
  portfolioResult: BatchEvaluationResult,
  portfolioRequest: BatchEvaluationRequest | null
): PortfolioSummary {
  const successRows = portfolioResult.results.filter((r) => r.status === 'SUCCESS');

  // Group dirty values strictly by currency (never aggregate across currencies).
  const dirtyByCurrency = new Map<string, string[]>();
  for (const row of successRows) {
    const dirty = row.pricing?.dirtyPrice ?? row.marketValuation?.dirtyPrice;
    if (!dirty) continue;

    const idx = Number(row.recordIndex);
    const reqBond = Number.isInteger(idx) ? portfolioRequest?.bonds?.[idx] : undefined;
    const rawCurrency =
      row.pricing?.currency ?? reqBond?.currency ?? reqBond?.marketData?.currency ?? '';
    const currency = rawCurrency.trim() ? rawCurrency.trim().toUpperCase() : 'UNSPECIFIED';

    const existing = dirtyByCurrency.get(currency);
    if (existing) {
      existing.push(dirty);
    } else {
      dirtyByCurrency.set(currency, [dirty]);
    }
  }

  const currencyDirtyTotals: CurrencyDirtyTotal[] = Array.from(dirtyByCurrency.entries()).map(
    ([currency, prices]) => ({
      currency,
      bondCount: prices.length,
      dirtyTotal: sumExactDecimals(prices, 6),
    })
  );

  // Average yield: unweighted arithmetic mean across succeeded records having a yield.
  // Source precedence per record: solved YTM -> market valuation yield -> submitted request yield.
  const yieldValues: string[] = [];
  for (const row of successRows) {
    if (row.ytm?.solvedYield) {
      yieldValues.push(row.ytm.solvedYield);
      continue;
    }
    if (row.marketValuation?.valuationYield) {
      yieldValues.push(row.marketValuation.valuationYield);
      continue;
    }
    const idx = Number(row.recordIndex);
    const reqYield = Number.isInteger(idx) ? portfolioRequest?.bonds?.[idx]?.yield : undefined;
    if (reqYield) {
      yieldValues.push(reqYield);
    }
  }

  const averageYield = averageExactDecimals(yieldValues, 8);
  const riskRows = successRows.filter((r) => Boolean(r.risk));

  return {
    totalBonds: Number(portfolioResult.totalRecords),
    successfulBonds: Number(portfolioResult.successfulRecords),
    failedBonds: Number(portfolioResult.failedRecords),
    currencyDirtyTotals,
    averageYield,
    yieldSampleCount: yieldValues.length,
    yieldMethodDescription:
      yieldValues.length > 0
        ? `Unweighted arithmetic mean across ${yieldValues.length} succeeded bond(s) (solved YTM → market valuation yield → input yield)`
        : 'No yield data available across evaluated bonds',
    averageMacaulayDuration: averageExactDecimals(
      riskRows.map((r) => r.risk?.macaulayDuration),
      8
    ),
    averageModifiedDuration: averageExactDecimals(
      riskRows.map((r) => r.risk?.modifiedDuration),
      8
    ),
    averageConvexity: averageExactDecimals(
      riskRows.map((r) => r.risk?.convexity),
      8
    ),
    riskSampleCount: riskRows.length,
  };
}
