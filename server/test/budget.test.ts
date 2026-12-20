import request from 'supertest';
import { describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { loadConfig } from '../src/config.js';
import {
  computeMonthlyRollover,
  computeVirtualRoundUpMinor,
  shouldAutoExcludeLargePurchase,
  type BudgetTransactionInput,
} from '../src/domain/budgetEngine.js';
import { ACTIVE_DAYS_ALL, ACTIVE_DAYS_MON_FRI } from '../src/domain/temporal.js';
import { generateUuidV7 } from '../src/domain/uuidv7.js';
import { TuduDatabase } from '../src/storage/db.js';

const TEST_TOKEN = 'test-budget-token-0123456789abcdef0123456789abcdef';

describe('Integer-cent CAD Budget Engine & Stats', () => {
  it('computes exact integer-cent daily rollover, overspend deduction, off-day pool deduction, and excluded pile', () => {
    // December 2026 has 23 weekdays (Mon-Fri): 2026-12-01 (Tue) .. 2026-12-31 (Thu)
    // Budget = $230.00 (23000 cents) -> exact $10.00 (1000 cents) per active day
    const txs: BudgetTransactionInput[] = [
      {
        id: '1',
        logicalDate: '2026-12-01', // Tue (active): spend $6.00 -> +$4.00 rollover
        homeAmountMinor: 600,
        entryType: 'PURCHASE',
        isExcludedLarge: false,
        status: 'APPROVED',
        category: 'COFFEE',
        merchantName: 'tim hortons',
      },
      {
        id: '2',
        logicalDate: '2026-12-02', // Wed (active): allowance $10+$4=$14, spend $18 -> -$4.00 rollover
        homeAmountMinor: 1800,
        entryType: 'PURCHASE',
        isExcludedLarge: false,
        status: 'APPROVED',
        category: 'DINING',
        merchantName: 'bistro',
      },
      {
        id: '3',
        logicalDate: '2026-12-05', // Sat (off-day): spend $15.00 -> deducts from monthly pool only
        homeAmountMinor: 1500,
        entryType: 'PURCHASE',
        isExcludedLarge: false,
        status: 'APPROVED',
        category: 'GROCERIES',
        merchantName: 'loblaws',
      },
      {
        id: '4',
        logicalDate: '2026-12-06', // Excluded large purchase $200.00 -> outside operating burn
        homeAmountMinor: 20000,
        entryType: 'PURCHASE',
        isExcludedLarge: true,
        status: 'APPROVED',
        category: 'SHOPPING',
        merchantName: 'amazon',
      },
      {
        id: '5',
        logicalDate: '2026-12-07', // Refund $10.00 -> isolated from operating burn
        homeAmountMinor: 1000,
        entryType: 'REFUND_CREDIT',
        isExcludedLarge: false,
        status: 'APPROVED',
        category: 'SHOPPING',
        merchantName: 'amazon',
      },
    ];

    const res = computeMonthlyRollover(
      {
        monthKey: '2026-12',
        initialAssignedMinor: 23000,
        currentAssignedMinor: 23000,
        activeDaysMask: ACTIVE_DAYS_MON_FRI,
      },
      txs,
    );

    expect(res.totalActiveDays).toBe(23);
    expect(res.operatingSpendMinor).toBe(3900); // 600 + 1800 + 1500
    expect(res.offDaySpendMinor).toBe(1500);
    expect(res.excludedSpendMinor).toBe(20000);
    expect(res.refundCreditMinor).toBe(1000);
    expect(res.remainingPoolMinor).toBe(23000 - 3900);
    expect(res.isOverrun).toBe(false);

    const dec1 = res.daily.find((d) => d.date === '2026-12-01');
    const dec2 = res.daily.find((d) => d.date === '2026-12-02');
    const dec5 = res.daily.find((d) => d.date === '2026-12-05');
    expect(dec1?.endOfDayRolloverMinor).toBe(400);
    expect(dec2?.effectiveAllowanceMinor).toBe(1400);
    expect(dec2?.endOfDayRolloverMinor).toBe(-400);
    expect(dec5?.isActiveDay).toBe(false);
    expect(dec5?.offDaySpendMinor).toBe(1500);
  });

  it('detects monthly overrun and recommends budget adjustment vs lock mode', () => {
    const res = computeMonthlyRollover(
      {
        monthKey: '2026-12',
        initialAssignedMinor: 10000,
        currentAssignedMinor: 10000,
        activeDaysMask: ACTIVE_DAYS_ALL,
        budgetLocked: true,
      },
      [
        {
          id: '1',
          logicalDate: '2026-12-10',
          homeAmountMinor: 12500,
          entryType: 'PURCHASE',
          isExcludedLarge: false,
          status: 'APPROVED',
          category: 'GROCERIES',
          merchantName: 'metro',
        },
      ],
    );

    expect(res.isOverrun).toBe(true);
    expect(res.overrunMinor).toBe(2500);
    expect(res.recommendedBudgetMinor).toBe(12500);
    expect(res.budgetLocked).toBe(true);
    expect(shouldAutoExcludeLargePurchase(15000, 100000, 15000)).toBe(true);
    expect(shouldAutoExcludeLargePurchase(4100, 10000, 15000)).toBe(true); // >40% of $100 budget
    expect(shouldAutoExcludeLargePurchase(3900, 10000, 15000)).toBe(false);
  });

  it('serves GET /api/v1/stats?month=YYYY-MM with include_excluded toggle', async () => {
    const db = new TuduDatabase(':memory:');
    const config = loadConfig({
      NODE_ENV: 'test',
      TUDU_API_TOKEN: TEST_TOKEN,
      TUDU_DB_PATH: ':memory:',
    });
    const app = createApp(config, { database: db });

    try {
      const envId = generateUuidV7();
      await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'envelope',
              entity_id: envId,
              op: 'upsert',
              payload: { name: 'Operating' },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'budget_allocation',
              entity_id: generateUuidV7(),
              op: 'upsert',
              logical_date: '2026-12-01',
              payload: {
                envelope_id: envId,
                month_key: '2026-12',
                start_date: '2026-12-01',
                end_date: '2026-12-31',
                initial_assigned_minor: 50000,
                current_assigned_minor: 50000,
                active_days_mask: 62,
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'transaction',
              entity_id: generateUuidV7(),
              op: 'upsert',
              logical_date: '2026-12-10',
              payload: {
                envelope_id: envId,
                amount_minor: 2500,
                home_amount_minor: 2500,
                status: 'APPROVED',
                occurred_at_utc: Date.parse('2026-12-10T15:00:00Z'),
                tz_iana: 'America/Toronto',
                logical_date: '2026-12-10',
                metadata_json: JSON.stringify({
                  category: 'DINING',
                  canonical_merchant: 'shawarma palace',
                }),
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'transaction',
              entity_id: generateUuidV7(),
              op: 'upsert',
              logical_date: '2026-12-11',
              payload: {
                envelope_id: envId,
                amount_minor: 30000,
                home_amount_minor: 30000,
                is_excluded_large: 1,
                status: 'APPROVED',
                occurred_at_utc: Date.parse('2026-12-11T15:00:00Z'),
                tz_iana: 'America/Toronto',
                logical_date: '2026-12-11',
                metadata_json: JSON.stringify({
                  category: 'SHOPPING',
                  canonical_merchant: 'amazon',
                }),
              },
            },
          ],
        });

      const statsDefault = await request(app)
        .get('/api/v1/stats?month=2026-12')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(statsDefault.status).toBe(200);
      expect(statsDefault.body.hero.displayedSpendMinor).toBe(2500);
      expect(statsDefault.body.hero.excludedSpendMinor).toBe(30000);
      expect(statsDefault.body.sixMonthComparison).toHaveLength(6);

      const statsIncluded = await request(app)
        .get('/api/v1/stats?month=2026-12&include_excluded=true')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(statsIncluded.status).toBe(200);
      expect(statsIncluded.body.hero.displayedSpendMinor).toBe(32500);
      expect(statsIncluded.body.virtual_round_up_minor).toBe(0);
    } finally {
      db.close();
    }
  });

  it('enforces rolloverCeilingMinor, overspendHandling=reset_at_cutoff, and integer virtual round-up math', () => {
    // Dec 2026: 23 active weekdays; $230.00 -> $10.00 (1000 cents) per active day
    const txs: BudgetTransactionInput[] = [
      {
        id: 'r1',
        logicalDate: '2026-12-01', // Tue: spend $2.00 -> raw surplus +$8.00 -> capped at $5.00
        homeAmountMinor: 200,
        entryType: 'PURCHASE',
        isExcludedLarge: false,
        status: 'POSTED',
        category: 'COFFEE',
        merchantName: 'tim hortons',
      },
      {
        id: 'r2',
        logicalDate: '2026-12-02', // Wed: effective $10+$5=$15, spend $22 -> -$7.00 overspend
        homeAmountMinor: 2200,
        entryType: 'PURCHASE',
        isExcludedLarge: false,
        status: 'POSTED',
        category: 'DINING',
        merchantName: 'bistro',
      },
    ];

    const withDeduct = computeMonthlyRollover(
      {
        monthKey: '2026-12',
        initialAssignedMinor: 23000,
        currentAssignedMinor: 23000,
        activeDaysMask: ACTIVE_DAYS_MON_FRI,
        rolloverCeilingMinor: 500,
        overspendHandling: 'deduct_next_day',
      },
      txs,
    );
    expect(withDeduct.daily.find((d) => d.date === '2026-12-01')?.endOfDayRolloverMinor).toBe(500);
    expect(withDeduct.daily.find((d) => d.date === '2026-12-02')?.effectiveAllowanceMinor).toBe(1500);
    expect(withDeduct.daily.find((d) => d.date === '2026-12-02')?.endOfDayRolloverMinor).toBe(-700);
    expect(withDeduct.daily.find((d) => d.date === '2026-12-03')?.effectiveAllowanceMinor).toBe(300);

    const withReset = computeMonthlyRollover(
      {
        monthKey: '2026-12',
        initialAssignedMinor: 23000,
        currentAssignedMinor: 23000,
        activeDaysMask: ACTIVE_DAYS_MON_FRI,
        rolloverCeilingMinor: 500,
        overspendHandling: 'reset_at_cutoff',
      },
      txs,
    );
    expect(withReset.daily.find((d) => d.date === '2026-12-01')?.endOfDayRolloverMinor).toBe(500);
    expect(withReset.daily.find((d) => d.date === '2026-12-02')?.endOfDayRolloverMinor).toBe(0);
    expect(withReset.daily.find((d) => d.date === '2026-12-03')?.effectiveAllowanceMinor).toBe(1000);
    // Monthly pool still reflects total operating spend
    expect(withReset.remainingPoolMinor).toBe(23000 - 2400);

    // Virtual round-up strict integer minor-unit math
    expect(computeVirtualRoundUpMinor([])).toBe(0);
    expect(computeVirtualRoundUpMinor([500, 1000, 0])).toBe(0);
    expect(computeVirtualRoundUpMinor([450, 625, 401, -325])).toBe(50 + 75 + 99 + 75);
  });

  it('applies user_settings.spend_settings_json and returns virtual_round_up_minor on GET /api/v1/spend/stats', async () => {
    const db = new TuduDatabase(':memory:');
    const config = loadConfig({
      NODE_ENV: 'test',
      TUDU_API_TOKEN: TEST_TOKEN,
      TUDU_DB_PATH: ':memory:',
    });
    const app = createApp(config, { database: db });

    try {
      const envId = generateUuidV7();
      await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'user_settings',
              entity_id: 'default',
              op: 'upsert',
              payload: {
                spend_settings_json: JSON.stringify({
                  rollover_enabled: true,
                  rollover_ceiling_minor: 300,
                  overspend_handling: 'reset_at_cutoff',
                  round_up_spare_change: true,
                }),
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'envelope',
              entity_id: envId,
              op: 'upsert',
              payload: { name: 'Operating' },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'budget_allocation',
              entity_id: generateUuidV7(),
              op: 'upsert',
              logical_date: '2026-12-01',
              payload: {
                envelope_id: envId,
                month_key: '2026-12',
                start_date: '2026-12-01',
                end_date: '2026-12-31',
                initial_assigned_minor: 23000,
                current_assigned_minor: 23000,
                active_days_mask: 62,
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'transaction',
              entity_id: generateUuidV7(),
              op: 'upsert',
              logical_date: '2026-12-01',
              payload: {
                envelope_id: envId,
                amount_minor: 450,
                home_amount_minor: 450,
                status: 'POSTED',
                occurred_at_utc: Date.parse('2026-12-01T15:00:00Z'),
                tz_iana: 'America/Toronto',
                logical_date: '2026-12-01',
                metadata_json: JSON.stringify({ category: 'COFFEE', canonical_merchant: 'tim hortons' }),
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'transaction',
              entity_id: generateUuidV7(),
              op: 'upsert',
              logical_date: '2026-12-02',
              payload: {
                envelope_id: envId,
                amount_minor: 1875,
                home_amount_minor: 1875,
                status: 'POSTED',
                occurred_at_utc: Date.parse('2026-12-02T15:00:00Z'),
                tz_iana: 'America/Toronto',
                logical_date: '2026-12-02',
                metadata_json: JSON.stringify({ category: 'DINING', canonical_merchant: 'bistro' }),
              },
            },
          ],
        });

      const statsRes = await request(app)
        .get('/api/v1/spend/stats?month=2026-12')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(statsRes.status).toBe(200);
      // 450 -> +50, 1875 -> +25 => 75 cents virtual round-up
      expect(statsRes.body.virtual_round_up_minor).toBe(75);
      // Rollover ceiling 300 capped Dec 1 surplus (1000 - 450 = 550 -> 300)
      const dec1 = statsRes.body.dailyPace.find((d: { date: string }) => d.date === '2026-12-01');
      const dec2 = statsRes.body.dailyPace.find((d: { date: string }) => d.date === '2026-12-02');
      expect(dec1.endOfDayRolloverMinor).toBe(300);
      // Dec 2 overspent (1300 - 1875 = -575) -> reset_at_cutoff resets to 0
      expect(dec2.endOfDayRolloverMinor).toBe(0);
    } finally {
      db.close();
    }
  });
});
