import { LosslessNumber, isLosslessNumber, parse, stringify } from 'lossless-json';

const DECIMAL_PATTERN = /^[+-]?(\d+(\.\d*)?|\.\d+)([eE][+-]?\d+)?$/;

export function isValidDecimalInput(value: string): boolean {
  const trimmed = value.trim();
  return trimmed.length > 0 && DECIMAL_PATTERN.test(trimmed);
}

/**
 * Parses JSON text via lossless-json without converting numbers to IEEE-754 float64.
 * Numeric values become exact decimal strings.
 */
export function parseLossless<T>(jsonText: string): T {
  return parse(jsonText, null, (value: string) => value) as T;
}

/**
 * Parses JSON text keeping LosslessNumber instances intact for exact round-trip re-serialization.
 */
export function parseLosslessTree(jsonText: string): unknown {
  return parse(jsonText);
}

const FINANCIAL_NUMERIC_KEYS = new Set([
  'faceValue',
  'couponRate',
  'yield',
  'targetPrice',
  'marketYield',
  'referenceRate',
  'creditSpread',
  'liquiditySpread',
  'marketPrice',
  'baselinePrice',
  'baselineYield',
  'baselineDemand',
  'elasticityCoefficient',
  'scenarioPrices',
  'scenarioYields',
]);

function convertFinancialStringsToLossless(node: unknown, currentKey?: string): unknown {
  if (node === null || node === undefined) {
    return undefined;
  }
  if (isLosslessNumber(node)) {
    return node;
  }
  if (Array.isArray(node)) {
    return node.map((item) => convertFinancialStringsToLossless(item, currentKey));
  }
  if (typeof node === 'object') {
    const out: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(node as Record<string, unknown>)) {
      if (v === undefined || v === null || v === '') {
        continue;
      }
      out[k] = convertFinancialStringsToLossless(v, k);
    }
    return out;
  }
  if (typeof node === 'string' && currentKey && FINANCIAL_NUMERIC_KEYS.has(currentKey)) {
    const trimmed = node.trim();
    if (isValidDecimalInput(trimmed)) {
      return new LosslessNumber(trimmed);
    }
  }
  return node;
}

/**
 * Serializes an object into JSON using lossless-json so financial decimal strings
 * are emitted as exact JSON numbers without IEEE-754 Number conversion.
 */
export function stringifyLossless(payload: unknown, space?: number): string {
  const converted = convertFinancialStringsToLossless(payload);
  return stringify(converted, null, space) ?? 'null';
}

/**
 * Normalizes a lossless JSON value (string, LosslessNumber, or number) to an exact string.
 */
export function asDecimalString(value: string | number | LosslessNumber | undefined | null): string {
  if (value === undefined || value === null) return '';
  if (isLosslessNumber(value)) return value.toString();
  return String(value);
}

/**
 * Visualization-only helper for Recharts axes/series.
 * NEVER send returned values back to the backend pricing engine.
 */
export function toChartNumber(decimalStr: string | number | undefined | null): number {
  if (decimalStr === undefined || decimalStr === null || decimalStr === '') return 0;
  const parsed = Number(decimalStr);
  return Number.isFinite(parsed) ? parsed : 0;
}

/**
 * Exact BigInt-based decimal summation for portfolio summary cards (avoids float drift).
 */
export function sumExactDecimals(values: Array<string | undefined | null>, outputScale = 6): string {
  let maxFrac = 0;
  const parsed: Array<{ neg: boolean; digits: string; frac: number }> = [];
  for (const raw of values) {
    if (!raw) continue;
    const s = raw.trim();
    if (!/^[+-]?\d+(\.\d+)?$/.test(s)) continue;
    const neg = s.startsWith('-');
    const unsigned = s.replace(/^[+-]/, '');
    const [intPart, fracPart = ''] = unsigned.split('.');
    maxFrac = Math.max(maxFrac, fracPart.length);
    parsed.push({ neg, digits: intPart + fracPart, frac: fracPart.length });
  }
  if (parsed.length === 0) return '0';
  let total = 0n;
  for (const item of parsed) {
    const scaled = BigInt(item.digits + '0'.repeat(maxFrac - item.frac));
    total += item.neg ? -scaled : scaled;
  }
  return formatScaledBigInt(total, maxFrac, outputScale);
}

/**
 * Exact BigInt-based decimal arithmetic mean (avoids float drift).
 */
export function averageExactDecimals(values: Array<string | undefined | null>, outputScale = 8): string | null {
  const valid = values.filter((v): v is string => Boolean(v && /^[+-]?\d+(\.\d+)?$/.test(v.trim())));
  if (valid.length === 0) return null;
  let maxFrac = 0;
  const items = valid.map((v) => {
    const s = v.trim();
    const neg = s.startsWith('-');
    const [intPart, fracPart = ''] = s.replace(/^[+-]/, '').split('.');
    maxFrac = Math.max(maxFrac, fracPart.length);
    return { neg, digits: intPart + fracPart, frac: fracPart.length };
  });
  let total = 0n;
  for (const item of items) {
    const scaled = BigInt(item.digits + '0'.repeat(maxFrac - item.frac));
    total += item.neg ? -scaled : scaled;
  }
  const extraScale = Math.max(outputScale + 4, maxFrac);
  const scaleDiff = extraScale - maxFrac;
  const numerator = total * 10n ** BigInt(scaleDiff);
  const count = BigInt(valid.length);
  const quotient = (numerator + (numerator >= 0n ? count / 2n : -(count / 2n))) / count;
  return formatScaledBigInt(quotient, extraScale, outputScale);
}

function formatScaledBigInt(value: bigint, currentScale: number, targetScale: number): string {
  let v = value;
  const neg = v < 0n;
  if (neg) v = -v;
  if (currentScale > targetScale) {
    const factor = 10n ** BigInt(currentScale - targetScale);
    const half = factor / 2n;
    v = (v + half) / factor;
  } else if (currentScale < targetScale) {
    v = v * 10n ** BigInt(targetScale - currentScale);
  }
  const str = v.toString().padStart(targetScale + 1, '0');
  const split = str.length - targetScale;
  const intPart = str.slice(0, split);
  const fracPart = targetScale > 0 ? `.${str.slice(split)}` : '';
  return `${neg && v !== 0n ? '-' : ''}${intPart}${fracPart}`;
}

/**
 * Converts a decimal rate string (e.g. "0.05000000") to percentage text ("5.000000%")
 * using string digit shifting without IEEE-754 floating-point multiplication.
 */
export function formatDecimalAsPercent(rateStr: string | undefined | null, decimals = 4): string {
  if (!rateStr) return '—';
  const s = rateStr.trim();
  if (!/^[+-]?\d+(\.\d+)?$/.test(s)) return s;
  const neg = s.startsWith('-');
  const [intPart, fracPart = ''] = s.replace(/^[+-]/, '').split('.');
  const padded = fracPart.padEnd(2 + decimals + 1, '0');
  const shiftedInt = (intPart + padded.slice(0, 2)).replace(/^0+(?=\d)/, '');
  const shiftedFrac = padded.slice(2, 2 + decimals);
  return `${neg ? '-' : ''}${shiftedInt}${decimals > 0 ? `.${shiftedFrac}` : ''}%`;
}
