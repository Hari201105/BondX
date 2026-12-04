import axios, { AxiosError } from 'axios';
import type {
  ApiErrorResponse,
  BatchEvaluationRequest,
  BatchEvaluationResult,
  BondEvaluationRequest,
  BondEvaluationResult,
  BondPriceRequest,
  BondRiskRequest,
  BondYtmRequest,
  ElasticityEvaluationRequest,
  ElasticityOutput,
  HealthResponse,
  MarketValuationOutput,
  MarketValuationRequest,
  PricingOutput,
  RiskOutput,
  YtmOutput,
} from '../types/bondx';
import { parseLossless, stringifyLossless } from '../utils/precision';

export const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL?.trim() || 'http://localhost:8080/api/v1';

const httpClient = axios.create({
  baseURL: API_BASE_URL,
  timeout: 30000,
  headers: {
    'Content-Type': 'application/json',
    Accept: 'application/json',
  },
  // Prevent Axios / browser from calling native JSON.parse or JSON.stringify
  transformRequest: [(data) => (typeof data === 'string' ? data : stringifyLossless(data))],
  transformResponse: [(data) => data],
  responseType: 'text',
});

export class BondXApiError extends Error {
  readonly status: number;
  readonly errorCode: string;
  readonly bondId?: string;
  readonly path?: string;
  readonly timestamp?: string;

  constructor(details: ApiErrorResponse) {
    super(details.message);
    this.name = 'BondXApiError';
    this.status = details.status;
    this.errorCode = details.errorCode;
    this.bondId = details.bondId;
    this.path = details.path;
    this.timestamp = details.timestamp;
  }
}

function handleApiError(err: unknown): never {
  if (axios.isAxiosError(err)) {
    const axiosErr = err as AxiosError<string>;
    if (axiosErr.response) {
      const raw = axiosErr.response.data;
      if (typeof raw === 'string' && raw.trim().startsWith('{')) {
        try {
          const parsed = parseLossless<ApiErrorResponse>(raw);
          throw new BondXApiError({
            status: Number(parsed.status) || axiosErr.response.status,
            errorCode: parsed.errorCode || 'API_ERROR',
            message: parsed.message || 'Backend request failed',
            bondId: parsed.bondId,
            path: parsed.path,
            timestamp: parsed.timestamp,
          });
        } catch (nested) {
          if (nested instanceof BondXApiError) throw nested;
        }
      }
      throw new BondXApiError({
        status: axiosErr.response.status,
        errorCode: `HTTP_${axiosErr.response.status}`,
        message: axiosErr.message || `Request failed with status ${axiosErr.response.status}`,
      });
    }
    throw new BondXApiError({
      status: 0,
      errorCode: 'NETWORK_ERROR',
      message: `Unable to reach BondX API at ${API_BASE_URL}. Ensure the backend is running (--server).`,
    });
  }
  if (err instanceof Error) {
    throw new BondXApiError({
      status: 0,
      errorCode: 'CLIENT_ERROR',
      message: err.message,
    });
  }
  throw new BondXApiError({
    status: 0,
    errorCode: 'UNKNOWN_ERROR',
    message: 'Unexpected error communicating with BondX API',
  });
}

async function postLossless<T>(url: string, body: unknown, params?: Record<string, unknown>): Promise<{ data: T; rawJson: string }> {
  try {
    const res = await httpClient.post<string>(url, body, { params });
    const rawJson = res.data;
    const data = parseLossless<T>(rawJson);
    return { data, rawJson };
  } catch (err) {
    handleApiError(err);
  }
}

export const bondxApi = {
  async getHealth(): Promise<HealthResponse> {
    try {
      const res = await httpClient.get<string>('/health');
      return parseLossless<HealthResponse>(res.data);
    } catch (err) {
      handleApiError(err);
    }
  },

  async evaluatePortfolioRaw(
    rawPortfolioJson: string,
    parallel = false
  ): Promise<{ result: BatchEvaluationResult; rawJson: string }> {
    const { data, rawJson } = await postLossless<BatchEvaluationResult>(
      '/portfolio/evaluate',
      rawPortfolioJson,
      { parallel }
    );
    return { result: data, rawJson };
  },

  async evaluatePortfolio(
    request: BatchEvaluationRequest,
    parallel = false
  ): Promise<{ result: BatchEvaluationResult; rawJson: string }> {
    const { data, rawJson } = await postLossless<BatchEvaluationResult>(
      '/portfolio/evaluate',
      request,
      { parallel }
    );
    return { result: data, rawJson };
  },

  async evaluateBond(request: BondEvaluationRequest): Promise<{ result: BondEvaluationResult; rawJson: string }> {
    const { data, rawJson } = await postLossless<BondEvaluationResult>('/bonds/evaluate', request);
    return { result: data, rawJson };
  },

  async priceBond(request: BondPriceRequest): Promise<PricingOutput> {
    const { data } = await postLossless<PricingOutput>('/bonds/price', request);
    return data;
  },

  async solveYtm(request: BondYtmRequest): Promise<YtmOutput> {
    const { data } = await postLossless<YtmOutput>('/bonds/ytm', request);
    return data;
  },

  async calculateRisk(request: BondRiskRequest): Promise<RiskOutput> {
    const { data } = await postLossless<RiskOutput>('/bonds/risk', request);
    return data;
  },

  async evaluateMarketValuation(request: MarketValuationRequest): Promise<MarketValuationOutput> {
    const { data } = await postLossless<MarketValuationOutput>('/bonds/market-valuation', request);
    return data;
  },

  async evaluateElasticity(request: ElasticityEvaluationRequest): Promise<ElasticityOutput> {
    const { data } = await postLossless<ElasticityOutput>('/bonds/elasticity', request);
    return data;
  },
};
