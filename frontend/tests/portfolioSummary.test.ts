import assert from 'node:assert/strict';
import test from 'node:test';
import type { BatchEvaluationRequest, BatchEvaluationResult } from '../src/types/bondx.ts';
import { computePortfolioSummary } from '../src/utils/portfolioSummary.ts';

test('groups dirty values strictly by currency while keeping total bond count across currencies', () => {
  const request: BatchEvaluationRequest = {
    schemaVersion: '1.0',
    batchId: 'MULTI-CCY',
    bonds: [
      {
        bondSpec: {
          bondId: 'B-USD-1',
          faceValue: '100',
          couponRate: '0.05',
          couponFrequency: 'SEMI_ANNUAL',
          dayCountConvention: 'ACT_ACT_ICMA',
          issueDate: '2025-01-15',
          maturityDate: '2030-01-15',
          endOfMonth: false,
        },
        currency: 'USD',
        settlementDate: '2025-07-15',
        yield: '0.05',
        calculations: ['PRICE'],
      },
      {
        bondSpec: {
          bondId: 'B-EUR-1',
          faceValue: '100',
          couponRate: '0.03',
          couponFrequency: 'ANNUAL',
          dayCountConvention: 'ACT_365F',
          issueDate: '2025-01-15',
          maturityDate: '2029-01-15',
          endOfMonth: false,
        },
        currency: 'EUR',
        settlementDate: '2025-05-01',
        yield: '0.04',
        calculations: ['PRICE'],
      },
      {
        bondSpec: {
          bondId: 'B-GBP-1',
          faceValue: '100',
          couponRate: '0.06',
          couponFrequency: 'SEMI_ANNUAL',
          dayCountConvention: 'ACT_ACT_ICMA',
          issueDate: '2025-01-15',
          maturityDate: '2028-01-15',
          endOfMonth: false,
        },
        currency: 'GBP',
        settlementDate: '2025-05-01',
        yield: '0.06',
        calculations: ['PRICE'],
      },
      {
        bondSpec: {
          bondId: 'B-INR-1',
          faceValue: '100',
          couponRate: '0.07',
          couponFrequency: 'SEMI_ANNUAL',
          dayCountConvention: 'ACT_ACT_ISDA',
          issueDate: '2025-01-15',
          maturityDate: '2029-01-15',
          endOfMonth: false,
        },
        settlementDate: '2025-04-15',
        marketData: {
          snapshotId: 'SNAP-1',
          timestamp: '2025-04-15T09:30:00Z',
          bondId: 'B-INR-1',
          referenceRate: '0.055',
          creditSpread: '0.015',
          currency: 'INR',
          dataSource: 'SYNTH',
        },
        yieldSourceMode: 'DERIVED_FROM_RATE_AND_SPREADS',
        calculations: ['MARKET_VALUATION'],
      },
      {
        bondSpec: {
          bondId: 'B-USD-2',
          faceValue: '1000',
          couponRate: '0',
          couponFrequency: 'ZERO_COUPON',
          dayCountConvention: 'ACT_365F',
          issueDate: '2025-01-15',
          maturityDate: '2029-01-15',
          endOfMonth: false,
        },
        currency: 'USD',
        settlementDate: '2025-04-15',
        yield: '0.05',
        calculations: ['PRICE'],
      },
      {
        bondSpec: {
          bondId: 'B-BAD',
          faceValue: '-100',
          couponRate: '0.05',
          couponFrequency: 'ANNUAL',
          dayCountConvention: 'ACT_365F',
          issueDate: '2025-01-15',
          maturityDate: '2028-01-15',
          endOfMonth: false,
        },
        currency: 'USD',
        settlementDate: '2025-04-15',
        yield: '0.05',
        calculations: ['PRICE'],
      },
    ],
  };

  const result: BatchEvaluationResult = {
    schemaVersion: '1.0',
    batchId: 'MULTI-CCY',
    evaluatedAt: '2026-12-04T00:00:00Z',
    status: 'COMPLETED_WITH_FAILURES',
    totalRecords: 6,
    successfulRecords: 5,
    failedRecords: 1,
    executionTimeMillis: 12,
    duplicateBondIds: [],
    results: [
      {
        recordIndex: 0,
        bondId: 'B-USD-1',
        status: 'SUCCESS',
        pricing: {
          cleanPrice: '100.000000',
          dirtyPrice: '100.000000',
          accruedInterest: '0.000000',
          currency: 'USD',
          priceType: 'CLEAN',
        },
        ytm: { solvedYield: '0.05000000', converged: true, iterations: 1 },
      },
      {
        recordIndex: 1,
        bondId: 'B-EUR-1',
        status: 'SUCCESS',
        pricing: {
          cleanPrice: '96.000000',
          dirtyPrice: '97.250000',
          accruedInterest: '1.250000',
          currency: 'EUR',
          priceType: 'CLEAN',
        },
      },
      {
        recordIndex: 2,
        bondId: 'B-GBP-1',
        status: 'SUCCESS',
        pricing: {
          cleanPrice: '101.000000',
          dirtyPrice: '102.500000',
          accruedInterest: '1.500000',
          currency: 'GBP',
          priceType: 'CLEAN',
        },
      },
      {
        recordIndex: 3,
        bondId: 'B-INR-1',
        status: 'SUCCESS',
        marketValuation: {
          valuationYield: '0.07000000',
          yieldSourceMode: 'DERIVED_FROM_RATE_AND_SPREADS',
          dirtyPrice: '99.123456',
          cleanPrice: '98.000000',
          accruedInterest: '1.123456',
        },
      },
      {
        recordIndex: 4,
        bondId: 'B-USD-2',
        status: 'SUCCESS',
        pricing: {
          cleanPrice: '10000000000000001.250000',
          dirtyPrice: '10000000000000001.250000',
          accruedInterest: '0.000000',
          currency: 'USD',
          priceType: 'CLEAN',
        },
      },
      {
        recordIndex: 5,
        bondId: 'B-BAD',
        status: 'FAILED',
        error: { code: 'INVALID_BOND_SPEC', message: 'faceValue must be strictly positive' },
      },
    ],
  };

  const summary = computePortfolioSummary(result, request);

  assert.equal(summary.totalBonds, 6);
  assert.equal(summary.successfulBonds, 5);
  assert.equal(summary.failedBonds, 1);

  assert.deepEqual(summary.currencyDirtyTotals, [
    { currency: 'USD', bondCount: 2, dirtyTotal: '10000000000000101.250000' },
    { currency: 'EUR', bondCount: 1, dirtyTotal: '97.250000' },
    { currency: 'GBP', bondCount: 1, dirtyTotal: '102.500000' },
    { currency: 'INR', bondCount: 1, dirtyTotal: '99.123456' },
  ]);

  // Average yield across (0.05, 0.04, 0.06, 0.07, 0.05) = 0.27 / 5 = 0.05400000
  assert.equal(summary.averageYield, '0.05400000');
  assert.equal(summary.yieldSampleCount, 5);
  assert.match(summary.yieldMethodDescription, /Unweighted arithmetic mean across 5 succeeded bond/);
});
