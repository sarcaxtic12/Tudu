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

  it('syncs v2 task fields, normalizes priority 4 -> 3, pins user_settings, and rejects avatar > 160000 chars', async () => {
    const { app, database, tasksRepo } = setup();
    try {
      const taskId = generateUuidV7();
      const createdAtUtc = Date.parse('2026-12-14T14:00:00Z');

      // 1. Oversized avatar_data_uri (> 160000 chars) must fail with 400
      const oversizedRes = await request(app)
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
                avatar_data_uri: 'a'.repeat(160_001),
              },
            },
          ],
        });
      expect(oversizedRes.status).toBe(400);

      // 2. Push task with v2 fields + legacy priority=4 and user_settings with max-boundary 160000-char avatar
      const exactBoundaryAvatar = 'data:image/png;base64,' + 'x'.repeat(160_000 - 'data:image/png;base64,'.length);
      const pushRes = await request(app)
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
                title: 'Submit assignment',
                priority: 4, // legacy Low -> must normalize to 3
                due_local_date: '2026-12-20',
                due_time_local: '23:59',
                reminder_preset: 'custom',
                reminder_custom_value: 45,
                reminder_custom_unit: 'min',
                created_at_utc: createdAtUtc,
                created_tz_iana: 'America/Toronto',
                created_logical_date: '2026-12-14',
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'user_settings',
              entity_id: 'default',
              op: 'upsert',
              occurred_at_utc: createdAtUtc,
              payload: {
                profile_json: JSON.stringify({ display_name: 'Ali' }),
                spend_settings_json: JSON.stringify({
                  primary_currency: 'CAD',
                  require_pending_approval: false,
                  hold_auto_release_hours: 48,
                }),
                custom_tags_json: JSON.stringify(['SideProject']),
                avatar_data_uri: exactBoundaryAvatar,
                updated_at_utc: '2026-12-14T14:00:00.000Z',
              },
            },
          ],
        });
      expect(pushRes.status).toBe(200);
      expect(pushRes.body.results).toHaveLength(2);

      const savedTask = tasksRepo.getById(taskId);
      expect(savedTask?.priority).toBe(3);
      expect(savedTask?.due_time_local).toBe('23:59');
      expect(savedTask?.reminder_preset).toBe('custom');
      expect(savedTask?.reminder_custom_value).toBe(45);
      expect(savedTask?.reminder_custom_unit).toBe('min');

      // 3. Pull with far-future floor_date MUST still return pinned user_settings
      const pullRes = await request(app)
        .get('/api/v1/sync/pull?cursor=0&floor_date=2099-01-01')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(pullRes.status).toBe(200);
      const settingsChange = pullRes.body.changes.find(
        (c: { entity_type: string }) => c.entity_type === 'user_settings',
      );
      expect(settingsChange).toBeDefined();
      expect(settingsChange.is_pinned_entity).toBe(1);
      expect(settingsChange.payload.avatar_data_uri).toHaveLength(160_000);

      // 4. Bootstrap ALWAYS includes user_settings
      const bootRes = await request(app)
        .get('/api/v1/sync/bootstrap?client_id=pixel-9&floor_date=2026-09-15')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(bootRes.status).toBe(200);
      expect(bootRes.body.user_settings).not.toBeNull();
      expect(bootRes.body.user_settings.id).toBe('default');
      expect(JSON.parse(bootRes.body.user_settings.profile_json)).toEqual({ display_name: 'Ali' });
    } finally {
      database.close();
    }
  });

  it('round-trips full workspace export & import across databases and records sync_changelog entries', async () => {
    const source = setup();
    const target = setup();
    try {
      // Fail-closed 401 checks on workspace routes
      expect((await request(source.app).get('/api/v1/workspace/export')).status).toBe(401);
      expect((await request(source.app).post('/api/v1/workspace/import').send({})).status).toBe(401);

      const taskId = generateUuidV7();
      const segId = generateUuidV7();
      const pauseId = generateUuidV7();
      const envId = generateUuidV7();
      const allocId = generateUuidV7();
      const txId = generateUuidV7();
      const t0 = Date.parse('2026-12-14T15:00:00Z');

      await request(source.app)
        .post('/api/v1/sync/push')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({
          client_id: 'device-a',
          mutations: [
            {
              mutation_id: generateUuidV7(),
              entity_type: 'task',
              entity_id: taskId,
              op: 'upsert',
              occurred_at_utc: t0,
              logical_date: '2026-12-14',
              payload: {
                title: 'Prepare exam',
                priority: 1,
                due_local_date: '2026-12-18',
                due_time_local: '17:30',
                reminder_preset: '1h_before',
                created_at_utc: t0,
                created_tz_iana: 'America/Toronto',
                created_logical_date: '2026-12-14',
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'focus_segment',
              entity_id: segId,
              op: 'upsert',
              occurred_at_utc: t0,
              logical_date: '2026-12-14',
              payload: {
                task_id: taskId,
                segment_kind: 'work',
                planned_sec: 1500,
                actual_active_sec: 1500,
                started_at_utc: t0,
                ended_at_utc: t0 + 1_500_000,
                tz_iana: 'America/Toronto',
                logical_date: '2026-12-14',
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'focus_pause',
              entity_id: pauseId,
              op: 'upsert',
              occurred_at_utc: t0 + 60_000,
              payload: {
                segment_id: segId,
                paused_at_utc: t0 + 60_000,
                resumed_at_utc: t0 + 120_000,
                reason_tag: 'water',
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
              entity_id: allocId,
              op: 'upsert',
              logical_date: '2026-12-01',
              payload: {
                envelope_id: envId,
                month_key: '2026-12',
                start_date: '2026-12-01',
                end_date: '2026-12-31',
                initial_assigned_minor: 50000,
                current_assigned_minor: 50000,
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'transaction',
              entity_id: txId,
              op: 'upsert',
              logical_date: '2026-12-14',
              payload: {
                envelope_id: envId,
                amount_minor: 1000,
                home_amount_minor: 1000,
                status: 'POSTED',
                occurred_at_utc: t0,
                tz_iana: 'America/Toronto',
                logical_date: '2026-12-14',
              },
            },
            {
              mutation_id: generateUuidV7(),
              entity_type: 'user_settings',
              entity_id: 'default',
              op: 'upsert',
              payload: {
                profile_json: JSON.stringify({ display_name: 'Hyder' }),
                spend_settings_json: JSON.stringify({ primary_currency: 'CAD', monthly_cap_minor: 50000 }),
              },
            },
          ],
        });

      source.spendRepo.replaceTransactionSplits(txId, [
        { id: generateUuidV7(), transaction_id: txId, category_id: 'COFFEE', amount_minor: 400 },
        { id: generateUuidV7(), transaction_id: txId, category_id: 'DINING', amount_minor: 600 },
      ]);
      source.spendRepo.upsertUserMerchantRule({
        id: generateUuidV7(),
        normalized_merchant: 'local cafe',
        instrument_id: null,
        amount_bucket: null,
        core_category: 'COFFEE',
        subcategory: 'cafe',
        updated_at_utc: t0,
      });
      source.spendRepo.upsertMonthlyMetricRollup({
        month_key: '2026-12',
        metric_key: 'operating_spend_minor',
        value_minor: 1000,
        value_json: null,
        updated_at_utc: t0,
      });

      // Export from source
      const exportRes = await request(source.app)
        .get('/api/v1/workspace/export')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(exportRes.status).toBe(200);
      expect(exportRes.body.schema_version).toBe(2);
      expect(exportRes.body.exported_at_utc).toBeTruthy();
      expect(exportRes.body.tasks).toHaveLength(1);
      expect(exportRes.body.transaction_splits).toHaveLength(2);
      expect(exportRes.body.user_settings.id).toBe('default');

      // Reject malformed import payload with 400
      const badImport = await request(target.app)
        .post('/api/v1/workspace/import')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({ schema_version: 99 });
      expect(badImport.status).toBe(400);

      // Import into clean target DB
      const importRes = await request(target.app)
        .post('/api/v1/workspace/import')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send(exportRes.body);
      expect(importRes.status).toBe(200);
      expect(importRes.body.ok).toBe(true);
      expect(importRes.body.imported_counts).toEqual({
        tasks: 1,
        focus_segments: 1,
        focus_pauses: 1,
        envelopes: 1,
        budget_allocations: 1,
        transactions: 1,
        transaction_splits: 2,
        user_merchant_rules: 1,
        monthly_metric_rollups: 1,
        user_settings: 1,
      });

      // Another device pulling from target receives all restored synced entities via sync_changelog
      const pullTarget = await request(target.app)
        .get('/api/v1/sync/pull?cursor=0&floor_date=2026-09-15')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(pullTarget.status).toBe(200);
      const pulledTypes = pullTarget.body.changes.map((c: { entity_type: string }) => c.entity_type);
      expect(pulledTypes).toEqual(
        expect.arrayContaining([
          'task',
          'focus_segment',
          'focus_pause',
          'envelope',
          'budget_allocation',
          'transaction',
          'user_settings',
        ]),
      );

      // Verify restored splits, rules, rollups, and v2 task fields
      expect(target.tasksRepo.getById(taskId)?.due_time_local).toBe('17:30');
      expect(target.spendRepo.listSplitsForTransaction(txId)).toHaveLength(2);
      expect(target.spendRepo.listUserMerchantRules()).toHaveLength(1);
      expect(target.spendRepo.listMonthlyMetricRollups()).toHaveLength(1);
    } finally {
      source.database.close();
      target.database.close();
    }
  });
});
