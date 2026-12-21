import { execFile } from 'node:child_process';
import fs from 'node:fs';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import { promisify } from 'node:util';

const execFileAsync = promisify(execFile);

export const MAX_SAMPLES_24H = 288;
export const SAMPLE_MIN_INTERVAL_MS = 5 * 60 * 1000;
export const HELPER_CLIENT_TIMEOUT_MS = 8000;

export const VALID_FAN_LEVELS = ['auto', 'off', 'low', 'medium', 'high'] as const;
export type FanLevel = (typeof VALID_FAN_LEVELS)[number];

export const VALID_SERVICE_ACTIONS = ['restart', 'stop', 'kill'] as const;
export type ServiceAction = (typeof VALID_SERVICE_ACTIONS)[number];

const SERVICE_UNIT_PATTERN = /^[A-Za-z0-9][A-Za-z0-9@._:-]{0,127}$/;

/**
 * Hard critical-service denylist (lowercased base unit names).
 * These units can NEVER be stopped, killed, or restarted via Tudu.
 */
export const PROTECTED_SERVICE_UNITS: ReadonlySet<string> = new Set([
  'tudu-host-helper.service',
  'meridian-host-helper.service',
  'meridian.service',
  'sshd.service',
  'ssh.service',
  'pihole-ftl.service',
  'tailscaled.service',
  'networkmanager.service',
  'networking.service',
  'docker.service',
  'smbd.service',
]);

export const SERVICE_FRIENDLY_LABELS: Readonly<Record<string, string>> = {
  'tudu.service': 'Tudu Server',
  'tudu-host-helper.service': 'Tudu Host Helper',
  'pihole-FTL.service': 'Pi-hole DNS',
  'tailscaled.service': 'Tailscale VPN',
  'meridian.service': 'Meridian',
  'sshd.service': 'OpenSSH Server',
  'ssh.service': 'OpenSSH Server',
};

export interface HardwareSnapshot {
  readonly hostname: string;
  readonly platform: string;
  readonly arch: string;
  readonly uptimeSec: number;
  readonly cpuCores: number;
  readonly cpuLoad1m: number;
  readonly cpuLoad5m: number;
  readonly cpuLoad15m: number;
  readonly cpuUsagePercent: number;
  readonly memoryTotalBytes: number;
  readonly memoryUsedBytes: number;
  readonly memoryFreeBytes: number;
  readonly memoryUsedPercent: number;
  readonly diskRootTotalBytes: number | null;
  readonly diskRootUsedBytes: number | null;
  readonly diskRootFreeBytes: number | null;
  readonly diskRootUsedPercent: number | null;
  readonly cpuTempC: number | null;
  readonly fanRpm: number | null;
  readonly gpuName: string | null;
  readonly gpuTempC: number | null;
  readonly gpuUtilPercent: number | null;
  readonly vramUsedBytes: number | null;
  readonly vramTotalBytes: number | null;
  readonly batteryPercent: number | null;
  readonly batteryStatus: string | null;
  readonly acOnline: boolean | null;
  readonly capturedAt: string;
}

export interface Averages24h {
  readonly sampleCount: number;
  readonly windowHours: number;
  readonly avgCpuUsagePercent: number | null;
  readonly avgMemoryUsedPercent: number | null;
  readonly avgCpuTempC: number | null;
  readonly avgFanRpm: number | null;
  readonly maxCpuTempC: number | null;
  readonly minCpuTempC: number | null;
}

export interface ServiceInfo {
  readonly unit: string;
  readonly friendlyLabel: string;
  readonly loadState: string;
  readonly activeState: string;
  readonly subState: string;
  readonly description: string;
  readonly protected: boolean;
  readonly controllable: boolean;
}

export interface ProcessInfo {
  readonly pid: number;
  readonly command: string;
  readonly cpuPercent: number;
  readonly memPercent: number;
  readonly rssBytes: number;
}

export interface HostCapabilities {
  readonly hostControlAvailable: boolean;
  readonly fanControlSupported: boolean;
  readonly reason: string | null;
}

export interface AppMeta {
  readonly version: string;
  readonly uptimeSec: number;
  readonly nodeVersion: string;
}

export interface HostHealthReport {
  readonly app: AppMeta;
  readonly host: HardwareSnapshot;
  readonly averages24h: Averages24h;
  readonly services: readonly ServiceInfo[];
  readonly runningServicesCount: number;
  readonly topProcesses: readonly ProcessInfo[];
  readonly capabilities: HostCapabilities;
  readonly currentFanMode: string;
  readonly checkedAt: string;
}

export interface HelperResponse {
  readonly ok: boolean;
  readonly error?: string;
  readonly message?: string;
  readonly fanMode?: string;
  readonly fanControlSupported?: boolean;
  readonly allowedServices?: readonly string[];
  readonly level?: string;
  readonly unit?: string;
  readonly action?: string;
  readonly scheduled?: boolean;
  readonly delayMs?: number;
}

export class HostHelperError extends Error {
  readonly code: string;
  readonly statusCode: number;

  constructor(code: string, message: string, statusCode: number) {
    super(message);
    this.name = 'HostHelperError';
    this.code = code;
    this.statusCode = statusCode;
  }
}

export interface HostHealthServiceOptions {
  readonly hostHelperSocket: string;
  readonly allowedServices: readonly string[];
  readonly platform?: NodeJS.Platform;
  readonly socketTimeoutMs?: number;
  readonly now?: () => number;
  readonly socketPathExists?: (socketPath: string) => boolean;
}

interface TelemetrySample {
  readonly capturedAtMs: number;
  readonly cpuUsagePercent: number;
  readonly memoryUsedPercent: number;
  readonly cpuTempC: number | null;
  readonly fanRpm: number | null;
}

export function normalizeServiceUnit(raw: string): string | null {
  const trimmed = raw.trim();
  if (trimmed.length === 0 || trimmed.includes('..') || !SERVICE_UNIT_PATTERN.test(trimmed)) {
    return null;
  }
  return trimmed.endsWith('.service') ? trimmed : `${trimmed}.service`;
}

export function isProtectedServiceUnit(unit: string): boolean {
  const normalized = normalizeServiceUnit(unit);
  if (!normalized) {
    return true;
  }
  const lower = normalized.toLowerCase();
  const base = lower.replace(/@.+\.service$/, '.service');
  if (base.startsWith('systemd-')) {
    return true;
  }
  return PROTECTED_SERVICE_UNITS.has(base);
}

export function isValidFanLevel(value: unknown): value is FanLevel {
  return typeof value === 'string' && (VALID_FAN_LEVELS as readonly string[]).includes(value);
}

export function isValidServiceAction(value: unknown): value is ServiceAction {
  return typeof value === 'string' && (VALID_SERVICE_ACTIONS as readonly string[]).includes(value);
}

function round1(value: number): number {
  return Math.round(value * 10) / 10;
}

function readTrimmedFile(filePath: string): string | null {
  try {
    return fs.readFileSync(filePath, 'utf8').trim();
  } catch {
    return null;
  }
}

function readLinuxCpuTempC(): number | null {
  // Prefer x86_pkg_temp / coretemp / k10temp thermal zones or hwmon entries.
  try {
    const thermalRoot = '/sys/class/thermal';
    if (fs.existsSync(thermalRoot)) {
      const zones = fs.readdirSync(thermalRoot).filter((d) => d.startsWith('thermal_zone'));
      let fallbackTemp: number | null = null;
      for (const zone of zones) {
        const type = readTrimmedFile(path.join(thermalRoot, zone, 'type')) ?? '';
        const rawTemp = readTrimmedFile(path.join(thermalRoot, zone, 'temp'));
        if (!rawTemp) continue;
        const milliC = Number.parseInt(rawTemp, 10);
        if (!Number.isFinite(milliC) || milliC <= 0) continue;
        const tempC = round1(milliC / 1000);
        if (/x86_pkg_temp|coretemp|k10temp|cpu/i.test(type)) {
          return tempC;
        }
        if (fallbackTemp === null) {
          fallbackTemp = tempC;
        }
      }
      if (fallbackTemp !== null) {
        return fallbackTemp;
      }
    }
  } catch {
    // ignore sensor read failure
  }

  try {
    const hwmonRoot = '/sys/class/hwmon';
    if (fs.existsSync(hwmonRoot)) {
      for (const entry of fs.readdirSync(hwmonRoot)) {
        const dir = path.join(hwmonRoot, entry);
        const name = readTrimmedFile(path.join(dir, 'name')) ?? '';
        if (!/coretemp|k10temp|dell_smm|zenpower|acpitz/i.test(name)) continue;
        const rawTemp = readTrimmedFile(path.join(dir, 'temp1_input'));
        if (!rawTemp) continue;
        const milliC = Number.parseInt(rawTemp, 10);
        if (Number.isFinite(milliC) && milliC > 0) {
          return round1(milliC / 1000);
        }
      }
    }
  } catch {
    // ignore sensor read failure
  }

  return null;
}

function readLinuxFanRpm(): number | null {
  try {
    const hwmonRoot = '/sys/class/hwmon';
    if (!fs.existsSync(hwmonRoot)) return null;
    for (const entry of fs.readdirSync(hwmonRoot)) {
      const dir = path.join(hwmonRoot, entry);
      const files = fs.readdirSync(dir).filter((f) => /^fan\d+_input$/.test(f));
      for (const file of files) {
        const raw = readTrimmedFile(path.join(dir, file));
        if (!raw) continue;
        const rpm = Number.parseInt(raw, 10);
        if (Number.isFinite(rpm) && rpm >= 0) {
          return rpm;
        }
      }
    }
  } catch {
    // ignore
  }
  return null;
}

function readLinuxPowerSupply(): {
  batteryPercent: number | null;
  batteryStatus: string | null;
  acOnline: boolean | null;
} {
  let batteryPercent: number | null = null;
  let batteryStatus: string | null = null;
  let acOnline: boolean | null = null;

  try {
    const root = '/sys/class/power_supply';
    if (!fs.existsSync(root)) {
      return { batteryPercent, batteryStatus, acOnline };
    }
    for (const entry of fs.readdirSync(root)) {
      const dir = path.join(root, entry);
      if (entry.startsWith('BAT') && batteryPercent === null) {
        const capRaw = readTrimmedFile(path.join(dir, 'capacity'));
        const statusRaw = readTrimmedFile(path.join(dir, 'status'));
        if (capRaw !== null) {
          const parsed = Number.parseInt(capRaw, 10);
          if (Number.isFinite(parsed)) {
            batteryPercent = parsed;
          }
        }
        if (statusRaw) {
          batteryStatus = statusRaw;
        }
      } else if (/^(AC|ACAD|ADP)/i.test(entry) && acOnline === null) {
        const onlineRaw = readTrimmedFile(path.join(dir, 'online'));
        if (onlineRaw === '1') acOnline = true;
        else if (onlineRaw === '0') acOnline = false;
      }
    }
  } catch {
    // ignore
  }

  return { batteryPercent, batteryStatus, acOnline };
}

function readLinuxDiskRoot(): {
  totalBytes: number | null;
  usedBytes: number | null;
  freeBytes: number | null;
  usedPercent: number | null;
} {
  try {
    const stat = fs.statfsSync('/');
    const totalBytes = stat.bsize * stat.blocks;
    const freeBytes = stat.bsize * stat.bavail;
    const usedBytes = Math.max(0, totalBytes - stat.bsize * stat.bfree);
    const usedPercent = totalBytes > 0 ? round1((usedBytes / totalBytes) * 100) : 0;
    return { totalBytes, usedBytes, freeBytes, usedPercent };
  } catch {
    return { totalBytes: null, usedBytes: null, freeBytes: null, usedPercent: null };
  }
}

function readLinuxMemory(): { totalBytes: number; usedBytes: number; freeBytes: number } {
  const totalBytes = os.totalmem();
  const meminfo = readTrimmedFile('/proc/meminfo');
  if (meminfo) {
    const availMatch = /^MemAvailable:\s+(\d+)\s+kB$/m.exec(meminfo);
    if (availMatch?.[1]) {
      const availableBytes = Number.parseInt(availMatch[1], 10) * 1024;
      const usedBytes = Math.max(0, totalBytes - availableBytes);
      return { totalBytes, usedBytes, freeBytes: availableBytes };
    }
  }
  const freeBytes = os.freemem();
  return { totalBytes, usedBytes: Math.max(0, totalBytes - freeBytes), freeBytes };
}

async function readLinuxGpuInfo(): Promise<{
  gpuName: string | null;
  gpuTempC: number | null;
  gpuUtilPercent: number | null;
  vramUsedBytes: number | null;
  vramTotalBytes: number | null;
}> {
  try {
    const { stdout } = await execFileAsync(
      'nvidia-smi',
      [
        '--query-gpu=name,temperature.gpu,utilization.gpu,memory.used,memory.total',
        '--format=csv,noheader,nounits',
      ],
      { timeout: 2500 },
    );
    const firstLine = stdout.trim().split(/\r?\n/)[0];
    if (firstLine) {
      const parts = firstLine.split(',').map((p) => p.trim());
      if (parts.length >= 5) {
        const temp = Number.parseFloat(parts[1] ?? '');
        const util = Number.parseFloat(parts[2] ?? '');
        const memUsedMiB = Number.parseFloat(parts[3] ?? '');
        const memTotalMiB = Number.parseFloat(parts[4] ?? '');
        return {
          gpuName: parts[0] || null,
          gpuTempC: Number.isFinite(temp) ? round1(temp) : null,
          gpuUtilPercent: Number.isFinite(util) ? round1(util) : null,
          vramUsedBytes: Number.isFinite(memUsedMiB) ? Math.round(memUsedMiB * 1024 * 1024) : null,
          vramTotalBytes: Number.isFinite(memTotalMiB)
            ? Math.round(memTotalMiB * 1024 * 1024)
            : null,
        };
      }
    }
  } catch {
    // nvidia-smi not installed or no NVIDIA GPU
  }
  return {
    gpuName: null,
    gpuTempC: null,
    gpuUtilPercent: null,
    vramUsedBytes: null,
    vramTotalBytes: null,
  };
}

export class HostHealthService {
  private readonly hostHelperSocket: string;
  private readonly allowedServices: ReadonlySet<string>;
  private readonly platform: NodeJS.Platform;
  private readonly socketTimeoutMs: number;
  private readonly now: () => number;
  private readonly socketPathExists: (socketPath: string) => boolean;
  private readonly samples24h: TelemetrySample[] = [];
  private currentFanMode = 'auto';

  constructor(options: HostHealthServiceOptions) {
    this.hostHelperSocket = options.hostHelperSocket;
    this.platform = options.platform ?? process.platform;
    this.socketTimeoutMs = options.socketTimeoutMs ?? HELPER_CLIENT_TIMEOUT_MS;
    this.now = options.now ?? (() => Date.now());
    this.socketPathExists = options.socketPathExists ?? ((p) => fs.existsSync(p));

    const allowed = new Set<string>();
    for (const raw of options.allowedServices) {
      const normalized = normalizeServiceUnit(raw);
      if (normalized && !isProtectedServiceUnit(normalized)) {
        allowed.add(normalized);
      }
    }
    this.allowedServices = allowed;
  }

  isServiceAllowed(unit: string): boolean {
    const normalized = normalizeServiceUnit(unit);
    if (!normalized || isProtectedServiceUnit(normalized)) {
      return false;
    }
    return this.allowedServices.has(normalized);
  }

  getCurrentFanMode(): string {
    return this.currentFanMode;
  }

  recordSample(snapshot: Pick<HardwareSnapshot, 'cpuUsagePercent' | 'memoryUsedPercent' | 'cpuTempC' | 'fanRpm'>): void {
    const nowMs = this.now();
    this.samples24h.push({
      capturedAtMs: nowMs,
      cpuUsagePercent: snapshot.cpuUsagePercent,
      memoryUsedPercent: snapshot.memoryUsedPercent,
      cpuTempC: snapshot.cpuTempC,
      fanRpm: snapshot.fanRpm,
    });

    // Drop samples older than 24h and cap ring buffer to MAX_SAMPLES_24H.
    const cutoffMs = nowMs - 24 * 60 * 60 * 1000;
    while (this.samples24h.length > 0 && (this.samples24h[0]?.capturedAtMs ?? 0) < cutoffMs) {
      this.samples24h.shift();
    }
    while (this.samples24h.length > MAX_SAMPLES_24H) {
      this.samples24h.shift();
    }
  }

  recordSampleIfDue(
    snapshot: Pick<HardwareSnapshot, 'cpuUsagePercent' | 'memoryUsedPercent' | 'cpuTempC' | 'fanRpm'>,
    minIntervalMs: number = SAMPLE_MIN_INTERVAL_MS,
  ): boolean {
    const lastCapturedAtMs = this.samples24h[this.samples24h.length - 1]?.capturedAtMs;
    if (lastCapturedAtMs !== undefined && this.now() - lastCapturedAtMs < minIntervalMs) {
      return false;
    }
    this.recordSample(snapshot);
    return true;
  }

  getAverages24h(): Averages24h {
    const count = this.samples24h.length;
    if (count === 0) {
      return {
        sampleCount: 0,
        windowHours: 24,
        avgCpuUsagePercent: null,
        avgMemoryUsedPercent: null,
        avgCpuTempC: null,
        avgFanRpm: null,
        maxCpuTempC: null,
        minCpuTempC: null,
      };
    }

    let cpuSum = 0;
    let memSum = 0;
    let tempSum = 0;
    let tempCount = 0;
    let maxTemp: number | null = null;
    let minTemp: number | null = null;
    let fanSum = 0;
    let fanCount = 0;

    for (const sample of this.samples24h) {
      cpuSum += sample.cpuUsagePercent;
      memSum += sample.memoryUsedPercent;
      if (sample.cpuTempC !== null) {
        tempSum += sample.cpuTempC;
        tempCount += 1;
        maxTemp = maxTemp === null ? sample.cpuTempC : Math.max(maxTemp, sample.cpuTempC);
        minTemp = minTemp === null ? sample.cpuTempC : Math.min(minTemp, sample.cpuTempC);
      }
      if (sample.fanRpm !== null) {
        fanSum += sample.fanRpm;
        fanCount += 1;
      }
    }

    return {
      sampleCount: count,
      windowHours: 24,
      avgCpuUsagePercent: round1(cpuSum / count),
      avgMemoryUsedPercent: round1(memSum / count),
      avgCpuTempC: tempCount > 0 ? round1(tempSum / tempCount) : null,
      avgFanRpm: fanCount > 0 ? Math.round(fanSum / fanCount) : null,
      maxCpuTempC: maxTemp,
      minCpuTempC: minTemp,
    };
  }

  async collectHardwareSnapshot(): Promise<HardwareSnapshot> {
    const isLinux = this.platform === 'linux';
    const cpus = os.cpus();
    const cpuCores = Math.max(1, cpus.length);
    const load = os.loadavg();
    const cpuLoad1m = round1(load[0] ?? 0);
    const cpuLoad5m = round1(load[1] ?? 0);
    const cpuLoad15m = round1(load[2] ?? 0);
    const cpuUsagePercent = round1(Math.min(100, Math.max(0, (cpuLoad1m / cpuCores) * 100)));

    const mem = isLinux
      ? readLinuxMemory()
      : {
          totalBytes: os.totalmem(),
          freeBytes: os.freemem(),
          usedBytes: Math.max(0, os.totalmem() - os.freemem()),
        };
    const memoryUsedPercent =
      mem.totalBytes > 0 ? round1((mem.usedBytes / mem.totalBytes) * 100) : 0;

    const disk = isLinux
      ? readLinuxDiskRoot()
      : { totalBytes: null, usedBytes: null, freeBytes: null, usedPercent: null };
    const cpuTempC = isLinux ? readLinuxCpuTempC() : null;
    const fanRpm = isLinux ? readLinuxFanRpm() : null;
    const power = isLinux
      ? readLinuxPowerSupply()
      : { batteryPercent: null, batteryStatus: null, acOnline: null };
    const gpu = isLinux
      ? await readLinuxGpuInfo()
      : {
          gpuName: null,
          gpuTempC: null,
          gpuUtilPercent: null,
          vramUsedBytes: null,
          vramTotalBytes: null,
        };

    return {
      hostname: os.hostname(),
      platform: this.platform,
      arch: os.arch(),
      uptimeSec: Math.floor(os.uptime()),
      cpuCores,
      cpuLoad1m,
      cpuLoad5m,
      cpuLoad15m,
      cpuUsagePercent,
      memoryTotalBytes: mem.totalBytes,
      memoryUsedBytes: mem.usedBytes,
      memoryFreeBytes: mem.freeBytes,
      memoryUsedPercent,
      diskRootTotalBytes: disk.totalBytes,
      diskRootUsedBytes: disk.usedBytes,
      diskRootFreeBytes: disk.freeBytes,
      diskRootUsedPercent: disk.usedPercent,
      cpuTempC,
      fanRpm,
      gpuName: gpu.gpuName,
      gpuTempC: gpu.gpuTempC,
      gpuUtilPercent: gpu.gpuUtilPercent,
      vramUsedBytes: gpu.vramUsedBytes,
      vramTotalBytes: gpu.vramTotalBytes,
      batteryPercent: power.batteryPercent,
      batteryStatus: power.batteryStatus,
      acOnline: power.acOnline,
      capturedAt: new Date(this.now()).toISOString(),
    };
  }

  async collectServices(): Promise<ServiceInfo[]> {
    if (this.platform !== 'linux') {
      return [];
    }
    try {
      const { stdout } = await execFileAsync(
        'systemctl',
        ['list-units', '--type=service', '--all', '--no-pager', '--no-legend', '--plain'],
        { timeout: 4000, maxBuffer: 1024 * 1024 },
      );

      const services: ServiceInfo[] = [];
      for (const rawLine of stdout.split(/\r?\n/)) {
        const line = rawLine.trim();
        if (!line) continue;
        const match = /^(\S+)\s+(\S+)\s+(\S+)\s+(\S+)\s*(.*)$/.exec(line);
        if (!match) continue;
        const unit = match[1] ?? '';
        const loadState = match[2] ?? '';
        const activeState = match[3] ?? '';
        const subState = match[4] ?? '';
        const description = (match[5] ?? '').trim();
        const isProtected = isProtectedServiceUnit(unit);
        services.push({
          unit,
          friendlyLabel: SERVICE_FRIENDLY_LABELS[unit] ?? unit.replace(/\.service$/, ''),
          loadState,
          activeState,
          subState,
          description,
          protected: isProtected,
          controllable: !isProtected && this.allowedServices.has(unit),
        });
      }

      // Sort known friendly services first, then active services alphabetically.
      services.sort((a, b) => {
        const aKnown = Object.prototype.hasOwnProperty.call(SERVICE_FRIENDLY_LABELS, a.unit) ? 0 : 1;
        const bKnown = Object.prototype.hasOwnProperty.call(SERVICE_FRIENDLY_LABELS, b.unit) ? 0 : 1;
        if (aKnown !== bKnown) return aKnown - bKnown;
        const aActive = a.activeState === 'active' ? 0 : 1;
        const bActive = b.activeState === 'active' ? 0 : 1;
        if (aActive !== bActive) return aActive - bActive;
        return a.unit.localeCompare(b.unit);
      });

      return services;
    } catch {
      return [];
    }
  }

  async collectTopProcesses(limit = 15): Promise<ProcessInfo[]> {
    if (this.platform !== 'linux') {
      return [];
    }
    const cappedLimit = Math.max(1, Math.min(50, Math.floor(limit)));
    try {
      const { stdout } = await execFileAsync(
        'ps',
        ['-eo', 'pid,comm,%cpu,%mem,rss', '--no-headers', '--sort=-%cpu'],
        { timeout: 3000, maxBuffer: 512 * 1024 },
      );
      const processes: ProcessInfo[] = [];
      for (const rawLine of stdout.split(/\r?\n/)) {
        if (processes.length >= cappedLimit) break;
        const line = rawLine.trim();
        if (!line) continue;
        const match = /^(\d+)\s+(\S+)\s+([\d.]+)\s+([\d.]+)\s+(\d+)$/.exec(line);
        if (!match) continue;
        processes.push({
          pid: Number.parseInt(match[1] ?? '0', 10),
          command: match[2] ?? '',
          cpuPercent: Number.parseFloat(match[3] ?? '0'),
          memPercent: Number.parseFloat(match[4] ?? '0'),
          rssBytes: Number.parseInt(match[5] ?? '0', 10) * 1024,
        });
      }
      return processes;
    } catch {
      return [];
    }
  }

  async sendHelperCommand(payload: Record<string, unknown>): Promise<HelperResponse> {
    return await new Promise<HelperResponse>((resolve, reject) => {
      const socket = net.createConnection({
        path: this.hostHelperSocket,
        allowHalfOpen: true,
      });

      let settled = false;
      const chunks: Buffer[] = [];

      const finishError = (err: HostHelperError): void => {
        if (settled) return;
        settled = true;
        socket.destroy();
        reject(err);
      };

      const finishOk = (response: HelperResponse): void => {
        if (settled) return;
        settled = true;
        socket.end();
        resolve(response);
      };

      socket.setTimeout(this.socketTimeoutMs);

      socket.on('timeout', () => {
        finishError(
          new HostHelperError(
            'HELPER_TIMEOUT',
            `Host helper timed out after ${this.socketTimeoutMs}ms`,
            504,
          ),
        );
      });

      socket.on('error', (err: NodeJS.ErrnoException) => {
        finishError(
          new HostHelperError(
            'HELPER_UNAVAILABLE',
            `Host helper socket error (${err.code ?? 'UNKNOWN'}): ${err.message}`,
            503,
          ),
        );
      });

      socket.on('connect', () => {
        socket.write(`${JSON.stringify(payload)}\n`);
      });

      socket.on('data', (chunk: Buffer) => {
        chunks.push(chunk);
      });

      socket.on('end', () => {
        if (settled) return;
        const raw = Buffer.concat(chunks).toString('utf8').trim();
        if (!raw) {
          finishError(
            new HostHelperError('HELPER_EMPTY_RESPONSE', 'Host helper returned empty response', 502),
          );
          return;
        }
        try {
          const parsed = JSON.parse(raw) as HelperResponse;
          finishOk(parsed);
        } catch {
          finishError(
            new HostHelperError('HELPER_INVALID_JSON', 'Host helper returned invalid JSON', 502),
          );
        }
      });
    });
  }

  async checkCapabilities(): Promise<HostCapabilities> {
    if (this.platform !== 'linux') {
      return {
        hostControlAvailable: false,
        fanControlSupported: false,
        reason: `Host control is only supported on Linux (current platform: ${this.platform})`,
      };
    }

    if (!this.socketPathExists(this.hostHelperSocket)) {
      return {
        hostControlAvailable: false,
        fanControlSupported: false,
        reason: `Host helper socket not found at ${this.hostHelperSocket}`,
      };
    }

    try {
      const state = await this.sendHelperCommand({ action: 'get_state' });
      if (!state.ok) {
        return {
          hostControlAvailable: false,
          fanControlSupported: false,
          reason: state.message ?? state.error ?? 'Host helper returned an error',
        };
      }
      if (typeof state.fanMode === 'string') {
        this.currentFanMode = state.fanMode;
      }
      return {
        hostControlAvailable: true,
        fanControlSupported: Boolean(state.fanControlSupported),
        reason: null,
      };
    } catch (err) {
      return {
        hostControlAvailable: false,
        fanControlSupported: false,
        reason: err instanceof Error ? err.message : 'Unable to reach host helper',
      };
    }
  }

  async setFanLevel(level: FanLevel): Promise<HelperResponse> {
    const response = await this.sendHelperCommand({ action: 'fan', level });
    if (!response.ok) {
      const status = response.error === 'FAN_CONTROL_UNSUPPORTED' ? 501 : 400;
      throw new HostHelperError(
        response.error ?? 'FAN_CONTROL_FAILED',
        response.message ?? 'Fan control failed',
        status,
      );
    }
    if (typeof response.fanMode === 'string') {
      this.currentFanMode = response.fanMode;
    } else {
      this.currentFanMode = level;
    }
    return response;
  }

  async controlService(unit: string, action: ServiceAction): Promise<HelperResponse> {
    const normalized = normalizeServiceUnit(unit);
    if (!normalized) {
      throw new HostHelperError('INVALID_SERVICE_UNIT', 'Invalid systemd unit name', 400);
    }
    if (isProtectedServiceUnit(normalized)) {
      throw new HostHelperError(
        'PROTECTED_SERVICE_UNIT',
        `Service ${normalized} is protected and cannot be controlled via Tudu`,
        403,
      );
    }
    const response = await this.sendHelperCommand({
      action: 'service_control',
      unit: normalized,
      serviceAction: action,
    });
    if (!response.ok) {
      const status =
        response.error === 'PROTECTED_SERVICE_UNIT' || response.error === 'SERVICE_NOT_ALLOWED'
          ? 403
          : 400;
      throw new HostHelperError(
        response.error ?? 'SERVICE_CONTROL_FAILED',
        response.message ?? 'Service control failed',
        status,
      );
    }
    return response;
  }

  async restartTudu(): Promise<HelperResponse> {
    const response = await this.sendHelperCommand({ action: 'restart_tudu' });
    if (!response.ok) {
      throw new HostHelperError(
        response.error ?? 'RESTART_FAILED',
        response.message ?? 'Failed to schedule Tudu restart',
        500,
      );
    }
    return response;
  }

  async rebootHost(): Promise<HelperResponse> {
    const response = await this.sendHelperCommand({ action: 'reboot' });
    if (!response.ok) {
      throw new HostHelperError(
        response.error ?? 'REBOOT_FAILED',
        response.message ?? 'Failed to schedule host reboot',
        500,
      );
    }
    return response;
  }

  async shutdownHost(): Promise<HelperResponse> {
    const response = await this.sendHelperCommand({ action: 'shutdown' });
    if (!response.ok) {
      throw new HostHelperError(
        response.error ?? 'SHUTDOWN_FAILED',
        response.message ?? 'Failed to schedule host shutdown',
        500,
      );
    }
    return response;
  }

  async getHealthReport(appMeta: AppMeta): Promise<HostHealthReport> {
    const [host, services, topProcesses, capabilities] = await Promise.all([
      this.collectHardwareSnapshot(),
      this.collectServices(),
      this.collectTopProcesses(15),
      this.checkCapabilities(),
    ]);

    this.recordSampleIfDue(host);
    const averages24h = this.getAverages24h();
    const runningServicesCount = services.filter((s) => s.activeState === 'active').length;

    return {
      app: appMeta,
      host,
      averages24h,
      services,
      runningServicesCount,
      topProcesses,
      capabilities,
      currentFanMode: this.currentFanMode,
      checkedAt: new Date(this.now()).toISOString(),
    };
  }
}
