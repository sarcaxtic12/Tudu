import crypto from 'node:crypto';
import { Router, type Request, type Response } from 'express';
import { z } from 'zod';
import {
  computeMonthlyStats,
  shouldAutoExcludeLargePurchase,
  type BudgetTransactionInput,
} from '../domain/budgetEngine.js';
import {
  categorizeMerchant,
  type GeminiCategorizerClient,
} from '../domain/categorizer.js';
import { reconcileCibcCsv } from '../domain/csvReconciler.js';
import { evaluateDedup, type DedupCandidate } from '../domain/dedupEngine.js';
import { normalizeCanadianMerchant } from '../domain/merchantNormalizer.js';
import { filterAndParseNotification } from '../domain/nonPurchaseFilter.js';
import { ACTIVE_DAYS_MON_FRI, computeLogicalDate, previousMonths } from '../domain/temporal.js';
import { generateUuidV7 } from '../domain/uuidv7.js';
import type { TuduDatabase } from '../storage/db.js';
import type { SpendRepo, TransactionRecord } from '../storage/spendRepo.js';
import type { SyncRepo } from '../storage/syncRepo.js';

const ingestNotificationSchema = z.object({
  package_name: z.string().min(1),
  channel_id: z.string().nullable().optional(),
  title: z.string().nullable().optional(),
  body: z.string().nullable().optional(),
  posted_at_utc: z.number().int().nonnegative().optional(),
  tz_iana: z.string().min(1).default('America/Toronto'),
  fx_rate_to_cad: z.number().positive().optional(),
});

const approveSingleSchema = z.object({
  category: z.string().min(1).optional(),
  envelope_id: z.string().nullable().optional(),
  is_excluded_large: z.boolean().optional(),
  save_merchant_rule: z.boolean().optional(),
});

const cibcCsvSchema = z.object({
  csv: z.string().min(1),
  tz_iana: z.string().min(1).default('America/Toronto'),
});

interface TxMetadata {
  source?: 'CIBC' | 'WALLET';
  raw_merchant?: string | null;
  normalized_merchant?: string;
  canonical_merchant?: string;
  pos_prefix_hint?: string;
  card_last4?: string | null;
  category?: string;
  subcategory?: string | null;
  categorization_tier?: string;
  confidence?: number;
  is_debit?: boolean;
  merged_from_id?: string | null;
}

function parseTxMetadata(json: string | null): TxMetadata {
  if (!json) return {};
  try {
    return JSON.parse(json) as TxMetadata;
  } catch {
    return {};
  }
}

function txToBudgetInput(tx: TransactionRecord): BudgetTransactionInput {
  const meta = parseTxMetadata(tx.metadata_json);
  return {
    id: tx.id,
    logicalDate: tx.logical_date,
    homeAmountMinor: tx.home_amount_minor,
    entryType: tx.entry_type,
    isExcludedLarge: tx.is_excluded_large === 1,
    status: tx.status,
    category: meta.category ?? 'UNCATEGORIZED',
    merchantName: meta.canonical_merchant ?? meta.normalized_merchant ?? tx.merchant_id ?? 'Unknown',
  };
}

export function createSpendRouter(params: {
  database: TuduDatabase;
  spendRepo: SpendRepo;
  syncRepo: SyncRepo;
  cutoffHour: number;
  largePurchaseThresholdMinor: number;
  geminiClient?: GeminiCategorizerClient | undefined;
}): Router {
  const router = Router();
  const { database, spendRepo, syncRepo, cutoffHour, largePurchaseThresholdMinor, geminiClient } =
    params;

  const handleIngest = async (req: Request, res: Response): Promise<void> => {
    const parsedBody = ingestNotificationSchema.safeParse(req.body);
    if (!parsedBody.success) {
      res.status(400).json({ error: 'Invalid notification payload', details: parsedBody.error.flatten() });
      return;
    }

    const d = parsedBody.data;
    const postedAtUtc = d.posted_at_utc ?? Date.now();
    const tzIana = d.tz_iana;
    const logicalDate = computeLogicalDate(postedAtUtc, tzIana, cutoffHour);

    const payloadSha = crypto
      .createHash('sha256')
      .update(`${d.package_name}|${d.channel_id ?? ''}|${d.title ?? ''}|${d.body ?? ''}|${postedAtUtc}`)
      .digest('hex');

    const filtered = filterAndParseNotification({
      packageName: d.package_name,
      channelId: d.channel_id,
      title: d.title,
      body: d.body,
      postedAtUtc,
      tzIana,
    });

    const rawEventId = generateUuidV7(postedAtUtc);
    const rawInsert = database.withImmediateTransaction(() =>
      spendRepo.insertRawEvent({
        id: rawEventId,
        source: filtered.source,
        package_name: d.package_name,
        channel_id: d.channel_id ?? null,
        payload_sha256: payloadSha,
        raw_title: d.title ?? null,
        raw_body: d.body ?? null,
        posted_at_utc: postedAtUtc,
        filter_status: filtered.decision,
        created_at_utc: Date.now(),
      }),
    );

    if (!rawInsert.inserted) {
      res.status(200).json({
        status: 'duplicate_payload',
        raw_event_id: rawInsert.record.id,
        filter_status: rawInsert.record.filter_status,
      });
      return;
    }

    if (filtered.shouldDrop || filtered.amountMinor === null) {
      res.status(200).json({
        status: 'dropped',
        raw_event_id: rawInsert.record.id,
        filter_status: filtered.decision,
        reason: filtered.reason,
      });
      return;
    }

    const norm = normalizeCanadianMerchant(filtered.rawMerchant ?? '');
    const categorization = await categorizeMerchant(
      {
        normalizedMerchant: norm.normalized,
        posPrefixHint: norm.posPrefixHint,
        amountMinor: filtered.amountMinor,
        instrumentId: filtered.cardLast4,
        nowUtc: postedAtUtc,
      },
      spendRepo,
      geminiClient,
    );

    const result = database.withImmediateTransaction(() => {
      // Look for dedup candidates within [-120h, +3m]
      const windowTxs = spendRepo.listTransactionsInWindow(
        postedAtUtc - 120 * 3_600_000,
        postedAtUtc + 3 * 60_000,
      );

      const candidates: DedupCandidate[] = [];
      for (const tx of windowTxs) {
        if (tx.status === 'MERGED_SECONDARY' || tx.status === 'DISMISSED') continue;
        const meta = parseTxMetadata(tx.metadata_json);
        if (meta.source !== 'CIBC' && meta.source !== 'WALLET') continue;
        candidates.push({
          id: tx.id,
          source: meta.source,
          amountMinor: tx.amount_minor,
          currencyCode: tx.currency_code,
          normalizedMerchant: meta.normalized_merchant ?? '',
          cardLast4: meta.card_last4 ?? null,
          occurredAtUtc: tx.occurred_at_utc,
          tzIana: tx.tz_iana,
          status: tx.status,
          isDebit: meta.is_debit,
        });
      }

      const incomingCandidate: DedupCandidate = {
        id: 'incoming',
        source: filtered.source,
        amountMinor: filtered.amountMinor ?? 0,
        currencyCode: filtered.currencyCode,
        normalizedMerchant: norm.normalized,
        cardLast4: filtered.cardLast4,
        occurredAtUtc: postedAtUtc,
        tzIana,
        status:
          filtered.decision === 'PROVISIONAL_HOLD'
            ? 'PROVISIONAL_HOLD'
            : filtered.decision === 'TRANSIT_TAP_HOLD'
              ? 'TRANSIT_TAP_HOLD'
              : 'PENDING_INBOX',
        isDebit: filtered.isDebit,
        fxRateToCad: d.fx_rate_to_cad,
      };

      const dedup = evaluateDedup(incomingCandidate, candidates);

      if (dedup.action === 'SAME_SOURCE_DUP' && dedup.matchedCandidateId) {
        spendRepo.linkRawEvent(rawEventId, dedup.matchedCandidateId);
        return {
          status: 'same_source_duplicate',
          raw_event_id: rawEventId,
          transaction_id: dedup.matchedCandidateId,
          dedup,
        };
      }

      const monthKey = logicalDate.slice(0, 7);
      const monthBudgets = spendRepo.listBudgetAllocations(monthKey);
      const totalMonthBudget = monthBudgets.reduce((acc, b) => acc + b.current_assigned_minor, 0);
      const isExcludedLarge =
        filtered.decision === 'PURCHASE' &&
        shouldAutoExcludeLargePurchase(
          filtered.amountMinor ?? 0,
          totalMonthBudget,
          largePurchaseThresholdMinor,
        )
          ? 1
          : 0;

      const txId = generateUuidV7(postedAtUtc);
      const initialStatus =
        filtered.decision === 'PREAUTH_RELEASE'
          ? 'PREAUTH_RELEASE'
          : filtered.decision === 'PROVISIONAL_HOLD'
            ? 'PROVISIONAL_HOLD'
            : filtered.decision === 'TRANSIT_TAP_HOLD'
              ? 'TRANSIT_TAP_HOLD'
              : 'PENDING_INBOX';

      const metadata: TxMetadata = {
        source: filtered.source,
        raw_merchant: filtered.rawMerchant,
        normalized_merchant: norm.normalized,
        canonical_merchant: categorization.canonicalMerchantName,
        pos_prefix_hint: norm.posPrefixHint,
        card_last4: filtered.cardLast4,
        category: categorization.coreCategory,
        subcategory: categorization.subcategory,
        categorization_tier: categorization.tier,
        confidence: categorization.confidence,
        is_debit: filtered.isDebit,
      };

      const nextSeqHint = syncRepo.getHeadSeq() + 1;
      const createdTx = spendRepo.upsertTransaction(
        {
          id: txId,
          merchant_id: norm.normalized || null,
          entry_type: filtered.decision === 'REFUND_CREDIT' ? 'REFUND_CREDIT' : 'PURCHASE',
          tx_kind: filtered.decision === 'REFUND_CREDIT' ? 'CREDIT' : 'EXPENSE',
          amount_minor: filtered.amountMinor ?? 0,
          currency_code: filtered.currencyCode,
          home_amount_minor: filtered.amountMinor ?? 0,
          is_excluded_large: isExcludedLarge,
          status: initialStatus,
          fx_status: filtered.currencyCode === 'CAD' ? 'DOMESTIC' : 'FOREIGN_PENDING',
          occurred_at_utc: postedAtUtc,
          tz_iana: tzIana,
          logical_date: logicalDate,
          metadata_json: JSON.stringify(metadata),
        },
        nextSeqHint,
      );
      spendRepo.linkRawEvent(rawEventId, createdTx.id);

      const seq = syncRepo.recordChangeAndEvent({
        entityType: 'transaction',
        entityId: createdTx.id,
        op: 'upsert',
        version: createdTx.version,
        logicalDate: createdTx.logical_date,
        occurredAtUtc: postedAtUtc,
        payload: createdTx,
        eventType: 'transaction.ingested',
      });
      database.db.prepare('UPDATE transactions SET server_seq = ? WHERE id = ?').run(seq, createdTx.id);

      if (
        (dedup.action === 'AUTO_MERGE' || dedup.action === 'SUPERSEDE_HOLD') &&
        dedup.matchedCandidateId
      ) {
        const matched = spendRepo.getTransactionById(dedup.matchedCandidateId);
        if (matched) {
          // CIBC wins over Wallet
          const cibcIsIncoming = filtered.source === 'CIBC';
          const primaryId = cibcIsIncoming ? createdTx.id : matched.id;
          const secondaryId = cibcIsIncoming ? matched.id : createdTx.id;

          database.db
            .prepare("UPDATE transactions SET status = 'MERGED_SECONDARY', version = version + 1 WHERE id = ?")
            .run(secondaryId);
          database.db
            .prepare('UPDATE transactions SET amount_minor = ?, home_amount_minor = ? WHERE id = ?')
            .run(dedup.winningAmountMinor, dedup.winningAmountMinor, primaryId);

          const pairId = generateUuidV7(postedAtUtc);
          spendRepo.upsertInboxPair({
            id: pairId,
            primary_tx_id: primaryId,
            secondary_tx_id: secondaryId,
            similarity_score: dedup.score,
            match_reason: dedup.reason,
            status: 'MERGED',
            created_at_utc: postedAtUtc,
            resolved_at_utc: postedAtUtc,
          });

          return {
            status: dedup.action === 'SUPERSEDE_HOLD' ? 'superseded_hold' : 'auto_merged',
            raw_event_id: rawEventId,
            transaction_id: primaryId,
            secondary_transaction_id: secondaryId,
            pair_id: pairId,
            categorization,
            dedup,
          };
        }
      }

      if (dedup.action === 'REVIEW_PAIR' && dedup.matchedCandidateId) {
        const pairId = generateUuidV7(postedAtUtc);
        spendRepo.upsertInboxPair({
          id: pairId,
          primary_tx_id: createdTx.id,
          secondary_tx_id: dedup.matchedCandidateId,
          similarity_score: dedup.score,
          match_reason: dedup.reason,
          status: 'REVIEW',
          created_at_utc: postedAtUtc,
          resolved_at_utc: null,
        });

        return {
          status: 'review_pair',
          raw_event_id: rawEventId,
          transaction_id: createdTx.id,
          pair_id: pairId,
          categorization,
          dedup,
        };
      }

      return {
        status: 'pending_inbox',
        raw_event_id: rawEventId,
        transaction_id: createdTx.id,
        categorization,
        dedup,
      };
    });

    res.status(201).json(result);
  };

  router.post('/v1/notifications/ingest', (req, res, next) => {
    void handleIngest(req, res).catch(next);
  });
  router.post('/v1/ingest/notification', (req, res, next) => {
    void handleIngest(req, res).catch(next);
  });

  router.get('/v1/inbox', (_req: Request, res: Response) => {
    const items = spendRepo.listPendingInbox();
    const pairs = spendRepo.listOpenInboxPairs();
    res.status(200).json({ items, review_pairs: pairs });
  });

  const approveAllHandler = (_req: Request, res: Response): void => {
    const out = database.withImmediateTransaction(() => {
      const pending = spendRepo.listPendingInbox().filter((t) => t.status === 'PENDING_INBOX');
      const approvedIds: string[] = [];
      const nowUtc = Date.now();

      for (const tx of pending) {
        const seq = syncRepo.recordChangeAndEvent({
          entityType: 'transaction',
          entityId: tx.id,
          op: 'upsert',
          version: tx.version + 1,
          logicalDate: tx.logical_date,
          occurredAtUtc: nowUtc,
          payload: { ...tx, status: 'APPROVED', version: tx.version + 1 },
          eventType: 'transaction.approved',
        });
        database.db
          .prepare("UPDATE transactions SET status = 'APPROVED', version = version + 1, server_seq = ? WHERE id = ?")
          .run(seq, tx.id);
        approvedIds.push(tx.id);
      }

      return { approved_count: approvedIds.length, approved_ids: approvedIds };
    });

    res.status(200).json(out);
  };

  router.post('/v1/inbox/approve-all', approveAllHandler);

  router.post('/v1/inbox/:id/approve', (req: Request, res: Response) => {
    const txId = req.params.id ?? '';
    const parsed = approveSingleSchema.safeParse(req.body ?? {});
    if (!parsed.success) {
      res.status(400).json({ error: 'Invalid approve payload', details: parsed.error.flatten() });
      return;
    }

    const existing = spendRepo.getTransactionById(txId);
    if (!existing) {
      res.status(404).json({ error: 'Transaction not found' });
      return;
    }

    const updated = database.withImmediateTransaction(() => {
      const meta = parseTxMetadata(existing.metadata_json);
      if (parsed.data.category) {
        meta.category = parsed.data.category;
      }
      const nowUtc = Date.now();
      const nextExcluded =
        parsed.data.is_excluded_large !== undefined
          ? parsed.data.is_excluded_large
            ? 1
            : 0
          : existing.is_excluded_large;
      const nextEnvelope =
        parsed.data.envelope_id !== undefined ? parsed.data.envelope_id : existing.envelope_id;

      const seq = syncRepo.recordChangeAndEvent({
        entityType: 'transaction',
        entityId: existing.id,
        op: 'upsert',
        version: existing.version + 1,
        logicalDate: existing.logical_date,
        occurredAtUtc: nowUtc,
        payload: {
          ...existing,
          envelope_id: nextEnvelope,
          is_excluded_large: nextExcluded,
          status: 'APPROVED',
          metadata_json: JSON.stringify(meta),
        },
        eventType: 'transaction.approved',
      });

      database.db
        .prepare(
          `UPDATE transactions
           SET envelope_id = ?, is_excluded_large = ?, status = 'APPROVED',
               metadata_json = ?, version = version + 1, server_seq = ?
           WHERE id = ?`,
        )
        .run(nextEnvelope, nextExcluded, JSON.stringify(meta), seq, existing.id);

      if (parsed.data.save_merchant_rule && meta.normalized_merchant && meta.category) {
        spendRepo.upsertUserMerchantRule({
          id: generateUuidV7(nowUtc),
          normalized_merchant: meta.normalized_merchant,
          instrument_id: null,
          amount_bucket: null,
          core_category: meta.category,
          subcategory: meta.subcategory ?? null,
          updated_at_utc: nowUtc,
        });
      }

      return spendRepo.getTransactionById(existing.id);
    });

    res.status(200).json({ transaction: updated });
  });

  router.post('/v1/inbox/:id/unmerge', (req: Request, res: Response) => {
    const idParam = req.params.id ?? '';
    const pair = spendRepo.getInboxPairById(idParam) ?? spendRepo.findMergedPairForTransaction(idParam);
    if (!pair) {
      res.status(404).json({ error: 'Merged pair not found' });
      return;
    }

    const out = database.withImmediateTransaction(() => {
      const nowUtc = Date.now();
      database.db
        .prepare("UPDATE transactions SET status = 'PENDING_INBOX', version = version + 1 WHERE id IN (?, ?)")
        .run(pair.primary_tx_id, pair.secondary_tx_id);
      database.db
        .prepare("UPDATE inbox_pairs SET status = 'UNMERGED', resolved_at_utc = ? WHERE id = ?")
        .run(nowUtc, pair.id);

      syncRepo.recordChangeAndEvent({
        entityType: 'transaction',
        entityId: pair.secondary_tx_id,
        op: 'upsert',
        version: 1,
        logicalDate: null,
        occurredAtUtc: nowUtc,
        payload: { pair_id: pair.id, restored_tx_id: pair.secondary_tx_id },
        eventType: 'transaction.unmerged',
      });

      return {
        pair_id: pair.id,
        primary_tx_id: pair.primary_tx_id,
        secondary_tx_id: pair.secondary_tx_id,
        status: 'UNMERGED',
      };
    });

    res.status(200).json(out);
  });

  // Unified SPEC.md §5 endpoint supporting approve-all or single id
  router.post('/v1/spend/inbox/approve', (req: Request, res: Response) => {
    if (req.body && typeof req.body === 'object' && (req.body as { approve_all?: boolean }).approve_all) {
      approveAllHandler(req, res);
      return;
    }
    const txId =
      req.body && typeof req.body === 'object' ? (req.body as { transaction_id?: string }).transaction_id : undefined;
    if (!txId) {
      approveAllHandler(req, res);
      return;
    }
    const existing = spendRepo.getTransactionById(txId);
    if (!existing) {
      res.status(404).json({ error: 'Transaction not found' });
      return;
    }
    database.withImmediateTransaction(() => {
      database.db
        .prepare("UPDATE transactions SET status = 'APPROVED', version = version + 1 WHERE id = ?")
        .run(txId);
    });
    res.status(200).json({ transaction: spendRepo.getTransactionById(txId) });
  });

  router.post('/v1/spend/import/cibc-csv', (req: Request, res: Response) => {
    const parsed = cibcCsvSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({ error: 'Invalid CSV import payload', details: parsed.error.flatten() });
      return;
    }

    const out = database.withImmediateTransaction(() => {
      const existingRows = database.getAll(
        "SELECT * FROM transactions WHERE deleted_at_utc IS NULL AND status NOT IN ('DISMISSED', 'MERGED_SECONDARY')",
      );
      const existingLedger = existingRows.map((r) => {
        const meta = parseTxMetadata(typeof r.metadata_json === 'string' ? r.metadata_json : null);
        return {
          id: String(r.id),
          logicalDate: String(r.logical_date),
          amountMinor: Number(r.amount_minor),
          normalizedMerchant: meta.normalized_merchant ?? '',
          status: String(r.status),
        };
      });

      const reconciled = reconcileCibcCsv(parsed.data.csv, existingLedger);
      const nowUtc = Date.now();

      for (const m of reconciled.matched) {
        database.db
          .prepare("UPDATE transactions SET status = 'RECONCILED', version = version + 1 WHERE id = ?")
          .run(m.matchedTransactionId);
      }

      const createdIds: string[] = [];
      for (const row of [...reconciled.unmatchedPurchases, ...reconciled.refunds]) {
        const txId = generateUuidV7(nowUtc);
        const created = spendRepo.upsertTransaction(
          {
            id: txId,
            merchant_id: row.normalizedMerchant || null,
            entry_type: row.entryType,
            tx_kind: row.entryType === 'REFUND_CREDIT' ? 'CREDIT' : 'EXPENSE',
            amount_minor: row.amountMinor,
            currency_code: 'CAD',
            home_amount_minor: row.amountMinor,
            status: 'PENDING_INBOX',
            occurred_at_utc: Date.parse(`${row.logicalDate}T12:00:00Z`),
            tz_iana: parsed.data.tz_iana,
            logical_date: row.logicalDate,
            metadata_json: JSON.stringify({
              source: 'CIBC',
              raw_merchant: row.rawMerchant,
              normalized_merchant: row.normalizedMerchant,
              card_last4: row.cardLast4,
              category: 'UNCATEGORIZED',
            }),
          },
          syncRepo.getHeadSeq() + 1,
        );
        syncRepo.recordChangeAndEvent({
          entityType: 'transaction',
          entityId: created.id,
          op: 'upsert',
          version: created.version,
          logicalDate: created.logical_date,
          occurredAtUtc: nowUtc,
          payload: created,
          eventType: 'transaction.csv_imported',
        });
        createdIds.push(created.id);
      }

      return {
        matched_count: reconciled.matched.length,
        created_pending_count: reconciled.unmatchedPurchases.length,
        refund_count: reconciled.refunds.length,
        skipped_rows: reconciled.skippedRows,
        created_ids: createdIds,
      };
    });

    res.status(200).json(out);
  });

  const handleStats = (req: Request, res: Response): void => {
    const monthKey =
      typeof req.query.month === 'string' && /^\d{4}-\d{2}$/.test(req.query.month)
        ? req.query.month
        : computeLogicalDate(Date.now(), 'America/Toronto', cutoffHour).slice(0, 7);

    const includeExcluded =
      req.query.include_excluded === 'true' || req.query.include_excluded === '1';

    const monthAllocations = spendRepo.listBudgetAllocations(monthKey);
    const initialAssignedMinor = monthAllocations.reduce((s, b) => s + b.initial_assigned_minor, 0);
    const currentAssignedMinor = monthAllocations.reduce((s, b) => s + b.current_assigned_minor, 0);
    const activeDaysMask = monthAllocations[0]?.active_days_mask ?? ACTIVE_DAYS_MON_FRI;

    const monthTxs = spendRepo.listTransactionsByMonth(monthKey).map(txToBudgetInput);

    const months = previousMonths(monthKey, 6);
    const sixMonthBudgets = new Map<string, number>();
    const sixMonthTransactions: BudgetTransactionInput[] = [];
    for (const mk of months) {
      const allocs = spendRepo.listBudgetAllocations(mk);
      sixMonthBudgets.set(
        mk,
        allocs.reduce((s, b) => s + b.current_assigned_minor, 0),
      );
      for (const tx of spendRepo.listTransactionsByMonth(mk)) {
        sixMonthTransactions.push(txToBudgetInput(tx));
      }
    }

    const stats = computeMonthlyStats({
      monthKey,
      budget: {
        monthKey,
        initialAssignedMinor,
        currentAssignedMinor,
        activeDaysMask,
        largePurchaseThresholdMinor,
      },
      monthTransactions: monthTxs,
      sixMonthBudgets,
      sixMonthTransactions,
      includeExcluded,
    });

    res.status(200).json(stats);
  };

  router.get('/v1/stats', handleStats);
  router.get('/v1/spend/stats', handleStats);

  return router;
}
