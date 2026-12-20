import {
  asNullableNumber,
  asNullableString,
  asNumber,
  asString,
  type SqlRow,
  type TuduDatabase,
} from './db.js';
import type { TasksRepo } from './tasksRepo.js';

export interface FocusSegmentRecord {
  readonly id: string;
  readonly task_id: string | null;
  readonly segment_kind: string;
  readonly planned_sec: number;
  readonly actual_active_sec: number;
  readonly overtime_sec: number;
  readonly paused_total_sec: number;
  readonly pause_count: number;
  readonly termination_reason: string | null;
  readonly started_at_utc: number;
  readonly ended_at_utc: number | null;
  readonly tz_iana: string;
  readonly logical_date: string;
  readonly version: number;
  readonly server_seq: number;
  readonly deleted_at_utc: number | null;
}

export interface FocusPauseRecord {
  readonly id: string;
  readonly segment_id: string;
  readonly paused_at_utc: number;
  readonly resumed_at_utc: number | null;
  readonly reason_tag: string | null;
  readonly version: number;
  readonly server_seq: number;
  readonly deleted_at_utc: number | null;
}

export interface UpsertFocusSegmentInput {
  readonly id: string;
  readonly task_id?: string | null | undefined;
  readonly segment_kind: string;
  readonly planned_sec: number;
  readonly actual_active_sec?: number | undefined;
  readonly overtime_sec?: number | undefined;
  readonly paused_total_sec?: number | undefined;
  readonly pause_count?: number | undefined;
  readonly termination_reason?: string | null | undefined;
  readonly started_at_utc: number;
  readonly ended_at_utc?: number | null | undefined;
  readonly tz_iana: string;
  readonly logical_date: string;
  readonly deleted_at_utc?: number | null | undefined;
}

export interface UpsertFocusPauseInput {
  readonly id: string;
  readonly segment_id: string;
  readonly paused_at_utc: number;
  readonly resumed_at_utc?: number | null | undefined;
  readonly reason_tag?: string | null | undefined;
  readonly deleted_at_utc?: number | null | undefined;
}

function rowToSegment(row: SqlRow): FocusSegmentRecord {
  return {
    id: asString(row.id),
    task_id: asNullableString(row.task_id),
    segment_kind: asString(row.segment_kind, 'work'),
    planned_sec: asNumber(row.planned_sec),
    actual_active_sec: asNumber(row.actual_active_sec),
    overtime_sec: asNumber(row.overtime_sec),
    paused_total_sec: asNumber(row.paused_total_sec),
    pause_count: asNumber(row.pause_count),
    termination_reason: asNullableString(row.termination_reason),
    started_at_utc: asNumber(row.started_at_utc),
    ended_at_utc: asNullableNumber(row.ended_at_utc),
    tz_iana: asString(row.tz_iana, 'America/Toronto'),
    logical_date: asString(row.logical_date),
    version: asNumber(row.version, 1),
    server_seq: asNumber(row.server_seq, 0),
    deleted_at_utc: asNullableNumber(row.deleted_at_utc),
  };
}

function rowToPause(row: SqlRow): FocusPauseRecord {
  return {
    id: asString(row.id),
    segment_id: asString(row.segment_id),
    paused_at_utc: asNumber(row.paused_at_utc),
    resumed_at_utc: asNullableNumber(row.resumed_at_utc),
    reason_tag: asNullableString(row.reason_tag),
    version: asNumber(row.version, 1),
    server_seq: asNumber(row.server_seq, 0),
    deleted_at_utc: asNullableNumber(row.deleted_at_utc),
  };
}

export class FocusRepo {
  constructor(
    private readonly database: TuduDatabase,
    private readonly tasksRepo: TasksRepo,
  ) {}

  public getSegmentById(id: string): FocusSegmentRecord | null {
    const row = this.database.getRow('SELECT * FROM focus_segments WHERE id = ?', id);
    return row ? rowToSegment(row) : null;
  }

  public getPauseById(id: string): FocusPauseRecord | null {
    const row = this.database.getRow('SELECT * FROM focus_pauses WHERE id = ?', id);
    return row ? rowToPause(row) : null;
  }

  public upsertSegment(input: UpsertFocusSegmentInput, serverSeq: number): FocusSegmentRecord {
    const existing = this.getSegmentById(input.id);
    const nextVersion = existing ? existing.version + 1 : 1;

    this.database.db
      .prepare(
        `INSERT INTO focus_segments (
          id, task_id, segment_kind, planned_sec, actual_active_sec, overtime_sec,
          paused_total_sec, pause_count, termination_reason, started_at_utc,
          ended_at_utc, tz_iana, logical_date, version, server_seq, deleted_at_utc
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
          task_id = excluded.task_id,
          segment_kind = excluded.segment_kind,
          planned_sec = excluded.planned_sec,
          actual_active_sec = excluded.actual_active_sec,
          overtime_sec = excluded.overtime_sec,
          paused_total_sec = excluded.paused_total_sec,
          pause_count = excluded.pause_count,
          termination_reason = excluded.termination_reason,
          started_at_utc = excluded.started_at_utc,
          ended_at_utc = excluded.ended_at_utc,
          tz_iana = excluded.tz_iana,
          logical_date = excluded.logical_date,
          version = excluded.version,
          server_seq = excluded.server_seq,
          deleted_at_utc = excluded.deleted_at_utc`,
      )
      .run(
        input.id,
        input.task_id !== undefined ? input.task_id : (existing?.task_id ?? null),
        input.segment_kind,
        input.planned_sec,
        input.actual_active_sec ?? existing?.actual_active_sec ?? 0,
        input.overtime_sec ?? existing?.overtime_sec ?? 0,
        input.paused_total_sec ?? existing?.paused_total_sec ?? 0,
        input.pause_count ?? existing?.pause_count ?? 0,
        input.termination_reason !== undefined
          ? input.termination_reason
          : (existing?.termination_reason ?? null),
        input.started_at_utc,
        input.ended_at_utc !== undefined ? input.ended_at_utc : (existing?.ended_at_utc ?? null),
        input.tz_iana,
        input.logical_date,
        nextVersion,
        serverSeq,
        input.deleted_at_utc !== undefined
          ? input.deleted_at_utc
          : (existing?.deleted_at_utc ?? null),
      );

    if (input.task_id) {
      this.tasksRepo.setFirstStartedIfNull(input.task_id, input.started_at_utc);
    }

    const saved = this.getSegmentById(input.id);
    if (!saved) {
      throw new Error(`Failed to reload focus segment ${input.id}`);
    }
    return saved;
  }

  public softDeleteSegment(
    id: string,
    deletedAtUtc: number,
    serverSeq: number,
  ): FocusSegmentRecord | null {
    const existing = this.getSegmentById(id);
    if (!existing) return null;
    this.database.db
      .prepare(
        'UPDATE focus_segments SET deleted_at_utc = ?, version = version + 1, server_seq = ? WHERE id = ?',
      )
      .run(deletedAtUtc, serverSeq, id);
    return this.getSegmentById(id);
  }

  public upsertPause(input: UpsertFocusPauseInput, serverSeq: number): FocusPauseRecord {
    const existing = this.getPauseById(input.id);
    const nextVersion = existing ? existing.version + 1 : 1;

    this.database.db
      .prepare(
        `INSERT INTO focus_pauses (
          id, segment_id, paused_at_utc, resumed_at_utc, reason_tag,
          version, server_seq, deleted_at_utc
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
          paused_at_utc = excluded.paused_at_utc,
          resumed_at_utc = excluded.resumed_at_utc,
          reason_tag = excluded.reason_tag,
          version = excluded.version,
          server_seq = excluded.server_seq,
          deleted_at_utc = excluded.deleted_at_utc`,
      )
      .run(
        input.id,
        input.segment_id,
        input.paused_at_utc,
        input.resumed_at_utc !== undefined
          ? input.resumed_at_utc
          : (existing?.resumed_at_utc ?? null),
        input.reason_tag !== undefined ? input.reason_tag : (existing?.reason_tag ?? null),
        nextVersion,
        serverSeq,
        input.deleted_at_utc !== undefined
          ? input.deleted_at_utc
          : (existing?.deleted_at_utc ?? null),
      );

    const saved = this.getPauseById(input.id);
    if (!saved) {
      throw new Error(`Failed to reload focus pause ${input.id}`);
    }
    return saved;
  }

  public listAllSegments(): FocusSegmentRecord[] {
    return this.database
      .getAll('SELECT * FROM focus_segments ORDER BY logical_date DESC, id DESC')
      .map(rowToSegment);
  }

  public listAllPauses(): FocusPauseRecord[] {
    return this.database
      .getAll('SELECT * FROM focus_pauses ORDER BY paused_at_utc DESC, id DESC')
      .map(rowToPause);
  }

  public listSegmentsSinceFloor(floorDate: string): FocusSegmentRecord[] {
    return this.database
      .getAll(
        'SELECT * FROM focus_segments WHERE logical_date >= ? ORDER BY logical_date DESC, id DESC',
        floorDate,
      )
      .map(rowToSegment);
  }

  public listPausesSinceFloor(floorDate: string): FocusPauseRecord[] {
    return this.database
      .getAll(
        `SELECT fp.* FROM focus_pauses fp
         INNER JOIN focus_segments fs ON fs.id = fp.segment_id
         WHERE fs.logical_date >= ?`,
        floorDate,
      )
      .map(rowToPause);
  }

  public listArchivePage(
    cursorDate: string | null,
    cursorId: string | null,
    limit: number,
  ): FocusSegmentRecord[] {
    if (cursorDate && cursorId) {
      return this.database
        .getAll(
          `SELECT * FROM focus_segments
           WHERE deleted_at_utc IS NULL
             AND (logical_date < ? OR (logical_date = ? AND id < ?))
           ORDER BY logical_date DESC, id DESC
           LIMIT ?`,
          cursorDate,
          cursorDate,
          cursorId,
          limit,
        )
        .map(rowToSegment);
    }
    return this.database
      .getAll(
        `SELECT * FROM focus_segments
         WHERE deleted_at_utc IS NULL
         ORDER BY logical_date DESC, id DESC
         LIMIT ?`,
        limit,
      )
      .map(rowToSegment);
  }
}
