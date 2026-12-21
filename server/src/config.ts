import path from 'node:path';

export interface ServerConfig {
  readonly nodeEnv: string;
  readonly host: string;
  readonly port: number;
  readonly apiToken: string;
  readonly dbPath: string;
  readonly backupDir: string;
  readonly geminiApiKey: string;
  readonly logicalDayCutoffHour: number;
  readonly retentionDays: number;
  readonly largePurchaseThresholdMinor: number;
  readonly authRateLimitWindowMs: number;
  readonly authRateLimitMaxFailures: number;
  readonly hostHelperSocket: string;
  readonly allowedServices: readonly string[];
  readonly releasesDir?: string | undefined;
}

function parseIntInRange(
  raw: string | undefined,
  fallback: number,
  name: string,
  min: number,
  max: number,
): number {
  const value = raw === undefined || raw.trim() === '' ? fallback : Number.parseInt(raw, 10);
  if (!Number.isInteger(value) || value < min || value > max) {
    throw new Error(`Invalid ${name}: ${raw}`);
  }
  return value;
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): ServerConfig {
  const port = parseIntInRange(env.PORT, 4200, 'PORT', 1, 65535);
  const authRateLimitMaxFailures = parseIntInRange(
    env.AUTH_RATE_LIMIT_MAX_FAILURES,
    10,
    'AUTH_RATE_LIMIT_MAX_FAILURES',
    1,
    10000,
  );
  const authRateLimitWindowMs = parseIntInRange(
    env.AUTH_RATE_LIMIT_WINDOW_MS,
    15 * 60 * 1000,
    'AUTH_RATE_LIMIT_WINDOW_MS',
    1000,
    24 * 60 * 60 * 1000,
  );
  const logicalDayCutoffHour = parseIntInRange(
    env.TUDU_LOGICAL_DAY_CUTOFF_HOUR,
    4,
    'TUDU_LOGICAL_DAY_CUTOFF_HOUR',
    0,
    23,
  );
  const retentionDays = parseIntInRange(
    env.TUDU_RETENTION_DAYS,
    90,
    'TUDU_RETENTION_DAYS',
    1,
    3650,
  );
  const largePurchaseThresholdMinor = parseIntInRange(
    env.TUDU_LARGE_PURCHASE_THRESHOLD_MINOR,
    15000,
    'TUDU_LARGE_PURCHASE_THRESHOLD_MINOR',
    100,
    100_000_000,
  );

  const dbPath = (env.TUDU_DB_PATH ?? './data/tudu.db').trim() || './data/tudu.db';
  const defaultBackupDir =
    dbPath === ':memory:' ? './data/backups' : path.join(path.dirname(dbPath), 'backups');
  const backupDir = (env.TUDU_BACKUP_DIR ?? '').trim() || defaultBackupDir;
  const hostHelperSocket =
    (env.TUDU_HOST_HELPER_SOCKET ?? '').trim() || '/run/tudu-host/control.sock';
  const parsedAllowedServices = (env.TUDU_ALLOWED_SERVICES ?? '')
    .split(',')
    .map((entry) => entry.trim())
    .filter((entry) => entry.length > 0);
  const allowedServices =
    parsedAllowedServices.length > 0 ? parsedAllowedServices : ['tudu.service'];
  const defaultReleasesDir =
    dbPath === ':memory:' ? './data/releases' : path.join(path.dirname(dbPath), 'releases');
  const releasesDir = (env.TUDU_RELEASES_DIR ?? '').trim() || defaultReleasesDir;

  return {
    nodeEnv: env.NODE_ENV ?? 'development',
    host: env.HOST ?? '127.0.0.1',
    port,
    apiToken: (env.TUDU_API_TOKEN ?? '').trim(),
    dbPath,
    backupDir,
    geminiApiKey: (env.GEMINI_API_KEY ?? '').trim(),
    logicalDayCutoffHour,
    retentionDays,
    largePurchaseThresholdMinor,
    authRateLimitWindowMs,
    authRateLimitMaxFailures,
    hostHelperSocket,
    allowedServices,
    releasesDir,
  };
}
