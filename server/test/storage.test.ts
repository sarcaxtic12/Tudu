import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { afterEach, describe, expect, it } from 'vitest';
import { generateUuidV7, isValidUuid } from '../src/domain/uuidv7.js';
import { MIGRATION_V1_SQL, TuduDatabase } from '../src/storage/db.js';
import { SpendRepo } from '../src/storage/spendRepo.js';
import { TasksRepo } from '../src/storage/tasksRepo.js';

const tempDirs: string[] = [];

function makeTempDir(): string {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'tudu-storage-test-'));
  tempDirs.push(dir);
  return dir;
}

afterEach(() => {
  while (tempDirs.length > 0) {
    const dir = tempDirs.pop();
    if (dir && fs.existsSync(dir)) {
      fs.rmSync(dir, { recursive: true, force: true });
    }
  }
});

describe('SQLite WAL storage & durability', () => {
  it('configures WAL, synchronous=FULL, foreign_keys=ON, busy_timeout=5000, cache_size=-16000', () => {
    const dir = makeTempDir();
    const db = new TuduDatabase(path.join(dir, 'tudu.db'));
    try {
      const jm = db.getRow('PRAGMA journal_mode;');
      const sync = db.getRow('PRAGMA synchronous;');
      const fk = db.getRow('PRAGMA foreign_keys;');
      const bt = db.getRow('PRAGMA busy_timeout;');
      const cs = db.getRow('PRAGMA cache_size;');

      expect(String(jm?.journal_mode).toLowerCase()).toBe('wal');
      expect(Number(sync?.synchronous)).toBe(2); // FULL = 2
      expect(Number(fk?.foreign_keys)).toBe(1);
      expect(Number(bt?.timeout)).toBe(5000);
      expect(Number(cs?.cache_size)).toBe(-16000);
    } finally {
      db.close();
    }
  });

  it('rolls back atomically when an error occurs inside withImmediateTransaction', () => {
    const db = new TuduDatabase(':memory:');
    try {
      expect(() => {
        db.withImmediateTransaction(() => {
          db.db
            .prepare(
              `INSERT INTO envelopes (id, name, envelope_kind, rollover_policy, default_discretionary, version, server_seq)
               VALUES (?, ?, 'operating', 'carry_forward', 1, 1, 1)`,
            )
            .run(generateUuidV7(), 'Food');
          throw new Error('simulated failure');
        });
      }).toThrow('simulated failure');

      const countRow = db.getRow('SELECT COUNT(*) AS c FROM envelopes');
      expect(Number(countRow?.c)).toBe(0);
    } finally {
      db.close();
    }
  });

  it('creates atomic VACUUM INTO hot backups and retains at most 7', () => {
    const dir = makeTempDir();
    const db = new TuduDatabase(path.join(dir, 'tudu.db'));
    const backupDir = path.join(dir, 'backups');
    try {
      const spendRepo = new SpendRepo(db);
      spendRepo.upsertMonthlyMetricRollup({
        month_key: '2026-12',
        metric_key: 'operating_spend_minor',
        value_minor: 42500,
        value_json: null,
        updated_at_utc: Date.now(),
      });

      let lastResult = db.hotBackup(backupDir, 7);
      for (let i = 0; i < 8; i += 1) {
        lastResult = db.hotBackup(backupDir, 7);
      }

      expect(lastResult.retained).toBe(7);
      expect(fs.existsSync(lastResult.backupPath)).toBe(true);

      // Verify backup is a valid SQLite DB with the persisted rollup
      const backupDb = new TuduDatabase(lastResult.backupPath);
      try {
        const rollups = new SpendRepo(backupDb).listMonthlyMetricRollups();
        expect(rollups).toHaveLength(1);
        expect(rollups[0]?.value_minor).toBe(42500);
      } finally {
        backupDb.close();
      }
    } finally {
      db.close();
    }
  });

  it('generates monotonic RFC 9562 UUIDv7 identifiers', () => {
    const ids = Array.from({ length: 20 }, () => generateUuidV7(1765740000000));
    for (let i = 0; i < ids.length; i += 1) {
      const id = ids[i] ?? '';
      expect(isValidUuid(id)).toBe(true);
      expect(id[14]).toBe('7');
      if (i > 0) {
        expect(id > (ids[i - 1] ?? '')).toBe(true);
      }
    }
  });

  it('upgrades a v1 database to v2 cleanly, normalizing priority 4 -> 3 and creating user_settings', () => {
    const dir = makeTempDir();
    const dbPath = path.join(dir, 'v1-upgrade.db');
    const legacyTaskId = generateUuidV7();

    // Seed a strict v1 database without v2 columns or user_settings table
    const rawV1 = new DatabaseSync(dbPath, { open: true, enableForeignKeyConstraints: true });
    try {
      rawV1.exec(MIGRATION_V1_SQL);
      rawV1
        .prepare('INSERT INTO schema_migrations (version, applied_at_utc) VALUES (?, ?)')
        .run(1, Date.now());
      rawV1
        .prepare("INSERT INTO sync_meta (key, value) VALUES ('min_available_seq', '0')")
        .run();
      rawV1
        .prepare(
          `INSERT INTO tasks (
            id, title, priority, status, created_at_utc, created_tz_iana, created_logical_date
          ) VALUES (?, ?, ?, 'open', ?, 'America/Toronto', '2026-12-01')`,
        )
        .run(legacyTaskId, 'Legacy low-priority task', 4, Date.parse('2026-12-01T12:00:00Z'));
    } finally {
      rawV1.close();
    }

    // Open with TuduDatabase -> must run MIGRATION_V2_SQL cleanly
    const upgraded = new TuduDatabase(dbPath);
    try {
      const versions = upgraded
        .getAll('SELECT version FROM schema_migrations ORDER BY version ASC')
        .map((r) => Number(r.version));
      expect(versions).toEqual([1, 2]);

      const tasksRepo = new TasksRepo(upgraded);
      const task = tasksRepo.getById(legacyTaskId);
      expect(task).not.toBeNull();
      expect(task?.priority).toBe(3);
      expect(task?.due_time_local).toBeNull();
      expect(task?.reminder_preset).toBe('off');
      expect(task?.reminder_custom_value).toBeNull();
      expect(task?.reminder_custom_unit).toBeNull();

      // Verify user_settings table exists and works
      const spendRepo = new SpendRepo(upgraded);
      expect(spendRepo.getUserSettings('default')).toBeNull();
      const saved = spendRepo.upsertUserSettings(
        { updated_at_utc: '2026-12-20T10:00:00.000Z' },
        1,
      );
      expect(saved.id).toBe('default');
      expect(JSON.parse(saved.base_tags_json)).toEqual([
        'Assignment',
        'Exam',
        'Final',
        'Study',
        'Work',
        'Prayer',
      ]);
    } finally {
      upgraded.close();
    }

    // Re-opening an already-v2 database must be idempotent
    const reopened = new TuduDatabase(dbPath);
    try {
      const versions = reopened
        .getAll('SELECT version FROM schema_migrations ORDER BY version ASC')
        .map((r) => Number(r.version));
      expect(versions).toEqual([1, 2]);
      expect(new SpendRepo(reopened).getUserSettings('default')?.id).toBe('default');
    } finally {
      reopened.close();
    }
  });
});
