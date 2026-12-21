import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import { afterEach, describe, expect, it } from 'vitest';
import {
  HostHealthService,
  HostHelperError,
  MAX_SAMPLES_24H,
  SAMPLE_MIN_INTERVAL_MS,
  isProtectedServiceUnit,
  normalizeServiceUnit,
} from './hostHealthService.js';

function createTempSocketPath(label: string): string {
  const unique = `${label}-${process.pid}-${Date.now()}-${Math.random().toString(16).slice(2, 8)}`;
  if (process.platform === 'win32') {
    return `\\\\.\\pipe\\tudu-test-${unique}`;
  }
  return path.join(os.tmpdir(), `tudu-test-${unique}.sock`);
}

describe('HostHealthService unit tests', () => {
  const activeServers: net.Server[] = [];
  const activeSockets: net.Socket[] = [];

  afterEach(async () => {
    while (activeSockets.length > 0) {
      activeSockets.pop()?.destroy();
    }
    while (activeServers.length > 0) {
      const server = activeServers.pop();
      if (server) {
        await new Promise<void>((resolve) => server.close(() => resolve()));
      }
    }
  });

  describe('denylist & unit normalization', () => {
    it('normalizes unit names by appending .service and rejecting unsafe names', () => {
      expect(normalizeServiceUnit('tudu')).toBe('tudu.service');
      expect(normalizeServiceUnit(' tudu.service ')).toBe('tudu.service');
      expect(normalizeServiceUnit('sshd@1')).toBe('sshd@1.service');
      expect(normalizeServiceUnit('')).toBeNull();
      expect(normalizeServiceUnit('   ')).toBeNull();
      expect(normalizeServiceUnit('../etc/passwd')).toBeNull();
      expect(normalizeServiceUnit('-flag')).toBeNull();
      expect(normalizeServiceUnit('foo;rm -rf /')).toBeNull();
    });

    it('protects all critical services regardless of suffix, casing, or @instance', () => {
      const protectedUnits = [
        'tudu-host-helper',
        'tudu-host-helper.service',
        'meridian-host-helper.service',
        'meridian',
        'meridian.service',
        'MERIDIAN.service',
        'sshd',
        'sshd.service',
        'sshd@192.168.1.5.service',
        'ssh.service',
        'pihole-FTL',
        'pihole-FTL.service',
        'pihole-ftl.service',
        'tailscaled.service',
        'NetworkManager.service',
        'networking.service',
        'docker.service',
        'smbd.service',
        'systemd-journald.service',
        'systemd-resolved',
        'SYSTEMD-logind.service',
        'systemd-fsck@dev-sda1.service',
      ];

      for (const unit of protectedUnits) {
        expect(isProtectedServiceUnit(unit), `expected ${unit} to be protected`).toBe(true);
      }
    });

    it('allows non-protected units like tudu.service', () => {
      expect(isProtectedServiceUnit('tudu')).toBe(false);
      expect(isProtectedServiceUnit('tudu.service')).toBe(false);
      expect(isProtectedServiceUnit('my-custom-worker.service')).toBe(false);
    });

    it('intersects allowedServices against the hard denylist', () => {
      const service = new HostHealthService({
        hostHelperSocket: '/run/tudu-host/control.sock',
        allowedServices: ['tudu.service', 'meridian.service', 'sshd.service', 'systemd-journald.service'],
      });

      expect(service.isServiceAllowed('tudu.service')).toBe(true);
      expect(service.isServiceAllowed('tudu')).toBe(true);
      expect(service.isServiceAllowed('meridian.service')).toBe(false);
      expect(service.isServiceAllowed('sshd.service')).toBe(false);
      expect(service.isServiceAllowed('systemd-journald.service')).toBe(false);
    });
  });

  describe('24h ring buffer averaging', () => {
    it('returns null averages when no samples have been recorded', () => {
      const service = new HostHealthService({
        hostHelperSocket: '/run/tudu-host/control.sock',
        allowedServices: ['tudu.service'],
      });

      expect(service.getAverages24h()).toEqual({
        sampleCount: 0,
        windowHours: 24,
        avgCpuUsagePercent: null,
        avgMemoryUsedPercent: null,
        avgCpuTempC: null,
        avgFanRpm: null,
        maxCpuTempC: null,
        minCpuTempC: null,
      });
    });

    it('computes accurate averages, min/max temps, and caps at MAX_SAMPLES_24H', () => {
      let fakeNow = 1_700_000_000_000;
      const service = new HostHealthService({
        hostHelperSocket: '/run/tudu-host/control.sock',
        allowedServices: ['tudu.service'],
        now: () => fakeNow,
      });

      service.recordSample({ cpuUsagePercent: 10, memoryUsedPercent: 40, cpuTempC: 45, fanRpm: 1200 });
      fakeNow += 60_000;
      service.recordSample({ cpuUsagePercent: 20, memoryUsedPercent: 50, cpuTempC: 55, fanRpm: 1800 });
      fakeNow += 60_000;
      service.recordSample({ cpuUsagePercent: 30, memoryUsedPercent: 60, cpuTempC: null, fanRpm: null });

      expect(service.getAverages24h()).toEqual({
        sampleCount: 3,
        windowHours: 24,
        avgCpuUsagePercent: 20,
        avgMemoryUsedPercent: 50,
        avgCpuTempC: 50,
        avgFanRpm: 1500,
        maxCpuTempC: 55,
        minCpuTempC: 45,
      });

      // Push beyond MAX_SAMPLES_24H to verify ring buffer cap.
      for (let i = 0; i < MAX_SAMPLES_24H + 15; i += 1) {
        fakeNow += 1000;
        service.recordSample({
          cpuUsagePercent: 50,
          memoryUsedPercent: 70,
          cpuTempC: 60,
          fanRpm: 2000,
        });
      }

      const capped = service.getAverages24h();
      expect(capped.sampleCount).toBe(MAX_SAMPLES_24H);
      expect(capped.avgCpuUsagePercent).toBe(50);
      expect(capped.avgCpuTempC).toBe(60);
      expect(capped.avgFanRpm).toBe(2000);
    });

    it('evicts samples older than 24 hours', () => {
      let fakeNow = 1_700_000_000_000;
      const service = new HostHealthService({
        hostHelperSocket: '/run/tudu-host/control.sock',
        allowedServices: ['tudu.service'],
        now: () => fakeNow,
      });

      service.recordSample({ cpuUsagePercent: 90, memoryUsedPercent: 90, cpuTempC: 85, fanRpm: 4000 });
      fakeNow += 24 * 60 * 60 * 1000 + 1000;
      service.recordSample({ cpuUsagePercent: 10, memoryUsedPercent: 30, cpuTempC: 40, fanRpm: 1000 });

      const avg = service.getAverages24h();
      expect(avg.sampleCount).toBe(1);
      expect(avg.avgCpuUsagePercent).toBe(10);
      expect(avg.avgCpuTempC).toBe(40);
    });

    it('throttles rapid 1s polls via recordSampleIfDue so 24h averages stay intact', () => {
      let fakeNow = 1_700_000_000_000;
      const service = new HostHealthService({
        hostHelperSocket: '/run/tudu-host/control.sock',
        allowedServices: ['tudu.service'],
        now: () => fakeNow,
      });

      expect(service.recordSampleIfDue({ cpuUsagePercent: 20, memoryUsedPercent: 40, cpuTempC: 50, fanRpm: 1500 })).toBe(true);
      // Rapid 1s polls within the 5-minute window must not append duplicate samples.
      for (let i = 0; i < 60; i += 1) {
        fakeNow += 1000;
        expect(service.recordSampleIfDue({ cpuUsagePercent: 99, memoryUsedPercent: 99, cpuTempC: 90, fanRpm: 4000 })).toBe(false);
      }
      expect(service.getAverages24h().sampleCount).toBe(1);
      expect(service.getAverages24h().avgCpuUsagePercent).toBe(20);

      // Once SAMPLE_MIN_INTERVAL_MS elapses, the next sample is recorded.
      fakeNow += SAMPLE_MIN_INTERVAL_MS;
      expect(service.recordSampleIfDue({ cpuUsagePercent: 40, memoryUsedPercent: 60, cpuTempC: 60, fanRpm: 2500 })).toBe(true);
      expect(service.getAverages24h().sampleCount).toBe(2);
      expect(service.getAverages24h().avgCpuUsagePercent).toBe(30);
    });
  });

  describe('capabilities fallback', () => {
    it('reports unavailable on non-Linux platforms', async () => {
      const service = new HostHealthService({
        hostHelperSocket: '/run/tudu-host/control.sock',
        allowedServices: ['tudu.service'],
        platform: 'win32',
      });

      const caps = await service.checkCapabilities();
      expect(caps.hostControlAvailable).toBe(false);
      expect(caps.fanControlSupported).toBe(false);
      expect(caps.reason).toContain('only supported on Linux');
    });

    it('reports unavailable on Linux when socket path does not exist', async () => {
      const service = new HostHealthService({
        hostHelperSocket: '/run/tudu-host/does-not-exist.sock',
        allowedServices: ['tudu.service'],
        platform: 'linux',
        socketPathExists: () => false,
      });

      const caps = await service.checkCapabilities();
      expect(caps.hostControlAvailable).toBe(false);
      expect(caps.fanControlSupported).toBe(false);
      expect(caps.reason).toContain('not found');
    });
  });

  describe('Unix/IPC socket client protocol', () => {
    it('sends JSON request and parses helper response over half-open IPC socket', async () => {
      const socketPath = createTempSocketPath('ok');
      const received: unknown[] = [];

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
          received.push(parsed);
          if (parsed.action === 'get_state') {
            socket.end(
              `${JSON.stringify({
                ok: true,
                fanMode: 'medium',
                fanControlSupported: true,
                allowedServices: ['tudu.service'],
              })}\n`,
            );
          } else {
            socket.end(`${JSON.stringify({ ok: true, level: parsed.level, fanMode: parsed.level })}\n`);
          }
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

      const service = new HostHealthService({
        hostHelperSocket: socketPath,
        allowedServices: ['tudu.service'],
        platform: 'linux',
        socketPathExists: () => true,
      });

      const caps = await service.checkCapabilities();
      expect(caps).toEqual({
        hostControlAvailable: true,
        fanControlSupported: true,
        reason: null,
      });
      expect(service.getCurrentFanMode()).toBe('medium');

      const fanRes = await service.setFanLevel('high');
      expect(fanRes.ok).toBe(true);
      expect(service.getCurrentFanMode()).toBe('high');
      expect(received).toEqual([
        { action: 'get_state' },
        { action: 'fan', level: 'high' },
      ]);
    });

    it('throws HELPER_TIMEOUT when helper does not respond before socketTimeoutMs', async () => {
      const socketPath = createTempSocketPath('timeout');
      const server = net.createServer({ allowHalfOpen: true }, (socket) => {
        activeSockets.push(socket);
        socket.on('error', () => {});
        // Intentionally hang without responding.
      });
      activeServers.push(server);

      await new Promise<void>((resolve) => server.listen(socketPath, () => resolve()));

      const service = new HostHealthService({
        hostHelperSocket: socketPath,
        allowedServices: ['tudu.service'],
        platform: 'linux',
        socketTimeoutMs: 120,
      });

      await expect(service.sendHelperCommand({ action: 'get_state' })).rejects.toMatchObject({
        name: 'HostHelperError',
        code: 'HELPER_TIMEOUT',
        statusCode: 504,
      });
    });

    it('throws HELPER_UNAVAILABLE when socket does not exist', async () => {
      const service = new HostHealthService({
        hostHelperSocket: createTempSocketPath('missing'),
        allowedServices: ['tudu.service'],
        platform: 'linux',
      });

      await expect(service.sendHelperCommand({ action: 'get_state' })).rejects.toBeInstanceOf(
        HostHelperError,
      );
      await expect(service.sendHelperCommand({ action: 'get_state' })).rejects.toMatchObject({
        code: 'HELPER_UNAVAILABLE',
        statusCode: 503,
      });
    });

    it('produces a full health report structure on non-Linux hosts', async () => {
      const service = new HostHealthService({
        hostHelperSocket: '/run/tudu-host/control.sock',
        allowedServices: ['tudu.service'],
        platform: 'win32',
      });

      const report = await service.getHealthReport({
        version: '0.4.0',
        uptimeSec: 123,
        nodeVersion: process.version,
      });

      expect(report.app).toEqual({
        version: '0.4.0',
        uptimeSec: 123,
        nodeVersion: process.version,
      });
      expect(report.host.cpuCores).toBeGreaterThan(0);
      expect(report.averages24h.sampleCount).toBe(1);
      expect(report.services).toEqual([]);
      expect(report.runningServicesCount).toBe(0);
      expect(report.topProcesses).toEqual([]);
      expect(report.capabilities.hostControlAvailable).toBe(false);
      expect(report.currentFanMode).toBe('auto');
      expect(typeof report.checkedAt).toBe('string');
    });
  });
});
