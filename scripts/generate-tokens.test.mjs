import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {
  hexToComposeArgbLiteral,
  parseDimensionFloat,
  runGenerator,
} from './generate-tokens.mjs';

test('hexToComposeArgbLiteral converts 6-digit and 8-digit DTCG hex to Compose ARGB', () => {
  assert.equal(hexToComposeArgbLiteral('#0B0B0D'), '0xFF0B0B0DL');
  assert.equal(hexToComposeArgbLiteral('#18191CF2'), '0xF218191CL');
  assert.equal(hexToComposeArgbLiteral('#C2A6BC40'), '0x40C2A6BCL');
});

test('parseDimensionFloat extracts dp and sp floats cleanly', () => {
  assert.equal(parseDimensionFloat('20dp'), '20.0f');
  assert.equal(parseDimensionFloat('44sp'), '44.0f');
  assert.equal(parseDimensionFloat('12.5dp'), '12.5f');
});

test('runGenerator writes deterministic Kotlin tokens and detects drift in --check mode', () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'tudu-tokens-test-'));
  const outputPath = path.join(tmpDir, 'TactileTokens.kt');
  try {
    const gen = runGenerator({ outputPath, checkOnly: false });
    assert.equal(gen.ok, true);
    assert.equal(fs.existsSync(outputPath), true);

    const checkPass = runGenerator({ outputPath, checkOnly: true });
    assert.equal(checkPass.ok, true);

    fs.appendFileSync(outputPath, '\n// drift\n', 'utf8');
    const checkFail = runGenerator({ outputPath, checkOnly: true });
    assert.equal(checkFail.ok, false);
    assert.match(checkFail.reason, /Token drift detected/);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});
