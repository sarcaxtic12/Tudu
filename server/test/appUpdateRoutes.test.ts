import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import request from 'supertest';
import { afterEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import type { ServerConfig } from '../src/config.js';

const TEST_TOKEN = 'd'.repeat(64);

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
    releasesDir: '/nonexistent/releases',
    ...overrides,
  };
}

describe('In-app update routes (/api/v1/app/*)', () => {
  const tempDirs: string[] = [];

  function createTempDir(): string {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'tudu-releases-test-'));
    tempDirs.push(dir);
    return dir;
  }

  afterEach(() => {
    while (tempDirs.length > 0) {
      const dir = tempDirs.pop();
      if (dir) {
        fs.rmSync(dir, { recursive: true, force: true });
      }
    }
  });

  it('rejects unauthenticated requests with 401 on both endpoints', async () => {
    const releasesDir = createTempDir();
    const app = createApp(makeConfig({ releasesDir }));

    const metaRes = await request(app).get('/api/v1/app/latest-release');
    expect(metaRes.status).toBe(401);
    expect(metaRes.body).toEqual({ error: 'Unauthorized' });

    const apkRes = await request(app).get('/api/v1/app/latest-release/apk');
    expect(apkRes.status).toBe(401);
    expect(apkRes.body).toEqual({ error: 'Unauthorized' });
  });

  it('returns { available: false } when releasesDir has no metadata', async () => {
    const releasesDir = createTempDir();
    const app = createApp(makeConfig({ releasesDir }));

    const metaRes = await request(app)
      .get('/api/v1/app/latest-release')
      .set('Authorization', `Bearer ${TEST_TOKEN}`);
    expect(metaRes.status).toBe(200);
    expect(metaRes.body).toMatchObject({ available: false });
    expect(Array.isArray(metaRes.body.changelogs)).toBe(true);

    const apkRes = await request(app)
      .get('/api/v1/app/latest-release/apk')
      .set('Authorization', `Bearer ${TEST_TOKEN}`);
    expect(apkRes.status).toBe(404);
    expect(apkRes.body).toEqual({ error: 'RELEASE_APK_NOT_FOUND' });
  });

  it('returns release metadata and streams exact APK bytes with required headers', async () => {
    const releasesDir = createTempDir();
    const apkBytes = Buffer.from('PK\x03\x04dummy-tudu-apk-payload-0123456789', 'binary');
    const sha256 = crypto.createHash('sha256').update(apkBytes).digest('hex');

    fs.writeFileSync(path.join(releasesDir, 'Tudu-latest.apk'), apkBytes);
    fs.writeFileSync(
      path.join(releasesDir, 'latest-release.json'),
      JSON.stringify({
        version: '0.7.0',
        tag: 'v0.7.0',
        apkFilename: 'Tudu-latest.apk',
        sha256,
        sizeBytes: apkBytes.length,
        publishedAt: '2026-12-21T15:00:00Z',
        notes: 'In-app updates support.',
      }),
      'utf8',
    );

    const app = createApp(makeConfig({ releasesDir }));

    const metaRes = await request(app)
      .get('/api/v1/app/latest-release')
      .set('Authorization', `Bearer ${TEST_TOKEN}`);
    expect(metaRes.status).toBe(200);
    expect(metaRes.body).toMatchObject({
      available: true,
      version: '0.7.0',
      tag: 'v0.7.0',
      sha256,
      sizeBytes: apkBytes.length,
      publishedAt: '2026-12-21T15:00:00Z',
      notes: 'In-app updates support.',
    });
    expect(Array.isArray(metaRes.body.changelogs)).toBe(true);
    expect(metaRes.body.changelogs.length).toBeGreaterThan(3);
    // Ensures releases.json entries (e.g. 0.12.8) are surfaced instead of only stale CHANGELOG.md
    expect(metaRes.body.changelogs[0].version).toMatch(/^0\.\d+\.\d+$/);

    const apkRes = await request(app)
      .get('/api/v1/app/latest-release/apk')
      .set('Authorization', `Bearer ${TEST_TOKEN}`)
      .buffer(true)
      .parse((res, callback) => {
        const chunks: Buffer[] = [];
        res.on('data', (chunk: Buffer) => chunks.push(chunk));
        res.on('end', () => callback(null, Buffer.concat(chunks)));
      });

    expect(apkRes.status).toBe(200);
    expect(apkRes.headers['content-type']).toBe('application/vnd.android.package-archive');
    expect(apkRes.headers['content-length']).toBe(String(apkBytes.length));
    expect(apkRes.headers['content-disposition']).toBe('attachment; filename="Tudu-v0.7.0.apk"');
    expect(apkRes.headers['x-apk-sha256']).toBe(sha256);
    expect(apkRes.headers['cache-control']).toBe('no-store');
    expect(Buffer.compare(apkRes.body as Buffer, apkBytes)).toBe(0);
  });

  it('neutralizes and rejects path traversal attempts in apkFilename', async () => {
    const parentDir = createTempDir();
    const releasesDir = path.join(parentDir, 'releases');
    fs.mkdirSync(releasesDir);

    // Create a sensitive file outside releasesDir to verify it can never be served.
    fs.writeFileSync(path.join(parentDir, 'secret.txt'), 'top-secret-data', 'utf8');

    const traversalCandidates = ['../../etc/passwd', '../secret.txt', '..\\secret.txt'];
    const app = createApp(makeConfig({ releasesDir }));

    for (const candidate of traversalCandidates) {
      fs.writeFileSync(
        path.join(releasesDir, 'latest-release.json'),
        JSON.stringify({
          version: '0.7.0',
          tag: 'v0.7.0',
          apkFilename: candidate,
          sha256: 'e'.repeat(64),
          sizeBytes: 15,
          publishedAt: '2026-12-21T15:00:00Z',
          notes: 'Traversal attempt',
        }),
        'utf8',
      );

      const metaRes = await request(app)
        .get('/api/v1/app/latest-release')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(metaRes.status, `metadata for ${candidate}`).toBe(200);
      expect(metaRes.body, `metadata for ${candidate}`).toMatchObject({ available: false });

      const apkRes = await request(app)
        .get('/api/v1/app/latest-release/apk')
        .set('Authorization', `Bearer ${TEST_TOKEN}`);
      expect(apkRes.status, `apk for ${candidate}`).toBe(404);
      expect(apkRes.body, `apk for ${candidate}`).toEqual({ error: 'RELEASE_APK_NOT_FOUND' });
    }
  });
});
