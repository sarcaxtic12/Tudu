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
  type CategorizationResult,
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

const splitItemSchema = z.object({
  id: z.string().min(1).optional(),
  category_id: z.string().min(1),
  amount_minor: z.number().int().positive(),
});

const putSplitsSchema = z.object({
  splits: z.array(splitItemSchema).max(20),
});

const approveSingleSchema = z.object({
  category: z.string().min(1).optional(),
  envelope_id: z.string().nullable().optional(),
  is_excluded_large: z.boolean().optional(),
  save_merchant_rule: z.boolean().optional(),
  splits: z.array(splitItemSchema).max(20).optional(),
});

const dismissSingleSchema = z.object({
  reason: z.string().max(500).optional(),
});

const unifiedInboxActionSchema = z
  .object({
    approve_all: z.boolean().optional(),
    transaction_id: z.string().min(1).optional(),
    action: z.enum(['approve', 'dismiss']).optional(),
    pair_id: z.string().min(1).optional(),
    pair_action: z.enum(['merge', 'keep_both', 'dismiss']).optional(),
    category: z.string().min(1).optional(),
    envelope_id: z.string().nullable().optional(),
    is_excluded_large: z.boolean().optional(),
    save_merchant_rule: z.boolean().optional(),
    reason: z.string().max(500).optional(),
    splits: z.array(splitItemSchema).max(20).optional(),
  })
  .superRefine((val, ctx) => {
    const isApproveAll = val.approve_all === true;
    const isPair = val.pair_id !== undefined || val.pair_action !== undefined;
    const isSingle = val.transaction_id !== undefined;
    const modeCount = Number(isApproveAll) + Number(isPair) + Number(isSingle);

    if (modeCount !== 1) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: 'Must specify exactly one of approve_all=true, pair_id+pair_action, or transaction_id',
      });
      return;
    }
    if (isPair && (!val.pair_id || !val.pair_action)) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: 'Both pair_id and pair_action are required for pair resolution',
      });
    }
  });

const rawLogQuerySchema = z.object({
  limit: z.coerce.number().int().min(1).max(200).default(50),
  before_posted_at_utc: z.coerce.number().int().nonnegative().optional(),
  filter_status: z.string().min(1).max(64).optional(),
  source: z.enum(['CIBC', 'WALLET', 'UNKNOWN']).optional(),
});

const cibcCsvSchema = z.object({
  csv: z.string().min(1),
  tz_iana: z.string().min(1).default('America/Toronto'),
});

const spendResetSchema = z.object({
  confirm: z.literal(true),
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

function txToBudgetInput(
  tx: TransactionRecord,
  splits?: readonly { readonly category_id: string; readonly amount_minor: number }[] | undefined,
): BudgetTransactionInput {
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
    splits:
      splits && splits.length > 0
        ? splits.map((s) => ({ categoryId: s.category_id, amountMinor: s.amount_minor }))
        : undefined,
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

  const autoReleaseStaleHolds = (referenceNowUtc: number, holdAutoReleaseHours: number): number => {
    const cutoffUtc = referenceNowUtc - holdAutoReleaseHours * 3_600_000;
    const staleHolds = spendRepo.listStalePendingHolds(cutoffUtc);
    for (const hold of staleHolds) {
      const seq = syncRepo.recordChangeAndEvent({
        entityType: 'transaction',
        entityId: hold.id,
        op: 'upsert',
        version: hold.version + 1,
        logicalDate: hold.logical_date,
        occurredAtUtc: referenceNowUtc,
        payload: {
          ...hold,
          status: 'PREAUTH_RELEASE',
          version: hold.version + 1,
        },
        eventType: 'transaction.hold_auto_released',
      });
      database.db
        .prepare(
          "UPDATE transactions SET status = 'PREAUTH_RELEASE', version = version + 1, server_seq = ? WHERE id = ?",
        )
        .run(seq, hold.id);
      spendRepo.resolveOpenPairsForTransaction(hold.id, 'DISMISSED', referenceNowUtc);
    }
    return staleHolds.length;
  };

  const handleIngest = async (req: Request, res: Response): Promise<void> => {
    const parsedBody = ingestNotificationSchema.safeParse(req.body);
    if (!parsedBody.success) {
      res.status(400).json({ error: 'Invalid notification payload', details: parsedBody.error.flatten() });
      return;
    }

    const d = parsedBody.data;
    const postedAtUtc = d.posted_at_utc ?? Date.now();
    const tzIana = d.tz_iana;
    const userPrefs = spendRepo.getUserPreferences(cutoffHour, largePurchaseThresholdMinor);
    const effectiveCutoffHour = userPrefs.logical_day_cutoff_hour;
    const effectiveLargeThresholdMinor = userPrefs.large_purchase_threshold_minor;
    const logicalDate = computeLogicalDate(postedAtUtc, tzIana, effectiveCutoffHour);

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

    const searchableText = `${d.title ?? ''} ${d.body ?? ''} ${filtered.rawMerchant ?? ''}`.toLowerCase();
    const matchedIgnoreKeyword =
      !filtered.shouldDrop &&
      userPrefs.ignore_keywords.some((kw) => searchableText.includes(kw.toLowerCase()));
    const rawFilterStatus = matchedIgnoreKeyword ? 'IGNORED_KEYWORD' : filtered.decision;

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
        filter_status: rawFilterStatus,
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

    if (matchedIgnoreKeyword) {
      res.status(200).json({
        status: 'dropped',
        raw_event_id: rawInsert.record.id,
        filter_status: 'IGNORED_KEYWORD',
        reason: 'matched_ignore_keyword',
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

    const spendSettings = spendRepo.getSpendSettings();
    const effectiveDecision =
      !spendSettings.auto_detect_card_holds && filtered.decision === 'PROVISIONAL_HOLD'
        ? 'PURCHASE'
        : filtered.decision;

    const norm = normalizeCanadianMerchant(filtered.rawMerchant ?? '');
    const categorization: CategorizationResult = spendSettings.auto_tag_by_merchant
      ? await categorizeMerchant(
          {
            normalizedMerchant: norm.normalized,
            posPrefixHint: norm.posPrefixHint,
            amountMinor: filtered.amountMinor,
            instrumentId: filtered.cardLast4,
            nowUtc: postedAtUtc,
          },
          spendRepo,
          geminiClient,
        )
      : {
          tier: 'FALLBACK',
          canonicalMerchantName: norm.normalized || filtered.rawMerchant || 'Unknown Merchant',
          coreCategory: 'UNCATEGORIZED',
          subcategory: null,
          confidence: 0,
          isAmbiguous: true,
          wroteToCache: false,
        };

    const result = database.withImmediateTransaction(() => {
      autoReleaseStaleHolds(postedAtUtc, spendSettings.hold_auto_release_hours);

      // Look for dedup candidates within [-120h, +3m]
      const windowTxs = spendRepo.listTransactionsInWindow(
        postedAtUtc - 120 * 3_600_000,
        postedAtUtc + 3 * 60_000,
      );

      const candidates: DedupCandidate[] = [];
      for (const tx of windowTxs) {
        if (
          tx.status === 'MERGED_SECONDARY' ||
          tx.status === 'DISMISSED' ||
          tx.status === 'PREAUTH_RELEASE'
        ) {
          continue;
        }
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
          effectiveDecision === 'PROVISIONAL_HOLD'
            ? 'PROVISIONAL_HOLD'
            : effectiveDecision === 'TRANSIT_TAP_HOLD'
              ? 'TRANSIT_TAP_HOLD'
              : 'PENDING_INBOX',
        isDebit: filtered.isDebit,
        fxRateToCad: d.fx_rate_to_cad,
      };

      const dedup = evaluateDedup(incomingCandidate, candidates, {
        autoDetectCardHolds: spendSettings.auto_detect_card_holds,
      });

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
        effectiveDecision === 'PURCHASE' &&
        shouldAutoExcludeLargePurchase(
          filtered.amountMinor ?? 0,
          totalMonthBudget,
          effectiveLargeThresholdMinor,
        )
          ? 1
          : 0;

      const hasUserMerchantRule = categorization.tier === 'TIER_1';
      const shouldAutoApprove =
        effectiveDecision === 'PURCHASE' &&
        dedup.action === 'NEW' &&
        isExcludedLarge === 0 &&
        (hasUserMerchantRule ||
          (spendSettings.require_pending_approval === false && categorization.confidence >= 0.85));

      const txId = generateUuidV7(postedAtUtc);
      const initialStatus =
        effectiveDecision === 'PREAUTH_RELEASE'
          ? 'PREAUTH_RELEASE'
          : effectiveDecision === 'PROVISIONAL_HOLD'
            ? 'PROVISIONAL_HOLD'
            : effectiveDecision === 'TRANSIT_TAP_HOLD'
              ? 'TRANSIT_TAP_HOLD'
              : shouldAutoApprove
                ? 'POSTED'
                : 'PENDING_INBOX';

      const metadata: TxMetadata = {
        source: filtered.source,
        raw_merchant: filtered.rawMerchant,
        normalized_merchant: norm.normalized,
        canonical_merchant: categorization.canonicalMerchantName,
        pos_prefix_hint: norm.posPrefixHint,
        card_last4: filtered.cardLast4,
        category: categorization.ruleCategory ?? categorization.coreCategory,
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

          const secondaryRow = spendRepo.getTransactionById(secondaryId);
          const primaryRow = spendRepo.getTransactionById(primaryId);
          const secSeq = syncRepo.recordChangeAndEvent({
            entityType: 'transaction',
            entityId: secondaryId,
            op: 'upsert',
            version: (secondaryRow?.version ?? 1) + 1,
            logicalDate: secondaryRow?.logical_date ?? createdTx.logical_date,
            occurredAtUtc: postedAtUtc,
            payload: {
              ...(secondaryRow ?? { id: secondaryId }),
              status: 'MERGED_SECONDARY',
              version: (secondaryRow?.version ?? 1) + 1,
            },
            eventType: 'transaction.auto_merged',
          });
          database.db
            .prepare("UPDATE transactions SET status = 'MERGED_SECONDARY', version = version + 1, server_seq = ? WHERE id = ?")
            .run(secSeq, secondaryId);

          const priSeq = syncRepo.recordChangeAndEvent({
            entityType: 'transaction',
            entityId: primaryId,
            op: 'upsert',
            version: (primaryRow?.version ?? 1) + 1,
            logicalDate: primaryRow?.logical_date ?? createdTx.logical_date,
            occurredAtUtc: postedAtUtc,
            payload: {
              ...(primaryRow ?? { id: primaryId }),
              amount_minor: dedup.winningAmountMinor,
              home_amount_minor: dedup.winningAmountMinor,
              version: (primaryRow?.version ?? 1) + 1,
            },
            eventType: 'transaction.auto_merged',
          });
          database.db
            .prepare('UPDATE transactions SET amount_minor = ?, home_amount_minor = ?, version = version + 1, server_seq = ? WHERE id = ?')
            .run(dedup.winningAmountMinor, dedup.winningAmountMinor, priSeq, primaryId);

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
        status: initialStatus === 'POSTED' ? 'posted' : 'pending_inbox',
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
    const out = database.withImmediateTransaction(() => {
      const spendSettings = spendRepo.getSpendSettings();
      autoReleaseStaleHolds(Date.now(), spendSettings.hold_auto_release_hours);
      const items = spendRepo.listPendingInbox();
      const pairs = spendRepo.listOpenInboxPairs();
      return { items, review_pairs: pairs };
    });
    res.status(200).json(out);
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

  const approveTransaction = (
    existing: TransactionRecord,
    opts: z.infer<typeof approveSingleSchema>,
  ): { ok: true; transaction: TransactionRecord | null } | { ok: false; expectedMinor: number; actualMinor: number } => {
    if (opts.splits && opts.splits.length > 0) {
      const expectedMinor = Math.abs(Math.trunc(existing.home_amount_minor));
      const actualMinor = opts.splits.reduce((acc, s) => acc + Math.trunc(s.amount_minor), 0);
      if (actualMinor !== expectedMinor) {
        return { ok: false, expectedMinor, actualMinor };
      }
    }

    const updated = database.withImmediateTransaction(() => {
      const meta = parseTxMetadata(existing.metadata_json);
      if (opts.category) {
        meta.category = opts.category;
      }
      const nowUtc = Date.now();
      const nextExcluded =
        opts.is_excluded_large !== undefined
          ? opts.is_excluded_large
            ? 1
            : 0
          : existing.is_excluded_large;
      const nextEnvelope = opts.envelope_id !== undefined ? opts.envelope_id : existing.envelope_id;

      let savedSplits = undefined;
      if (opts.splits !== undefined) {
        savedSplits = spendRepo.replaceTransactionSplits(
          existing.id,
          opts.splits.map((s) => ({
            id: s.id ?? generateUuidV7(nowUtc),
            transaction_id: existing.id,
            category_id: s.category_id,
            amount_minor: Math.trunc(s.amount_minor),
          })),
        );
      }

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
          version: existing.version + 1,
          ...(savedSplits !== undefined ? { splits: savedSplits } : {}),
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

      if (opts.save_merchant_rule && meta.normalized_merchant && meta.category) {
        const ruleRecord = {
          id: generateUuidV7(nowUtc),
          normalized_merchant: meta.normalized_merchant,
          instrument_id: null,
          amount_bucket: null,
          core_category: meta.category,
          subcategory: meta.subcategory ?? null,
          updated_at_utc: nowUtc,
        };
        spendRepo.upsertUserMerchantRule(ruleRecord);
        syncRepo.recordChangeAndEvent({
          entityType: 'user_merchant_rule',
          entityId: ruleRecord.id,
          op: 'upsert',
          version: 1,
          logicalDate: null,
          occurredAtUtc: nowUtc,
          payload: ruleRecord,
          eventType: 'user_merchant_rule.upsert',
        });
      }

      return spendRepo.getTransactionById(existing.id);
    });

    return { ok: true, transaction: updated };
  };

  const dismissTransaction = (existing: TransactionRecord, reason?: string): TransactionRecord | null =>
    database.withImmediateTransaction(() => {
      const nowUtc = Date.now();
      const nextNotes = reason ? (existing.notes ? `${existing.notes}\n${reason}` : reason) : existing.notes;
      const seq = syncRepo.recordChangeAndEvent({
        entityType: 'transaction',
        entityId: existing.id,
        op: 'upsert',
        version: existing.version + 1,
        logicalDate: existing.logical_date,
        occurredAtUtc: nowUtc,
        payload: {
          ...existing,
          status: 'DISMISSED',
          notes: nextNotes,
          version: existing.version + 1,
        },
        eventType: 'transaction.dismissed',
      });

      database.db
        .prepare(
          `UPDATE transactions
           SET status = 'DISMISSED', notes = ?, version = version + 1, server_seq = ?
           WHERE id = ?`,
        )
        .run(nextNotes, seq, existing.id);

      spendRepo.resolveOpenPairsForTransaction(existing.id, 'DISMISSED', nowUtc);
      return spendRepo.getTransactionById(existing.id);
    });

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

    const out = approveTransaction(existing, parsed.data);
    if (!out.ok) {
      res.status(400).json({
        error: 'Split amounts must sum exactly to transaction amount',
        expected_minor: out.expectedMinor,
        actual_minor: out.actualMinor,
      });
      return;
    }

    res.status(200).json({ transaction: out.transaction });
  });

  const handleDismiss = (req: Request, res: Response): void => {
    const txId = req.params.id ?? '';
    const parsed = dismissSingleSchema.safeParse(req.body ?? {});
    if (!parsed.success) {
      res.status(400).json({ error: 'Invalid dismiss payload', details: parsed.error.flatten() });
      return;
    }

    const existing = spendRepo.getTransactionById(txId);
    if (!existing) {
      res.status(404).json({ error: 'Transaction not found' });
      return;
    }

    const updated = dismissTransaction(existing, parsed.data.reason);
    res.status(200).json({ transaction: updated });
  };

  router.post('/v1/inbox/:id/dismiss', handleDismiss);
  router.post('/v1/spend/inbox/:id/dismiss', handleDismiss);

  router.get('/v1/transactions/:id/splits', (req: Request, res: Response) => {
    const txId = req.params.id ?? '';
    const existing = spendRepo.getTransactionById(txId);
    if (!existing) {
      res.status(404).json({ error: 'Transaction not found' });
      return;
    }
    const splits = spendRepo.listSplitsForTransaction(txId);
    res.status(200).json({ transaction_id: txId, splits });
  });

  router.put('/v1/transactions/:id/splits', (req: Request, res: Response) => {
    const txId = req.params.id ?? '';
    const parsed = putSplitsSchema.safeParse(req.body ?? {});
    if (!parsed.success) {
      res.status(400).json({ error: 'Invalid splits payload', details: parsed.error.flatten() });
      return;
    }

    const existing = spendRepo.getTransactionById(txId);
    if (!existing) {
      res.status(404).json({ error: 'Transaction not found' });
      return;
    }

    const expectedMinor = Math.abs(Math.trunc(existing.home_amount_minor));
    if (parsed.data.splits.length > 0) {
      const actualMinor = parsed.data.splits.reduce((acc, s) => acc + Math.trunc(s.amount_minor), 0);
      if (actualMinor !== expectedMinor) {
        res.status(400).json({
          error: 'Split amounts must sum exactly to transaction amount',
          expected_minor: expectedMinor,
          actual_minor: actualMinor,
        });
        return;
      }
    }

    const savedSplits = database.withImmediateTransaction(() => {
      const nowUtc = Date.now();
      const replaced = spendRepo.replaceTransactionSplits(
        existing.id,
        parsed.data.splits.map((s) => ({
          id: s.id ?? generateUuidV7(nowUtc),
          transaction_id: existing.id,
          category_id: s.category_id,
          amount_minor: Math.trunc(s.amount_minor),
        })),
      );
      const seq = syncRepo.recordChangeAndEvent({
        entityType: 'transaction',
        entityId: existing.id,
        op: 'upsert',
        version: existing.version + 1,
        logicalDate: existing.logical_date,
        occurredAtUtc: nowUtc,
        payload: { ...existing, version: existing.version + 1, splits: replaced },
        eventType: 'transaction.splits_updated',
      });
      database.db
        .prepare('UPDATE transactions SET version = version + 1, server_seq = ? WHERE id = ?')
        .run(seq, existing.id);
      return replaced;
    });

    res.status(200).json({ transaction_id: existing.id, splits: savedSplits });
  });

  const handleRawLog = (req: Request, res: Response): void => {
    const parsed = rawLogQuerySchema.safeParse(req.query);
    if (!parsed.success) {
      res.status(400).json({ error: 'Invalid raw-log query parameters', details: parsed.error.flatten() });
      return;
    }

    const { limit, before_posted_at_utc, filter_status, source } = parsed.data;
    const rows = spendRepo.listRawEvents({
      limit: limit + 1,
      beforePostedAtUtc: before_posted_at_utc,
      filterStatus: filter_status,
      source,
    });
    const hasMore = rows.length > limit;
    const events = hasMore ? rows.slice(0, limit) : rows;
    const last = events[events.length - 1];
    res.status(200).json({
      events,
      has_more: hasMore,
      next_before_posted_at_utc: last ? last.posted_at_utc : null,
    });
  };

  router.get('/v1/notifications/raw-log', handleRawLog);
  router.get('/v1/spend/raw-events', handleRawLog);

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

      for (const restoredId of [pair.primary_tx_id, pair.secondary_tx_id]) {
        const restoredTx = spendRepo.getTransactionById(restoredId);
        if (!restoredTx) continue;
        const seq = syncRepo.recordChangeAndEvent({
          entityType: 'transaction',
          entityId: restoredTx.id,
          op: 'upsert',
          version: restoredTx.version,
          logicalDate: restoredTx.logical_date,
          occurredAtUtc: nowUtc,
          payload: restoredTx,
          eventType: 'transaction.unmerged',
        });
        database.db
          .prepare('UPDATE transactions SET server_seq = ? WHERE id = ?')
          .run(seq, restoredTx.id);
      }

      return {
        pair_id: pair.id,
        primary_tx_id: pair.primary_tx_id,
        secondary_tx_id: pair.secondary_tx_id,
        status: 'UNMERGED',
      };
    });

    res.status(200).json(out);
  });

  // Unified SPEC.md §5 endpoint supporting approve-all, single approve/dismiss, or pair resolution
  router.post('/v1/spend/inbox/approve', (req: Request, res: Response) => {
    const parsed = unifiedInboxActionSchema.safeParse(req.body ?? {});
    if (!parsed.success) {
      res.status(400).json({ error: 'Invalid inbox action payload', details: parsed.error.flatten() });
      return;
    }

    const d = parsed.data;
    if (d.approve_all) {
      approveAllHandler(req, res);
      return;
    }

    if (d.pair_id && d.pair_action) {
      const pair = spendRepo.getInboxPairById(d.pair_id);
      if (!pair) {
        res.status(404).json({ error: 'Inbox pair not found' });
        return;
      }
      const pairResult = database.withImmediateTransaction(() => {
        const nowUtc = Date.now();
        const secondary = spendRepo.getTransactionById(pair.secondary_tx_id);
        if (d.pair_action === 'merge') {
          const seq = syncRepo.recordChangeAndEvent({
            entityType: 'transaction',
            entityId: pair.secondary_tx_id,
            op: 'upsert',
            version: (secondary?.version ?? 0) + 1,
            logicalDate: secondary?.logical_date ?? null,
            occurredAtUtc: nowUtc,
            payload: {
              ...(secondary ?? { id: pair.secondary_tx_id }),
              status: 'MERGED_SECONDARY',
              version: (secondary?.version ?? 0) + 1,
            },
            eventType: 'transaction.pair_merged',
          });
          database.db
            .prepare(
              "UPDATE transactions SET status = 'MERGED_SECONDARY', version = version + 1, server_seq = ? WHERE id = ?",
            )
            .run(seq, pair.secondary_tx_id);
          database.db
            .prepare("UPDATE inbox_pairs SET status = 'MERGED', resolved_at_utc = ? WHERE id = ?")
            .run(nowUtc, pair.id);
          return { pair_id: pair.id, status: 'MERGED', primary_tx_id: pair.primary_tx_id, secondary_tx_id: pair.secondary_tx_id };
        }
        if (d.pair_action === 'keep_both') {
          database.db
            .prepare("UPDATE inbox_pairs SET status = 'KEPT_BOTH', resolved_at_utc = ? WHERE id = ?")
            .run(nowUtc, pair.id);
          return { pair_id: pair.id, status: 'KEPT_BOTH', primary_tx_id: pair.primary_tx_id, secondary_tx_id: pair.secondary_tx_id };
        }
        // dismiss
        const seq = syncRepo.recordChangeAndEvent({
          entityType: 'transaction',
          entityId: pair.secondary_tx_id,
          op: 'upsert',
          version: (secondary?.version ?? 0) + 1,
          logicalDate: secondary?.logical_date ?? null,
          occurredAtUtc: nowUtc,
          payload: {
            ...(secondary ?? { id: pair.secondary_tx_id }),
            status: 'DISMISSED',
            version: (secondary?.version ?? 0) + 1,
          },
          eventType: 'transaction.dismissed',
        });
        database.db
          .prepare(
            "UPDATE transactions SET status = 'DISMISSED', version = version + 1, server_seq = ? WHERE id = ?",
          )
          .run(seq, pair.secondary_tx_id);
        database.db
          .prepare("UPDATE inbox_pairs SET status = 'DISMISSED', resolved_at_utc = ? WHERE id = ?")
          .run(nowUtc, pair.id);
        return { pair_id: pair.id, status: 'DISMISSED', primary_tx_id: pair.primary_tx_id, secondary_tx_id: pair.secondary_tx_id };
      });
      res.status(200).json(pairResult);
      return;
    }

    if (!d.transaction_id) {
      res.status(400).json({ error: 'Invalid inbox action payload' });
      return;
    }

    const existing = spendRepo.getTransactionById(d.transaction_id);
    if (!existing) {
      res.status(404).json({ error: 'Transaction not found' });
      return;
    }

    if (d.action === 'dismiss') {
      const updated = dismissTransaction(existing, d.reason);
      res.status(200).json({ transaction: updated });
      return;
    }

    const out = approveTransaction(existing, {
      category: d.category,
      envelope_id: d.envelope_id,
      is_excluded_large: d.is_excluded_large,
      save_merchant_rule: d.save_merchant_rule,
      splits: d.splits,
    });
    if (!out.ok) {
      res.status(400).json({
        error: 'Split amounts must sum exactly to transaction amount',
        expected_minor: out.expectedMinor,
        actual_minor: out.actualMinor,
      });
      return;
    }
    res.status(200).json({ transaction: out.transaction });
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

      const userPrefs = spendRepo.getUserPreferences(cutoffHour, largePurchaseThresholdMinor);
      const reconciled = reconcileCibcCsv(parsed.data.csv, existingLedger);
      const nowUtc = Date.now();

      for (const m of reconciled.matched) {
        const nextSeq = syncRepo.getHeadSeq() + 1;
        database.db
          .prepare(
            "UPDATE transactions SET status = 'RECONCILED', version = version + 1, server_seq = ? WHERE id = ?",
          )
          .run(nextSeq, m.matchedTransactionId);
        const updatedMatched = spendRepo.getTransactionById(m.matchedTransactionId);
        if (updatedMatched) {
          syncRepo.recordChangeAndEvent({
            entityType: 'transaction',
            entityId: updatedMatched.id,
            op: 'upsert',
            version: updatedMatched.version,
            logicalDate: updatedMatched.logical_date,
            occurredAtUtc: nowUtc,
            payload: updatedMatched,
            eventType: 'transaction.csv_reconciled',
          });
        }
      }

      const monthBudgetCache = new Map<string, number>();
      const getMonthBudget = (mk: string): number => {
        const cached = monthBudgetCache.get(mk);
        if (cached !== undefined) return cached;
        const total = spendRepo
          .listBudgetAllocations(mk)
          .reduce((acc, b) => acc + b.current_assigned_minor, 0);
        monthBudgetCache.set(mk, total);
        return total;
      };

      const matchesIgnoreKeyword = (rawMerchant: string, normalizedMerchant: string): boolean => {
        if (userPrefs.ignore_keywords.length === 0) return false;
        const haystack = `${rawMerchant} ${normalizedMerchant}`.toLowerCase();
        return userPrefs.ignore_keywords.some((kw) => haystack.includes(kw.toLowerCase()));
      };

      const createdIds: string[] = [];
      let createdPendingCount = 0;
      let createdRefundCount = 0;
      let ignoredByKeywordCount = 0;

      for (const row of [...reconciled.unmatchedPurchases, ...reconciled.refunds]) {
        if (matchesIgnoreKeyword(row.rawMerchant, row.normalizedMerchant)) {
          ignoredByKeywordCount += 1;
          continue;
        }
        const monthKey = row.logicalDate.slice(0, 7);
        const isExcludedLarge =
          row.entryType === 'PURCHASE' &&
          shouldAutoExcludeLargePurchase(
            row.amountMinor,
            getMonthBudget(monthKey),
            userPrefs.large_purchase_threshold_minor,
          )
            ? 1
            : 0;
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
            is_excluded_large: isExcludedLarge,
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
        if (row.entryType === 'REFUND_CREDIT') {
          createdRefundCount += 1;
        } else {
          createdPendingCount += 1;
        }
      }

      return {
        matched_count: reconciled.matched.length,
        created_pending_count: createdPendingCount,
        refund_count: createdRefundCount,
        skipped_rows: reconciled.skippedRows + ignoredByKeywordCount,
        created_ids: createdIds,
      };
    });

    res.status(200).json(out);
  });

  const handleStats = (req: Request, res: Response): void => {
    const userPrefs = spendRepo.getUserPreferences(cutoffHour, largePurchaseThresholdMinor);
    const monthKey =
      typeof req.query.month === 'string' && /^\d{4}-\d{2}$/.test(req.query.month)
        ? req.query.month
        : computeLogicalDate(Date.now(), 'America/Toronto', userPrefs.logical_day_cutoff_hour).slice(0, 7);

    const includeExcluded =
      req.query.include_excluded === 'true' || req.query.include_excluded === '1';

    const spendSettings = spendRepo.getSpendSettings();
    const monthAllocations = spendRepo.listBudgetAllocations(monthKey);
    const initialAssignedMinor = monthAllocations.reduce((s, b) => s + b.initial_assigned_minor, 0);
    const currentAssignedMinor = monthAllocations.reduce((s, b) => s + b.current_assigned_minor, 0);
    const activeDaysMask =
      monthAllocations[0]?.active_days_mask ?? spendSettings.active_days_mask ?? ACTIVE_DAYS_MON_FRI;

    const monthTxRecords = spendRepo.listTransactionsByMonth(monthKey);
    const monthSplits = spendRepo.listSplitsByTransactionIds(monthTxRecords.map((t) => t.id));
    const monthTxs = monthTxRecords.map((t) => txToBudgetInput(t, monthSplits.get(t.id)));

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
        largePurchaseThresholdMinor: userPrefs.large_purchase_threshold_minor,
        rolloverEnabled: spendSettings.rollover_enabled,
        rolloverCeilingMinor: spendSettings.rollover_ceiling_minor,
        overspendHandling: spendSettings.overspend_handling,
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

  router.post('/v1/spend/reset', (req: Request, res: Response) => {
    const parsed = spendResetSchema.safeParse(req.body ?? {});
    if (!parsed.success) {
      res.status(400).json({
        error: 'Spend reset requires explicit confirmation: { confirm: true }',
        details: parsed.error.flatten(),
      });
      return;
    }

    const result = database.withImmediateTransaction(() => {
      const activeTxs = spendRepo.listActiveTransactions();
      const nowUtc = Date.now();

      for (const tx of activeTxs) {
        const seq = syncRepo.recordChangeAndEvent({
          entityType: 'transaction',
          entityId: tx.id,
          op: 'delete',
          version: tx.version + 1,
          logicalDate: tx.logical_date,
          occurredAtUtc: nowUtc,
          payload: {
            ...tx,
            deleted_at_utc: nowUtc,
            version: tx.version + 1,
          },
          eventType: 'transaction.spend_reset',
        });
        database.db
          .prepare(
            'UPDATE transactions SET deleted_at_utc = ?, version = version + 1, server_seq = ? WHERE id = ?',
          )
          .run(nowUtc, seq, tx.id);
      }

      const deletedSplitsRes = database.db.prepare('DELETE FROM transaction_splits').run();
      const deletedSplits = Number(deletedSplitsRes.changes ?? 0);

      database.db
        .prepare("UPDATE inbox_pairs SET status = 'DISMISSED', resolved_at_utc = ? WHERE status = 'REVIEW'")
        .run(nowUtc);
      database.db.prepare('DELETE FROM balance_checkpoints').run();

      return {
        ok: true as const,
        cleared_transactions: activeTxs.length,
        deleted_transactions: activeTxs.length,
        deleted_splits: deletedSplits,
        deleted_allocations: 0,
        server_head_seq: syncRepo.getHeadSeq(),
      };
    });

    res.status(200).json(result);
  });

  return router;
}
