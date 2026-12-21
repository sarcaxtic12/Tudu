import request from 'supertest';
import { describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import type { ServerConfig } from '../src/config.js';
import { APP_VERSION } from '../src/version.js';

function makeConfig(overrides: Partial<ServerConfig> = {}): ServerConfig {
  return {
    nodeEnv: 'test',
    host: '127.0.0.1',
    port: 4200,
    apiToken: 'a'.repeat(64),
    dbPath: ':memory:',
    backupDir: './data/backups',
    geminiApiKey: '',
    logicalDayCutoffHour: 4,
    retentionDays: 90,
    largePurchaseThresholdMinor: 15000,
    authRateLimitWindowMs: 60_000,
    authRateLimitMaxFailures: 3,
    hostHelperSocket: '/run/tudu-host/control.sock',
    allowedServices: ['tudu.service'],
    ...overrides,
  };
}

describe('Tudu server Phase 0 skeleton', () => {
  it('exposes minimal public GET /api/health with security headers', async () => {
    const app = createApp(makeConfig());
    const res = await request(app).get('/api/health');

    expect(res.status).toBe(200);
    expect(res.body).toEqual({ ok: true, version: APP_VERSION });
    expect(res.headers['x-content-type-options']).toBe('nosniff');
    expect(res.headers['content-security-policy']).toBeDefined();
    expect(res.headers['x-powered-by']).toBeUndefined();
  });

  it('fails closed (401) on /api/* when Authorization header is missing', async () => {
    const app = createApp(makeConfig());
    const res = await request(app).get('/api/v1/tasks');

    expect(res.status).toBe(401);
    expect(res.body).toEqual({ error: 'Unauthorized' });
  });

  it('fails closed (401) on /api/* when Bearer token is invalid', async () => {
    const app = createApp(makeConfig());
    const res = await request(app)
      .get('/api/v1/tasks')
      .set('Authorization', 'Bearer wrong-token');

    expect(res.status).toBe(401);
    expect(res.body).toEqual({ error: 'Unauthorized' });
  });

  it('fails closed (401) on /api/* when server TUDU_API_TOKEN is unconfigured', async () => {
    const app = createApp(makeConfig({ apiToken: '' }));
    const res = await request(app)
      .get('/api/v1/tasks')
      .set('Authorization', 'Bearer anything');

    expect(res.status).toBe(401);
  });

  it('allows authenticated requests through to /api/* routing', async () => {
    const token = 'b'.repeat(64);
    const app = createApp(makeConfig({ apiToken: token }));
    const res = await request(app)
      .get('/api/v1/unknown')
      .set('Authorization', `Bearer ${token}`);

    expect(res.status).toBe(404);
    expect(res.body).toEqual({ error: 'Not found' });
  });

  it('rate limits repeated failed authentication attempts (429)', async () => {
    const app = createApp(makeConfig({ authRateLimitMaxFailures: 2 }));

    const r1 = await request(app).get('/api/v1/tasks').set('Authorization', 'Bearer bad1');
    const r2 = await request(app).get('/api/v1/tasks').set('Authorization', 'Bearer bad2');
    const r3 = await request(app).get('/api/v1/tasks').set('Authorization', 'Bearer bad3');

    expect(r1.status).toBe(401);
    expect(r2.status).toBe(401);
    expect(r3.status).toBe(429);
  });
});
