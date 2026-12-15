import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { afterEach, describe, expect, it } from 'vitest';
import { generateUuidV7, isValidUuid } from '../src/domain/uuidv7.js';
import { TuduDatabase } from '../src/storage/db.js';
import { SpendRepo } from '../src/storage/spendRepo.js';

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
});
