import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import request from 'supertest';
import { afterEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import type { ServerConfig } from '../src/config.js';
import { HostHealthService } from '../src/services/hostHealthService.js';

const TEST_TOKEN = 'c'.repeat(64);

function makeConfig(overrides: Partial<ServerConfig> = {}): ServerConfig {
  return {
    nodeEnv: 'test',
    host: '127.0.0.1',
    port: 4200,
    apiToken: TEST_TOKEN,
    dbPath: ':memory:',
    backupDir: './data/backups',
    geminiApiKey: '',
    logicalDayCutoffHour: 4,
    retentionDays: 90,
    largePurchaseThresholdMinor: 15000,
    authRateLimitWindowMs: 60_000,
    authRateLimitMaxFailures: 10,
    hostHelperSocket: '/run/tudu-host/control.sock',
    allowedServices: ['tudu.service'],
    ...overrides,
  };
}

function createTempSocketPath(label: string): string {
  const unique = `${label}-${process.pid}-${Date.now()}-${Math.random().toString(16).slice(2, 8)}`;
  if (process.platform === 'win32') {
    return `\\\\.\\pipe\\tudu-route-test-${unique}`;
  }
  return path.join(os.tmpdir(), `tudu-route-test-${unique}.sock`);
}

describe('Admin server control routes (/api/v1/admin/server/*)', () => {
  const activeServers: net.Server[] = [];

  afterEach(async () => {
    while (activeServers.length > 0) {
      const server = activeServers.pop();
      if (server) {
        await new Promise<void>((resolve) => server.close(() => resolve()));
      }
    }
  });

  async function createAppWithMockHelper(): Promise<{
    app: ReturnType<typeof createApp>;
    commands: Array<Record<string, unknown>>;
  }> {
    const socketPath = createTempSocketPath('admin');
    const commands: Array<Record<string, unknown>> = [];

    const server = net.createServer({ allowHalfOpen: true }, (socket) => {
      const chunks: Buffer[] = [];
      let handled = false;
      const respond = (): void => {
        if (handled) return;
        handled = true;
        const parsed = JSON.parse(Buffer.concat(chunks).toString('utf8').trim()) as Record<
          string,
          unknown
        >;
        commands.push(parsed);

        if (parsed.action === 'get_state') {
          socket.end(
            `${JSON.stringify({
              ok: true,
              fanMode: 'auto',
              fanControlSupported: true,
              allowedServices: ['tudu.service'],
            })}\n`,
          );
          return;
        }
        if (parsed.action === 'fan') {
          socket.end(
            `${JSON.stringify({ ok: true, level: parsed.level, fanMode: parsed.level })}\n`,
          );
          return;
        }
        if (parsed.action === 'service_control') {
          socket.end(
            `${JSON.stringify({
              ok: true,
              unit: parsed.unit,
              action: parsed.serviceAction,
              scheduled: parsed.unit === 'tudu.service' && parsed.serviceAction === 'restart',
            })}\n`,
          );
          return;
        }
        socket.end(`${JSON.stringify({ ok: true, action: parsed.action, scheduled: true })}\n`);
      };
      socket.on('error', () => {});
      socket.on('data', (chunk) => {
        chunks.push(chunk);
        if (chunk.includes(0x0a)) respond();
      });
      socket.on('end', respond);
    });
    activeServers.push(server);
    await new Promise<void>((resolve) => server.listen(socketPath, () => resolve()));

    const hostHealthService = new HostHealthService({
      hostHelperSocket: socketPath,
      allowedServices: ['tudu.service'],
      platform: 'linux',
      socketPathExists: () => true,
    });

    const app = createApp(makeConfig({ hostHelperSocket: socketPath }), { hostHealthService });
    return { app, commands };
  }

  it('enforces Bearer token auth (401) across all /api/v1/admin/server/* endpoints', async () => {
    const app = createApp(makeConfig());

    const endpoints: Array<{ method: 'get' | 'post'; path: string }> = [
      { method: 'get', path: '/api/v1/admin/server/health' },
      { method: 'post', path: '/api/v1/admin/server/fan' },
      { method: 'post', path: '/api/v1/admin/server/service' },
      { method: 'post', path: '/api/v1/admin/server/restart-tudu' },
      { method: 'post', path: '/api/v1/admin/server/reboot' },
      { method: 'post', path: '/api/v1/admin/server/shutdown' },
    ];

    for (const ep of endpoints) {
      const res =
        ep.method === 'get' ? await request(app).get(ep.path) : await request(app).post(ep.path).send({});
      expect(res.status, `${ep.method.toUpperCase()} ${ep.path} should require auth`).toBe(401);
    }
  });

  it('returns server health report on GET /api/v1/admin/server/health', async () => {
    const { app } = await createAppWithMockHelper();
    const res = await request(app)
      .get('/api/v1/admin/server/health')
      .set('Authorization', `Bearer ${TEST_TOKEN}`);

    expect(res.status).toBe(200);
    expect(res.body.app).toBeDefined();
    expect(res.body.host).toBeDefined();
    expect(res.body.averages24h).toBeDefined();
    expect(res.body.capabilities).toEqual({
      hostControlAvailable: true,
      fanControlSupported: true,
      reason: null,
    });
    expect(res.body.currentFanMode).toBe('auto');
  });

  it('validates fan level and forwards valid levels to host helper', async () => {
    const { app, commands } = await createAppWithMockHelper();

    const invalid = await request(app)
      .post('/api/v1/admin/server/fan')
      .set('Authorization', `Bearer ${TEST_TOKEN}`)
      .send({ level: 'turbo' });
    expect(invalid.status).toBe(400);
    expect(invalid.body.error).toBe('INVALID_FAN_LEVEL');

    const valid = await request(app)
      .post('/api/v1/admin/server/fan')
      .set('Authorization', `Bearer ${TEST_TOKEN}`)
      .send({ level: 'medium' });
    expect(valid.status).toBe(200);
    expect(valid.body).toEqual({ ok: true, level: 'medium', fanMode: 'medium' });
    expect(commands).toContainEqual({ action: 'fan', level: 'medium' });
  });

  it('rejects invalid service actions (400) and protected units (403 PROTECTED_SERVICE_UNIT)', async () => {
    const { app, commands } = await createAppWithMockHelper();

    const badAction = await request(app)
      .post('/api/v1/admin/server/service')
      .set('Authorization', `Bearer ${TEST_TOKEN}`)
      .send({ unit: 'tudu.service', action: 'delete' });
    expect(badAction.status).toBe(400);
    expect(badAction.body.error).toBe('INVALID_SERVICE_ACTION');

    for (const protectedUnit of [
      'meridian.service',
      'meridian-host-helper.service',
      'tudu-host-helper.service',
      'sshd.service',
      'pihole-FTL.service',
      'tailscaled.service',
      'systemd-journald.service',
    ]) {
      const res = await request(app)
        .post('/api/v1/admin/server/service')
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({ unit: protectedUnit, action: 'restart' });
      expect(res.status, `${protectedUnit} should return 403`).toBe(403);
      expect(res.body.error).toBe('PROTECTED_SERVICE_UNIT');
    }

    // None of the rejected calls should have reached the helper socket.
    expect(commands).toHaveLength(0);

    const allowed = await request(app)
      .post('/api/v1/admin/server/service')
      .set('Authorization', `Bearer ${TEST_TOKEN}`)
      .send({ unit: 'tudu.service', action: 'restart' });
    expect(allowed.status).toBe(200);
    expect(allowed.body.ok).toBe(true);
    expect(commands).toContainEqual({
      action: 'service_control',
      unit: 'tudu.service',
      serviceAction: 'restart',
    });
  });

  it('requires exact confirmation strings for restart-tudu, reboot, and shutdown', async () => {
    const { app, commands } = await createAppWithMockHelper();

    const cases = [
      { path: '/api/v1/admin/server/restart-tudu', expected: 'RESTART', helperAction: 'restart_tudu' },
      { path: '/api/v1/admin/server/reboot', expected: 'REBOOT', helperAction: 'reboot' },
      { path: '/api/v1/admin/server/shutdown', expected: 'SHUTDOWN', helperAction: 'shutdown' },
    ];

    for (const c of cases) {
      const missing = await request(app)
        .post(c.path)
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({});
      expect(missing.status).toBe(400);
      expect(missing.body.error).toBe('CONFIRMATION_REQUIRED');

      const wrong = await request(app)
        .post(c.path)
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({ confirmation: c.expected.toLowerCase() });
      expect(wrong.status).toBe(400);
      expect(wrong.body.error).toBe('CONFIRMATION_REQUIRED');

      const ok = await request(app)
        .post(c.path)
        .set('Authorization', `Bearer ${TEST_TOKEN}`)
        .send({ confirmation: c.expected });
      expect(ok.status).toBe(200);
      expect(ok.body.ok).toBe(true);
      expect(commands).toContainEqual({ action: c.helperAction });
    }
  });
});
