import { Router, type Request, type Response } from 'express';
import type { TuduDatabase } from '../storage/db.js';

export function createAdminRouter(database: TuduDatabase, backupDir: string): Router {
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

  return router;
}
