import assert from 'node:assert/strict';
import test from 'node:test';
import {
  bumpSemver,
  determineBump,
  formatVersionTs,
  prependChangelogSection,
} from './auto-version.mjs';
import {
  mergeChangelogs,
  parseChangelogMarkdown,
  parseReleasesManifest,
} from './build-release-changelogs.mjs';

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

test('prependChangelogSection inserts new versioned section above existing headings', () => {
  const md = '# Tudu Changelog\n\n## [0.12.7] - 2026-12-22\n- Earlier fix\n';
  const next = prependChangelogSection(md, '0.12.8', '2026-12-25', [
    'fix(mobile): animate Focus FAB transition',
    'feat(updater): switch to Install when APK cached',
  ]);
  assert.ok(next.includes('## [0.12.8] - 2026-12-25'));
  assert.ok(next.includes('- Animate Focus FAB transition'));
  assert.ok(next.includes('- Switch to Install when APK cached'));
  assert.ok(next.indexOf('0.12.8') < next.indexOf('0.12.7'));
});

test('mergeChangelogs merges releases.json and CHANGELOG.md newest-first without letting Unreleased clobber real releases', () => {
  const changelogEntries = parseChangelogMarkdown(
    '## [Unreleased] - 2026-12-22 — Old Draft\n- Stale bullet\n\n## [0.5.3] - 2026-12-20 — Curated\n- Rich bullet\n',
    '0.12.8',
  );
  const releaseEntries = parseReleasesManifest({
    latest: '0.12.8',
    releases: [
      { version: '0.12.8', date: '2026-12-25', highlights: ['fix: fresh release change'] },
      { version: '0.5.3', date: '2026-12-20', highlights: ['chore: raw commit'] },
    ],
  });
  const merged = mergeChangelogs({ changelogEntries, releaseEntries });
  assert.equal(merged[0].version, '0.12.8');
  assert.deepEqual(merged[0].changes, ['Fresh release change']);
  assert.equal(merged[1].version, '0.5.3');
  assert.equal(merged[1].title, 'Curated');
  assert.deepEqual(merged[1].changes, ['Rich bullet']);
});
