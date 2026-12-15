import {
  asNullableNumber,
  asNullableString,
  asNumber,
  asString,
  type SqlRow,
  type TuduDatabase,
} from './db.js';

export interface EnvelopeRecord {
  readonly id: string;
  readonly name: string;
  readonly envelope_kind: string;
  readonly rollover_policy: string;
  readonly default_discretionary: number;
  readonly archived_at_utc: number | null;
  readonly version: number;
  readonly server_seq: number;
  readonly deleted_at_utc: number | null;
}

export interface BudgetAllocationRecord {
  readonly id: string;
  readonly envelope_id: string;
  readonly month_key: string;
  readonly start_date: string;
  readonly end_date: string;
  readonly currency_code: string;
  readonly initial_assigned_minor: number;
  readonly current_assigned_minor: number;
  readonly active_days_mask: number;
  readonly version: number;
  readonly server_seq: number;
  readonly deleted_at_utc: number | null;
}

export interface TransactionRecord {
  readonly id: string;
  readonly envelope_id: string | null;
  readonly merchant_id: string | null;
  readonly entry_type: string;
  readonly tx_kind: string;
  readonly amount_minor: number;
  readonly currency_code: string;
  readonly home_amount_minor: number;
  readonly is_discretionary: number;
  readonly is_excluded_large: number;
  readonly status: string;
  readonly fx_status: string;
  readonly occurred_at_utc: number;
  readonly tz_iana: string;
  readonly logical_date: string;
  readonly notes: string | null;
  readonly metadata_json: string | null;
  readonly version: number;
  readonly server_seq: number;
  readonly deleted_at_utc: number | null;
}

export interface RawEventRecord {
  readonly id: string;
  readonly source: string;
  readonly package_name: string;
  readonly channel_id: string | null;
  readonly payload_sha256: string;
  readonly raw_title: string | null;
  readonly raw_body: string | null;
  readonly posted_at_utc: number;
  readonly filter_status: string;
  readonly created_at_utc: number;
}

export interface RawEventLogRecord extends RawEventRecord {
  readonly linked_transaction_id: string | null;
}

export interface TransactionSplitRecord {
  readonly id: string;
  readonly transaction_id: string;
  readonly category_id: string;
  readonly amount_minor: number;
}

export interface UserMerchantRuleRecord {
  readonly id: string;
  readonly normalized_merchant: string;
  readonly instrument_id: string | null;
  readonly amount_bucket: string | null;
  readonly core_category: string;
  readonly subcategory: string | null;
  readonly updated_at_utc: number;
}

export interface LlmMerchantCacheRecord {
  readonly normalized_merchant: string;
  readonly pos_prefix_hint: string;
  readonly canonical_merchant_name: string;
  readonly core_category: string;
  readonly subcategory: string | null;
  readonly confidence: number;
  readonly expires_at_utc: number;
}

export interface InboxPairRecord {
  readonly id: string;
  readonly primary_tx_id: string;
  readonly secondary_tx_id: string;
  readonly similarity_score: number;
  readonly match_reason: string;
  readonly status: string;
  readonly created_at_utc: number;
  readonly resolved_at_utc: number | null;
}

export interface MonthlyMetricRollupRecord {
  readonly month_key: string;
  readonly metric_key: string;
  readonly value_minor: number;
  readonly value_json: string | null;
  readonly updated_at_utc: number;
}

function rowToEnvelope(row: SqlRow): EnvelopeRecord {
  return {
    id: asString(row.id),
    name: asString(row.name),
    envelope_kind: asString(row.envelope_kind, 'operating'),
    rollover_policy: asString(row.rollover_policy, 'carry_forward'),
    default_discretionary: asNumber(row.default_discretionary, 1),
    archived_at_utc: asNullableNumber(row.archived_at_utc),
    version: asNumber(row.version, 1),
    server_seq: asNumber(row.server_seq, 0),
    deleted_at_utc: asNullableNumber(row.deleted_at_utc),
  };
}

function rowToBudgetAllocation(row: SqlRow): BudgetAllocationRecord {
  return {
    id: asString(row.id),
    envelope_id: asString(row.envelope_id),
    month_key: asString(row.month_key),
    start_date: asString(row.start_date),
    end_date: asString(row.end_date),
    currency_code: asString(row.currency_code, 'CAD'),
    initial_assigned_minor: asNumber(row.initial_assigned_minor),
    current_assigned_minor: asNumber(row.current_assigned_minor),
    active_days_mask: asNumber(row.active_days_mask, 62),
    version: asNumber(row.version, 1),
    server_seq: asNumber(row.server_seq, 0),
    deleted_at_utc: asNullableNumber(row.deleted_at_utc),
  };
}

function rowToTransaction(row: SqlRow): TransactionRecord {
  return {
    id: asString(row.id),
    envelope_id: asNullableString(row.envelope_id),
    merchant_id: asNullableString(row.merchant_id),
    entry_type: asString(row.entry_type, 'PURCHASE'),
    tx_kind: asString(row.tx_kind, 'EXPENSE'),
    amount_minor: asNumber(row.amount_minor),
    currency_code: asString(row.currency_code, 'CAD'),
    home_amount_minor: asNumber(row.home_amount_minor),
    is_discretionary: asNumber(row.is_discretionary, 1),
    is_excluded_large: asNumber(row.is_excluded_large, 0),
    status: asString(row.status, 'PENDING_INBOX'),
    fx_status: asString(row.fx_status, 'DOMESTIC'),
    occurred_at_utc: asNumber(row.occurred_at_utc),
    tz_iana: asString(row.tz_iana, 'America/Toronto'),
    logical_date: asString(row.logical_date),
    notes: asNullableString(row.notes),
    metadata_json: asNullableString(row.metadata_json),
    version: asNumber(row.version, 1),
    server_seq: asNumber(row.server_seq, 0),
    deleted_at_utc: asNullableNumber(row.deleted_at_utc),
  };
}

function rowToRawEvent(row: SqlRow): RawEventRecord {
  return {
    id: asString(row.id),
    source: asString(row.source),
    package_name: asString(row.package_name),
    channel_id: asNullableString(row.channel_id),
    payload_sha256: asString(row.payload_sha256),
    raw_title: asNullableString(row.raw_title),
    raw_body: asNullableString(row.raw_body),
    posted_at_utc: asNumber(row.posted_at_utc),
    filter_status: asString(row.filter_status),
    created_at_utc: asNumber(row.created_at_utc),
  };
}

function rowToRawEventLog(row: SqlRow): RawEventLogRecord {
  return {
    ...rowToRawEvent(row),
    linked_transaction_id: asNullableString(row.linked_transaction_id),
  };
}

function rowToTransactionSplit(row: SqlRow): TransactionSplitRecord {
  return {
    id: asString(row.id),
    transaction_id: asString(row.transaction_id),
    category_id: asString(row.category_id),
    amount_minor: asNumber(row.amount_minor),
  };
}

function rowToUserRule(row: SqlRow): UserMerchantRuleRecord {
  return {
    id: asString(row.id),
    normalized_merchant: asString(row.normalized_merchant),
    instrument_id: asNullableString(row.instrument_id),
    amount_bucket: asNullableString(row.amount_bucket),
    core_category: asString(row.core_category),
    subcategory: asNullableString(row.subcategory),
    updated_at_utc: asNumber(row.updated_at_utc),
  };
}

function rowToLlmCache(row: SqlRow): LlmMerchantCacheRecord {
  return {
    normalized_merchant: asString(row.normalized_merchant),
    pos_prefix_hint: asString(row.pos_prefix_hint),
    canonical_merchant_name: asString(row.canonical_merchant_name),
    core_category: asString(row.core_category),
    subcategory: asNullableString(row.subcategory),
    confidence: asNumber(row.confidence),
    expires_at_utc: asNumber(row.expires_at_utc),
  };
}

function rowToInboxPair(row: SqlRow): InboxPairRecord {
  return {
    id: asString(row.id),
    primary_tx_id: asString(row.primary_tx_id),
    secondary_tx_id: asString(row.secondary_tx_id),
    similarity_score: asNumber(row.similarity_score),
    match_reason: asString(row.match_reason),
    status: asString(row.status),
    created_at_utc: asNumber(row.created_at_utc),
    resolved_at_utc: asNullableNumber(row.resolved_at_utc),
  };
}

function rowToRollup(row: SqlRow): MonthlyMetricRollupRecord {
  return {
    month_key: asString(row.month_key),
    metric_key: asString(row.metric_key),
    value_minor: asNumber(row.value_minor),
    value_json: asNullableString(row.value_json),
    updated_at_utc: asNumber(row.updated_at_utc),
  };
}

export class SpendRepo {
  constructor(private readonly database: TuduDatabase) {}

  public getEnvelopeById(id: string): EnvelopeRecord | null {
    const row = this.database.getRow('SELECT * FROM envelopes WHERE id = ?', id);
    return row ? rowToEnvelope(row) : null;
  }

  public listEnvelopes(): EnvelopeRecord[] {
    return this.database.getAll('SELECT * FROM envelopes ORDER BY id ASC').map(rowToEnvelope);
  }

  public upsertEnvelope(
    input: {
      id: string;
      name: string;
      envelope_kind?: string | undefined;
      rollover_policy?: string | undefined;
      default_discretionary?: number | undefined;
      archived_at_utc?: number | null | undefined;
      deleted_at_utc?: number | null | undefined;
    },
    serverSeq: number,
  ): EnvelopeRecord {
    const existing = this.getEnvelopeById(input.id);
    const nextVersion = existing ? existing.version + 1 : 1;

    this.database.db
      .prepare(
        `INSERT INTO envelopes (
          id, name, envelope_kind, rollover_policy, default_discretionary,
          archived_at_utc, version, server_seq, deleted_at_utc
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
          name = excluded.name,
          envelope_kind = excluded.envelope_kind,
          rollover_policy = excluded.rollover_policy,
          default_discretionary = excluded.default_discretionary,
          archived_at_utc = excluded.archived_at_utc,
          version = excluded.version,
          server_seq = excluded.server_seq,
          deleted_at_utc = excluded.deleted_at_utc`,
      )
      .run(
        input.id,
        input.name,
        input.envelope_kind ?? existing?.envelope_kind ?? 'operating',
        input.rollover_policy ?? existing?.rollover_policy ?? 'carry_forward',
        input.default_discretionary ?? existing?.default_discretionary ?? 1,
        input.archived_at_utc !== undefined
          ? input.archived_at_utc
          : (existing?.archived_at_utc ?? null),
        nextVersion,
        serverSeq,
        input.deleted_at_utc !== undefined
          ? input.deleted_at_utc
          : (existing?.deleted_at_utc ?? null),
      );

    const saved = this.getEnvelopeById(input.id);
    if (!saved) throw new Error(`Failed to reload envelope ${input.id}`);
    return saved;
  }

  public getBudgetAllocationById(id: string): BudgetAllocationRecord | null {
    const row = this.database.getRow('SELECT * FROM budget_allocations WHERE id = ?', id);
    return row ? rowToBudgetAllocation(row) : null;
  }

  public listBudgetAllocations(monthKey?: string): BudgetAllocationRecord[] {
    if (monthKey) {
      return this.database
        .getAll(
          'SELECT * FROM budget_allocations WHERE month_key = ? AND deleted_at_utc IS NULL ORDER BY id ASC',
          monthKey,
        )
        .map(rowToBudgetAllocation);
    }
    return this.database
      .getAll('SELECT * FROM budget_allocations ORDER BY month_key DESC, id ASC')
      .map(rowToBudgetAllocation);
  }

  /**
   * Upserts a budget allocation while strictly preserving immutable `initial_assigned_minor`
   * once created.
   */
  public upsertBudgetAllocation(
    input: {
      id: string;
      envelope_id: string;
      month_key: string;
      start_date: string;
      end_date: string;
      currency_code?: string | undefined;
      initial_assigned_minor: number;
      current_assigned_minor: number;
      active_days_mask?: number | undefined;
      deleted_at_utc?: number | null | undefined;
    },
    serverSeq: number,
  ): BudgetAllocationRecord {
    const existing = this.getBudgetAllocationById(input.id);
    const nextVersion = existing ? existing.version + 1 : 1;
    const immutableInitial = existing
      ? existing.initial_assigned_minor
      : Math.trunc(input.initial_assigned_minor);

    this.database.db
      .prepare(
        `INSERT INTO budget_allocations (
          id, envelope_id, month_key, start_date, end_date, currency_code,
          initial_assigned_minor, current_assigned_minor, active_days_mask,
          version, server_seq, deleted_at_utc
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
          envelope_id = excluded.envelope_id,
          month_key = excluded.month_key,
          start_date = excluded.start_date,
          end_date = excluded.end_date,
          currency_code = excluded.currency_code,
          initial_assigned_minor = budget_allocations.initial_assigned_minor,
          current_assigned_minor = excluded.current_assigned_minor,
          active_days_mask = excluded.active_days_mask,
          version = excluded.version,
          server_seq = excluded.server_seq,
          deleted_at_utc = excluded.deleted_at_utc`,
      )
      .run(
        input.id,
        input.envelope_id,
        input.month_key,
        input.start_date,
        input.end_date,
        input.currency_code ?? existing?.currency_code ?? 'CAD',
        immutableInitial,
        Math.trunc(input.current_assigned_minor),
        input.active_days_mask ?? existing?.active_days_mask ?? 62,
        nextVersion,
        serverSeq,
        input.deleted_at_utc !== undefined
          ? input.deleted_at_utc
          : (existing?.deleted_at_utc ?? null),
      );

    const saved = this.getBudgetAllocationById(input.id);
    if (!saved) throw new Error(`Failed to reload budget allocation ${input.id}`);
    return saved;
  }

  public getTransactionById(id: string): TransactionRecord | null {
    const row = this.database.getRow('SELECT * FROM transactions WHERE id = ?', id);
    return row ? rowToTransaction(row) : null;
  }

  public upsertTransaction(
    input: {
      id: string;
      envelope_id?: string | null | undefined;
      merchant_id?: string | null | undefined;
      entry_type?: string | undefined;
      tx_kind?: string | undefined;
      amount_minor: number;
      currency_code?: string | undefined;
      home_amount_minor?: number | undefined;
      is_discretionary?: number | undefined;
      is_excluded_large?: number | undefined;
      status?: string | undefined;
      fx_status?: string | undefined;
      occurred_at_utc: number;
      tz_iana: string;
      logical_date: string;
      notes?: string | null | undefined;
      metadata_json?: string | null | undefined;
      deleted_at_utc?: number | null | undefined;
    },
    serverSeq: number,
  ): TransactionRecord {
    const existing = this.getTransactionById(input.id);
    const nextVersion = existing ? existing.version + 1 : 1;
    const amountMinor = Math.trunc(input.amount_minor);
    const homeAmountMinor = Math.trunc(input.home_amount_minor ?? amountMinor);

    this.database.db
      .prepare(
        `INSERT INTO transactions (
          id, envelope_id, merchant_id, entry_type, tx_kind, amount_minor,
          currency_code, home_amount_minor, is_discretionary, is_excluded_large,
          status, fx_status, occurred_at_utc, tz_iana, logical_date,
          notes, metadata_json, version, server_seq, deleted_at_utc
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
          envelope_id = excluded.envelope_id,
          merchant_id = excluded.merchant_id,
          entry_type = excluded.entry_type,
          tx_kind = excluded.tx_kind,
          amount_minor = excluded.amount_minor,
          currency_code = excluded.currency_code,
          home_amount_minor = excluded.home_amount_minor,
          is_discretionary = excluded.is_discretionary,
          is_excluded_large = excluded.is_excluded_large,
          status = excluded.status,
          fx_status = excluded.fx_status,
          occurred_at_utc = excluded.occurred_at_utc,
          tz_iana = excluded.tz_iana,
          logical_date = excluded.logical_date,
          notes = excluded.notes,
          metadata_json = excluded.metadata_json,
          version = excluded.version,
          server_seq = excluded.server_seq,
          deleted_at_utc = excluded.deleted_at_utc`,
      )
      .run(
        input.id,
        input.envelope_id !== undefined ? input.envelope_id : (existing?.envelope_id ?? null),
        input.merchant_id !== undefined ? input.merchant_id : (existing?.merchant_id ?? null),
        input.entry_type ?? existing?.entry_type ?? 'PURCHASE',
        input.tx_kind ?? existing?.tx_kind ?? 'EXPENSE',
        amountMinor,
        input.currency_code ?? existing?.currency_code ?? 'CAD',
        homeAmountMinor,
        input.is_discretionary ?? existing?.is_discretionary ?? 1,
        input.is_excluded_large ?? existing?.is_excluded_large ?? 0,
        input.status ?? existing?.status ?? 'PENDING_INBOX',
        input.fx_status ?? existing?.fx_status ?? 'DOMESTIC',
        input.occurred_at_utc,
        input.tz_iana,
        input.logical_date,
        input.notes !== undefined ? input.notes : (existing?.notes ?? null),
        input.metadata_json !== undefined ? input.metadata_json : (existing?.metadata_json ?? null),
        nextVersion,
        serverSeq,
        input.deleted_at_utc !== undefined
          ? input.deleted_at_utc
          : (existing?.deleted_at_utc ?? null),
      );

    const saved = this.getTransactionById(input.id);
    if (!saved) throw new Error(`Failed to reload transaction ${input.id}`);
    return saved;
  }

  public softDeleteTransaction(
    id: string,
    deletedAtUtc: number,
    serverSeq: number,
  ): TransactionRecord | null {
    const existing = this.getTransactionById(id);
    if (!existing) return null;
    this.database.db
      .prepare(
        'UPDATE transactions SET deleted_at_utc = ?, version = version + 1, server_seq = ? WHERE id = ?',
      )
      .run(deletedAtUtc, serverSeq, id);
    return this.getTransactionById(id);
  }

  public listTransactionsSinceFloor(floorDate: string): TransactionRecord[] {
    return this.database
      .getAll(
        'SELECT * FROM transactions WHERE logical_date >= ? ORDER BY logical_date DESC, id DESC',
        floorDate,
      )
      .map(rowToTransaction);
  }

  public listTransactionsByMonth(monthKey: string): TransactionRecord[] {
    return this.database
      .getAll(
        `SELECT * FROM transactions
         WHERE deleted_at_utc IS NULL
           AND substr(logical_date, 1, 7) = ?
         ORDER BY logical_date ASC, occurred_at_utc ASC, id ASC`,
        monthKey,
      )
      .map(rowToTransaction);
  }

  public listTransactionsInWindow(minOccurredUtc: number, maxOccurredUtc: number): TransactionRecord[] {
    return this.database
      .getAll(
        `SELECT * FROM transactions
         WHERE deleted_at_utc IS NULL
           AND occurred_at_utc >= ?
           AND occurred_at_utc <= ?
         ORDER BY occurred_at_utc ASC, id ASC`,
        minOccurredUtc,
        maxOccurredUtc,
      )
      .map(rowToTransaction);
  }

  public listPendingInbox(): TransactionRecord[] {
    return this.database
      .getAll(
        `SELECT * FROM transactions
         WHERE deleted_at_utc IS NULL
           AND status IN ('PENDING_INBOX', 'PROVISIONAL_HOLD', 'TRANSIT_TAP_HOLD')
         ORDER BY occurred_at_utc DESC, id DESC`,
      )
      .map(rowToTransaction);
  }

  public listArchivePage(
    cursorDate: string | null,
    cursorId: string | null,
    limit: number,
  ): TransactionRecord[] {
    if (cursorDate && cursorId) {
      return this.database
        .getAll(
          `SELECT * FROM transactions
           WHERE deleted_at_utc IS NULL
             AND (logical_date < ? OR (logical_date = ? AND id < ?))
           ORDER BY logical_date DESC, id DESC
           LIMIT ?`,
          cursorDate,
          cursorDate,
          cursorId,
          limit,
        )
        .map(rowToTransaction);
    }
    return this.database
      .getAll(
        `SELECT * FROM transactions
         WHERE deleted_at_utc IS NULL
         ORDER BY logical_date DESC, id DESC
         LIMIT ?`,
        limit,
      )
      .map(rowToTransaction);
  }

  public insertRawEvent(input: RawEventRecord): { inserted: boolean; record: RawEventRecord } {
    const existing = this.database.getRow(
      'SELECT * FROM raw_events WHERE payload_sha256 = ?',
      input.payload_sha256,
    );
    if (existing) {
      return { inserted: false, record: rowToRawEvent(existing) };
    }
    this.database.db
      .prepare(
        `INSERT INTO raw_events (
          id, source, package_name, channel_id, payload_sha256,
          raw_title, raw_body, posted_at_utc, filter_status, created_at_utc
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      )
      .run(
        input.id,
        input.source,
        input.package_name,
        input.channel_id,
        input.payload_sha256,
        input.raw_title,
        input.raw_body,
        input.posted_at_utc,
        input.filter_status,
        input.created_at_utc,
      );
    return { inserted: true, record: input };
  }

  public linkRawEvent(rawEventId: string, transactionId: string): void {
    this.database.db
      .prepare(
        'INSERT OR IGNORE INTO raw_event_links (raw_event_id, transaction_id) VALUES (?, ?)',
      )
      .run(rawEventId, transactionId);
  }

  public listRawEvents(params: {
    limit: number;
    beforePostedAtUtc?: number | null | undefined;
    filterStatus?: string | null | undefined;
    source?: string | null | undefined;
  }): RawEventLogRecord[] {
    const clauses: string[] = [];
    const args: Array<string | number> = [];

    if (params.beforePostedAtUtc !== undefined && params.beforePostedAtUtc !== null) {
      clauses.push('re.posted_at_utc < ?');
      args.push(Math.trunc(params.beforePostedAtUtc));
    }
    if (params.filterStatus) {
      clauses.push('re.filter_status = ?');
      args.push(params.filterStatus);
    }
    if (params.source) {
      clauses.push('re.source = ?');
      args.push(params.source);
    }

    const whereSql = clauses.length > 0 ? `WHERE ${clauses.join(' AND ')}` : '';
    args.push(Math.max(1, Math.trunc(params.limit)));

    return this.database
      .getAll(
        `SELECT re.*,
                (SELECT rel.transaction_id FROM raw_event_links rel WHERE rel.raw_event_id = re.id LIMIT 1) AS linked_transaction_id
         FROM raw_events re
         ${whereSql}
         ORDER BY re.posted_at_utc DESC, re.id DESC
         LIMIT ?`,
        ...args,
      )
      .map(rowToRawEventLog);
  }

  public listSplitsForTransaction(transactionId: string): TransactionSplitRecord[] {
    return this.database
      .getAll(
        'SELECT * FROM transaction_splits WHERE transaction_id = ? ORDER BY id ASC',
        transactionId,
      )
      .map(rowToTransactionSplit);
  }

  public listSplitsByTransactionIds(
    transactionIds: readonly string[],
  ): Map<string, TransactionSplitRecord[]> {
    const map = new Map<string, TransactionSplitRecord[]>();
    if (transactionIds.length === 0) return map;
    const placeholders = transactionIds.map(() => '?').join(', ');
    const rows = this.database
      .getAll(
        `SELECT * FROM transaction_splits WHERE transaction_id IN (${placeholders}) ORDER BY id ASC`,
        ...transactionIds,
      )
      .map(rowToTransactionSplit);
    for (const split of rows) {
      const list = map.get(split.transaction_id) ?? [];
      list.push(split);
      map.set(split.transaction_id, list);
    }
    return map;
  }

  public replaceTransactionSplits(
    transactionId: string,
    splits: readonly TransactionSplitRecord[],
  ): TransactionSplitRecord[] {
    this.database.db
      .prepare('DELETE FROM transaction_splits WHERE transaction_id = ?')
      .run(transactionId);

    const insertStmt = this.database.db.prepare(
      'INSERT INTO transaction_splits (id, transaction_id, category_id, amount_minor) VALUES (?, ?, ?, ?)',
    );
    for (const split of splits) {
      insertStmt.run(split.id, transactionId, split.category_id, Math.trunc(split.amount_minor));
    }
    return this.listSplitsForTransaction(transactionId);
  }

  public findUserMerchantRule(
    normalizedMerchant: string,
    instrumentId?: string | null,
    amountBucket?: string | null,
  ): UserMerchantRuleRecord | null {
    const rows = this.database
      .getAll(
        'SELECT * FROM user_merchant_rules WHERE normalized_merchant = ? ORDER BY updated_at_utc DESC',
        normalizedMerchant,
      )
      .map(rowToUserRule);

    // Most specific match first (instrument + amount bucket -> instrument -> amount -> generic)
    const exactBoth = rows.find(
      (r) =>
        instrumentId &&
        amountBucket &&
        r.instrument_id === instrumentId &&
        r.amount_bucket === amountBucket,
    );
    if (exactBoth) return exactBoth;

    const exactInst = rows.find(
      (r) => instrumentId && r.instrument_id === instrumentId && r.amount_bucket === null,
    );
    if (exactInst) return exactInst;

    const exactBucket = rows.find(
      (r) => amountBucket && r.amount_bucket === amountBucket && r.instrument_id === null,
    );
    if (exactBucket) return exactBucket;

    return rows.find((r) => r.instrument_id === null && r.amount_bucket === null) ?? null;
  }

  public listUserMerchantRules(): UserMerchantRuleRecord[] {
    return this.database
      .getAll('SELECT * FROM user_merchant_rules ORDER BY updated_at_utc DESC')
      .map(rowToUserRule);
  }

  public upsertUserMerchantRule(rule: UserMerchantRuleRecord): void {
    this.database.db
      .prepare(
        `INSERT INTO user_merchant_rules (
          id, normalized_merchant, instrument_id, amount_bucket,
          core_category, subcategory, updated_at_utc
        ) VALUES (?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
          normalized_merchant = excluded.normalized_merchant,
          instrument_id = excluded.instrument_id,
          amount_bucket = excluded.amount_bucket,
          core_category = excluded.core_category,
          subcategory = excluded.subcategory,
          updated_at_utc = excluded.updated_at_utc`,
      )
      .run(
        rule.id,
        rule.normalized_merchant,
        rule.instrument_id,
        rule.amount_bucket,
        rule.core_category,
        rule.subcategory,
        rule.updated_at_utc,
      );
  }

  public getLlmCache(
    normalizedMerchant: string,
    posPrefixHint: string,
    nowUtc: number,
  ): LlmMerchantCacheRecord | null {
    const row = this.database.getRow(
      `SELECT * FROM llm_merchant_cache
       WHERE normalized_merchant = ? AND pos_prefix_hint = ? AND expires_at_utc > ?`,
      normalizedMerchant,
      posPrefixHint,
      nowUtc,
    );
    return row ? rowToLlmCache(row) : null;
  }

  public upsertLlmCache(entry: LlmMerchantCacheRecord): void {
    this.database.db
      .prepare(
        `INSERT INTO llm_merchant_cache (
          normalized_merchant, pos_prefix_hint, canonical_merchant_name,
          core_category, subcategory, confidence, expires_at_utc
        ) VALUES (?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(normalized_merchant, pos_prefix_hint) DO UPDATE SET
          canonical_merchant_name = excluded.canonical_merchant_name,
          core_category = excluded.core_category,
          subcategory = excluded.subcategory,
          confidence = excluded.confidence,
          expires_at_utc = excluded.expires_at_utc`,
      )
      .run(
        entry.normalized_merchant,
        entry.pos_prefix_hint,
        entry.canonical_merchant_name,
        entry.core_category,
        entry.subcategory,
        entry.confidence,
        entry.expires_at_utc,
      );
  }

  public upsertInboxPair(pair: InboxPairRecord): void {
    this.database.db
      .prepare(
        `INSERT INTO inbox_pairs (
          id, primary_tx_id, secondary_tx_id, similarity_score,
          match_reason, status, created_at_utc, resolved_at_utc
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
          status = excluded.status,
          resolved_at_utc = excluded.resolved_at_utc`,
      )
      .run(
        pair.id,
        pair.primary_tx_id,
        pair.secondary_tx_id,
        pair.similarity_score,
        pair.match_reason,
        pair.status,
        pair.created_at_utc,
        pair.resolved_at_utc,
      );
  }

  public getInboxPairById(id: string): InboxPairRecord | null {
    const row = this.database.getRow('SELECT * FROM inbox_pairs WHERE id = ?', id);
    return row ? rowToInboxPair(row) : null;
  }

  public findMergedPairForTransaction(txId: string): InboxPairRecord | null {
    const row = this.database.getRow(
      `SELECT * FROM inbox_pairs
       WHERE (primary_tx_id = ? OR secondary_tx_id = ?) AND status = 'MERGED'
       ORDER BY created_at_utc DESC LIMIT 1`,
      txId,
      txId,
    );
    return row ? rowToInboxPair(row) : null;
  }

  public listOpenInboxPairs(): InboxPairRecord[] {
    return this.database
      .getAll("SELECT * FROM inbox_pairs WHERE status = 'REVIEW' ORDER BY created_at_utc DESC")
      .map(rowToInboxPair);
  }

  public resolveOpenPairsForTransaction(txId: string, status: string, resolvedAtUtc: number): void {
    this.database.db
      .prepare(
        `UPDATE inbox_pairs
         SET status = ?, resolved_at_utc = ?
         WHERE status = 'REVIEW' AND (primary_tx_id = ? OR secondary_tx_id = ?)`,
      )
      .run(status, resolvedAtUtc, txId, txId);
  }

  public upsertMonthlyMetricRollup(rollup: MonthlyMetricRollupRecord): void {
    this.database.db
      .prepare(
        `INSERT INTO monthly_metric_rollups (
          month_key, metric_key, value_minor, value_json, updated_at_utc
        ) VALUES (?, ?, ?, ?, ?)
        ON CONFLICT(month_key, metric_key) DO UPDATE SET
          value_minor = excluded.value_minor,
          value_json = excluded.value_json,
          updated_at_utc = excluded.updated_at_utc`,
      )
      .run(
        rollup.month_key,
        rollup.metric_key,
        Math.trunc(rollup.value_minor),
        rollup.value_json,
        rollup.updated_at_utc,
      );
  }

  public listMonthlyMetricRollups(): MonthlyMetricRollupRecord[] {
    return this.database
      .getAll('SELECT * FROM monthly_metric_rollups ORDER BY month_key DESC, metric_key ASC')
      .map(rowToRollup);
  }
}
