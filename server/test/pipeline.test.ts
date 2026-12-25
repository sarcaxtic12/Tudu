import request from 'supertest';
import { describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { loadConfig } from '../src/config.js';
import {
  categorizeMerchant,
  scrubPii,
  type GeminiCategorizerClient,
  type GeminiCategorizeRequest,
} from '../src/domain/categorizer.js';
import { reconcileCibcCsv } from '../src/domain/csvReconciler.js';
import { evaluateDedup, type DedupCandidate } from '../src/domain/dedupEngine.js';
import {
  computeMerchantSimilarity,
  normalizeCanadianMerchant,
} from '../src/domain/merchantNormalizer.js';
import { filterAndParseNotification } from '../src/domain/nonPurchaseFilter.js';
import { TuduDatabase } from '../src/storage/db.js';
import { SpendRepo } from '../src/storage/spendRepo.js';

const TEST_TOKEN = 'test-pipe-token-0123456789abcdef0123456789abcdef';

describe('Canadian Transaction Pipeline', () => {
  describe('Bilingual EN/FR Non-Purchase Filter (Gates 0-8)', () => {
    it('drops redacted, OTP, security, fraud, declined, reminder, transfer, and $1 verify holds', () => {
      const cases = [
        { body: 'Sensitive notification content hidden', expected: 'DROPPED_REDACTED' },
        { body: 'Your CIBC one-time verification code is 849201', expected: 'DROPPED_OTP' },
        { body: 'Votre code de vérification est 123456', expected: 'DROPPED_OTP' },
        { body: 'New sign-in detected on your CIBC account', expected: 'DROPPED_SECURITY' },
        { body: 'Did you make this purchase of $450.00? Reply YES or NO', expected: 'DROPPED_FRAUD_PROMPT' },
        { body: 'Transaction refusée: fonds insuffisants', expected: 'DROPPED_DECLINED' },
        { body: 'Your CIBC e-statement is ready. Payment due Jan 5', expected: 'DROPPED_REMINDER' },
        { body: 'Interac e-Transfer of $100.00 deposited into your account', expected: 'DROPPED_TRANSFER' },
        { body: 'A purchase of $1.00 was made at SPOTIFY CHECK on card ending in 4321', expected: 'DROPPED_CARD_VERIFY' },
      ];

      for (const c of cases) {
        const res = filterAndParseNotification({
          packageName: 'com.cibc.android.mobi',
          title: 'CIBC',
          body: c.body,
          postedAtUtc: 1765740000000,
        });
        expect(res.decision).toBe(c.expected);
        expect(res.shouldDrop).toBe(true);
      }
    });

    it('isolates REFUND_CREDIT, suppresses PREAUTH_RELEASE, and preserves TRANSIT_TAP_HOLD', () => {
      const refund = filterAndParseNotification({
        packageName: 'com.cibc.android.mobi',
        title: 'CIBC',
        body: 'A refund of $24.99 was credited to your card ending in 4321 from AMAZON.CA',
        postedAtUtc: 1765740000000,
      });
      expect(refund.decision).toBe('REFUND_CREDIT');
      expect(refund.shouldDrop).toBe(false);
      expect(refund.amountMinor).toBe(2499);

      const release = filterAndParseNotification({
        packageName: 'com.cibc.android.mobi',
        title: 'CIBC',
        body: 'Pre-authorization release of $150.00 at SHELL OTTAWA ON',
        postedAtUtc: 1765740000000,
      });
      expect(release.decision).toBe('PREAUTH_RELEASE');

      const transit = filterAndParseNotification({
        packageName: 'com.google.android.apps.walletnfcrel',
        title: 'OCT*A1B2C3D4E5F6',
        body: '$1.00 • Visa •••• 4321',
        postedAtUtc: 1765740000000,
      });
      expect(transit.decision).toBe('TRANSIT_TAP_HOLD');
      expect(transit.shouldDrop).toBe(false);
    });
  });

  describe('12-Step Canadian Merchant Normalizer & Discriminator Guard', () => {
    it('normalizes OC Transpo SRID, French diacritics, POS prefixes, order hashes, phones, cities, and brand aliases', () => {
      expect(normalizeCanadianMerchant('OCT*9F8E7D6C5B4A')).toEqual({
        normalized: 'oc transpo',
        posPrefixHint: 'OCT*',
      });
      expect(normalizeCanadianMerchant('SQ *CAFÉ ÉTOILE #042 MONTREAL QC INC.')).toEqual({
        normalized: 'cafe etoile',
        posPrefixHint: 'SQ *',
      });
      expect(normalizeCanadianMerchant('AMZN MKTP CA*AB12CD34 800-555-0199 QPS')).toEqual({
        normalized: 'amazon',
        posPrefixHint: '',
      });
      expect(normalizeCanadianMerchant('DD *DOORDASH SHAWARMA PALACE OTTAWA ON').posPrefixHint).toBe(
        'DD *',
      );
      expect(normalizeCanadianMerchant('PHARMAPRIX #1234 LAVAL QC LTEE').normalized).toBe(
        'shoppers drug mart',
      );
    });

    it('blocks auto-merge via discriminator guard on COSTCO WHOLESALE vs COSTCO GAS and UBER TRIP vs UBER EATS', () => {
      const costco = computeMerchantSimilarity('costco wholesale', 'costco gas');
      expect(costco.blockedByDiscriminator).toBe(true);
      expect(costco.score).toBe(0.15);

      const uber = computeMerchantSimilarity('uber trip', 'uber eats');
      expect(uber.blockedByDiscriminator).toBe(true);
      expect(uber.score).toBe(0.15);
    });
  });

  describe('1-to-1 Bipartite CIBC-over-Wallet Deduplication', () => {
    const baseUtc = Date.parse('2026-12-14T15:00:00Z');

    it('auto-merges exact CIBC-over-Wallet match and preserves FIFO two $4.50 coffees', () => {
      const wallet1: DedupCandidate = {
        id: 'w1',
        source: 'WALLET',
        amountMinor: 450,
        currencyCode: 'CAD',
        normalizedMerchant: 'tim hortons',
        cardLast4: '4321',
        occurredAtUtc: baseUtc,
        tzIana: 'America/Toronto',
        status: 'PENDING_INBOX',
      };
      const wallet2: DedupCandidate = {
        ...wallet1,
        id: 'w2',
        occurredAtUtc: baseUtc + 15 * 60_000,
      };
      const cibc1: DedupCandidate = {
        id: 'c1',
        source: 'CIBC',
        amountMinor: 450,
        currencyCode: 'CAD',
        normalizedMerchant: 'tim hortons',
        cardLast4: '4321',
        occurredAtUtc: baseUtc + 60_000,
        tzIana: 'America/Toronto',
        status: 'PENDING_INBOX',
      };

      const d1 = evaluateDedup(cibc1, [wallet2, wallet1]);
      expect(d1.action).toBe('AUTO_MERGE');
      expect(d1.matchedCandidateId).toBe('w1'); // FIFO picks earliest

      // Second coffee remains separate if only wallet2 is left and cibc2 arrives
      const cibc2: DedupCandidate = {
        ...cibc1,
        id: 'c2',
        occurredAtUtc: baseUtc + 16 * 60_000,
      };
      const d2 = evaluateDedup(cibc2, [wallet2]);
      expect(d2.action).toBe('AUTO_MERGE');
      expect(d2.matchedCandidateId).toBe('w2');
    });

    it('handles gas pump PROVISIONAL_HOLD, transit $1 TRANSIT_TAP_HOLD, post-tap tip, and FX spread', () => {
      const gasHold: DedupCandidate = {
        id: 'g1',
        source: 'WALLET',
        amountMinor: 15000,
        currencyCode: 'CAD',
        normalizedMerchant: 'shell',
        cardLast4: '4321',
        occurredAtUtc: baseUtc,
        tzIana: 'America/Toronto',
        status: 'PROVISIONAL_HOLD',
      };
      const gasFinal: DedupCandidate = {
        id: 'g2',
        source: 'CIBC',
        amountMinor: 6240,
        currencyCode: 'CAD',
        normalizedMerchant: 'shell',
        cardLast4: '4321',
        occurredAtUtc: baseUtc + 5 * 60_000,
        tzIana: 'America/Toronto',
        status: 'PENDING_INBOX',
      };
      const gasDec = evaluateDedup(gasFinal, [gasHold]);
      expect(gasDec.action).toBe('SUPERSEDE_HOLD');
      expect(gasDec.winningAmountMinor).toBe(6240);

      const transitHold: DedupCandidate = {
        id: 't1',
        source: 'WALLET',
        amountMinor: 100,
        currencyCode: 'CAD',
        normalizedMerchant: 'oc transpo',
        cardLast4: '4321',
        occurredAtUtc: baseUtc,
        tzIana: 'America/Toronto',
        status: 'TRANSIT_TAP_HOLD',
      };
      const transitSettled: DedupCandidate = {
        id: 't2',
        source: 'CIBC',
        amountMinor: 385,
        currencyCode: 'CAD',
        normalizedMerchant: 'oc transpo',
        cardLast4: '4321',
        occurredAtUtc: baseUtc + 12 * 3_600_000,
        tzIana: 'America/Toronto',
        status: 'PENDING_INBOX',
      };
      expect(evaluateDedup(transitSettled, [transitHold]).action).toBe('SUPERSEDE_HOLD');

      // Post-tap tip: $40.00 wallet tap -> $48.00 CIBC (1.20x)
      const tipWallet: DedupCandidate = {
        id: 'tip1',
        source: 'WALLET',
        amountMinor: 4000,
        currencyCode: 'CAD',
        normalizedMerchant: 'bistro du coin',
        cardLast4: '4321',
        occurredAtUtc: baseUtc,
        tzIana: 'America/Toronto',
        status: 'PENDING_INBOX',
      };
      const tipCibc: DedupCandidate = {
        ...tipWallet,
        id: 'tip2',
        source: 'CIBC',
        amountMinor: 4800,
        occurredAtUtc: baseUtc + 30 * 60_000,
      };
      const tipDec = evaluateDedup(tipCibc, [tipWallet]);
      expect(tipDec.action).toBe('AUTO_MERGE');
      expect(tipDec.winningAmountMinor).toBe(4800);

      // FX: USD $10.00 Wallet -> CAD $14.15 CIBC (rate 1.38 * 1.025 = 14.145)
      const fxWallet: DedupCandidate = {
        id: 'fx1',
        source: 'WALLET',
        amountMinor: 1000,
        currencyCode: 'USD',
        normalizedMerchant: 'blue bottle coffee',
        cardLast4: '4321',
        occurredAtUtc: baseUtc,
        tzIana: 'America/Toronto',
        status: 'PENDING_INBOX',
        fxRateToCad: 1.38,
      };
      const fxCibc: DedupCandidate = {
        ...fxWallet,
        id: 'fx2',
        source: 'CIBC',
        amountMinor: 1415,
        currencyCode: 'CAD',
        occurredAtUtc: baseUtc + 2 * 60_000,
      };
      expect(evaluateDedup(fxCibc, [fxWallet]).action).toBe('AUTO_MERGE');
    });
  });

  describe('3-Tier Categorizer, PII Scrubbing & Tier 1.5 Write-Back', () => {
    it('scrubs PII before Tier 3 Gemini calls and writes back to cache only when confidence >= 0.85 and non-ambiguous', async () => {
      expect(scrubPii('john.doe@example.com K1A 0B1 613-555-1234 ending in 4321')).toBe(
        '[EMAIL] [POSTAL] [PHONE] [ACCT]',
      );

      const db = new TuduDatabase(':memory:');
      const spendRepo = new SpendRepo(db);
      const calls: GeminiCategorizeRequest[] = [];
      const mockGemini: GeminiCategorizerClient = {
        async categorize(req) {
          calls.push(req);
          if (req.scrubbedMerchant.includes('ambiguous')) {
            return {
              canonicalMerchantName: 'Ambiguous Mart',
              coreCategory: 'SHOPPING',
              subcategory: null,
              confidence: 0.92,
              isAmbiguous: true,
            };
          }
          return {
            canonicalMerchantName: 'Artisan Roasters',
            coreCategory: 'PERSONAL',
            subcategory: 'gifts',
            confidence: 0.91,
            isAmbiguous: false,
          };
        },
      };

      try {
        // Non-ambiguous >= 0.85 writes back to Tier 1.5 cache
        const r1 = await categorizeMerchant(
          {
            normalizedMerchant: 'zyx artisan studio 613-555-9999',
            posPrefixHint: '',
            amountMinor: 3500,
          },
          spendRepo,
          mockGemini,
        );
        expect(r1.tier).toBe('TIER_3');
        expect(r1.wroteToCache).toBe(true);
        expect(calls[0]?.scrubbedMerchant).not.toContain('613-555-9999');

        // Second lookup hits Tier 1.5 cache without calling Gemini
        const r2 = await categorizeMerchant(
          {
            normalizedMerchant: 'zyx artisan studio 613-555-9999',
            posPrefixHint: '',
            amountMinor: 3500,
          },
          spendRepo,
          mockGemini,
        );
        expect(r2.tier).toBe('TIER_1_5');
        expect(calls).toHaveLength(1);

        // Ambiguous merchant does NOT write back to cache
        const r3 = await categorizeMerchant(
          {
            normalizedMerchant: 'ambiguous supercenter',
            posPrefixHint: '',
            amountMinor: 5000,
          },
          spendRepo,
          mockGemini,
        );
        expect(r3.tier).toBe('TIER_3');
        expect(r3.wroteToCache).toBe(false);
      } finally {
        db.close();
      }
    });
  });

  describe('CIBC CSV Reconciler & Inbox approve-all / unmerge HTTP flow', () => {
    it('reconciles CIBC CSV statements with integer cents', () => {
      const csv = [
        '2026-12-10,"TIM HORTONS #1234 OTTAWA ON",4.50,,4321',
        '2026-12-11,"FARM BOY #42 OTTAWA ON",54.25,,4321',
        '2026-12-12,"AMAZON.CA REFUND",,19.99,4321',
      ].join('\n');

      const result = reconcileCibcCsv(csv, [
        {
          id: 'tx-1',
          logicalDate: '2026-12-10',
          amountMinor: 450,
          normalizedMerchant: 'tim hortons',
          status: 'APPROVED',
        },
      ]);

      expect(result.matched).toHaveLength(1);
      expect(result.matched[0]?.matchedTransactionId).toBe('tx-1');
      expect(result.unmatchedPurchases).toHaveLength(1);
      expect(result.unmatchedPurchases[0]?.amountMinor).toBe(5425);
      expect(result.refunds).toHaveLength(1);
      expect(result.refunds[0]?.amountMinor).toBe(1999);
    });

    it('supports notification ingest, auto-merge, unmerge, and approve-all via HTTP', async () => {
      const db = new TuduDatabase(':memory:');
      const config = loadConfig({
        NODE_ENV: 'test',
        TUDU_API_TOKEN: TEST_TOKEN,
        TUDU_DB_PATH: ':memory:',
      });
      const app = createApp(config, { database: db });

      try {
        const t0 = Date.parse('2026-12-14T15:00:00Z');
        const wRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Tim Hortons',
            body: '$4.50 • Visa •••• 4321',
            posted_at_utc: t0,
            tz_iana: 'America/Toronto',
          });
        expect(wRes.status).toBe(201);
        expect(wRes.body.status).toBe('pending_inbox');

        const cRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.cibc.android.mobi',
            title: 'CIBC',
            body: 'A purchase of $4.50 was made at TIM HORTONS #1234 on your CIBC card ending in 4321',
            posted_at_utc: t0 + 30_000,
            tz_iana: 'America/Toronto',
          });
        expect(cRes.status).toBe(201);
        expect(cRes.body.status).toBe('auto_merged');

        // Unmerge restores both to PENDING_INBOX
        const unmergeRes = await request(app)
          .post(`/api/v1/inbox/${cRes.body.pair_id}/unmerge`)
          .set('Authorization', `Bearer ${TEST_TOKEN}`);
        expect(unmergeRes.status).toBe(200);
        expect(unmergeRes.body.status).toBe('UNMERGED');

        // Approve-all approves both pending transactions
        const approveRes = await request(app)
          .post('/api/v1/inbox/approve-all')
          .set('Authorization', `Bearer ${TEST_TOKEN}`);
        expect(approveRes.status).toBe(200);
        expect(approveRes.body.approved_count).toBe(2);
      } finally {
        db.close();
      }
    });

    it('enforces fail-closed auth and supports inbox dismissal, pair resolution, multi-category splits with sum integrity, and raw notification log', async () => {
      const db = new TuduDatabase(':memory:');
      const config = loadConfig({
        NODE_ENV: 'test',
        TUDU_API_TOKEN: TEST_TOKEN,
        TUDU_DB_PATH: ':memory:',
      });
      const app = createApp(config, { database: db });

      try {
        // Fail-closed 401 checks on new endpoints
        expect((await request(app).post('/api/v1/inbox/tx-1/dismiss').send({})).status).toBe(401);
        expect((await request(app).get('/api/v1/transactions/tx-1/splits')).status).toBe(401);
        expect((await request(app).put('/api/v1/transactions/tx-1/splits').send({ splits: [] })).status).toBe(401);
        expect((await request(app).get('/api/v1/notifications/raw-log')).status).toBe(401);

        const t0 = Date.parse('2026-12-14T15:00:00Z');
        // Ingest 1 dropped OTP + 2 purchases
        await request(app)
          .post('/api/v1/ingest/notification')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.cibc.android.mobi',
            title: 'CIBC',
            body: 'Your CIBC one-time verification code is 123456',
            posted_at_utc: t0,
            tz_iana: 'America/Toronto',
          });

        const tx1Res = await request(app)
          .post('/api/v1/ingest/notification')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Costco Wholesale',
            body: '$100.00 • Visa •••• 4321',
            posted_at_utc: t0 + 10_000,
            tz_iana: 'America/Toronto',
          });
        expect(tx1Res.status).toBe(201);
        const tx1Id = tx1Res.body.transaction_id as string;

        const tx2Res = await request(app)
          .post('/api/v1/ingest/notification')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Starbucks',
            body: '$6.25 • Visa •••• 4321',
            posted_at_utc: t0 + 20_000,
            tz_iana: 'America/Toronto',
          });
        expect(tx2Res.status).toBe(201);
        const tx2Id = tx2Res.body.transaction_id as string;

        // Dismiss tx2 and confirm it leaves the pending inbox
        const dismissRes = await request(app)
          .post(`/api/v1/inbox/${tx2Id}/dismiss`)
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({ reason: 'duplicate alert' });
        expect(dismissRes.status).toBe(200);
        expect(dismissRes.body.transaction.status).toBe('DISMISSED');

        const inboxAfterDismiss = await request(app)
          .get('/api/v1/inbox')
          .set('Authorization', `Bearer ${TEST_TOKEN}`);
        expect(inboxAfterDismiss.status).toBe(200);
        expect(inboxAfterDismiss.body.items.map((i: { id: string }) => i.id)).toEqual([tx1Id]);

        // Reject split whose sum != parent amount (10000 cents)
        const badSplitRes = await request(app)
          .put(`/api/v1/transactions/${tx1Id}/splits`)
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            splits: [
              { category_id: 'GROCERIES', amount_minor: 6000 },
              { category_id: 'SHOPPING', amount_minor: 3500 },
            ],
          });
        expect(badSplitRes.status).toBe(400);
        expect(badSplitRes.body.expected_minor).toBe(10000);
        expect(badSplitRes.body.actual_minor).toBe(9500);

        // Accept valid multi-category split summing exactly to 10000 cents
        const goodSplitRes = await request(app)
          .put(`/api/v1/transactions/${tx1Id}/splits`)
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            splits: [
              { category_id: 'GROCERIES', amount_minor: 6500 },
              { category_id: 'SHOPPING', amount_minor: 3500 },
            ],
          });
        expect(goodSplitRes.status).toBe(200);
        expect(goodSplitRes.body.splits).toHaveLength(2);

        const getSplitsRes = await request(app)
          .get(`/api/v1/transactions/${tx1Id}/splits`)
          .set('Authorization', `Bearer ${TEST_TOKEN}`);
        expect(getSplitsRes.status).toBe(200);
        expect(getSplitsRes.body.splits).toHaveLength(2);

        // Reject malformed unified inbox payloads (must NOT silently approve all)
        expect(
          (
            await request(app)
              .post('/api/v1/spend/inbox/approve')
              .set('Authorization', `Bearer ${TEST_TOKEN}`)
              .send({})
          ).status,
        ).toBe(400);
        expect(
          (
            await request(app)
              .post('/api/v1/spend/inbox/approve')
              .set('Authorization', `Bearer ${TEST_TOKEN}`)
              .send({ approve_all: false })
          ).status,
        ).toBe(400);

        // Approve tx1 via unified endpoint and verify stats attributes splits accurately
        const approveUnified = await request(app)
          .post('/api/v1/spend/inbox/approve')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({ transaction_id: tx1Id, action: 'approve' });
        expect(approveUnified.status).toBe(200);
        expect(approveUnified.body.transaction.status).toBe('APPROVED');

        const statsRes = await request(app)
          .get('/api/v1/spend/stats?month=2026-12')
          .set('Authorization', `Bearer ${TEST_TOKEN}`);
        expect(statsRes.status).toBe(200);
        const byCat = Object.fromEntries(
          (statsRes.body.categoryBreakdown as Array<{ category: string; totalMinor: number }>).map(
            (c) => [c.category, c.totalMinor],
          ),
        );
        expect(byCat.GROCERIES).toBe(6500);
        expect(byCat.SHOPPING).toBe(3500);

        // Raw notification capture log returns all 3 events newest-first and supports filtering
        const rawAll = await request(app)
          .get('/api/v1/notifications/raw-log?limit=2')
          .set('Authorization', `Bearer ${TEST_TOKEN}`);
        expect(rawAll.status).toBe(200);
        expect(rawAll.body.events).toHaveLength(2);
        expect(rawAll.body.has_more).toBe(true);
        expect(rawAll.body.events[0].linked_transaction_id).toBe(tx2Id);

        const rawDropped = await request(app)
          .get('/api/v1/notifications/raw-log?filter_status=DROPPED_OTP')
          .set('Authorization', `Bearer ${TEST_TOKEN}`);
        expect(rawDropped.status).toBe(200);
        expect(rawDropped.body.events).toHaveLength(1);
        expect(rawDropped.body.events[0].linked_transaction_id).toBeNull();
      } finally {
        db.close();
      }
    });

    it('honors spend_settings_json for auto-approve, auto-tag toggle, card hold toggle, hold auto-release, and POST /api/v1/spend/reset', async () => {
      const db = new TuduDatabase(':memory:');
      const config = loadConfig({
        NODE_ENV: 'test',
        TUDU_API_TOKEN: TEST_TOKEN,
        TUDU_DB_PATH: ':memory:',
      });
      const app = createApp(config, { database: db });
      const spendRepo = new SpendRepo(db);

      const setSpendSettings = async (settings: Record<string, unknown>) => {
        const res = await request(app)
          .post('/api/v1/sync/push')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            client_id: 'pixel-9',
            mutations: [
              {
                mutation_id: `mut-${Date.now()}-${Math.random()}`,
                entity_type: 'user_settings',
                entity_id: 'default',
                op: 'upsert',
                payload: {
                  spend_settings_json: JSON.stringify(settings),
                },
              },
            ],
          });
        expect(res.status).toBe(200);
      };

      try {
        // 1. require_pending_approval=false auto-approves high-confidence non-excluded captures to POSTED
        await setSpendSettings({
          require_pending_approval: false,
          auto_tag_by_merchant: true,
          auto_detect_card_holds: true,
          hold_auto_release_hours: 48,
        });

        const nowUtc = Date.now();
        const highConfRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Tim Hortons',
            body: '$4.75 • Visa •••• 4321',
            posted_at_utc: nowUtc - 60_000,
            tz_iana: 'America/Toronto',
          });
        expect(highConfRes.status).toBe(201);
        expect(highConfRes.body.status).toBe('posted');
        expect(spendRepo.getTransactionById(highConfRes.body.transaction_id)?.status).toBe('POSTED');

        // Low-confidence unknown merchant stays PENDING_INBOX even with require_pending_approval=false
        const lowConfRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Zyx Mystery Vendor',
            body: '$12.00 • Visa •••• 4321',
            posted_at_utc: nowUtc - 50_000,
            tz_iana: 'America/Toronto',
          });
        expect(lowConfRes.status).toBe(201);
        expect(lowConfRes.body.status).toBe('pending_inbox');
        expect(spendRepo.getTransactionById(lowConfRes.body.transaction_id)?.status).toBe('PENDING_INBOX');

        // Large excluded purchase ($200 >= $150) stays PENDING_INBOX even with high confidence
        const largeRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Loblaws',
            body: '$200.00 • Visa •••• 4321',
            posted_at_utc: nowUtc - 40_000,
            tz_iana: 'America/Toronto',
          });
        expect(largeRes.status).toBe(201);
        expect(largeRes.body.status).toBe('pending_inbox');
        expect(spendRepo.getTransactionById(largeRes.body.transaction_id)?.is_excluded_large).toBe(1);

        // 2. Stale unmatched hold older than 48h auto-releases on GET /api/v1/inbox while fresh hold stays
        const staleHoldRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Shell',
            body: '$100.00 • Visa •••• 4321',
            posted_at_utc: nowUtc - 50 * 3_600_000, // 50h old (> 48h window)
            tz_iana: 'America/Toronto',
          });
        expect(staleHoldRes.status).toBe(201);
        const staleHoldId = staleHoldRes.body.transaction_id as string;
        expect(spendRepo.getTransactionById(staleHoldId)?.status).toBe('PROVISIONAL_HOLD');

        const freshHoldRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Esso',
            body: '$100.00 • Visa •••• 4321',
            posted_at_utc: nowUtc - 10 * 3_600_000, // 10h old (< 48h window)
            tz_iana: 'America/Toronto',
          });
        expect(freshHoldRes.status).toBe(201);
        const freshHoldId = freshHoldRes.body.transaction_id as string;

        const inboxRes = await request(app)
          .get('/api/v1/inbox')
          .set('Authorization', `Bearer ${TEST_TOKEN}`);
        expect(inboxRes.status).toBe(200);
        expect(spendRepo.getTransactionById(staleHoldId)?.status).toBe('PREAUTH_RELEASE');
        expect(spendRepo.getTransactionById(freshHoldId)?.status).toBe('PROVISIONAL_HOLD');
        const inboxIds = inboxRes.body.items.map((i: { id: string }) => i.id);
        expect(inboxIds).not.toContain(staleHoldId);
        expect(inboxIds).toContain(freshHoldId);

        // 3. auto_tag_by_merchant=false skips categorization & auto_detect_card_holds=false skips hold tagging
        await setSpendSettings({
          require_pending_approval: true,
          auto_tag_by_merchant: false,
          auto_detect_card_holds: false,
          hold_auto_release_hours: 72,
        });

        const noTagHoldRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Petro Canada',
            body: '$100.00 • Visa •••• 4321',
            posted_at_utc: nowUtc - 10_000,
            tz_iana: 'America/Toronto',
          });
        expect(noTagHoldRes.status).toBe(201);
        expect(noTagHoldRes.body.categorization.coreCategory).toBe('UNCATEGORIZED');
        expect(noTagHoldRes.body.categorization.confidence).toBe(0);
        expect(spendRepo.getTransactionById(noTagHoldRes.body.transaction_id)?.status).toBe('PENDING_INBOX');

        // 4. POST /api/v1/spend/reset: requires auth + { confirm: true }, soft-deletes active txs & resets checkpoints
        expect((await request(app).post('/api/v1/spend/reset').send({ confirm: true })).status).toBe(401);
        expect(
          (
            await request(app)
              .post('/api/v1/spend/reset')
              .set('Authorization', `Bearer ${TEST_TOKEN}`)
              .send({ confirm: false })
          ).status,
        ).toBe(400);

        // Seed a balance checkpoint to verify reset clears it
        const envId = 'env-reset-test';
        spendRepo.upsertEnvelope({ id: envId, name: 'Operating' }, 1);
        db.db
          .prepare(
            `INSERT INTO balance_checkpoints (client_id, envelope_id, as_of_date, opening_balance_minor, as_of_server_seq)
             VALUES ('pixel-9', ?, '2026-10-01', 9900, 1)`,
          )
          .run(envId);

        const seqBeforeReset = Number(
          db.getRow('SELECT COALESCE(MAX(server_seq), 0) AS s FROM sync_changelog')?.s ?? 0,
        );
        const resetRes = await request(app)
          .post('/api/v1/spend/reset')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({ confirm: true });
        expect(resetRes.status).toBe(200);
        expect(resetRes.body.ok).toBe(true);
        expect(resetRes.body.cleared_transactions).toBe(6);

        expect(spendRepo.listActiveTransactions()).toHaveLength(0);
        expect(db.getAll('SELECT * FROM balance_checkpoints')).toHaveLength(0);

        // Sync pull after reset receives delete changelog entries for all cleared transactions
        const pullAfterReset = await request(app)
          .get(`/api/v1/sync/pull?cursor=${seqBeforeReset}&floor_date=2020-01-01`)
          .set('Authorization', `Bearer ${TEST_TOKEN}`);
        expect(pullAfterReset.status).toBe(200);
        const deleteEvents = pullAfterReset.body.changes.filter(
          (c: { entity_type: string; op: string }) => c.entity_type === 'transaction' && c.op === 'delete',
        );
        expect(deleteEvents).toHaveLength(6);
      } finally {
        db.close();
      }
    });

    it('applies synced user_settings.preferences_json ignore_keywords, cutoff hour, and large threshold on ingest, CSV, and stats', async () => {
      const db = new TuduDatabase(':memory:');
      const config = loadConfig({
        NODE_ENV: 'test',
        TUDU_API_TOKEN: TEST_TOKEN,
        TUDU_DB_PATH: ':memory:',
      });
      try {
        const app = createApp(config, { database: db });
        const spendRepo = new SpendRepo(db);

        // Sync user_settings preferences: 06:00 cutoff, $50 large threshold, ignore keyword "parking-test"
        const pushRes = await request(app)
          .post('/api/v1/sync/push')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            client_id: 'pixel-prefs-test',
            mutations: [
              {
                mutation_id: '01950000-0000-7000-8000-000000009991',
                entity_type: 'user_settings',
                entity_id: 'default',
                op: 'upsert',
                occurred_at_utc: Date.now(),
                logical_date: '2026-10-15',
                payload: {
                  id: 'default',
                  preferences_json: JSON.stringify({
                    logical_day_cutoff_hour: 6,
                    large_purchase_threshold_minor: 5000,
                    ignore_keywords: ['parking-test'],
                  }),
                },
              },
            ],
          });
        expect(pushRes.status).toBe(200);

        // 1. Notification matching ignore_keywords is dropped as IGNORED_KEYWORD
        const ignoredRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'City Parking-Test Lot',
            body: '$12.00 • Visa •••• 4321',
            posted_at_utc: Date.parse('2026-10-15T15:00:00Z'),
            tz_iana: 'America/Toronto',
          });
        expect(ignoredRes.status).toBe(200);
        expect(ignoredRes.body.status).toBe('dropped');
        expect(ignoredRes.body.filter_status).toBe('IGNORED_KEYWORD');

        // 2. Notification at 05:30 local Toronto (09:30 UTC EDT) uses synced 06:00 cutoff -> logical_date 2026-10-14
        //    and $60.00 (> synced $50 threshold) is flagged is_excluded_large = 1
        const earlyLargeRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Best Buy Canada',
            body: '$60.00 • Visa •••• 4321',
            posted_at_utc: Date.parse('2026-10-15T09:30:00Z'),
            tz_iana: 'America/Toronto',
          });
        expect(earlyLargeRes.status).toBe(201);
        const createdTx = spendRepo.getTransactionById(earlyLargeRes.body.transaction_id);
        expect(createdTx?.logical_date).toBe('2026-10-14');
        expect(createdTx?.is_excluded_large).toBe(1);

        // 3. CIBC CSV import skips ignore_keywords rows, applies synced $50 large threshold,
        //    and emits sync_changelog updates for matched RECONCILED transactions
        const csvPayload = [
          '2026-10-15,CITY PARKING-TEST LOT,14.00,,4321',
          '2026-10-15,CANADIAN TIRE #102,75.00,,4321',
          '2026-10-14,BEST BUY CANADA,60.00,,4321',
        ].join('\n');
        const seqBeforeCsv = Number(
          db.getRow('SELECT COALESCE(MAX(server_seq), 0) AS head FROM sync_changelog')?.head ?? 0,
        );
        const csvRes = await request(app)
          .post('/api/v1/spend/import/cibc-csv')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({ csv: csvPayload, tz_iana: 'America/Toronto' });
        expect(csvRes.status).toBe(200);
        expect(csvRes.body.matched_count).toBe(1);
        expect(csvRes.body.created_pending_count).toBe(1);
        expect(csvRes.body.skipped_rows).toBe(1);
        const csvCreatedTx = spendRepo.getTransactionById(csvRes.body.created_ids[0]);
        expect(csvCreatedTx?.is_excluded_large).toBe(1);
        const reconciledTx = spendRepo.getTransactionById(earlyLargeRes.body.transaction_id);
        expect(reconciledTx?.status).toBe('RECONCILED');
        const pullAfterCsv = await request(app)
          .get(`/api/v1/sync/pull?cursor=${seqBeforeCsv}&floor_date=2026-01-01`)
          .set('Authorization', `Bearer ${TEST_TOKEN}`);
        expect(pullAfterCsv.status).toBe(200);
        expect(
          pullAfterCsv.body.changes.some(
            (c: { entity_type: string; entity_id: string }) =>
              c.entity_type === 'transaction' && c.entity_id === earlyLargeRes.body.transaction_id,
          ),
        ).toBe(true);
      } finally {
        db.close();
      }
    });

    it('auto-approves future captures matching a saved Tier 1 user merchant rule even when require_pending_approval is true', async () => {
      const db = new TuduDatabase(':memory:');
      const config = loadConfig({
        NODE_ENV: 'test',
        TUDU_API_TOKEN: TEST_TOKEN,
        TUDU_DB_PATH: ':memory:',
      });
      try {
        const app = createApp(config, { database: db });
        const spendRepo = new SpendRepo(db);
        const ruleId = '01950000-0000-7000-8000-0000000000a1';
        const pushRes = await request(app)
          .post('/api/v1/sync/push')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            client_id: 'android-test',
            mutations: [
              {
                mutation_id: '01950000-0000-7000-8000-0000000000a2',
                entity_type: 'user_merchant_rule',
                entity_id: ruleId,
                op: 'upsert',
                occurred_at_utc: Date.now(),
                payload: {
                  id: ruleId,
                  normalized_merchant: 'JEAN-TALON CAFETERIA',
                  core_category: 'Dining & Coffee',
                  updated_at_utc: Date.now(),
                },
              },
            ],
          });
        expect(pushRes.status).toBe(200);

        const nowUtc = Date.now();
        const captureRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Jean Talon Cafeteria #04 Montreal QC',
            body: '$9.50 • Visa •••• 4321',
            posted_at_utc: nowUtc - 30_000,
            tz_iana: 'America/Toronto',
          });
        expect(captureRes.status).toBe(201);
        expect(captureRes.body.status).toBe('posted');
        expect(captureRes.body.categorization.tier).toBe('TIER_1');
        expect(captureRes.body.categorization.coreCategory).toBe('DINING');
        expect(captureRes.body.categorization.confidence).toBe(1);

        const savedTx = spendRepo.getTransactionById(captureRes.body.transaction_id);
        expect(savedTx?.status).toBe('POSTED');
        const savedMeta = JSON.parse(savedTx?.metadata_json ?? '{}') as { category?: string };
        expect(savedMeta.category).toBe('Dining & Coffee');

        // Large excluded purchase ($200 >= $150) for the same merchant still requires pending review
        const largeRes = await request(app)
          .post('/api/v1/notifications/ingest')
          .set('Authorization', `Bearer ${TEST_TOKEN}`)
          .send({
            package_name: 'com.google.android.apps.walletnfcrel',
            title: 'Jean Talon Cafeteria',
            body: '$200.00 • Visa •••• 4321',
            posted_at_utc: nowUtc - 10_000,
            tz_iana: 'America/Toronto',
          });
        expect(largeRes.status).toBe(201);
        expect(largeRes.body.status).toBe('pending_inbox');
        expect(spendRepo.getTransactionById(largeRes.body.transaction_id)?.status).toBe('PENDING_INBOX');
      } finally {
        db.close();
      }
    });
  });
});
