#!/usr/bin/env node
/**
 * Privileged Unix socket host-control helper daemon for Tudu.
 *
 * Security invariants:
 * - Zero shell interpolation: execFile / execFileSync with fixed argument arrays only.
 * - Strict service allowlist intersected against a hard critical-service denylist.
 * - Root-owned binary verification before invoking dell-bios-fan-control.
 * - Socket bound at /run/tudu-host/control.sock (0660, optional group ownership),
 *   allowHalfOpen: true, 5000ms idle timeout, 1024-byte payload cap.
 * - Never touches Meridian, Pi-hole, SSH, Tailscale, or systemd-* units.
 */
import { execFile, execFileSync } from 'node:child_process';
import fs from 'node:fs';
import net from 'node:net';
import path from 'node:path';
import { promisify } from 'node:util';

const execFileAsync = promisify(execFile);

const SOCKET_PATH = process.env.TUDU_HOST_HELPER_SOCKET || '/run/tudu-host/control.sock';
const SOCKET_GROUP = (process.env.TUDU_HOST_HELPER_GROUP || '').trim();
const DEFAULT_ALLOWED_SERVICES = ['tudu.service'];
const FAN_CONTROL_BIN = '/usr/local/bin/dell-bios-fan-control';
const I8KFAN_CANDIDATES = ['/usr/bin/i8kfan', '/usr/local/bin/i8kfan'];
const SOCKET_TIMEOUT_MS = 5000;
const MAX_PAYLOAD_BYTES = 1024;
const VALID_FAN_LEVELS = new Set(['auto', 'off', 'low', 'medium', 'high']);
const VALID_SERVICE_ACTIONS = new Set(['restart', 'stop', 'kill']);
const SERVICE_UNIT_PATTERN = /^[A-Za-z0-9][A-Za-z0-9@._:-]{0,127}$/;

// Hard critical-service denylist (lowercased base unit names).
// Never allow stopping, killing, or restarting these via Tudu.
const HARD_DENYLIST_UNITS = new Set([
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

let currentFanMode = 'auto';

function normalizeServiceUnit(raw) {
  if (typeof raw !== 'string') return null;
  const trimmed = raw.trim();
  if (!trimmed || trimmed.includes('..') || !SERVICE_UNIT_PATTERN.test(trimmed)) {
    return null;
  }
  return trimmed.endsWith('.service') ? trimmed : `${trimmed}.service`;
}

function isProtectedServiceUnit(unit) {
  const normalized = normalizeServiceUnit(unit);
  if (!normalized) return true;
  const lower = normalized.toLowerCase();
  const base = lower.replace(/@[^.]+\.service$/, '.service');
  if (base.startsWith('systemd-')) {
    return true;
  }
  return HARD_DENYLIST_UNITS.has(base);
}

function buildAllowedServices() {
  const configured = (process.env.TUDU_ALLOWED_SERVICES || '')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean);

  const allowed = new Set();
  for (const raw of [...DEFAULT_ALLOWED_SERVICES, ...configured]) {
    const normalized = normalizeServiceUnit(raw);
    if (normalized && !isProtectedServiceUnit(normalized)) {
      allowed.add(normalized);
    }
  }
  return allowed;
}

const ALLOWED_SERVICES = buildAllowedServices();

function verifyRootOwnedBinary(binPath) {
  try {
    const stat = fs.lstatSync(binPath);
    if (stat.isSymbolicLink() || !stat.isFile()) {
      return { ok: false, reason: 'Binary must be a regular non-symlink file' };
    }
    if (stat.uid !== 0) {
      return { ok: false, reason: 'Binary must be owned by root (uid 0)' };
    }
    if ((stat.mode & 0o022) !== 0) {
      return { ok: false, reason: 'Binary must not be group- or world-writable' };
    }
    if ((stat.mode & 0o111) === 0) {
      return { ok: false, reason: 'Binary must be executable' };
    }
    return { ok: true, reason: null };
  } catch {
    return { ok: false, reason: 'Binary not found' };
  }
}

function isFanControlSupported() {
  return verifyRootOwnedBinary(FAN_CONTROL_BIN).ok;
}

function findRootOwnedI8kfan() {
  for (const candidate of I8KFAN_CANDIDATES) {
    if (verifyRootOwnedBinary(candidate).ok) {
      return candidate;
    }
  }
  return null;
}

async function applyFanLevel(level) {
  if (!VALID_FAN_LEVELS.has(level)) {
    return { ok: false, error: 'INVALID_FAN_LEVEL', message: `Invalid fan level: ${String(level)}` };
  }

  const binCheck = verifyRootOwnedBinary(FAN_CONTROL_BIN);
  if (!binCheck.ok) {
    return {
      ok: false,
      error: 'FAN_CONTROL_UNSUPPORTED',
      message: `Fan control binary check failed: ${binCheck.reason}`,
    };
  }

  if (level === 'auto') {
    await execFileAsync(FAN_CONTROL_BIN, ['1'], { timeout: 4000 });
    currentFanMode = 'auto';
    return { ok: true, level, fanMode: currentFanMode };
  }

  // Disable BIOS automatic fan control before setting manual speed.
  await execFileAsync(FAN_CONTROL_BIN, ['0'], { timeout: 4000 });

  const i8kfanBin = findRootOwnedI8kfan();
  if (i8kfanBin) {
    const levelArgsMap = {
      off: ['0', '0'],
      low: ['1', '1'],
      medium: ['1', '2'],
      high: ['2', '2'],
    };
    await execFileAsync(i8kfanBin, levelArgsMap[level], { timeout: 4000 });
  }

  currentFanMode = level;
  return { ok: true, level, fanMode: currentFanMode };
}

function scheduleSystemctl(args, delayMs, label) {
  const timer = setTimeout(() => {
    execFile('/usr/bin/systemctl', args, { timeout: 10000 }, (err) => {
      if (err) {
        console.error(`[tudu-host-helper] Delayed ${label} failed:`, err.message);
      }
    });
  }, delayMs);
  timer.unref();
}

async function handleRequest(payload) {
  if (!payload || typeof payload !== 'object' || typeof payload.action !== 'string') {
    return { ok: false, error: 'INVALID_REQUEST', message: 'Missing or invalid action' };
  }

  switch (payload.action) {
    case 'get_state': {
      return {
        ok: true,
        fanMode: currentFanMode,
        fanControlSupported: isFanControlSupported(),
        allowedServices: [...ALLOWED_SERVICES],
      };
    }

    case 'fan': {
      return await applyFanLevel(payload.level);
    }

    case 'service_control': {
      const serviceAction = payload.serviceAction ?? payload.command;
      if (typeof serviceAction !== 'string' || !VALID_SERVICE_ACTIONS.has(serviceAction)) {
        return {
          ok: false,
          error: 'INVALID_SERVICE_ACTION',
          message: `Invalid service action: ${String(serviceAction)}`,
        };
      }

      const unit = normalizeServiceUnit(payload.unit);
      if (!unit) {
        return {
          ok: false,
          error: 'INVALID_SERVICE_UNIT',
          message: 'Invalid systemd unit name',
        };
      }

      if (isProtectedServiceUnit(unit)) {
        return {
          ok: false,
          error: 'PROTECTED_SERVICE_UNIT',
          message: `Service ${unit} is protected and cannot be controlled via Tudu`,
        };
      }

      if (!ALLOWED_SERVICES.has(unit)) {
        return {
          ok: false,
          error: 'SERVICE_NOT_ALLOWED',
          message: `Service ${unit} is not in TUDU_ALLOWED_SERVICES`,
        };
      }

      if (unit === 'tudu.service' && serviceAction === 'restart') {
        scheduleSystemctl(['restart', 'tudu.service'], 250, 'restart tudu.service');
        return { ok: true, unit, action: serviceAction, scheduled: true, delayMs: 250 };
      }

      await execFileAsync('/usr/bin/systemctl', [serviceAction, unit], { timeout: 10000 });
      return { ok: true, unit, action: serviceAction, scheduled: false };
    }

    case 'restart_tudu': {
      scheduleSystemctl(['restart', 'tudu.service'], 250, 'restart_tudu');
      return { ok: true, action: 'restart_tudu', scheduled: true, delayMs: 250 };
    }

    case 'reboot': {
      scheduleSystemctl(['reboot'], 400, 'reboot');
      return { ok: true, action: 'reboot', scheduled: true, delayMs: 400 };
    }

    case 'shutdown': {
      scheduleSystemctl(['poweroff'], 400, 'shutdown');
      return { ok: true, action: 'shutdown', scheduled: true, delayMs: 400 };
    }

    default:
      return {
        ok: false,
        error: 'UNKNOWN_ACTION',
        message: `Unsupported action: ${payload.action}`,
      };
  }
}

function resolveGroupGid(groupName) {
  const output = execFileSync('/usr/bin/getent', ['group', groupName], {
    encoding: 'utf8',
    timeout: 3000,
  }).trim();
  const parts = output.split(':');
  const gid = Number.parseInt(parts[2] ?? '', 10);
  if (!Number.isInteger(gid) || gid < 0) {
    throw new Error(`Unable to resolve GID for group "${groupName}"`);
  }
  return gid;
}

function cleanupSocket() {
  try {
    if (fs.existsSync(SOCKET_PATH)) {
      fs.unlinkSync(SOCKET_PATH);
    }
  } catch (err) {
    console.error('[tudu-host-helper] Failed to unlink socket:', err instanceof Error ? err.message : err);
  }
}

fs.mkdirSync(path.dirname(SOCKET_PATH), { recursive: true, mode: 0o755 });
cleanupSocket();

const server = net.createServer({ allowHalfOpen: true }, (socket) => {
  const chunks = [];
  let totalBytes = 0;
  let handled = false;

  const sendAndClose = (body) => {
    if (handled) return;
    handled = true;
    try {
      socket.end(`${JSON.stringify(body)}\n`);
    } catch {
      socket.destroy();
    }
  };

  socket.setTimeout(SOCKET_TIMEOUT_MS);

  socket.on('timeout', () => {
    sendAndClose({ ok: false, error: 'SOCKET_TIMEOUT', message: 'Request timed out' });
    socket.destroy();
  });

  socket.on('error', () => {
    socket.destroy();
  });

  const processBuffer = async () => {
    if (handled) return;
    const raw = Buffer.concat(chunks).toString('utf8').trim();
    if (!raw) {
      sendAndClose({ ok: false, error: 'EMPTY_PAYLOAD', message: 'Empty request payload' });
      return;
    }

    let parsed;
    try {
      parsed = JSON.parse(raw);
    } catch {
      sendAndClose({ ok: false, error: 'INVALID_JSON', message: 'Malformed JSON payload' });
      return;
    }

    try {
      const response = await handleRequest(parsed);
      sendAndClose(response);
    } catch (err) {
      sendAndClose({
        ok: false,
        error: 'EXECUTION_FAILED',
        message: err instanceof Error ? err.message : 'Helper execution failed',
      });
    }
  };

  socket.on('data', (chunk) => {
    if (handled) return;
    totalBytes += chunk.length;
    if (totalBytes > MAX_PAYLOAD_BYTES) {
      sendAndClose({
        ok: false,
        error: 'PAYLOAD_TOO_LARGE',
        message: `Payload exceeds ${MAX_PAYLOAD_BYTES} byte limit`,
      });
      socket.destroy();
      return;
    }
    chunks.push(chunk);
    if (chunk.includes(0x0a)) {
      void processBuffer();
    }
  });

  socket.on('end', () => {
    void processBuffer();
  });
});

server.listen(SOCKET_PATH, () => {
  fs.chmodSync(SOCKET_PATH, 0o660);
  if (SOCKET_GROUP) {
    const gid = resolveGroupGid(SOCKET_GROUP);
    fs.chownSync(SOCKET_PATH, 0, gid);
  }
  console.log(
    `[tudu-host-helper] Listening on ${SOCKET_PATH} (group=${SOCKET_GROUP || 'root'}, allowed=${[...ALLOWED_SERVICES].join(',')})`,
  );
});

const shutdown = (signal) => {
  console.log(`[tudu-host-helper] Received ${signal}, shutting down...`);
  server.close(() => {
    cleanupSocket();
    process.exit(0);
  });
  setTimeout(() => {
    cleanupSocket();
    process.exit(0);
  }, 1500).unref();
};

process.on('SIGINT', () => shutdown('SIGINT'));
process.on('SIGTERM', () => shutdown('SIGTERM'));
