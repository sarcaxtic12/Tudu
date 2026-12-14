import assert from 'node:assert/strict';
import test from 'node:test';
import { bumpSemver, determineBump, formatVersionTs } from './auto-version.mjs';

test('determineBump detects major, minor, patch, and no-op commits', () => {
  assert.equal(determineBump(['docs: update readme', 'chore: tidy scripts']), null);
  assert.equal(determineBump(['fix(server): harden bearer check']), 'patch');
  assert.equal(determineBump(['fix: typo', 'feat(tasks): add midnight archive']), 'minor');
  assert.equal(determineBump(['feat!: change sync cursor schema']), 'major');
  assert.equal(
    determineBump(['feat(spend): new parser\n\nBREAKING CHANGE: drops v0 payload']),
    'major',
  );
  assert.equal(determineBump(['feat: ignored [skip release]']), null);
});

test('bumpSemver computes exact next semantic version', () => {
  assert.equal(bumpSemver('0.1.0', 'patch'), '0.1.1');
  assert.equal(bumpSemver('0.1.4', 'minor'), '0.2.0');
  assert.equal(bumpSemver('0.9.2', 'major'), '1.0.0');
  assert.throws(() => bumpSemver('invalid', 'patch'));
});

test('formatVersionTs outputs valid ESM constant', () => {
  assert.equal(formatVersionTs('1.2.3'), "export const APP_VERSION = '1.2.3';\n");
});
