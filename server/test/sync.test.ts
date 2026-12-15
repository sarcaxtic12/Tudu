import request from 'supertest';
import { describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { loadConfig } from '../src/config.js';
import { generateUuidV7 } from '../src/domain/uuidv7.js';
import { TuduDatabase } from '../src/storage/db.js';
import { FocusRepo } from '../src/storage/focusRepo.js';
import { SpendRepo } from '../src/storage/spendRepo.js';
import { SyncRepo } from '../src/storage/syncRepo.js';
import { TasksRepo } from '../src/storage/tasksRepo.js';

const TEST_TOKEN = 'test-sync-token-0123456789abcdef0123456789abcdef';

function setup() {
  const database = new TuduDatabase(':memory:');
  const config = loadConfig({
    NODE_ENV: 'test',
    TUDU_API_TOKEN: TEST_TOKEN,
    TUDU_DB_PATH: ':memory:',
  });
  const app = createApp(config, { database });
  const tasksRepo = new TasksRepo(database);
  const focusRepo = new FocusRepo(database, tasksRepo);
  const spendRepo = new SpendRepo(database);
  const syncRepo = new SyncRepo(database, tasksRepo, focusRepo, spendRepo);
  return { app, database, syncRepo, tasksRepo, focusRepo, spendRepo };
}

describe('Offline-first sync engine & keyset archive', () => {
  it('enforces idempotent push by mutation_id and preserves immutable initial_due_local_date and initial_assigned_minor', async () => {
    const { app, database, tasksRepo, spendRepo } = setup();
    try {
      const taskId = generateUuidV7();
      const envId = generateUuidV7();
      const allocId = generateUuidV7();
      const m1 = generateUuidV7();
      const m2 = generateUuidV7();
      const m3 = generateUuidV7();

      const res1 = await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          floor_date: '2026-09-15',
          mutations: [
            {
              mutation_id: m1,
              entity_type: 'task',
              entity_id: taskId,
              op: 'upsert',
              logical_date: '2026-12-14',
              payload: {
                title: 'Ship Phase 1',
                priority: 1,
                due_local_date: '2026-12-15',
                initial_due_local_date: '2026-12-15',
                created_at_utc: 1765740000000,
                created_tz_iana: 'America/Toronto',
                created_logical_date: '2026-12-14',
              },
            },
            {
              mutation_id: m2,
              entity_type: 'envelope',
              entity_id: envId,
              op: 'upsert',
              payload: { name: 'Operating' },
            },
            {
              mutation_id: m3,
              entity_type: 'budget_allocation',
              entity_id: allocId,
              op: 'upsert',
              logical_date: '2026-12-01',
              payload: {
                envelope_id: envId,
                month_key: '2026-12',
                start_date: '2026-12-01',
                end_date: '2026-12-31',
                initial_assigned_minor: 60000,
                current_assigned_minor: 60000,
                active_days_mask: 62,
              },
            },
          ],
        });

      expect(res1.status).toBe(200);
      expect(res1.body.results).toHaveLength(3);
      expect(res1.body.results.every((r: { status: string }) => r.status === 'applied')).toBe(true);

      // Replaying same mutation_id is idempotent
      const replay = await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          mutations: [
            {
              mutation_id: m1,
              entity_type: 'task',
              entity_id: taskId,
              op: 'upsert',
              payload: { title: 'Duplicate replay' },
            },
          ],
        });
      expect(replay.status).toBe(200);
      expect(replay.body.results[0].status).toBe('duplicate');

      // Updating task due date & budget allocation must preserve immutable initial_* columns
      const res2 = await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'task',
              entity_id: taskId,
              op: 'upsert',
              logical_date: '2026-12-14',
              payload: {
                title: 'Ship Phase 1 (rescheduled)',
                due_local_date: '2026-12-18',
                initial_due_local_date: '2099-01-01', // must be ignored!
                created_at_utc: 1765740000000,
                created_tz_iana: 'America/Toronto',
                created_logical_date: '2026-12-14',
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'budget_allocation',
              entity_id: allocId,
              op: 'upsert',
              logical_date: '2026-12-01',
              payload: {
                envelope_id: envId,
                month_key: '2026-12',
                start_date: '2026-12-01',
                end_date: '2026-12-31',
                initial_assigned_minor: 999999, // must be ignored!
                current_assigned_minor: 75000,
                active_days_mask: 127,
              },
            },
          ],
        });
      expect(res2.status).toBe(200);

      const savedTask = tasksRepo.getById(taskId);
      expect(savedTask?.initial_due_local_date).toBe('2026-12-15');
      expect(savedTask?.due_local_date).toBe('2026-12-18');
      expect(savedTask?.reschedule_count).toBe(1);

      const savedAlloc = spendRepo.getBudgetAllocationById(allocId);
      expect(savedAlloc?.initial_assigned_minor).toBe(60000);
      expect(savedAlloc?.current_assigned_minor).toBe(75000);
    } finally {
      database.close();
    }
  });

  it('filters pull by floor_date, returns 410 Gone on expired cursor, and recomputes balance_checkpoints in bootstrap', async () => {
    const { app, database, syncRepo } = setup();
    try {
      const envId = generateUuidV7();
      const oldTxId = generateUuidV7();
      const newTxId = generateUuidV7();

      await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          floor_date: '2026-10-01',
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
              entity_type: 'transaction',
              entity_id: oldTxId,
              op: 'upsert',
              logical_date: '2026-08-01',
              payload: {
                envelope_id: envId,
                amount_minor: 2500,
                home_amount_minor: 2500,
                status: 'APPROVED',
                occurred_at_utc: Date.parse('2026-08-01T15:00:00Z'),
                tz_iana: 'America/Toronto',
                logical_date: '2026-08-01',
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'transaction',
              entity_id: newTxId,
              op: 'upsert',
              logical_date: '2026-12-10',
              payload: {
                envelope_id: envId,
                amount_minor: 1200,
                home_amount_minor: 1200,
                status: 'APPROVED',
                occurred_at_utc: Date.parse('2026-12-10T15:00:00Z'),
                tz_iana: 'America/Toronto',
                logical_date: '2026-12-10',
              },
            },
          ],
        });

      // Pull with floor_date=2026-10-01 should include pinned envelope + newTx, excluding oldTx
      const pullRes = await request(app)
        .get('/api/v1/sync/pull?cursor=0&floor_date=2026-10-01')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(pullRes.status).toBe(200);
      const pulledIds = pullRes.body.changes.map((c: { entity_id: string }) => c.entity_id);
      expect(pulledIds).toContain(envId);
      expect(pulledIds).toContain(newTxId);
      expect(pulledIds).not.toContain(oldTxId);

      // Simulate changelog compaction -> 410 Gone
      syncRepo.setMinAvailableSeq(10);
      const expiredRes = await request(app)
        .get('/api/v1/sync/pull?cursor=2&floor_date=2026-10-01')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(expiredRes.status).toBe(410);
      expect(expiredRes.body.min_available_seq).toBe(10);

      // Recovery via bootstrap recomputes balance_checkpoints for < floor_date
      const bootRes = await request(app)
        .get('/api/v1/sync/bootstrap?client_id=pixel-9&floor_date=2026-10-01')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(bootRes.status).toBe(200);
      expect(bootRes.body.transactions).toHaveLength(1);
      expect(bootRes.body.transactions[0].id).toBe(newTxId);
      expect(bootRes.body.balance_checkpoints).toHaveLength(1);
      expect(bootRes.body.balance_checkpoints[0].opening_balance_minor).toBe(2500);
    } finally {
      database.close();
    }
  });

  it('paginates archive/:domain with deterministic composite keyset (logical_date DESC, id DESC)', async () => {
    const { app, database } = setup();
    try {
      const ids = [generateUuidV7(1000), generateUuidV7(2000), generateUuidV7(3000)];
      await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'transaction',
              entity_id: ids[0],
              op: 'upsert',
              logical_date: '2026-05-01',
              payload: {
                amount_minor: 500,
                home_amount_minor: 500,
                occurred_at_utc: 1000,
                tz_iana: 'America/Toronto',
                logical_date: '2026-05-01',
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'transaction',
              entity_id: ids[1],
              op: 'upsert',
              logical_date: '2026-05-02',
              payload: {
                amount_minor: 600,
                home_amount_minor: 600,
                occurred_at_utc: 2000,
                tz_iana: 'America/Toronto',
                logical_date: '2026-05-02',
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'transaction',
              entity_id: ids[2],
              op: 'upsert',
              logical_date: '2026-05-02',
              payload: {
                amount_minor: 700,
                home_amount_minor: 700,
                occurred_at_utc: 3000,
                tz_iana: 'America/Toronto',
                logical_date: '2026-05-02',
              },
            },
          ],
        });

      const page1 = await request(app)
        .get('/api/v1/archive/transactions?limit=2')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(page1.status).toBe(200);
      expect(page1.body.items).toHaveLength(2);
      expect(page1.body.has_more).toBe(true);
      expect(page1.body.items[0].id).toBe(ids[2]);
      expect(page1.body.items[1].id).toBe(ids[1]);

      const { logical_date, id } = page1.body.next_cursor;
      const page2 = await request(app)
        .get(`/api/v1/archive/transactions?limit=2&cursor_date=${logical_date}&cursor_id=${id}`)
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(page2.status).toBe(200);
      expect(page2.body.items).toHaveLength(1);
      expect(page2.body.has_more).toBe(false);
      expect(page2.body.items[0].id).toBe(ids[0]);
    } finally {
      database.close();
    }
  });

  it('clears task due_local_date and recurrence_rule_id on explicit null while preserving them when omitted', async () => {
    const { app, database, tasksRepo } = setup();
    try {
      const taskId = generateUuidV7();
      const recurrenceRuleId = generateUuidV7();
      const createdAtUtc = Date.parse('2026-12-14T14:00:00Z');

      // 1. Create task with due_local_date and recurrence_rule_id populated
      const createRes = await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          floor_date: '2026-09-15',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'task',
              entity_id: taskId,
              op: 'upsert',
              occurred_at_utc: createdAtUtc,
              logical_date: '2026-12-14',
              payload: {
                title: 'Weekly review',
                priority: 2,
                due_local_date: '2026-12-15',
                initial_due_local_date: '2026-12-15',
                recurrence_rule_id: recurrenceRuleId,
                created_at_utc: createdAtUtc,
                created_tz_iana: 'America/Toronto',
                created_logical_date: '2026-12-14',
              },
            },
          ],
        });
      expect(createRes.status).toBe(200);
      const seqAfterCreate = createRes.body.server_head_seq as number;

      // 2. Push update omitting due_local_date and recurrence_rule_id -> must preserve existing values
      const omitRes = await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          floor_date: '2026-09-15',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'task',
              entity_id: taskId,
              op: 'upsert',
              occurred_at_utc: createdAtUtc + 1000,
              logical_date: '2026-12-14',
              payload: {
                title: 'Weekly review (renamed)',
                created_at_utc: createdAtUtc,
                created_tz_iana: 'America/Toronto',
                created_logical_date: '2026-12-14',
              },
            },
          ],
        });
      expect(omitRes.status).toBe(200);
      const seqAfterOmit = omitRes.body.server_head_seq as number;

      const afterOmit = tasksRepo.getById(taskId);
      expect(afterOmit?.title).toBe('Weekly review (renamed)');
      expect(afterOmit?.due_local_date).toBe('2026-12-15');
      expect(afterOmit?.recurrence_rule_id).toBe(recurrenceRuleId);
      expect(afterOmit?.initial_due_local_date).toBe('2026-12-15');

      // 3. Push update with explicit null for due_local_date and recurrence_rule_id -> must clear both
      const clearRes = await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          floor_date: '2026-09-15',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'task',
              entity_id: taskId,
              op: 'upsert',
              occurred_at_utc: createdAtUtc + 2000,
              logical_date: '2026-12-14',
              payload: {
                title: 'Weekly review (unscheduled)',
                due_local_date: null,
                recurrence_rule_id: null,
                created_at_utc: createdAtUtc,
                created_tz_iana: 'America/Toronto',
                created_logical_date: '2026-12-14',
              },
            },
          ],
        });
      expect(clearRes.status).toBe(200);

      // Verify in SQLite
      const afterClear = tasksRepo.getById(taskId);
      expect(afterClear?.due_local_date).toBeNull();
      expect(afterClear?.recurrence_rule_id).toBeNull();
      expect(afterClear?.initial_due_local_date).toBe('2026-12-15');
      expect(afterClear?.reschedule_count).toBe(0);

      // Verify in /api/v1/sync/pull
      const pullRes = await request(app)
        .get(`/api/v1/sync/pull?cursor=${seqAfterOmit}&floor_date=2026-09-15`)
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(pullRes.status).toBe(200);
      expect(pullRes.body.changes).toHaveLength(1);
      expect(pullRes.body.changes[0].payload.due_local_date).toBeNull();
      expect(pullRes.body.changes[0].payload.recurrence_rule_id).toBeNull();

      // Verify omitted update also preserved non-null values in changelog
      const pullOmitRes = await request(app)
        .get(`/api/v1/sync/pull?cursor=${seqAfterCreate}&floor_date=2026-09-15&limit=1`)
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(pullOmitRes.status).toBe(200);
      expect(pullOmitRes.body.changes[0].payload.due_local_date).toBe('2026-12-15');
      expect(pullOmitRes.body.changes[0].payload.recurrence_rule_id).toBe(recurrenceRuleId);

      // Verify in /api/v1/sync/bootstrap
      const bootRes = await request(app)
        .get('/api/v1/sync/bootstrap?client_id=pixel-9&floor_date=2026-09-15')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(bootRes.status).toBe(200);
      const bootTask = bootRes.body.tasks.find((t: { id: string }) => t.id === taskId);
      expect(bootTask).toBeDefined();
      expect(bootTask.due_local_date).toBeNull();
      expect(bootTask.recurrence_rule_id).toBeNull();
    } finally {
      database.close();
    }
  });

  it('clears focus_segment task_id on explicit null while preserving it when omitted', async () => {
    const { app, database, focusRepo } = setup();
    try {
      const taskId = generateUuidV7();
      const segmentId = generateUuidV7();
      const startedAtUtc = Date.parse('2026-12-14T15:00:00Z');

      // 1. Create task and focus_segment linked via task_id
      const createRes = await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          floor_date: '2026-09-15',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'task',
              entity_id: taskId,
              op: 'upsert',
              occurred_at_utc: startedAtUtc - 1000,
              logical_date: '2026-12-14',
              payload: {
                title: 'Deep work block',
                created_at_utc: startedAtUtc - 1000,
                created_tz_iana: 'America/Toronto',
                created_logical_date: '2026-12-14',
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'focus_segment',
              entity_id: segmentId,
              op: 'upsert',
              occurred_at_utc: startedAtUtc,
              logical_date: '2026-12-14',
              payload: {
                task_id: taskId,
                segment_kind: 'work',
                planned_sec: 1500,
                actual_active_sec: 600,
                started_at_utc: startedAtUtc,
                tz_iana: 'America/Toronto',
                logical_date: '2026-12-14',
              },
            },
          ],
        });
      expect(createRes.status).toBe(200);
      expect(focusRepo.getSegmentById(segmentId)?.task_id).toBe(taskId);

      // 2. Push focus_segment update omitting task_id -> must preserve existing task_id
      const omitRes = await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          floor_date: '2026-09-15',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'focus_segment',
              entity_id: segmentId,
              op: 'upsert',
              occurred_at_utc: startedAtUtc + 60_000,
              logical_date: '2026-12-14',
              payload: {
                segment_kind: 'work',
                planned_sec: 1500,
                actual_active_sec: 1200,
                started_at_utc: startedAtUtc,
                tz_iana: 'America/Toronto',
                logical_date: '2026-12-14',
              },
            },
          ],
        });
      expect(omitRes.status).toBe(200);
      const seqAfterOmit = omitRes.body.server_head_seq as number;

      const afterOmit = focusRepo.getSegmentById(segmentId);
      expect(afterOmit?.task_id).toBe(taskId);
      expect(afterOmit?.actual_active_sec).toBe(1200);

      // 3. Push focus_segment update with explicit task_id: null -> must clear task_id
      const clearRes = await request(app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'pixel-9',
          floor_date: '2026-09-15',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'focus_segment',
              entity_id: segmentId,
              op: 'upsert',
              occurred_at_utc: startedAtUtc + 120_000,
              logical_date: '2026-12-14',
              payload: {
                task_id: null,
                segment_kind: 'work',
                planned_sec: 1500,
                actual_active_sec: 1500,
                started_at_utc: startedAtUtc,
                tz_iana: 'America/Toronto',
                logical_date: '2026-12-14',
              },
            },
          ],
        });
      expect(clearRes.status).toBe(200);

      // Verify in SQLite
      const afterClear = focusRepo.getSegmentById(segmentId);
      expect(afterClear?.task_id).toBeNull();
      expect(afterClear?.actual_active_sec).toBe(1500);

      // Verify in /api/v1/sync/pull
      const pullRes = await request(app)
        .get(`/api/v1/sync/pull?cursor=${seqAfterOmit}&floor_date=2026-09-15`)
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(pullRes.status).toBe(200);
      expect(pullRes.body.changes).toHaveLength(1);
      expect(pullRes.body.changes[0].payload.task_id).toBeNull();

      // Verify in /api/v1/sync/bootstrap
      const bootRes = await request(app)
        .get('/api/v1/sync/bootstrap?client_id=pixel-9&floor_date=2026-09-15')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(bootRes.status).toBe(200);
      const bootSegment = bootRes.body.focus_segments.find((s: { id: string }) => s.id === segmentId);
      expect(bootSegment).toBeDefined();
      expect(bootSegment.task_id).toBeNull();
    } finally {
      database.close();
    }
  });
});
