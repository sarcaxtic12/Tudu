import { Router, type Request, type Response } from 'express';
import { z } from 'zod';
import { addDays, computeLogicalDate } from '../domain/temporal.js';
import { MAX_AVATAR_DATA_URI_LENGTH, PayloadValidationError } from '../storage/spendRepo.js';
import { SyncCursorExpiredError, type SyncMutation, type SyncRepo } from '../storage/syncRepo.js';

const syncMutationSchema = z.object({
  mutation_id: z.string().min(1),
  entity_type: z.enum([
    'task',
    'focus_segment',
    'focus_pause',
    'envelope',
    'budget_allocation',
    'transaction',
    'user_settings',
    'user_merchant_rule',
  ]),
  entity_id: z.string().min(1),
  op: z.enum(['upsert', 'delete']),
  occurred_at_utc: z.number().int().nonnegative().optional(),
  logical_date: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).nullable().optional(),
  payload: z.record(z.string(), z.unknown()).default({}),
});

const pushBodySchema = z.object({
  client_id: z.string().min(1).default('default-client'),
  floor_date: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
  mutations: z.array(syncMutationSchema).max(500),
});

const workspaceImportSchema = z.object({
  schema_version: z.number().int().min(1).max(2),
  exported_at_utc: z.union([z.string(), z.number()]).optional(),
  tasks: z.array(z.record(z.string(), z.unknown())).default([]),
  focus_segments: z.array(z.record(z.string(), z.unknown())).default([]),
  focus_pauses: z.array(z.record(z.string(), z.unknown())).default([]),
  envelopes: z.array(z.record(z.string(), z.unknown())).default([]),
  budget_allocations: z.array(z.record(z.string(), z.unknown())).default([]),
  transactions: z.array(z.record(z.string(), z.unknown())).default([]),
  transaction_splits: z.array(z.record(z.string(), z.unknown())).default([]),
  user_merchant_rules: z.array(z.record(z.string(), z.unknown())).default([]),
  monthly_metric_rollups: z.array(z.record(z.string(), z.unknown())).default([]),
  user_settings: z.record(z.string(), z.unknown()).nullable().optional(),
});

export function createSyncRouter(syncRepo: SyncRepo, retentionDays: number, cutoffHour: number): Router {
  const router = Router();

  const defaultFloorDate = (): string => {
    const effectiveCutoffHour = syncRepo.getEffectiveCutoffHour(cutoffHour);
    const today = computeLogicalDate(Date.now(), 'America/Toronto', effectiveCutoffHour);
    return addDays(today, -retentionDays);
  };

  router.post('/v1/sync/push', (req: Request, res: Response) => {
    const parsed = pushBodySchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({ error: 'Invalid sync push payload', details: parsed.error.flatten() });
      return;
    }

    for (const m of parsed.data.mutations) {
      if (m.entity_type === 'user_settings' && m.op === 'upsert') {
        const avatar = m.payload.avatar_data_uri;
        if (avatar !== undefined && avatar !== null) {
          if (typeof avatar !== 'string') {
            res.status(400).json({ error: 'avatar_data_uri must be a string or null' });
            return;
          }
          if (avatar.length > MAX_AVATAR_DATA_URI_LENGTH) {
            res.status(400).json({
              error: `avatar_data_uri exceeds maximum length of ${MAX_AVATAR_DATA_URI_LENGTH} characters`,
            });
            return;
          }
        }
      }
    }

    const mutations: SyncMutation[] = parsed.data.mutations.map((m) => ({
      mutation_id: m.mutation_id,
      entity_type: m.entity_type,
      entity_id: m.entity_id,
      op: m.op,
      occurred_at_utc: m.occurred_at_utc ?? Date.now(),
      logical_date: m.logical_date,
      payload: m.payload,
    }));

    try {
      const out = syncRepo.pushMutations(
        parsed.data.client_id,
        mutations,
        parsed.data.floor_date ?? defaultFloorDate(),
      );
      res.status(200).json(out);
    } catch (err) {
      if (err instanceof PayloadValidationError) {
        res.status(400).json({ error: err.message });
        return;
      }
      throw err;
    }
  });

  router.get('/v1/sync/pull', (req: Request, res: Response) => {
    const cursorRaw = typeof req.query.cursor === 'string' ? req.query.cursor : '0';
    const cursor = Number.parseInt(cursorRaw, 10);
    if (!Number.isInteger(cursor) || cursor < 0) {
      res.status(400).json({ error: 'Invalid cursor parameter' });
      return;
    }

    const limitRaw = typeof req.query.limit === 'string' ? req.query.limit : '200';
    const limit = Number.parseInt(limitRaw, 10);
    if (!Number.isInteger(limit) || limit < 1 || limit > 500) {
      res.status(400).json({ error: 'Invalid limit parameter' });
      return;
    }

    const floorDate =
      typeof req.query.floor_date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(req.query.floor_date)
        ? req.query.floor_date
        : typeof req.query.retention_floor_date === 'string' &&
            /^\d{4}-\d{2}-\d{2}$/.test(req.query.retention_floor_date)
          ? req.query.retention_floor_date
          : defaultFloorDate();

    try {
      const out = syncRepo.pullChanges({ cursor, floorDate, limit });
      res.status(200).json(out);
    } catch (err) {
      if (err instanceof SyncCursorExpiredError) {
        res.status(410).json({
          error: 'Sync cursor expired; call /api/v1/sync/bootstrap',
          min_available_seq: err.minAvailableSeq,
        });
        return;
      }
      throw err;
    }
  });

  router.get('/v1/sync/bootstrap', (req: Request, res: Response) => {
    const clientId =
      typeof req.query.client_id === 'string' && req.query.client_id.trim().length > 0
        ? req.query.client_id.trim()
        : 'default-client';
    const floorDate =
      typeof req.query.floor_date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(req.query.floor_date)
        ? req.query.floor_date
        : defaultFloorDate();

    const snapshot = syncRepo.getBootstrapSnapshot({ clientId, floorDate });
    res.status(200).json(snapshot);
  });

  router.get('/v1/archive/:domain', (req: Request, res: Response) => {
    const domain = req.params.domain;
    if (domain !== 'tasks' && domain !== 'focus_segments' && domain !== 'transactions') {
      res.status(400).json({
        error: 'Invalid archive domain; expected tasks, focus_segments, or transactions',
      });
      return;
    }

    const cursorDate =
      typeof req.query.cursor_date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(req.query.cursor_date)
        ? req.query.cursor_date
        : null;
    const cursorId =
      typeof req.query.cursor_id === 'string' && req.query.cursor_id.trim().length > 0
        ? req.query.cursor_id.trim()
        : null;

    const limitRaw = typeof req.query.limit === 'string' ? req.query.limit : '50';
    const limit = Number.parseInt(limitRaw, 10);
    if (!Number.isInteger(limit) || limit < 1 || limit > 200) {
      res.status(400).json({ error: 'Invalid limit parameter' });
      return;
    }

    const page = syncRepo.getArchivePage({ domain, cursorDate, cursorId, limit });
    res.status(200).json(page);
  });

  router.get('/v1/workspace/export', (_req: Request, res: Response) => {
    const snapshot = syncRepo.exportWorkspaceSnapshot();
    res.status(200).json(snapshot);
  });

  router.post('/v1/workspace/import', (req: Request, res: Response) => {
    const parsed = workspaceImportSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({ error: 'Invalid workspace import payload', details: parsed.error.flatten() });
      return;
    }

    const settings = parsed.data.user_settings;
    if (settings && settings.avatar_data_uri !== undefined && settings.avatar_data_uri !== null) {
      if (typeof settings.avatar_data_uri !== 'string') {
        res.status(400).json({ error: 'avatar_data_uri must be a string or null' });
        return;
      }
      if (settings.avatar_data_uri.length > MAX_AVATAR_DATA_URI_LENGTH) {
        res.status(400).json({
          error: `avatar_data_uri exceeds maximum length of ${MAX_AVATAR_DATA_URI_LENGTH} characters`,
        });
        return;
      }
    }

    try {
      const result = syncRepo.importWorkspaceSnapshot(parsed.data);
      res.status(200).json(result);
    } catch (err) {
      if (err instanceof PayloadValidationError) {
        res.status(400).json({ error: err.message });
        return;
      }
      throw err;
    }
  });

  return router;
}
