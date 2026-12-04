import samplePortfolioRaw from '../../../samples/portfolio.json?raw';
import type {
  BondSpec,
  CouponFrequency,
  DayCountConvention,
  MarketDataSnapshot,
  PriceType,
  YieldSourceMode,
} from '../types/bondx';

export { samplePortfolioRaw };

export const COUPON_FREQUENCIES: Array<{ value: CouponFrequency; label: string }> = [
  { value: 'SEMI_ANNUAL', label: 'Semi-Annual (2/yr)' },
  { value: 'ANNUAL', label: 'Annual (1/yr)' },
  { value: 'QUARTERLY', label: 'Quarterly (4/yr)' },
  { value: 'MONTHLY', label: 'Monthly (12/yr)' },
  { value: 'ZERO_COUPON', label: 'Zero-Coupon (0/yr)' },
];

export const DAY_COUNT_CONVENTIONS: Array<{ value: DayCountConvention; label: string }> = [
  { value: 'ACT_ACT_ICMA', label: 'ACT/ACT ICMA' },
  { value: 'ACT_ACT_ISDA', label: 'ACT/ACT ISDA' },
  { value: 'ACT_365F', label: 'ACT/365F' },
  { value: 'ACT_360', label: 'ACT/360' },
  { value: 'THIRTY_360_US', label: '30/360 US' },
  { value: 'THIRTY_E_360', label: '30E/360' },
];

export const PRICE_TYPES: PriceType[] = ['CLEAN', 'DIRTY'];

export const YIELD_SOURCE_MODES: Array<{ value: YieldSourceMode; label: string }> = [
  { value: 'DERIVED_FROM_RATE_AND_SPREADS', label: 'Derived (Ref Rate + Credit + Liquidity Spreads)' },
  { value: 'DIRECT_MARKET_YIELD', label: 'Direct Market Yield' },
];

export const DEFAULT_CALCULATOR_BOND: BondSpec = {
  bondId: 'SYN-REG-PAR-2030',
  faceValue: '100.00',
  couponRate: '0.05',
  couponFrequency: 'SEMI_ANNUAL',
  dayCountConvention: 'ACT_ACT_ICMA',
  issueDate: '2025-01-15',
  datedDate: '2025-01-15',
  maturityDate: '2030-01-15',
  firstCouponDate: '',
  penultimateCouponDate: '',
  endOfMonth: false,
  zeroCouponCompoundingFrequency: 'SEMI_ANNUAL',
};

export const DEFAULT_MARKET_BOND: BondSpec = {
  bondId: 'SYN-MKT-ELAST-2029',
  faceValue: '100.00',
  couponRate: '0.065',
  couponFrequency: 'SEMI_ANNUAL',
  dayCountConvention: 'ACT_ACT_ISDA',
  issueDate: '2025-01-15',
  datedDate: '2025-01-15',
  maturityDate: '2029-01-15',
  firstCouponDate: '',
  penultimateCouponDate: '',
  endOfMonth: false,
  zeroCouponCompoundingFrequency: 'SEMI_ANNUAL',
};

export const DEFAULT_MARKET_SNAPSHOT: MarketDataSnapshot = {
  snapshotId: 'SYN-SNAP-01',
  timestamp: '2025-04-15T09:30:00Z',
  bondId: 'SYN-MKT-ELAST-2029',
  marketYield: '0.0700',
  referenceRate: '0.055',
  creditSpread: '0.0125',
  liquiditySpread: '0.0025',
  marketPrice: '98.40',
  marketPriceType: 'CLEAN',
  currency: 'INR',
  dataSource: 'SYNTHETIC_FEED',
};

export function sanitizeBondSpec(spec: BondSpec): BondSpec {
  const isZero = spec.couponFrequency === 'ZERO_COUPON';
  return {
    bondId: spec.bondId.trim(),
    faceValue: spec.faceValue.trim(),
    couponRate: spec.couponRate.trim(),
    couponFrequency: spec.couponFrequency,
    dayCountConvention: spec.dayCountConvention,
    issueDate: spec.issueDate.trim(),
    datedDate: spec.datedDate?.trim() || undefined,
    maturityDate: spec.maturityDate.trim(),
    firstCouponDate: !isZero && spec.firstCouponDate?.trim() ? spec.firstCouponDate.trim() : undefined,
    penultimateCouponDate:
      !isZero && spec.penultimateCouponDate?.trim() ? spec.penultimateCouponDate.trim() : undefined,
    endOfMonth: spec.endOfMonth,
    zeroCouponCompoundingFrequency: isZero
      ? spec.zeroCouponCompoundingFrequency || 'SEMI_ANNUAL'
      : undefined,
  };
}
