export interface ServerConfig {
  readonly nodeEnv: string;
  readonly host: string;
  readonly port: number;
  readonly apiToken: string;
  readonly dbPath: string;
  readonly authRateLimitWindowMs: number;
  readonly authRateLimitMaxFailures: number;
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): ServerConfig {
  const portRaw = env.PORT ?? '4200';
  const port = Number.parseInt(portRaw, 10);
  if (!Number.isInteger(port) || port < 1 || port > 65535) {
    throw new Error(`Invalid PORT: ${portRaw}`);
  }

  const maxFailuresRaw = env.AUTH_RATE_LIMIT_MAX_FAILURES ?? '10';
  const authRateLimitMaxFailures = Number.parseInt(maxFailuresRaw, 10);
  if (!Number.isInteger(authRateLimitMaxFailures) || authRateLimitMaxFailures < 1) {
    throw new Error(`Invalid AUTH_RATE_LIMIT_MAX_FAILURES: ${maxFailuresRaw}`);
  }

  const windowMsRaw = env.AUTH_RATE_LIMIT_WINDOW_MS ?? String(15 * 60 * 1000);
  const authRateLimitWindowMs = Number.parseInt(windowMsRaw, 10);
  if (!Number.isInteger(authRateLimitWindowMs) || authRateLimitWindowMs < 1000) {
    throw new Error(`Invalid AUTH_RATE_LIMIT_WINDOW_MS: ${windowMsRaw}`);
  }

  return {
    nodeEnv: env.NODE_ENV ?? 'development',
    host: env.HOST ?? '127.0.0.1',
    port,
    apiToken: (env.TUDU_API_TOKEN ?? '').trim(),
    dbPath: env.TUDU_DB_PATH ?? './data/tudu.db',
    authRateLimitWindowMs,
    authRateLimitMaxFailures,
  };
}
