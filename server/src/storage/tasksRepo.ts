import {
  asNullableNumber,
  asNullableString,
  asNumber,
  asString,
  type SqlRow,
  type TuduDatabase,
} from './db.js';

export const VALID_REMINDER_PRESETS = [
  'off',
  'at_due_time',
  '5m_before',
  '10m_before',
  '15m_before',
  '30m_before',
  '1h_before',
  '2h_before',
  '1d_9am',
  '2d_9am',
  '1w_before',
  'custom',
] as const;

export const VALID_REMINDER_CUSTOM_UNITS = ['min', 'hr', 'day'] as const;

export function normalizeTaskPriority(priority: number | null | undefined, fallback = 3): number {
  if (priority === null || priority === undefined || !Number.isFinite(priority)) {
    return fallback === 4 ? 3 : fallback;
  }
  const p = Math.trunc(priority);
  if (p === 4) return 3;
  if (p === 1 || p === 2 || p === 3) return p;
  return 3;
}

export interface TaskRecord {
  readonly id: string;
  readonly recurrence_rule_id: string | null;
  readonly title: string;
  readonly priority: number;
  readonly status: string;
  readonly estimated_sec: number | null;
  readonly initial_due_local_date: string | null;
  readonly due_local_date: string | null;
  readonly due_time_local: string | null;
  readonly reschedule_count: number;
  readonly reminder_at_utc: number | null;
  readonly reminder_preset: string;
  readonly reminder_custom_value: number | null;
  readonly reminder_custom_unit: string | null;
  readonly notes: string | null;
  readonly subtasks_json: string | null;
  readonly tags_json: string | null;
  readonly created_at_utc: number;
  readonly created_tz_iana: string;
  readonly created_logical_date: string;
  readonly first_started_at_utc: number | null;
  readonly completed_at_utc: number | null;
  readonly completed_logical_date: string | null;
  readonly version: number;
  readonly server_seq: number;
  readonly deleted_at_utc: number | null;
}

export interface UpsertTaskInput {
  readonly id: string;
  readonly recurrence_rule_id?: string | null | undefined;
  readonly title: string;
  readonly priority?: number | undefined;
  readonly status?: string | undefined;
  readonly estimated_sec?: number | null | undefined;
  readonly initial_due_local_date?: string | null | undefined;
  readonly due_local_date?: string | null | undefined;
  readonly due_time_local?: string | null | undefined;
  readonly reschedule_count?: number | undefined;
  readonly reminder_at_utc?: number | null | undefined;
  readonly reminder_preset?: string | undefined;
  readonly reminder_custom_value?: number | null | undefined;
  readonly reminder_custom_unit?: string | null | undefined;
  readonly notes?: string | null | undefined;
  readonly subtasks_json?: string | null | undefined;
  readonly tags_json?: string | null | undefined;
  readonly created_at_utc: number;
  readonly created_tz_iana: string;
  readonly created_logical_date: string;
  readonly first_started_at_utc?: number | null | undefined;
  readonly completed_at_utc?: number | null | undefined;
  readonly completed_logical_date?: string | null | undefined;
  readonly deleted_at_utc?: number | null | undefined;
}

function rowToTask(row: SqlRow): TaskRecord {
  return {
    id: asString(row.id),
    recurrence_rule_id: asNullableString(row.recurrence_rule_id),
    title: asString(row.title),
    priority: normalizeTaskPriority(asNumber(row.priority, 3)),
    status: asString(row.status, 'open'),
    estimated_sec: asNullableNumber(row.estimated_sec),
    initial_due_local_date: asNullableString(row.initial_due_local_date),
    due_local_date: asNullableString(row.due_local_date),
    due_time_local: asNullableString(row.due_time_local),
    reschedule_count: asNumber(row.reschedule_count, 0),
    reminder_at_utc: asNullableNumber(row.reminder_at_utc),
    reminder_preset: asString(row.reminder_preset, 'off'),
    reminder_custom_value: asNullableNumber(row.reminder_custom_value),
    reminder_custom_unit: asNullableString(row.reminder_custom_unit),
    notes: asNullableString(row.notes),
    subtasks_json: asNullableString(row.subtasks_json),
    tags_json: asNullableString(row.tags_json),
    created_at_utc: asNumber(row.created_at_utc),
    created_tz_iana: asString(row.created_tz_iana, 'America/Toronto'),
    created_logical_date: asString(row.created_logical_date),
    first_started_at_utc: asNullableNumber(row.first_started_at_utc),
    completed_at_utc: asNullableNumber(row.completed_at_utc),
    completed_logical_date: asNullableString(row.completed_logical_date),
    version: asNumber(row.version, 1),
    server_seq: asNumber(row.server_seq, 0),
    deleted_at_utc: asNullableNumber(row.deleted_at_utc),
  };
}

export class TasksRepo {
  constructor(private readonly database: TuduDatabase) {}

  public getById(id: string): TaskRecord | null {
    const row = this.database.getRow('SELECT * FROM tasks WHERE id = ?', id);
    return row ? rowToTask(row) : null;
  }

  /**
   * Upserts a task while strictly preserving immutable `initial_due_local_date`
   * and `first_started_at_utc` once set.
   */
  public upsert(input: UpsertTaskInput, serverSeq: number): TaskRecord {
    const existing = this.getById(input.id);

    const effectiveInitialDue =
      existing?.initial_due_local_date ??
      input.initial_due_local_date ??
      input.due_local_date ??
      null;

    const nextDue =
      input.due_local_date !== undefined ? input.due_local_date : (existing?.due_local_date ?? null);
    let rescheduleCount = input.reschedule_count ?? existing?.reschedule_count ?? 0;
    if (
      existing &&
      existing.due_local_date !== null &&
      nextDue !== null &&
      existing.due_local_date !== nextDue &&
      input.reschedule_count === undefined
    ) {
      rescheduleCount = existing.reschedule_count + 1;
    }

    const effectiveFirstStarted =
      existing?.first_started_at_utc ?? input.first_started_at_utc ?? null;

    const nextVersion = existing ? existing.version + 1 : 1;
    const normalizedPriority = normalizeTaskPriority(
      input.priority !== undefined ? input.priority : existing?.priority,
      3,
    );
    const nextDueTimeLocal =
      input.due_time_local !== undefined ? input.due_time_local : (existing?.due_time_local ?? null);
    const nextReminderPreset =
      input.reminder_preset !== undefined && input.reminder_preset !== null
        ? String(input.reminder_preset) || 'off'
        : (existing?.reminder_preset ?? 'off');
    const nextReminderCustomValue =
      input.reminder_custom_value !== undefined
        ? input.reminder_custom_value === null
          ? null
          : Math.trunc(input.reminder_custom_value)
        : (existing?.reminder_custom_value ?? null);
    const nextReminderCustomUnit =
      input.reminder_custom_unit !== undefined
        ? input.reminder_custom_unit
        : (existing?.reminder_custom_unit ?? null);

    this.database.db
      .prepare(
        `INSERT INTO tasks (
          id, recurrence_rule_id, title, priority, status, estimated_sec,
          initial_due_local_date, due_local_date, due_time_local, reschedule_count,
          reminder_at_utc, reminder_preset, reminder_custom_value, reminder_custom_unit,
          notes, subtasks_json, tags_json, created_at_utc, created_tz_iana,
          created_logical_date, first_started_at_utc, completed_at_utc,
          completed_logical_date, version, server_seq, deleted_at_utc
        ) VALUES (
          ?, ?, ?, ?, ?, ?,
          ?, ?, ?, ?,
          ?, ?, ?, ?,
          ?, ?, ?, ?, ?,
          ?, ?, ?,
          ?, ?, ?, ?
        )
        ON CONFLICT(id) DO UPDATE SET
          recurrence_rule_id = excluded.recurrence_rule_id,
          title = excluded.title,
          priority = excluded.priority,
          status = excluded.status,
          estimated_sec = excluded.estimated_sec,
          initial_due_local_date = COALESCE(tasks.initial_due_local_date, excluded.initial_due_local_date),
          due_local_date = excluded.due_local_date,
          due_time_local = excluded.due_time_local,
          reschedule_count = excluded.reschedule_count,
          reminder_at_utc = excluded.reminder_at_utc,
          reminder_preset = excluded.reminder_preset,
          reminder_custom_value = excluded.reminder_custom_value,
          reminder_custom_unit = excluded.reminder_custom_unit,
          notes = excluded.notes,
          subtasks_json = excluded.subtasks_json,
          tags_json = excluded.tags_json,
          first_started_at_utc = COALESCE(tasks.first_started_at_utc, excluded.first_started_at_utc),
          completed_at_utc = excluded.completed_at_utc,
          completed_logical_date = excluded.completed_logical_date,
          version = excluded.version,
          server_seq = excluded.server_seq,
          deleted_at_utc = excluded.deleted_at_utc`,
      )
      .run(
        input.id,
        input.recurrence_rule_id !== undefined
          ? input.recurrence_rule_id
          : (existing?.recurrence_rule_id ?? null),
        input.title,
        normalizedPriority,
        input.status ?? existing?.status ?? 'open',
        input.estimated_sec !== undefined ? input.estimated_sec : (existing?.estimated_sec ?? null),
        effectiveInitialDue,
        nextDue,
        nextDueTimeLocal,
        rescheduleCount,
        input.reminder_at_utc !== undefined
          ? input.reminder_at_utc
          : (existing?.reminder_at_utc ?? null),
        nextReminderPreset,
        nextReminderCustomValue,
        nextReminderCustomUnit,
        input.notes !== undefined ? input.notes : (existing?.notes ?? null),
        input.subtasks_json !== undefined ? input.subtasks_json : (existing?.subtasks_json ?? null),
        input.tags_json !== undefined ? input.tags_json : (existing?.tags_json ?? null),
        existing?.created_at_utc ?? input.created_at_utc,
        existing?.created_tz_iana ?? input.created_tz_iana,
        existing?.created_logical_date ?? input.created_logical_date,
        effectiveFirstStarted,
        input.completed_at_utc !== undefined
          ? input.completed_at_utc
          : (existing?.completed_at_utc ?? null),
        input.completed_logical_date !== undefined
          ? input.completed_logical_date
          : (existing?.completed_logical_date ?? null),
        nextVersion,
        serverSeq,
        input.deleted_at_utc !== undefined
          ? input.deleted_at_utc
          : (existing?.deleted_at_utc ?? null),
      );

    const saved = this.getById(input.id);
    if (!saved) {
      throw new Error(`Failed to reload task ${input.id}`);
    }
    return saved;
  }

  public softDelete(id: string, deletedAtUtc: number, serverSeq: number): TaskRecord | null {
    const existing = this.getById(id);
    if (!existing) return null;
    this.database.db
      .prepare('UPDATE tasks SET deleted_at_utc = ?, version = version + 1, server_seq = ? WHERE id = ?')
      .run(deletedAtUtc, serverSeq, id);
    return this.getById(id);
  }

  public setFirstStartedIfNull(id: string, startedAtUtc: number): void {
    this.database.db
      .prepare('UPDATE tasks SET first_started_at_utc = ? WHERE id = ? AND first_started_at_utc IS NULL')
      .run(startedAtUtc, id);
  }

  public listAll(): TaskRecord[] {
    return this.database
      .getAll('SELECT * FROM tasks ORDER BY created_logical_date DESC, id DESC')
      .map(rowToTask);
  }

  public listSinceFloor(floorDate: string): TaskRecord[] {
    return this.database
      .getAll(
        'SELECT * FROM tasks WHERE created_logical_date >= ? OR status = ? ORDER BY created_logical_date DESC, id DESC',
        floorDate,
        'open',
      )
      .map(rowToTask);
  }

  public listArchivePage(
    cursorDate: string | null,
    cursorId: string | null,
    limit: number,
  ): TaskRecord[] {
    if (cursorDate && cursorId) {
      return this.database
        .getAll(
          `SELECT * FROM tasks
           WHERE deleted_at_utc IS NULL
             AND (created_logical_date < ? OR (created_logical_date = ? AND id < ?))
           ORDER BY created_logical_date DESC, id DESC
           LIMIT ?`,
          cursorDate,
          cursorDate,
          cursorId,
          limit,
        )
        .map(rowToTask);
    }
    return this.database
      .getAll(
        `SELECT * FROM tasks
         WHERE deleted_at_utc IS NULL
         ORDER BY created_logical_date DESC, id DESC
         LIMIT ?`,
        limit,
      )
      .map(rowToTask);
  }
}
