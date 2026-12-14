import crypto from 'node:crypto';

let lastTimestampMs = 0;
let monotonicCounter = 0;

/**
 * Generates an RFC 9562 UUIDv7 string (monotonic within the same millisecond).
 */
export function generateUuidV7(nowMs: number = Date.now()): string {
  const ts = Math.max(0, Math.floor(nowMs));
  if (ts > lastTimestampMs) {
    lastTimestampMs = ts;
    // Seed 12-bit sub-millisecond counter from random bits (keeping top bit 0 for headroom)
    monotonicCounter = crypto.randomBytes(2).readUInt16BE(0) & 0x07ff;
  } else {
    monotonicCounter = (monotonicCounter + 1) & 0x0fff;
    if (monotonicCounter === 0) {
      lastTimestampMs += 1;
    }
  }

  const effectiveTs = lastTimestampMs;
  const bytes = crypto.randomBytes(16);

  // 48-bit big-endian Unix timestamp in ms
  bytes[0] = (effectiveTs / 2 ** 40) & 0xff;
  bytes[1] = (effectiveTs / 2 ** 32) & 0xff;
  bytes[2] = (effectiveTs >>> 24) & 0xff;
  bytes[3] = (effectiveTs >>> 16) & 0xff;
  bytes[4] = (effectiveTs >>> 8) & 0xff;
  bytes[5] = effectiveTs & 0xff;

  // Version 7 (0111) + 12-bit monotonic rand_a
  bytes[6] = 0x70 | ((monotonicCounter >>> 8) & 0x0f);
  bytes[7] = monotonicCounter & 0xff;

  // Variant 10xx
  bytes[8] = ((bytes[8] ?? 0) & 0x3f) | 0x80;

  const hex = bytes.toString('hex');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20, 32)}`;
}

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function isValidUuid(value: string): boolean {
  return UUID_REGEX.test(value);
}
