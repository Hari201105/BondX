export type CouponFrequency =
  | 'ZERO_COUPON'
  | 'ANNUAL'
  | 'SEMI_ANNUAL'
  | 'QUARTERLY'
  | 'MONTHLY';

export type DayCountConvention =
  | 'ACT_360'
  | 'ACT_365F'
  | 'ACT_ACT_ISDA'
  | 'ACT_ACT_ICMA'
  | 'THIRTY_360_US'
  | 'THIRTY_E_360';

export type PriceType = 'CLEAN' | 'DIRTY';

export type YieldSourceMode =
  | 'DIRECT_MARKET_YIELD'
  | 'DERIVED_FROM_RATE_AND_SPREADS';

export type DemandClassification =
  | 'ELASTIC'
  | 'UNIT_ELASTIC'
  | 'INELASTIC'
  | 'PERFECTLY_INELASTIC'
  | 'POSITIVE_ELASTICITY';

export type RequestedCalculation =
  | 'PRICE'
  | 'YTM'
  | 'RISK'
  | 'MARKET_VALUATION'
  | 'ELASTICITY';

export type BatchExecutionStatus =
  | 'COMPLETED'
  | 'COMPLETED_WITH_FAILURES'
  | 'EMPTY';

export type RecordStatus = 'SUCCESS' | 'FAILED';

export interface BondSpec {
  bondId: string;
  faceValue: string;
  couponRate: string;
  couponFrequency: CouponFrequency;
  dayCountConvention: DayCountConvention;
  issueDate: string;
  datedDate?: string;
  maturityDate: string;
  firstCouponDate?: string;
  penultimateCouponDate?: string;
  endOfMonth: boolean;
  zeroCouponCompoundingFrequency?: CouponFrequency;
}

export interface MarketDataSnapshot {
  snapshotId: string;
  timestamp: string;
  bondId: string;
  marketYield?: string;
  referenceRate?: string;
  creditSpread?: string;
  liquiditySpread?: string;
  marketPrice?: string;
  marketPriceType?: PriceType;
  currency: string;
  dataSource: string;
}

export interface ElasticityInput {
  priceBasis: PriceType;
  baselinePrice?: string;
  baselineYield?: string;
  baselineDemand: string;
  elasticityCoefficient: string;
  scenarioPrices?: string[];
  scenarioYields?: string[];
}

export interface BondEvaluationRequest {
  bondSpec: BondSpec;
  currency?: string;
  settlementDate: string;
  yield?: string;
  targetPrice?: string;
  priceType?: PriceType;
  marketData?: MarketDataSnapshot;
  yieldSourceMode?: YieldSourceMode;
  elasticity?: ElasticityInput;
  calculations: RequestedCalculation[];
}

export interface BatchEvaluationRequest {
  schemaVersion?: string;
  batchId?: string;
  synthetic?: boolean;
  description?: string;
  bonds: BondEvaluationRequest[];
}

export interface BondPriceRequest {
  bondSpec: BondSpec;
  currency?: string;
  settlementDate: string;
  yield: string;
  priceType?: PriceType;
}

export interface BondYtmRequest {
  bondSpec: BondSpec;
  settlementDate: string;
  targetPrice: string;
  priceType: PriceType;
}

export interface BondRiskRequest {
  bondSpec: BondSpec;
  settlementDate: string;
  yield: string;
}

export interface MarketValuationRequest {
  bondSpec: BondSpec;
  settlementDate: string;
  marketData: MarketDataSnapshot;
  yieldSourceMode: YieldSourceMode;
}

export interface ElasticityEvaluationRequest {
  bondSpec: BondSpec;
  settlementDate: string;
  yield?: string;
  elasticity: ElasticityInput;
}

export interface PricingOutput {
  cleanPrice: string;
  dirtyPrice: string;
  accruedInterest: string;
  currency?: string;
  priceType: PriceType;
}

export interface YtmOutput {
  solvedYield?: string;
  converged: boolean;
  iterations: string | number;
  repricingError?: string;
  failureReason?: string;
}

export interface RiskOutput {
  macaulayDuration: string;
  modifiedDuration: string;
  dv01: string;
  convexity: string;
}

export interface MarketValuationOutput {
  valuationYield: string;
  yieldSourceMode: YieldSourceMode;
  dirtyPrice: string;
  cleanPrice: string;
  accruedInterest: string;
  marketYieldMinusReferenceRate?: string;
  comparedPriceType?: PriceType;
  suppliedMarketPrice?: string;
  theoreticalMinusMarketPrice?: string;
}

export interface ScenarioOutput {
  scenarioPrice: string;
  percentagePriceChange: string;
  estimatedDemand: string;
  percentageDemandChange: string;
  estimatedRevenue: string;
  revenueChange: string;
  percentageRevenueChange: string;
}

export interface ElasticityOutput {
  priceBasis: PriceType;
  elasticityCoefficient: string;
  demandClassification: DemandClassification;
  modelDisclaimer: string;
  baseline: ScenarioOutput;
  scenarios: ScenarioOutput[];
}

export interface ErrorOutput {
  code: string;
  message: string;
}

export interface BondEvaluationResult {
  recordIndex: string | number;
  bondId?: string;
  status: RecordStatus;
  pricing?: PricingOutput;
  ytm?: YtmOutput;
  risk?: RiskOutput;
  marketValuation?: MarketValuationOutput;
  elasticity?: ElasticityOutput;
  error?: ErrorOutput;
}

export interface BatchEvaluationResult {
  schemaVersion: string;
  batchId?: string;
  evaluatedAt: string;
  status: BatchExecutionStatus;
  totalRecords: string | number;
  successfulRecords: string | number;
  failedRecords: string | number;
  executionTimeMillis: string | number;
  duplicateBondIds: string[];
  results: BondEvaluationResult[];
}

export interface HealthResponse {
  status: string;
  service: string;
  timestamp: string;
}

export interface ApiErrorResponse {
  timestamp?: string;
  status: number;
  errorCode: string;
  message: string;
  bondId?: string;
  path?: string;
}
