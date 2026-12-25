import { generateUuidV7 } from '../domain/uuidv7.js';
import { asNullableString, asNumber, asString, type SqlRow, type TuduDatabase } from './db.js';
import type { FocusRepo, UpsertFocusPauseInput, UpsertFocusSegmentInput } from './focusRepo.js';
import {
  PayloadValidationError,
  type SpendRepo,
  type TransactionSplitRecord,
  type UserSettingsRecord,
} from './spendRepo.js';
import type { TasksRepo, UpsertTaskInput } from './tasksRepo.js';

export type SyncEntityType =
  | 'task'
  | 'focus_segment'
  | 'focus_pause'
  | 'envelope'
  | 'budget_allocation'
  | 'transaction'
  | 'user_settings'
  | 'user_merchant_rule';

export type SyncOp = 'upsert' | 'delete';

export interface SyncMutation {
  readonly mutation_id: string;
  readonly entity_type: SyncEntityType;
  readonly entity_id: string;
  readonly op: SyncOp;
  readonly occurred_at_utc: number;
  readonly logical_date?: string | null | undefined;
  readonly payload: Record<string, unknown>;
}

export interface AppliedMutationResult {
  readonly mutation_id: string;
  readonly status: 'applied' | 'duplicate';
  readonly server_seq: number;
  readonly entity_type: SyncEntityType;
  readonly entity_id: string;
}

export interface ChangelogRow {
  readonly server_seq: number;
  readonly entity_type: string;
  readonly entity_id: string;
  readonly op: string;
  readonly is_pinned_entity: number;
  readonly entity_logical_date: string | null;
  readonly version: number;
  readonly payload: unknown;
}

export interface BalanceCheckpointRecord {
  readonly client_id: string;
  readonly envelope_id: string;
  readonly as_of_date: string;
  readonly opening_balance_minor: number;
  readonly as_of_server_seq: number;
}

export class SyncCursorExpiredError extends Error {
  public readonly minAvailableSeq: number;

  constructor(cursor: number, minAvailableSeq: number) {
    super(`Sync cursor ${cursor} is older than min_available_seq ${minAvailableSeq}; bootstrap required`);
    this.name = 'SyncCursorExpiredError';
    this.minAvailableSeq = minAvailableSeq;
  }
}

const PINNED_ENTITY_TYPES = new Set<string>([
  'envelope',
  'budget_allocation',
  'user_settings',
  'user_merchant_rule',
]);

export interface WorkspaceImportInput {
  readonly schema_version: number;
  readonly exported_at_utc?: string | number | undefined;
  readonly tasks: readonly Record<string, unknown>[];
  readonly focus_segments: readonly Record<string, unknown>[];
  readonly focus_pauses: readonly Record<string, unknown>[];
  readonly envelopes: readonly Record<string, unknown>[];
  readonly budget_allocations: readonly Record<string, unknown>[];
  readonly transactions: readonly Record<string, unknown>[];
  readonly transaction_splits: readonly Record<string, unknown>[];
  readonly user_merchant_rules: readonly Record<string, unknown>[];
  readonly monthly_metric_rollups: readonly Record<string, unknown>[];
  readonly user_settings?: Record<string, unknown> | null | undefined;
}

export interface WorkspaceImportedCounts {
  readonly tasks: number;
  readonly focus_segments: number;
  readonly focus_pauses: number;
  readonly envelopes: number;
  readonly budget_allocations: number;
  readonly transactions: number;
  readonly transaction_splits: number;
  readonly user_merchant_rules: number;
  readonly monthly_metric_rollups: number;
  readonly user_settings: number;
}

function asJsonColumnOrUndefined(val: unknown): string | undefined {
  if (val === undefined) return undefined;
  if (typeof val === 'string') return val;
  if (val !== null && typeof val === 'object') return JSON.stringify(val);
  return undefined;
}

function normalizeIsoTimestamp(val: unknown, fallbackMs: number): string {
  if (typeof val === 'string' && val.trim().length > 0) return val;
  if (typeof val === 'number' && Number.isFinite(val)) return new Date(val).toISOString();
  return new Date(fallbackMs).toISOString();
}

function normalizeNullableIsoTimestamp(val: unknown): string | null | undefined {
  if (val === undefined) return undefined;
  if (val === null) return null;
  if (typeof val === 'string') return val;
  if (typeof val === 'number' && Number.isFinite(val)) return new Date(val).toISOString();
  return null;
}

function validateAvatarDataUri(val: unknown): string | null | undefined {
  if (val === undefined) return undefined;
  if (val === null) return null;
  if (typeof val !== 'string') {
    throw new PayloadValidationError('avatar_data_uri must be a string or null');
  }
  return val;
}

function rowToCheckpoint(row: SqlRow): BalanceCheckpointRecord {
  return {
    client_id: asString(row.client_id),
    envelope_id: asString(row.envelope_id),
    as_of_date: asString(row.as_of_date),
    opening_balance_minor: asNumber(row.opening_balance_minor),
    as_of_server_seq: asNumber(row.as_of_server_seq),
  };
}

export class SyncRepo {
  constructor(
    private readonly database: TuduDatabase,
    private readonly tasksRepo: TasksRepo,
    private readonly focusRepo: FocusRepo,
    private readonly spendRepo: SpendRepo,
  ) {}

  public getHeadSeq(): number {
    const row = this.database.getRow('SELECT COALESCE(MAX(server_seq), 0) AS head FROM sync_changelog');
    return asNumber(row?.head, 0);
  }

  public getEffectiveCutoffHour(fallbackCutoffHour: number): number {
    return this.spendRepo.getUserPreferences(fallbackCutoffHour, 15000).logical_day_cutoff_hour;
  }

  public getMinAvailableSeq(): number {
    const row = this.database.getRow('SELECT value FROM sync_meta WHERE key = ?', 'min_available_seq');
    return Number.parseInt(asString(row?.value, '0'), 10) || 0;
  }

  public setMinAvailableSeq(seq: number): void {
    this.database.db
      .prepare(
        `INSERT INTO sync_meta (key, value) VALUES ('min_available_seq', ?)
         ON CONFLICT(key) DO UPDATE SET value = excluded.value`,
      )
      .run(String(Math.max(0, Math.trunc(seq))));
  }

  /**
   * Appends atomically to sync_changelog and domain_events inside the active
   * BEGIN IMMEDIATE transaction, returning the monotonic server_seq.
   */
  public recordChangeAndEvent(params: {
    entityType: string;
    entityId: string;
    op: string;
    version: number;
    logicalDate: string | null;
    occurredAtUtc: number;
    payload: unknown;
    eventType?: string | undefined;
  }): number {
    const isPinned = PINNED_ENTITY_TYPES.has(params.entityType) ? 1 : 0;
    const payloadJson = JSON.stringify(params.payload);

    const runResult = this.database.db
      .prepare(
        `INSERT INTO sync_changelog (
          entity_type, entity_id, op, is_pinned_entity,
          entity_logical_date, version, payload_json
        ) VALUES (?, ?, ?, ?, ?, ?, ?)`,
      )
      .run(
        params.entityType,
        params.entityId,
        params.op,
        isPinned,
        params.logicalDate,
        params.version,
        payloadJson,
      );

    const serverSeq = Number(runResult.lastInsertRowid);
    const eventId = generateUuidV7(params.occurredAtUtc);
    const eventType = params.eventType ?? `${params.entityType}.${params.op}`;

    this.database.db
      .prepare(
        `INSERT INTO domain_events (
          event_id, server_seq, aggregate_type, aggregate_id,
          event_type, schema_version, occurred_at_utc, logical_date, payload_json
        ) VALUES (?, ?, ?, ?, ?, 1, ?, ?, ?)`,
      )
      .run(
        eventId,
        serverSeq,
        params.entityType,
        params.entityId,
        eventType,
        params.occurredAtUtc,
        params.logicalDate,
        payloadJson,
      );

    return serverSeq;
  }

  public pushMutations(
    clientId: string,
    mutations: readonly SyncMutation[],
    floorDate?: string,
  ): { results: AppliedMutationResult[]; server_head_seq: number } {
    return this.database.withImmediateTransaction(() => {
      const results: AppliedMutationResult[] = [];
      let touchedSpend = false;

      for (const m of mutations) {
        const existing = this.database.getRow(
          'SELECT server_seq, result_json FROM applied_mutations WHERE mutation_id = ?',
          m.mutation_id,
        );
        if (existing) {
          results.push({
            mutation_id: m.mutation_id,
            status: 'duplicate',
            server_seq: asNumber(existing.server_seq),
            entity_type: m.entity_type,
            entity_id: m.entity_id,
          });
          continue;
        }

        const appliedSeq = this.applySingleMutation(m);
        if (
          m.entity_type === 'envelope' ||
          m.entity_type === 'budget_allocation' ||
          m.entity_type === 'transaction'
        ) {
          touchedSpend = true;
        }

        const itemResult: AppliedMutationResult = {
          mutation_id: m.mutation_id,
          status: 'applied',
          server_seq: appliedSeq,
          entity_type: m.entity_type,
          entity_id: m.entity_id,
        };

        this.database.db
          .prepare(
            `INSERT INTO applied_mutations (
              mutation_id, client_id, applied_at_utc, server_seq, result_json
            ) VALUES (?, ?, ?, ?, ?)`,
          )
          .run(m.mutation_id, clientId, Date.now(), appliedSeq, JSON.stringify(itemResult));

        results.push(itemResult);
      }

      if (touchedSpend && floorDate) {
        this.recomputeBalanceCheckpoints(clientId, floorDate);
      }

      return {
        results,
        server_head_seq: this.getHeadSeq(),
      };
    });
  }

  private applySingleMutation(m: SyncMutation): number {
    const p = m.payload;
    const nowUtc = m.occurred_at_utc || Date.now();
    const nextSeqHint = this.getHeadSeq() + 1;

    switch (m.entity_type) {
      case 'task': {
        if (m.op === 'delete') {
          const deleted = this.tasksRepo.softDelete(m.entity_id, nowUtc, nextSeqHint);
          const seq = this.recordChangeAndEvent({
            entityType: 'task',
            entityId: m.entity_id,
            op: 'delete',
            version: deleted?.version ?? 1,
            logicalDate: deleted?.created_logical_date ?? m.logical_date ?? null,
            occurredAtUtc: nowUtc,
            payload: deleted ?? { id: m.entity_id, deleted_at_utc: nowUtc },
          });
          if (deleted) {
            this.database.db.prepare('UPDATE tasks SET server_seq = ? WHERE id = ?').run(seq, m.entity_id);
          }
          return seq;
        }
        const saved = this.tasksRepo.upsert(
          {
            ...(p as unknown as UpsertTaskInput),
            id: m.entity_id,
            title: String(p.title ?? 'Untitled task'),
            priority: p.priority !== undefined ? Number(p.priority) : undefined,
            due_time_local:
              p.due_time_local !== undefined
                ? p.due_time_local === null
                  ? null
                  : String(p.due_time_local)
                : undefined,
            reminder_preset:
              p.reminder_preset !== undefined && p.reminder_preset !== null
                ? String(p.reminder_preset)
                : undefined,
            reminder_custom_value:
              p.reminder_custom_value !== undefined
                ? p.reminder_custom_value === null
                  ? null
                  : Math.trunc(Number(p.reminder_custom_value))
                : undefined,
            reminder_custom_unit:
              p.reminder_custom_unit !== undefined
                ? p.reminder_custom_unit === null
                  ? null
                  : String(p.reminder_custom_unit)
                : undefined,
            created_at_utc: Number(p.created_at_utc ?? nowUtc),
            created_tz_iana: String(p.created_tz_iana ?? 'America/Toronto'),
            created_logical_date: String(p.created_logical_date ?? m.logical_date ?? '1970-01-01'),
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'task',
          entityId: saved.id,
          op: 'upsert',
          version: saved.version,
          logicalDate: saved.created_logical_date,
          occurredAtUtc: nowUtc,
          payload: saved,
        });
        this.database.db.prepare('UPDATE tasks SET server_seq = ? WHERE id = ?').run(seq, saved.id);
        return seq;
      }

      case 'focus_segment': {
        if (m.op === 'delete') {
          const deleted = this.focusRepo.softDeleteSegment(m.entity_id, nowUtc, nextSeqHint);
          const seq = this.recordChangeAndEvent({
            entityType: 'focus_segment',
            entityId: m.entity_id,
            op: 'delete',
            version: deleted?.version ?? 1,
            logicalDate: deleted?.logical_date ?? m.logical_date ?? null,
            occurredAtUtc: nowUtc,
            payload: deleted ?? { id: m.entity_id, deleted_at_utc: nowUtc },
          });
          if (deleted) {
            this.database.db
              .prepare('UPDATE focus_segments SET server_seq = ? WHERE id = ?')
              .run(seq, m.entity_id);
          }
          return seq;
        }
        const saved = this.focusRepo.upsertSegment(
          {
            ...(p as unknown as UpsertFocusSegmentInput),
            id: m.entity_id,
            segment_kind: String(p.segment_kind ?? 'work'),
            planned_sec: Math.trunc(Number(p.planned_sec ?? 1500)),
            started_at_utc: Number(p.started_at_utc ?? nowUtc),
            tz_iana: String(p.tz_iana ?? 'America/Toronto'),
            logical_date: String(p.logical_date ?? m.logical_date ?? '1970-01-01'),
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'focus_segment',
          entityId: saved.id,
          op: 'upsert',
          version: saved.version,
          logicalDate: saved.logical_date,
          occurredAtUtc: nowUtc,
          payload: saved,
        });
        this.database.db
          .prepare('UPDATE focus_segments SET server_seq = ? WHERE id = ?')
          .run(seq, saved.id);
        return seq;
      }

      case 'focus_pause': {
        const saved = this.focusRepo.upsertPause(
          {
            ...(p as unknown as UpsertFocusPauseInput),
            id: m.entity_id,
            segment_id: String(p.segment_id ?? ''),
            paused_at_utc: Number(p.paused_at_utc ?? nowUtc),
            deleted_at_utc:
              m.op === 'delete'
                ? nowUtc
                : p.deleted_at_utc !== undefined && p.deleted_at_utc !== null
                  ? Number(p.deleted_at_utc)
                  : null,
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'focus_pause',
          entityId: saved.id,
          op: m.op,
          version: saved.version,
          logicalDate: m.logical_date ?? null,
          occurredAtUtc: nowUtc,
          payload: saved,
        });
        this.database.db
          .prepare('UPDATE focus_pauses SET server_seq = ? WHERE id = ?')
          .run(seq, saved.id);
        return seq;
      }

      case 'envelope': {
        const saved = this.spendRepo.upsertEnvelope(
          {
            id: m.entity_id,
            name: String(p.name ?? 'Operating'),
            envelope_kind: p.envelope_kind !== undefined ? String(p.envelope_kind) : undefined,
            rollover_policy: p.rollover_policy !== undefined ? String(p.rollover_policy) : undefined,
            default_discretionary:
              p.default_discretionary !== undefined ? Number(p.default_discretionary) : undefined,
            archived_at_utc:
              p.archived_at_utc !== undefined
                ? p.archived_at_utc === null
                  ? null
                  : Number(p.archived_at_utc)
                : undefined,
            deleted_at_utc: m.op === 'delete' ? nowUtc : undefined,
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'envelope',
          entityId: saved.id,
          op: m.op,
          version: saved.version,
          logicalDate: null,
          occurredAtUtc: nowUtc,
          payload: saved,
        });
        this.database.db.prepare('UPDATE envelopes SET server_seq = ? WHERE id = ?').run(seq, saved.id);
        return seq;
      }

      case 'budget_allocation': {
        const saved = this.spendRepo.upsertBudgetAllocation(
          {
            id: m.entity_id,
            envelope_id: String(p.envelope_id ?? ''),
            month_key: String(p.month_key ?? '1970-01'),
            start_date: String(p.start_date ?? '1970-01-01'),
            end_date: String(p.end_date ?? '1970-01-31'),
            currency_code: p.currency_code !== undefined ? String(p.currency_code) : undefined,
            initial_assigned_minor: Math.trunc(Number(p.initial_assigned_minor ?? p.current_assigned_minor ?? 0)),
            current_assigned_minor: Math.trunc(Number(p.current_assigned_minor ?? p.initial_assigned_minor ?? 0)),
            active_days_mask: p.active_days_mask !== undefined ? Number(p.active_days_mask) : undefined,
            deleted_at_utc: m.op === 'delete' ? nowUtc : undefined,
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'budget_allocation',
          entityId: saved.id,
          op: m.op,
          version: saved.version,
          logicalDate: saved.start_date,
          occurredAtUtc: nowUtc,
          payload: saved,
        });
        this.database.db
          .prepare('UPDATE budget_allocations SET server_seq = ? WHERE id = ?')
          .run(seq, saved.id);
        return seq;
      }

      case 'transaction': {
        if (m.op === 'delete') {
          const deleted = this.spendRepo.softDeleteTransaction(m.entity_id, nowUtc, nextSeqHint);
          const seq = this.recordChangeAndEvent({
            entityType: 'transaction',
            entityId: m.entity_id,
            op: 'delete',
            version: deleted?.version ?? 1,
            logicalDate: deleted?.logical_date ?? m.logical_date ?? null,
            occurredAtUtc: nowUtc,
            payload: deleted ?? { id: m.entity_id, deleted_at_utc: nowUtc },
          });
          if (deleted) {
            this.database.db
              .prepare('UPDATE transactions SET server_seq = ? WHERE id = ?')
              .run(seq, m.entity_id);
          }
          return seq;
        }
        const saved = this.spendRepo.upsertTransaction(
          {
            id: m.entity_id,
            envelope_id:
              p.envelope_id !== undefined ? (p.envelope_id === null ? null : String(p.envelope_id)) : undefined,
            merchant_id:
              p.merchant_id !== undefined ? (p.merchant_id === null ? null : String(p.merchant_id)) : undefined,
            entry_type: p.entry_type !== undefined ? String(p.entry_type) : undefined,
            tx_kind: p.tx_kind !== undefined ? String(p.tx_kind) : undefined,
            amount_minor: Math.trunc(Number(p.amount_minor ?? 0)),
            currency_code: p.currency_code !== undefined ? String(p.currency_code) : undefined,
            home_amount_minor:
              p.home_amount_minor !== undefined ? Math.trunc(Number(p.home_amount_minor)) : undefined,
            is_discretionary:
              p.is_discretionary !== undefined ? Number(p.is_discretionary) : undefined,
            is_excluded_large:
              p.is_excluded_large !== undefined ? Number(p.is_excluded_large) : undefined,
            status: p.status !== undefined ? String(p.status) : undefined,
            fx_status: p.fx_status !== undefined ? String(p.fx_status) : undefined,
            occurred_at_utc: Number(p.occurred_at_utc ?? nowUtc),
            tz_iana: String(p.tz_iana ?? 'America/Toronto'),
            logical_date: String(p.logical_date ?? m.logical_date ?? '1970-01-01'),
            notes: p.notes !== undefined ? (p.notes === null ? null : String(p.notes)) : undefined,
            metadata_json:
              p.metadata_json !== undefined
                ? p.metadata_json === null
                  ? null
                  : String(p.metadata_json)
                : undefined,
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'transaction',
          entityId: saved.id,
          op: 'upsert',
          version: saved.version,
          logicalDate: saved.logical_date,
          occurredAtUtc: nowUtc,
          payload: saved,
        });
        this.database.db
          .prepare('UPDATE transactions SET server_seq = ? WHERE id = ?')
          .run(seq, saved.id);
        return seq;
      }

      case 'user_settings': {
        const settingsId = m.entity_id && m.entity_id.trim().length > 0 ? m.entity_id.trim() : 'default';
        if (m.op === 'delete') {
          const deletedAtIso = new Date(nowUtc).toISOString();
          const deleted = this.spendRepo.softDeleteUserSettings(settingsId, deletedAtIso, nextSeqHint);
          const seq = this.recordChangeAndEvent({
            entityType: 'user_settings',
            entityId: settingsId,
            op: 'delete',
            version: deleted?.version ?? 1,
            logicalDate: null,
            occurredAtUtc: nowUtc,
            payload: deleted ?? { id: settingsId, deleted_at_utc: deletedAtIso },
          });
          if (deleted) {
            this.database.db
              .prepare('UPDATE user_settings SET server_seq = ? WHERE id = ?')
              .run(seq, settingsId);
          }
          return seq;
        }

        const saved = this.spendRepo.upsertUserSettings(
          {
            id: settingsId,
            profile_json: asJsonColumnOrUndefined(p.profile_json),
            preferences_json: asJsonColumnOrUndefined(p.preferences_json),
            spend_settings_json: asJsonColumnOrUndefined(p.spend_settings_json),
            app_settings_json: asJsonColumnOrUndefined(p.app_settings_json),
            base_tags_json: asJsonColumnOrUndefined(p.base_tags_json),
            custom_tags_json: asJsonColumnOrUndefined(p.custom_tags_json),
            avatar_data_uri: validateAvatarDataUri(p.avatar_data_uri),
            updated_at_utc: normalizeIsoTimestamp(p.updated_at_utc, nowUtc),
            deleted_at_utc: normalizeNullableIsoTimestamp(p.deleted_at_utc),
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'user_settings',
          entityId: saved.id,
          op: 'upsert',
          version: saved.version,
          logicalDate: null,
          occurredAtUtc: nowUtc,
          payload: saved,
        });
        this.database.db
          .prepare('UPDATE user_settings SET server_seq = ? WHERE id = ?')
          .run(seq, saved.id);
        return seq;
      }

      case 'user_merchant_rule': {
        if (m.op === 'delete') {
          this.spendRepo.deleteUserMerchantRule(m.entity_id);
          return this.recordChangeAndEvent({
            entityType: 'user_merchant_rule',
            entityId: m.entity_id,
            op: 'delete',
            version: 1,
            logicalDate: null,
            occurredAtUtc: nowUtc,
            payload: { id: m.entity_id, deleted_at_utc: nowUtc },
          });
        }

        const normalizedMerchant = String(p.normalized_merchant ?? '').trim();
        const coreCategory = String(p.core_category ?? 'Other').trim() || 'Other';
        if (!normalizedMerchant) {
          throw new Error('user_merchant_rule requires normalized_merchant');
        }
        const savedRule = {
          id: m.entity_id,
          normalized_merchant: normalizedMerchant,
          instrument_id:
            p.instrument_id !== undefined && p.instrument_id !== null
              ? String(p.instrument_id)
              : null,
          amount_bucket:
            p.amount_bucket !== undefined && p.amount_bucket !== null
              ? String(p.amount_bucket)
              : null,
          core_category: coreCategory,
          subcategory:
            p.subcategory !== undefined && p.subcategory !== null ? String(p.subcategory) : null,
          updated_at_utc: Number(p.updated_at_utc ?? nowUtc),
        };
        this.spendRepo.upsertUserMerchantRule(savedRule);
        return this.recordChangeAndEvent({
          entityType: 'user_merchant_rule',
          entityId: savedRule.id,
          op: 'upsert',
          version: 1,
          logicalDate: null,
          occurredAtUtc: nowUtc,
          payload: savedRule,
        });
      }
    }
  }

  public pullChanges(params: {
    cursor: number;
    floorDate: string;
    limit: number;
  }): {
    changes: ChangelogRow[];
    next_cursor: number;
    has_more: boolean;
    server_head_seq: number;
  } {
    const minAvailable = this.getMinAvailableSeq();
    if (params.cursor > 0 && params.cursor < minAvailable) {
      throw new SyncCursorExpiredError(params.cursor, minAvailable);
    }

    const fetchLimit = Math.min(Math.max(1, params.limit), 500);
    const rows = this.database.getAll(
      `SELECT * FROM sync_changelog
       WHERE server_seq > ?
         AND (is_pinned_entity = 1 OR entity_logical_date IS NULL OR entity_logical_date >= ?)
       ORDER BY server_seq ASC
       LIMIT ?`,
      params.cursor,
      params.floorDate,
      fetchLimit + 1,
    );

    const hasMore = rows.length > fetchLimit;
    const slice = hasMore ? rows.slice(0, fetchLimit) : rows;
    const changes: ChangelogRow[] = slice.map((r) => ({
      server_seq: asNumber(r.server_seq),
      entity_type: asString(r.entity_type),
      entity_id: asString(r.entity_id),
      op: asString(r.op),
      is_pinned_entity: asNumber(r.is_pinned_entity),
      entity_logical_date: asNullableString(r.entity_logical_date),
      version: asNumber(r.version),
      payload: JSON.parse(asString(r.payload_json, '{}')),
    }));

    const headSeq = this.getHeadSeq();
    const lastChange = changes[changes.length - 1];
    const nextCursor = lastChange ? lastChange.server_seq : Math.max(params.cursor, headSeq);

    return {
      changes,
      next_cursor: nextCursor,
      has_more: hasMore,
      server_head_seq: headSeq,
    };
  }

  /**
   * Recomputes integer-cent opening balances per envelope for all non-deleted,
   * active transactions strictly older than floorDate.
   */
  public recomputeBalanceCheckpoints(clientId: string, floorDate: string): BalanceCheckpointRecord[] {
    return this.database.withImmediateTransaction(() => {
      const headSeq = this.getHeadSeq();
      const envelopes = this.spendRepo.listEnvelopes();
      const checkpoints: BalanceCheckpointRecord[] = [];

      for (const env of envelopes) {
        if (env.deleted_at_utc !== null) continue;
        const row = this.database.getRow(
          `SELECT COALESCE(SUM(home_amount_minor), 0) AS total_minor
           FROM transactions
           WHERE envelope_id = ?
             AND deleted_at_utc IS NULL
             AND logical_date < ?
             AND is_excluded_large = 0
             AND entry_type != 'REFUND_CREDIT'
             AND status NOT IN ('DISMISSED', 'MERGED_SECONDARY', 'PREAUTH_RELEASE')`,
          env.id,
          floorDate,
        );
        const openingBalanceMinor = Math.trunc(asNumber(row?.total_minor, 0));

        this.database.db
          .prepare(
            `INSERT INTO balance_checkpoints (
              client_id, envelope_id, as_of_date, opening_balance_minor, as_of_server_seq
            ) VALUES (?, ?, ?, ?, ?)
            ON CONFLICT(client_id, envelope_id) DO UPDATE SET
              as_of_date = excluded.as_of_date,
              opening_balance_minor = excluded.opening_balance_minor,
              as_of_server_seq = excluded.as_of_server_seq`,
          )
          .run(clientId, env.id, floorDate, openingBalanceMinor, headSeq);

        const saved = this.database.getRow(
          'SELECT * FROM balance_checkpoints WHERE client_id = ? AND envelope_id = ?',
          clientId,
          env.id,
        );
        if (saved) checkpoints.push(rowToCheckpoint(saved));
      }

      return checkpoints;
    });
  }

  public getBootstrapSnapshot(params: { clientId: string; floorDate: string }) {
    const balanceCheckpoints = this.recomputeBalanceCheckpoints(params.clientId, params.floorDate);
    return {
      server_head_seq: this.getHeadSeq(),
      floor_date: params.floorDate,
      tasks: this.tasksRepo.listSinceFloor(params.floorDate),
      focus_segments: this.focusRepo.listSegmentsSinceFloor(params.floorDate),
      focus_pauses: this.focusRepo.listPausesSinceFloor(params.floorDate),
      envelopes: this.spendRepo.listEnvelopes(),
      budget_allocations: this.spendRepo.listBudgetAllocations(),
      transactions: this.spendRepo.listTransactionsSinceFloor(params.floorDate),
      user_merchant_rules: this.spendRepo.listUserMerchantRules(),
      monthly_metric_rollups: this.spendRepo.listMonthlyMetricRollups(),
      balance_checkpoints: balanceCheckpoints,
      user_settings: this.spendRepo.getUserSettings('default'),
    };
  }

  public exportWorkspaceSnapshot(): {
    schema_version: 2;
    exported_at_utc: string;
    tasks: ReturnType<TasksRepo['listAll']>;
    focus_segments: ReturnType<FocusRepo['listAllSegments']>;
    focus_pauses: ReturnType<FocusRepo['listAllPauses']>;
    envelopes: ReturnType<SpendRepo['listEnvelopes']>;
    budget_allocations: ReturnType<SpendRepo['listBudgetAllocations']>;
    transactions: ReturnType<SpendRepo['listAllTransactions']>;
    transaction_splits: ReturnType<SpendRepo['listAllTransactionSplits']>;
    user_merchant_rules: ReturnType<SpendRepo['listUserMerchantRules']>;
    monthly_metric_rollups: ReturnType<SpendRepo['listMonthlyMetricRollups']>;
    user_settings: UserSettingsRecord | null;
  } {
    return {
      schema_version: 2,
      exported_at_utc: new Date().toISOString(),
      tasks: this.tasksRepo.listAll(),
      focus_segments: this.focusRepo.listAllSegments(),
      focus_pauses: this.focusRepo.listAllPauses(),
      envelopes: this.spendRepo.listEnvelopes(),
      budget_allocations: this.spendRepo.listBudgetAllocations(),
      transactions: this.spendRepo.listAllTransactions(),
      transaction_splits: this.spendRepo.listAllTransactionSplits(),
      user_merchant_rules: this.spendRepo.listUserMerchantRules(),
      monthly_metric_rollups: this.spendRepo.listMonthlyMetricRollups(),
      user_settings: this.spendRepo.getUserSettings('default'),
    };
  }

  public importWorkspaceSnapshot(snapshot: WorkspaceImportInput): {
    ok: true;
    server_head_seq: number;
    imported_counts: WorkspaceImportedCounts;
  } {
    return this.database.withImmediateTransaction(() => {
      const nowUtc = Date.now();

      let taskCount = 0;
      for (const raw of snapshot.tasks) {
        const id = String(raw.id ?? '');
        if (!id) throw new PayloadValidationError('Task record missing id');
        const nextSeqHint = this.getHeadSeq() + 1;
        const saved = this.tasksRepo.upsert(
          {
            ...(raw as unknown as UpsertTaskInput),
            id,
            title: String(raw.title ?? 'Untitled task'),
            priority: raw.priority !== undefined ? Number(raw.priority) : undefined,
            due_time_local:
              raw.due_time_local !== undefined
                ? raw.due_time_local === null
                  ? null
                  : String(raw.due_time_local)
                : undefined,
            reminder_preset:
              raw.reminder_preset !== undefined && raw.reminder_preset !== null
                ? String(raw.reminder_preset)
                : undefined,
            reminder_custom_value:
              raw.reminder_custom_value !== undefined
                ? raw.reminder_custom_value === null
                  ? null
                  : Math.trunc(Number(raw.reminder_custom_value))
                : undefined,
            reminder_custom_unit:
              raw.reminder_custom_unit !== undefined
                ? raw.reminder_custom_unit === null
                  ? null
                  : String(raw.reminder_custom_unit)
                : undefined,
            created_at_utc: Number(raw.created_at_utc ?? nowUtc),
            created_tz_iana: String(raw.created_tz_iana ?? 'America/Toronto'),
            created_logical_date: String(raw.created_logical_date ?? '1970-01-01'),
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'task',
          entityId: saved.id,
          op: saved.deleted_at_utc !== null ? 'delete' : 'upsert',
          version: saved.version,
          logicalDate: saved.created_logical_date,
          occurredAtUtc: nowUtc,
          payload: saved,
          eventType: 'task.workspace_imported',
        });
        this.database.db.prepare('UPDATE tasks SET server_seq = ? WHERE id = ?').run(seq, saved.id);
        taskCount += 1;
      }

      let segmentCount = 0;
      for (const raw of snapshot.focus_segments) {
        const id = String(raw.id ?? '');
        if (!id) throw new PayloadValidationError('Focus segment record missing id');
        const nextSeqHint = this.getHeadSeq() + 1;
        const saved = this.focusRepo.upsertSegment(
          {
            ...(raw as unknown as UpsertFocusSegmentInput),
            id,
            segment_kind: String(raw.segment_kind ?? 'work'),
            planned_sec: Math.trunc(Number(raw.planned_sec ?? 1500)),
            started_at_utc: Number(raw.started_at_utc ?? nowUtc),
            tz_iana: String(raw.tz_iana ?? 'America/Toronto'),
            logical_date: String(raw.logical_date ?? '1970-01-01'),
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'focus_segment',
          entityId: saved.id,
          op: saved.deleted_at_utc !== null ? 'delete' : 'upsert',
          version: saved.version,
          logicalDate: saved.logical_date,
          occurredAtUtc: nowUtc,
          payload: saved,
          eventType: 'focus_segment.workspace_imported',
        });
        this.database.db
          .prepare('UPDATE focus_segments SET server_seq = ? WHERE id = ?')
          .run(seq, saved.id);
        segmentCount += 1;
      }

      let pauseCount = 0;
      for (const raw of snapshot.focus_pauses) {
        const id = String(raw.id ?? '');
        const segmentId = String(raw.segment_id ?? '');
        if (!id || !segmentId) throw new PayloadValidationError('Focus pause record missing id or segment_id');
        const nextSeqHint = this.getHeadSeq() + 1;
        const saved = this.focusRepo.upsertPause(
          {
            ...(raw as unknown as UpsertFocusPauseInput),
            id,
            segment_id: segmentId,
            paused_at_utc: Number(raw.paused_at_utc ?? nowUtc),
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'focus_pause',
          entityId: saved.id,
          op: saved.deleted_at_utc !== null ? 'delete' : 'upsert',
          version: saved.version,
          logicalDate: null,
          occurredAtUtc: nowUtc,
          payload: saved,
          eventType: 'focus_pause.workspace_imported',
        });
        this.database.db
          .prepare('UPDATE focus_pauses SET server_seq = ? WHERE id = ?')
          .run(seq, saved.id);
        pauseCount += 1;
      }

      let envelopeCount = 0;
      for (const raw of snapshot.envelopes) {
        const id = String(raw.id ?? '');
        if (!id) throw new PayloadValidationError('Envelope record missing id');
        const nextSeqHint = this.getHeadSeq() + 1;
        const saved = this.spendRepo.upsertEnvelope(
          {
            id,
            name: String(raw.name ?? 'Operating'),
            envelope_kind: raw.envelope_kind !== undefined ? String(raw.envelope_kind) : undefined,
            rollover_policy: raw.rollover_policy !== undefined ? String(raw.rollover_policy) : undefined,
            default_discretionary:
              raw.default_discretionary !== undefined ? Number(raw.default_discretionary) : undefined,
            archived_at_utc:
              raw.archived_at_utc !== undefined
                ? raw.archived_at_utc === null
                  ? null
                  : Number(raw.archived_at_utc)
                : undefined,
            deleted_at_utc:
              raw.deleted_at_utc !== undefined
                ? raw.deleted_at_utc === null
                  ? null
                  : Number(raw.deleted_at_utc)
                : undefined,
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'envelope',
          entityId: saved.id,
          op: saved.deleted_at_utc !== null ? 'delete' : 'upsert',
          version: saved.version,
          logicalDate: null,
          occurredAtUtc: nowUtc,
          payload: saved,
          eventType: 'envelope.workspace_imported',
        });
        this.database.db.prepare('UPDATE envelopes SET server_seq = ? WHERE id = ?').run(seq, saved.id);
        envelopeCount += 1;
      }

      let allocationCount = 0;
      for (const raw of snapshot.budget_allocations) {
        const id = String(raw.id ?? '');
        const envelopeId = String(raw.envelope_id ?? '');
        if (!id || !envelopeId) {
          throw new PayloadValidationError('Budget allocation record missing id or envelope_id');
        }
        const nextSeqHint = this.getHeadSeq() + 1;
        const saved = this.spendRepo.upsertBudgetAllocation(
          {
            id,
            envelope_id: envelopeId,
            month_key: String(raw.month_key ?? '1970-01'),
            start_date: String(raw.start_date ?? '1970-01-01'),
            end_date: String(raw.end_date ?? '1970-01-31'),
            currency_code: raw.currency_code !== undefined ? String(raw.currency_code) : undefined,
            initial_assigned_minor: Math.trunc(
              Number(raw.initial_assigned_minor ?? raw.current_assigned_minor ?? 0),
            ),
            current_assigned_minor: Math.trunc(
              Number(raw.current_assigned_minor ?? raw.initial_assigned_minor ?? 0),
            ),
            active_days_mask: raw.active_days_mask !== undefined ? Number(raw.active_days_mask) : undefined,
            deleted_at_utc:
              raw.deleted_at_utc !== undefined
                ? raw.deleted_at_utc === null
                  ? null
                  : Number(raw.deleted_at_utc)
                : undefined,
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'budget_allocation',
          entityId: saved.id,
          op: saved.deleted_at_utc !== null ? 'delete' : 'upsert',
          version: saved.version,
          logicalDate: saved.start_date,
          occurredAtUtc: nowUtc,
          payload: saved,
          eventType: 'budget_allocation.workspace_imported',
        });
        this.database.db
          .prepare('UPDATE budget_allocations SET server_seq = ? WHERE id = ?')
          .run(seq, saved.id);
        allocationCount += 1;
      }

      let txCount = 0;
      for (const raw of snapshot.transactions) {
        const id = String(raw.id ?? '');
        if (!id) throw new PayloadValidationError('Transaction record missing id');
        const nextSeqHint = this.getHeadSeq() + 1;
        const saved = this.spendRepo.upsertTransaction(
          {
            id,
            envelope_id:
              raw.envelope_id !== undefined
                ? raw.envelope_id === null
                  ? null
                  : String(raw.envelope_id)
                : undefined,
            merchant_id:
              raw.merchant_id !== undefined
                ? raw.merchant_id === null
                  ? null
                  : String(raw.merchant_id)
                : undefined,
            entry_type: raw.entry_type !== undefined ? String(raw.entry_type) : undefined,
            tx_kind: raw.tx_kind !== undefined ? String(raw.tx_kind) : undefined,
            amount_minor: Math.trunc(Number(raw.amount_minor ?? 0)),
            currency_code: raw.currency_code !== undefined ? String(raw.currency_code) : undefined,
            home_amount_minor:
              raw.home_amount_minor !== undefined ? Math.trunc(Number(raw.home_amount_minor)) : undefined,
            is_discretionary:
              raw.is_discretionary !== undefined ? Number(raw.is_discretionary) : undefined,
            is_excluded_large:
              raw.is_excluded_large !== undefined ? Number(raw.is_excluded_large) : undefined,
            status: raw.status !== undefined ? String(raw.status) : undefined,
            fx_status: raw.fx_status !== undefined ? String(raw.fx_status) : undefined,
            occurred_at_utc: Number(raw.occurred_at_utc ?? nowUtc),
            tz_iana: String(raw.tz_iana ?? 'America/Toronto'),
            logical_date: String(raw.logical_date ?? '1970-01-01'),
            notes: raw.notes !== undefined ? (raw.notes === null ? null : String(raw.notes)) : undefined,
            metadata_json:
              raw.metadata_json !== undefined
                ? raw.metadata_json === null
                  ? null
                  : String(raw.metadata_json)
                : undefined,
            deleted_at_utc:
              raw.deleted_at_utc !== undefined
                ? raw.deleted_at_utc === null
                  ? null
                  : Number(raw.deleted_at_utc)
                : undefined,
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'transaction',
          entityId: saved.id,
          op: saved.deleted_at_utc !== null ? 'delete' : 'upsert',
          version: saved.version,
          logicalDate: saved.logical_date,
          occurredAtUtc: nowUtc,
          payload: saved,
          eventType: 'transaction.workspace_imported',
        });
        this.database.db
          .prepare('UPDATE transactions SET server_seq = ? WHERE id = ?')
          .run(seq, saved.id);
        txCount += 1;
      }

      const splitsByTx = new Map<string, TransactionSplitRecord[]>();
      let splitCount = 0;
      for (const raw of snapshot.transaction_splits) {
        const id = String(raw.id ?? '');
        const txId = String(raw.transaction_id ?? '');
        const categoryId = String(raw.category_id ?? '');
        if (!id || !txId || !categoryId) {
          throw new PayloadValidationError('Transaction split record missing id, transaction_id, or category_id');
        }
        const list = splitsByTx.get(txId) ?? [];
        list.push({
          id,
          transaction_id: txId,
          category_id: categoryId,
          amount_minor: Math.trunc(Number(raw.amount_minor ?? 0)),
        });
        splitsByTx.set(txId, list);
        splitCount += 1;
      }
      for (const [txId, splits] of splitsByTx.entries()) {
        this.spendRepo.replaceTransactionSplits(txId, splits);
      }

      let ruleCount = 0;
      for (const raw of snapshot.user_merchant_rules) {
        const id = String(raw.id ?? '');
        const normalizedMerchant = String(raw.normalized_merchant ?? '');
        const coreCategory = String(raw.core_category ?? '');
        if (!id || !normalizedMerchant || !coreCategory) {
          throw new PayloadValidationError('User merchant rule missing required fields');
        }
        this.spendRepo.upsertUserMerchantRule({
          id,
          normalized_merchant: normalizedMerchant,
          instrument_id: raw.instrument_id === null || raw.instrument_id === undefined ? null : String(raw.instrument_id),
          amount_bucket: raw.amount_bucket === null || raw.amount_bucket === undefined ? null : String(raw.amount_bucket),
          core_category: coreCategory,
          subcategory: raw.subcategory === null || raw.subcategory === undefined ? null : String(raw.subcategory),
          updated_at_utc: Number(raw.updated_at_utc ?? nowUtc),
        });
        ruleCount += 1;
      }

      let rollupCount = 0;
      for (const raw of snapshot.monthly_metric_rollups) {
        const monthKey = String(raw.month_key ?? '');
        const metricKey = String(raw.metric_key ?? '');
        if (!monthKey || !metricKey) {
          throw new PayloadValidationError('Monthly metric rollup missing month_key or metric_key');
        }
        this.spendRepo.upsertMonthlyMetricRollup({
          month_key: monthKey,
          metric_key: metricKey,
          value_minor: Math.trunc(Number(raw.value_minor ?? 0)),
          value_json: raw.value_json === null || raw.value_json === undefined ? null : String(raw.value_json),
          updated_at_utc: Number(raw.updated_at_utc ?? nowUtc),
        });
        rollupCount += 1;
      }

      let settingsCount = 0;
      if (snapshot.user_settings && typeof snapshot.user_settings === 'object') {
        const raw = snapshot.user_settings;
        const settingsId =
          typeof raw.id === 'string' && raw.id.trim().length > 0 ? raw.id.trim() : 'default';
        const nextSeqHint = this.getHeadSeq() + 1;
        const saved = this.spendRepo.upsertUserSettings(
          {
            id: settingsId,
            profile_json: asJsonColumnOrUndefined(raw.profile_json),
            preferences_json: asJsonColumnOrUndefined(raw.preferences_json),
            spend_settings_json: asJsonColumnOrUndefined(raw.spend_settings_json),
            app_settings_json: asJsonColumnOrUndefined(raw.app_settings_json),
            base_tags_json: asJsonColumnOrUndefined(raw.base_tags_json),
            custom_tags_json: asJsonColumnOrUndefined(raw.custom_tags_json),
            avatar_data_uri: validateAvatarDataUri(raw.avatar_data_uri),
            updated_at_utc: normalizeIsoTimestamp(raw.updated_at_utc, nowUtc),
            deleted_at_utc: normalizeNullableIsoTimestamp(raw.deleted_at_utc),
          },
          nextSeqHint,
        );
        const seq = this.recordChangeAndEvent({
          entityType: 'user_settings',
          entityId: saved.id,
          op: saved.deleted_at_utc !== null ? 'delete' : 'upsert',
          version: saved.version,
          logicalDate: null,
          occurredAtUtc: nowUtc,
          payload: saved,
          eventType: 'user_settings.workspace_imported',
        });
        this.database.db
          .prepare('UPDATE user_settings SET server_seq = ? WHERE id = ?')
          .run(seq, saved.id);
        settingsCount = 1;
      }

      return {
        ok: true as const,
        server_head_seq: this.getHeadSeq(),
        imported_counts: {
          tasks: taskCount,
          focus_segments: segmentCount,
          focus_pauses: pauseCount,
          envelopes: envelopeCount,
          budget_allocations: allocationCount,
          transactions: txCount,
          transaction_splits: splitCount,
          user_merchant_rules: ruleCount,
          monthly_metric_rollups: rollupCount,
          user_settings: settingsCount,
        },
      };
    });
  }

  public getArchivePage(params: {
    domain: 'tasks' | 'focus_segments' | 'transactions';
    cursorDate: string | null;
    cursorId: string | null;
    limit: number;
  }) {
    const safeLimit = Math.min(Math.max(1, params.limit), 200);
    if (params.domain === 'tasks') {
      const rows = this.tasksRepo.listArchivePage(params.cursorDate, params.cursorId, safeLimit + 1);
      const hasMore = rows.length > safeLimit;
      const items = hasMore ? rows.slice(0, safeLimit) : rows;
      const last = items[items.length - 1];
      return {
        domain: params.domain,
        items,
        has_more: hasMore,
        next_cursor: last ? { logical_date: last.created_logical_date, id: last.id } : null,
      };
    }

    if (params.domain === 'focus_segments') {
      const rows = this.focusRepo.listArchivePage(params.cursorDate, params.cursorId, safeLimit + 1);
      const hasMore = rows.length > safeLimit;
      const items = hasMore ? rows.slice(0, safeLimit) : rows;
      const last = items[items.length - 1];
      return {
        domain: params.domain,
        items,
        has_more: hasMore,
        next_cursor: last ? { logical_date: last.logical_date, id: last.id } : null,
      };
    }

    const rows = this.spendRepo.listArchivePage(params.cursorDate, params.cursorId, safeLimit + 1);
    const hasMore = rows.length > safeLimit;
    const items = hasMore ? rows.slice(0, safeLimit) : rows;
    const last = items[items.length - 1];
    return {
      domain: params.domain,
      items,
      has_more: hasMore,
      next_cursor: last ? { logical_date: last.logical_date, id: last.id } : null,
    };
  }
}
