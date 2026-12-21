import { Router, type Request, type Response } from 'express';
import {
  HostHealthService,
  HostHelperError,
  isProtectedServiceUnit,
  isValidFanLevel,
  isValidServiceAction,
  normalizeServiceUnit,
} from '../services/hostHealthService.js';
import type { TuduDatabase } from '../storage/db.js';
import { APP_VERSION } from '../version.js';

function emitAuditLog(
  req: Request,
  action: string,
  outcome: 'allowed' | 'rejected' | 'error',
  details: Record<string, unknown>,
): void {
  console.info(
    JSON.stringify({
      event: 'admin_server_control',
      timestamp: new Date().toISOString(),
      action,
      outcome,
      ip: req.ip ?? 'unknown',
      ...details,
    }),
  );
}

function handleHelperError(
  req: Request,
  res: Response,
  action: string,
  err: unknown,
  details: Record<string, unknown> = {},
): void {
  if (err instanceof HostHelperError) {
    emitAuditLog(req, action, err.statusCode === 403 ? 'rejected' : 'error', {
      ...details,
      code: err.code,
      statusCode: err.statusCode,
    });
    res.status(err.statusCode).json({ error: err.code, message: err.message });
    return;
  }
  const message = err instanceof Error ? err.message : 'Internal server error';
  emitAuditLog(req, action, 'error', { ...details, message });
  res.status(500).json({ error: 'INTERNAL_ERROR', message });
}

export function createAdminRouter(
  database: TuduDatabase,
  backupDir: string,
  hostHealthService: HostHealthService,
): Router {
  const router = Router();

  router.post('/v1/admin/backup', (_req: Request, res: Response) => {
    const result = database.hotBackup(backupDir, 7);
    res.status(200).json({
      ok: true,
      backup_path: result.backupPath,
      retained: result.retained,
      pruned_count: result.pruned.length,
    });
  });

  router.get('/v1/admin/server/health', async (_req: Request, res: Response) => {
    const report = await hostHealthService.getHealthReport({
      version: APP_VERSION,
      uptimeSec: Math.floor(process.uptime()),
      nodeVersion: process.version,
    });
    res.status(200).json(report);
  });

  router.post('/v1/admin/server/fan', async (req: Request, res: Response) => {
    const body = (req.body ?? {}) as Record<string, unknown>;
    const level = body.level;
    if (!isValidFanLevel(level)) {
      emitAuditLog(req, 'fan', 'rejected', { level, reason: 'INVALID_FAN_LEVEL' });
      res.status(400).json({
        error: 'INVALID_FAN_LEVEL',
        message: 'Fan level must be one of: auto, off, low, medium, high.',
      });
      return;
    }

    try {
      const result = await hostHealthService.setFanLevel(level);
      emitAuditLog(req, 'fan', 'allowed', { level });
      res.status(200).json(result);
    } catch (err) {
      handleHelperError(req, res, 'fan', err, { level });
    }
  });

  router.post('/v1/admin/server/service', async (req: Request, res: Response) => {
    const body = (req.body ?? {}) as Record<string, unknown>;
    const rawUnit = body.unit;
    const action = body.action;

    if (!isValidServiceAction(action)) {
      emitAuditLog(req, 'service', 'rejected', { unit: rawUnit, serviceAction: action, reason: 'INVALID_SERVICE_ACTION' });
      res.status(400).json({
        error: 'INVALID_SERVICE_ACTION',
        message: 'Action must be one of: restart, stop, kill.',
      });
      return;
    }

    const unit = typeof rawUnit === 'string' ? normalizeServiceUnit(rawUnit) : null;
    if (!unit) {
      emitAuditLog(req, 'service', 'rejected', { unit: rawUnit, serviceAction: action, reason: 'INVALID_SERVICE_UNIT' });
      res.status(400).json({
        error: 'INVALID_SERVICE_UNIT',
        message: 'A valid systemd service unit name is required.',
      });
      return;
    }

    if (isProtectedServiceUnit(unit)) {
      emitAuditLog(req, 'service', 'rejected', { unit, serviceAction: action, reason: 'PROTECTED_SERVICE_UNIT' });
      res.status(403).json({
        error: 'PROTECTED_SERVICE_UNIT',
        message: `Service ${unit} is protected and cannot be controlled via Tudu.`,
      });
      return;
    }

    try {
      const result = await hostHealthService.controlService(unit, action);
      emitAuditLog(req, 'service', 'allowed', { unit, serviceAction: action });
      res.status(200).json(result);
    } catch (err) {
      handleHelperError(req, res, 'service', err, { unit, serviceAction: action });
    }
  });

  router.post('/v1/admin/server/restart-tudu', async (req: Request, res: Response) => {
    const body = (req.body ?? {}) as Record<string, unknown>;
    if (body.confirmation !== 'RESTART') {
      emitAuditLog(req, 'restart_tudu', 'rejected', { reason: 'CONFIRMATION_REQUIRED' });
      res.status(400).json({
        error: 'CONFIRMATION_REQUIRED',
        message: 'Confirmation string "RESTART" is required.',
      });
      return;
    }

    try {
      const result = await hostHealthService.restartTudu();
      emitAuditLog(req, 'restart_tudu', 'allowed', { scheduled: result.scheduled ?? true });
      res.status(200).json(result);
    } catch (err) {
      handleHelperError(req, res, 'restart_tudu', err);
    }
  });

  router.post('/v1/admin/server/reboot', async (req: Request, res: Response) => {
    const body = (req.body ?? {}) as Record<string, unknown>;
    if (body.confirmation !== 'REBOOT') {
      emitAuditLog(req, 'reboot', 'rejected', { reason: 'CONFIRMATION_REQUIRED' });
      res.status(400).json({
        error: 'CONFIRMATION_REQUIRED',
        message: 'Confirmation string "REBOOT" is required.',
      });
      return;
    }

    try {
      const result = await hostHealthService.rebootHost();
      emitAuditLog(req, 'reboot', 'allowed', { scheduled: result.scheduled ?? true });
      res.status(200).json(result);
    } catch (err) {
      handleHelperError(req, res, 'reboot', err);
    }
  });

  router.post('/v1/admin/server/shutdown', async (req: Request, res: Response) => {
    const body = (req.body ?? {}) as Record<string, unknown>;
    if (body.confirmation !== 'SHUTDOWN') {
      emitAuditLog(req, 'shutdown', 'rejected', { reason: 'CONFIRMATION_REQUIRED' });
      res.status(400).json({
        error: 'CONFIRMATION_REQUIRED',
        message: 'Confirmation string "SHUTDOWN" is required.',
      });
      return;
    }

    try {
      const result = await hostHealthService.shutdownHost();
      emitAuditLog(req, 'shutdown', 'allowed', { scheduled: result.scheduled ?? true });
      res.status(200).json(result);
    } catch (err) {
      handleHelperError(req, res, 'shutdown', err);
    }
  });

  return router;
}
