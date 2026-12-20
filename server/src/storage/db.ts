import fs from 'node:fs';
import path from 'node:path';
import { DatabaseSync, type SQLInputValue, type SQLOutputValue } from 'node:sqlite';

export type SqlRow = Record<string, SQLOutputValue>;

export interface HotBackupResult {
  readonly backupPath: string;
  readonly retained: number;
  readonly pruned: readonly string[];
}

export const MIGRATION_V1_SQL = `
CREATE TABLE IF NOT EXISTS schema_migrations (
  version INTEGER PRIMARY KEY,
  applied_at_utc INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS sync_meta (
  key TEXT PRIMARY KEY,
  value TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS applied_mutations (
  mutation_id TEXT PRIMARY KEY,
  client_id TEXT NOT NULL,
  applied_at_utc INTEGER NOT NULL,
  server_seq INTEGER NOT NULL,
  result_json TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS tasks (
  id TEXT PRIMARY KEY,
  recurrence_rule_id TEXT,
  title TEXT NOT NULL,
  priority INTEGER NOT NULL DEFAULT 3,
  status TEXT NOT NULL DEFAULT 'open',
  estimated_sec INTEGER,
  initial_due_local_date TEXT,
  due_local_date TEXT,
  reschedule_count INTEGER NOT NULL DEFAULT 0,
  reminder_at_utc INTEGER,
  notes TEXT,
  subtasks_json TEXT,
  tags_json TEXT,
  created_at_utc INTEGER NOT NULL,
  created_tz_iana TEXT NOT NULL,
  created_logical_date TEXT NOT NULL,
  first_started_at_utc INTEGER,
  completed_at_utc INTEGER,
  completed_logical_date TEXT,
  version INTEGER NOT NULL DEFAULT 1,
  server_seq INTEGER NOT NULL DEFAULT 0,
  deleted_at_utc INTEGER
);

CREATE TABLE IF NOT EXISTS focus_segments (
  id TEXT PRIMARY KEY,
  task_id TEXT REFERENCES tasks(id),
  segment_kind TEXT NOT NULL,
  planned_sec INTEGER NOT NULL,
  actual_active_sec INTEGER NOT NULL DEFAULT 0,
  overtime_sec INTEGER NOT NULL DEFAULT 0,
  paused_total_sec INTEGER NOT NULL DEFAULT 0,
  pause_count INTEGER NOT NULL DEFAULT 0,
  termination_reason TEXT,
  started_at_utc INTEGER NOT NULL,
  ended_at_utc INTEGER,
  tz_iana TEXT NOT NULL,
  logical_date TEXT NOT NULL,
  version INTEGER NOT NULL DEFAULT 1,
  server_seq INTEGER NOT NULL DEFAULT 0,
  deleted_at_utc INTEGER
);

CREATE TABLE IF NOT EXISTS focus_pauses (
  id TEXT PRIMARY KEY,
  segment_id TEXT NOT NULL REFERENCES focus_segments(id),
  paused_at_utc INTEGER NOT NULL,
  resumed_at_utc INTEGER,
  reason_tag TEXT,
  version INTEGER NOT NULL DEFAULT 1,
  server_seq INTEGER NOT NULL DEFAULT 0,
  deleted_at_utc INTEGER
);

CREATE TABLE IF NOT EXISTS envelopes (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  envelope_kind TEXT NOT NULL DEFAULT 'operating',
  rollover_policy TEXT NOT NULL DEFAULT 'carry_forward',
  default_discretionary INTEGER NOT NULL DEFAULT 1,
  archived_at_utc INTEGER,
  version INTEGER NOT NULL DEFAULT 1,
  server_seq INTEGER NOT NULL DEFAULT 0,
  deleted_at_utc INTEGER
);

CREATE TABLE IF NOT EXISTS budget_allocations (
  id TEXT PRIMARY KEY,
  envelope_id TEXT NOT NULL REFERENCES envelopes(id),
  month_key TEXT NOT NULL,
  start_date TEXT NOT NULL,
  end_date TEXT NOT NULL,
  currency_code TEXT NOT NULL DEFAULT 'CAD',
  initial_assigned_minor INTEGER NOT NULL,
  current_assigned_minor INTEGER NOT NULL,
  active_days_mask INTEGER NOT NULL DEFAULT 62,
  version INTEGER NOT NULL DEFAULT 1,
  server_seq INTEGER NOT NULL DEFAULT 0,
  deleted_at_utc INTEGER
);

CREATE TABLE IF NOT EXISTS transactions (
  id TEXT PRIMARY KEY,
  envelope_id TEXT REFERENCES envelopes(id),
  merchant_id TEXT,
  entry_type TEXT NOT NULL DEFAULT 'PURCHASE',
  tx_kind TEXT NOT NULL DEFAULT 'EXPENSE',
  amount_minor INTEGER NOT NULL,
  currency_code TEXT NOT NULL DEFAULT 'CAD',
  home_amount_minor INTEGER NOT NULL,
  is_discretionary INTEGER NOT NULL DEFAULT 1,
  is_excluded_large INTEGER NOT NULL DEFAULT 0,
  status TEXT NOT NULL DEFAULT 'PENDING_INBOX',
  fx_status TEXT NOT NULL DEFAULT 'DOMESTIC',
  occurred_at_utc INTEGER NOT NULL,
  tz_iana TEXT NOT NULL,
  logical_date TEXT NOT NULL,
  notes TEXT,
  metadata_json TEXT,
  version INTEGER NOT NULL DEFAULT 1,
  server_seq INTEGER NOT NULL DEFAULT 0,
  deleted_at_utc INTEGER
);

CREATE TABLE IF NOT EXISTS transaction_splits (
  id TEXT PRIMARY KEY,
  transaction_id TEXT NOT NULL REFERENCES transactions(id),
  category_id TEXT NOT NULL,
  amount_minor INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS raw_events (
  id TEXT PRIMARY KEY,
  source TEXT NOT NULL,
  package_name TEXT NOT NULL,
  channel_id TEXT,
  payload_sha256 TEXT NOT NULL UNIQUE,
  raw_title TEXT,
  raw_body TEXT,
  posted_at_utc INTEGER NOT NULL,
  filter_status TEXT NOT NULL,
  created_at_utc INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS raw_event_links (
  raw_event_id TEXT NOT NULL REFERENCES raw_events(id),
  transaction_id TEXT NOT NULL REFERENCES transactions(id),
  PRIMARY KEY (raw_event_id, transaction_id)
);

CREATE TABLE IF NOT EXISTS user_merchant_rules (
  id TEXT PRIMARY KEY,
  normalized_merchant TEXT NOT NULL,
  instrument_id TEXT,
  amount_bucket TEXT,
  core_category TEXT NOT NULL,
  subcategory TEXT,
  updated_at_utc INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS llm_merchant_cache (
  normalized_merchant TEXT NOT NULL,
  pos_prefix_hint TEXT NOT NULL DEFAULT '',
  canonical_merchant_name TEXT NOT NULL,
  core_category TEXT NOT NULL,
  subcategory TEXT,
  confidence REAL NOT NULL,
  expires_at_utc INTEGER NOT NULL,
  PRIMARY KEY (normalized_merchant, pos_prefix_hint)
);

CREATE TABLE IF NOT EXISTS balance_checkpoints (
  client_id TEXT NOT NULL,
  envelope_id TEXT NOT NULL REFERENCES envelopes(id),
  as_of_date TEXT NOT NULL,
  opening_balance_minor INTEGER NOT NULL,
  as_of_server_seq INTEGER NOT NULL,
  PRIMARY KEY (client_id, envelope_id)
);

CREATE TABLE IF NOT EXISTS sync_changelog (
  server_seq INTEGER PRIMARY KEY AUTOINCREMENT,
  entity_type TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  op TEXT NOT NULL,
  is_pinned_entity INTEGER NOT NULL DEFAULT 0,
  entity_logical_date TEXT,
  version INTEGER NOT NULL,
  payload_json TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS domain_events (
  event_id TEXT PRIMARY KEY,
  server_seq INTEGER UNIQUE,
  aggregate_type TEXT NOT NULL,
  aggregate_id TEXT NOT NULL,
  event_type TEXT NOT NULL,
  schema_version INTEGER NOT NULL DEFAULT 1,
  occurred_at_utc INTEGER NOT NULL,
  logical_date TEXT,
  payload_json TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS monthly_metric_rollups (
  month_key TEXT NOT NULL,
  metric_key TEXT NOT NULL,
  value_minor INTEGER NOT NULL DEFAULT 0,
  value_json TEXT,
  updated_at_utc INTEGER NOT NULL,
  PRIMARY KEY (month_key, metric_key)
);

CREATE TABLE IF NOT EXISTS inbox_pairs (
  id TEXT PRIMARY KEY,
  primary_tx_id TEXT NOT NULL REFERENCES transactions(id),
  secondary_tx_id TEXT NOT NULL REFERENCES transactions(id),
  similarity_score REAL NOT NULL,
  match_reason TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'REVIEW',
  created_at_utc INTEGER NOT NULL,
  resolved_at_utc INTEGER
);

CREATE INDEX IF NOT EXISTS idx_tasks_logical_id ON tasks (created_logical_date DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_focus_logical_id ON focus_segments (logical_date DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_tx_logical_id ON transactions (logical_date DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_tx_status_occurred ON transactions (status, occurred_at_utc DESC);
CREATE INDEX IF NOT EXISTS idx_raw_events_posted ON raw_events (posted_at_utc DESC);
CREATE INDEX IF NOT EXISTS idx_changelog_seq ON sync_changelog (server_seq);
CREATE INDEX IF NOT EXISTS idx_budget_month ON budget_allocations (month_key, envelope_id);
CREATE INDEX IF NOT EXISTS idx_user_rules_merchant ON user_merchant_rules (normalized_merchant);
`;

export const MIGRATION_V2_SQL = `
ALTER TABLE tasks ADD COLUMN due_time_local TEXT;
ALTER TABLE tasks ADD COLUMN reminder_preset TEXT NOT NULL DEFAULT 'off';
ALTER TABLE tasks ADD COLUMN reminder_custom_value INTEGER;
ALTER TABLE tasks ADD COLUMN reminder_custom_unit TEXT;

UPDATE tasks SET priority = 3 WHERE priority = 4;

CREATE TABLE IF NOT EXISTS user_settings (
  id TEXT PRIMARY KEY NOT NULL DEFAULT 'default',
  profile_json TEXT NOT NULL DEFAULT '{}',
  preferences_json TEXT NOT NULL DEFAULT '{}',
  spend_settings_json TEXT NOT NULL DEFAULT '{}',
  app_settings_json TEXT NOT NULL DEFAULT '{}',
  base_tags_json TEXT NOT NULL DEFAULT '["Assignment","Exam","Final","Study","Work","Prayer"]',
  custom_tags_json TEXT NOT NULL DEFAULT '[]',
  avatar_data_uri TEXT,
  version INTEGER NOT NULL DEFAULT 1,
  server_seq INTEGER NOT NULL DEFAULT 0,
  updated_at_utc TEXT NOT NULL,
  deleted_at_utc TEXT
);
`;

export function asString(val: SQLOutputValue | undefined, fallback = ''): string {
  return typeof val === 'string' ? val : fallback;
}

export function asNullableString(val: SQLOutputValue | undefined): string | null {
  return typeof val === 'string' ? val : null;
}

export function asNumber(val: SQLOutputValue | undefined, fallback = 0): number {
  if (typeof val === 'number') return val;
  if (typeof val === 'bigint') return Number(val);
  return fallback;
}

export function asNullableNumber(val: SQLOutputValue | undefined): number | null {
  if (typeof val === 'number') return val;
  if (typeof val === 'bigint') return Number(val);
  return null;
}

export class TuduDatabase {
  public readonly db: DatabaseSync;
  public readonly dbPath: string;
  private txDepth = 0;
  private closed = false;

  constructor(dbPath: string) {
    this.dbPath = dbPath;
    if (dbPath !== ':memory:') {
      const dir = path.dirname(dbPath);
      fs.mkdirSync(dir, { recursive: true });
    }

    // Strictly Node v22.14.0-compatible DatabaseSyncOptions
    this.db = new DatabaseSync(dbPath, {
      open: true,
      enableForeignKeyConstraints: true,
    });

    this.db.exec(`
      PRAGMA journal_mode = WAL;
      PRAGMA synchronous = FULL;
      PRAGMA foreign_keys = ON;
      PRAGMA busy_timeout = 5000;
      PRAGMA cache_size = -16000;
    `);

    this.runMigrations();
  }

  private runMigrations(): void {
    this.withImmediateTransaction(() => {
      this.db.exec(MIGRATION_V1_SQL);
      const existingV1 = this.db
        .prepare('SELECT version FROM schema_migrations WHERE version = ?')
        .get(1) as SqlRow | undefined;
      if (!existingV1) {
        this.db
          .prepare('INSERT INTO schema_migrations (version, applied_at_utc) VALUES (?, ?)')
          .run(1, Date.now());
      }

      const existingV2 = this.db
        .prepare('SELECT version FROM schema_migrations WHERE version = ?')
        .get(2) as SqlRow | undefined;
      if (!existingV2) {
        this.db.exec(MIGRATION_V2_SQL);
        this.db
          .prepare('INSERT INTO schema_migrations (version, applied_at_utc) VALUES (?, ?)')
          .run(2, Date.now());
      }

      const minSeq = this.db
        .prepare('SELECT value FROM sync_meta WHERE key = ?')
        .get('min_available_seq') as SqlRow | undefined;
      if (!minSeq) {
        this.db
          .prepare('INSERT INTO sync_meta (key, value) VALUES (?, ?)')
          .run('min_available_seq', '0');
      }
    });
  }

  /**
   * Executes fn inside a serialized BEGIN IMMEDIATE transaction.
   * Nested calls use SQLite SAVEPOINTs so outer atomicity is preserved.
   */
  public withImmediateTransaction<T>(fn: () => T): T {
    if (this.txDepth > 0) {
      const sp = `sp_${this.txDepth}`;
      this.db.exec(`SAVEPOINT ${sp}`);
      this.txDepth += 1;
      try {
        const result = fn();
        this.txDepth -= 1;
        this.db.exec(`RELEASE SAVEPOINT ${sp}`);
        return result;
      } catch (err) {
        this.txDepth -= 1;
        try {
          this.db.exec(`ROLLBACK TO SAVEPOINT ${sp}`);
          this.db.exec(`RELEASE SAVEPOINT ${sp}`);
        } catch {
          // preserve original error
        }
        throw err;
      }
    }

    this.db.exec('BEGIN IMMEDIATE');
    this.txDepth = 1;
    try {
      const result = fn();
      this.db.exec('COMMIT');
      this.txDepth = 0;
      return result;
    } catch (err) {
      this.txDepth = 0;
      try {
        this.db.exec('ROLLBACK');
      } catch {
        // preserve original error
      }
      throw err;
    }
  }

  public getRow(sql: string, ...params: SQLInputValue[]): SqlRow | undefined {
    return this.db.prepare(sql).get(...params) as SqlRow | undefined;
  }

  public getAll(sql: string, ...params: SQLInputValue[]): SqlRow[] {
    return this.db.prepare(sql).all(...params) as SqlRow[];
  }

  /**
   * Performs an atomic SQLite hot backup via VACUUM INTO and prunes old backups
   * beyond retainCount (default 7).
   */
  public hotBackup(backupDir: string, retainCount = 7): HotBackupResult {
    fs.mkdirSync(backupDir, { recursive: true });
    const stamp = new Date().toISOString().replace(/[:.]/g, '-');
    const filename = `tudu-backup-${stamp}-${process.hrtime.bigint().toString().slice(-6)}.db`;
    const destPath = path.resolve(backupDir, filename);

    // VACUUM INTO accepts a bound parameter in SQLite 3.27+
    this.db.prepare('VACUUM INTO ?').run(destPath);

    const files = fs
      .readdirSync(backupDir)
      .filter((f) => f.startsWith('tudu-backup-') && f.endsWith('.db'))
      .sort();

    const pruned: string[] = [];
    while (files.length > retainCount) {
      const oldest = files.shift();
      if (oldest) {
        const fullOldest = path.join(backupDir, oldest);
        fs.unlinkSync(fullOldest);
        pruned.push(fullOldest);
      }
    }

    return {
      backupPath: destPath,
      retained: files.length,
      pruned,
    };
  }

  public close(): void {
    if (!this.closed) {
      this.closed = true;
      this.db.close();
    }
  }
}
