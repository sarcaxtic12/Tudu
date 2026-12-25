#!/usr/bin/env node
/**
 * Builds structured, version-sorted in-app changelog entries by merging curated
 * sections from CHANGELOG.md with per-release highlights from releases.json.
 * Used by CI deploy-labserver and tested alongside auto-version.mjs.
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');

function normalizeSemver(raw) {
  return String(raw ?? '').trim().replace(/^v/i, '');
}

function parseSemverTuple(raw) {
  const cleaned = normalizeSemver(raw).split('-')[0].split('+')[0];
  const m = /^(\d+)\.(\d+)\.(\d+)$/.exec(cleaned);
  if (!m) return null;
  return [Number(m[1]), Number(m[2]), Number(m[3])];
}

export function compareSemverDesc(a, b) {
  const ta = parseSemverTuple(a);
  const tb = parseSemverTuple(b);
  if (ta && tb) {
    if (ta[0] !== tb[0]) return tb[0] - ta[0];
    if (ta[1] !== tb[1]) return tb[1] - ta[1];
    return tb[2] - ta[2];
  }
  if (ta && !tb) return -1;
  if (!ta && tb) return 1;
  return String(b).localeCompare(String(a));
}

export function cleanCommitHighlight(raw) {
  return String(raw ?? '')
    .trim()
    .replace(/^[a-z]+(\([^)]+\))?!?:\s*/i, '')
    .replace(/\s*\[skip (?:ci|release)\]\s*/gi, '')
    .replace(/\*\*([^*]+)\*\*/g, '$1')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/^([a-z])/, (ch) => ch.toUpperCase())
    .trim();
}

export function parseChangelogMarkdown(markdown, currentVersion) {
  const entries = [];
  let cur = null;
  for (const rawLine of String(markdown ?? '').split(/\r?\n/)) {
    const line = rawLine.trim();
    const m = /^##\s+\[([^\]]+)\](?:\s*-\s*(\d{4}-\d{2}-\d{2}))?(?:\s*[—–-]\s*(.+))?$/.exec(line);
    if (m) {
      if (cur && cur.changes.length > 0) entries.push(cur);
      const rawVer = (m[1] ?? '').trim();
      const isUnreleased = rawVer.toLowerCase() === 'unreleased';
      const resolvedVer = isUnreleased
        ? (currentVersion ? normalizeSemver(currentVersion) : 'unreleased')
        : normalizeSemver(rawVer);
      cur = {
        version: resolvedVer,
        date: (m[2] ?? '').trim(),
        title: (m[3] ?? '').trim(),
        changes: [],
        source: isUnreleased ? 'unreleased' : 'changelog',
      };
      continue;
    }
    if (cur && (line.startsWith('- ') || line.startsWith('* '))) {
      const cleaned = line
        .slice(2)
        .replace(/\*\*([^*]+)\*\*/g, '$1')
        .replace(/`([^`]+)`/g, '$1')
        .trim();
      if (cleaned) cur.changes.push(cleaned);
    }
  }
  if (cur && cur.changes.length > 0) entries.push(cur);
  return entries;
}

export function parseReleasesManifest(rawJson) {
  try {
    const parsed = typeof rawJson === 'string' ? JSON.parse(rawJson) : rawJson;
    if (!parsed || !Array.isArray(parsed.releases)) return [];
    const entries = [];
    for (const item of parsed.releases) {
      if (!item || typeof item !== 'object') continue;
      const version = normalizeSemver(item.version ?? item.tag);
      if (!version) continue;
      const date = typeof item.date === 'string' ? item.date.trim() : '';
      const rawHighlights = Array.isArray(item.highlights) ? item.highlights : [];
      const seen = new Set();
      const changes = [];
      for (const h of rawHighlights) {
        const cleaned = cleanCommitHighlight(h);
        if (cleaned && !seen.has(cleaned.toLowerCase())) {
          seen.add(cleaned.toLowerCase());
          changes.push(cleaned);
        }
      }
      if (changes.length === 0) continue;
      entries.push({
        version,
        date,
        title: typeof item.title === 'string' ? item.title.trim() : '',
        changes,
        source: 'releases',
      });
    }
    return entries;
  } catch {
    return [];
  }
}

export function mergeChangelogs({ changelogEntries = [], releaseEntries = [], limit = 25 } = {}) {
  const byVersion = new Map();

  for (const entry of releaseEntries) {
    const key = normalizeSemver(entry.version);
    if (!key || !entry.changes?.length) continue;
    byVersion.set(key, {
      version: key,
      date: entry.date ?? '',
      title: entry.title ?? '',
      changes: [...entry.changes],
    });
  }

  for (const entry of changelogEntries) {
    const key = normalizeSemver(entry.version);
    if (!key || key.toLowerCase() === 'unreleased' || !entry.changes?.length) continue;
    const existing = byVersion.get(key);
    // Prefer curated CHANGELOG.md for exact tagged versions, never letting stale [Unreleased]
    // overwrite a real versioned release entry from releases.json.
    if (entry.source === 'unreleased' && existing) continue;
    byVersion.set(key, {
      version: key,
      date: entry.date || existing?.date || '',
      title: entry.title || existing?.title || '',
      changes: [...entry.changes],
    });
  }

  return Array.from(byVersion.values())
    .sort((a, b) => compareSemverDesc(a.version, b.version))
    .slice(0, limit);
}

export function loadMergedRepoChangelogs(rootDir = ROOT, currentVersion = undefined, limit = 25) {
  let changelogEntries = [];
  let releaseEntries = [];
  try {
    const md = fs.readFileSync(path.join(rootDir, 'CHANGELOG.md'), 'utf8');
    changelogEntries = parseChangelogMarkdown(md, currentVersion);
  } catch {
    // CHANGELOG.md optional
  }
  try {
    const raw = fs.readFileSync(path.join(rootDir, 'releases.json'), 'utf8');
    releaseEntries = parseReleasesManifest(raw);
  } catch {
    // releases.json optional
  }
  return mergeChangelogs({ changelogEntries, releaseEntries, limit });
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const rootArgIdx = process.argv.indexOf('--root');
  const verArgIdx = process.argv.indexOf('--version');
  const rootDir = rootArgIdx >= 0 && process.argv[rootArgIdx + 1] ? process.argv[rootArgIdx + 1] : ROOT;
  const ver = verArgIdx >= 0 && process.argv[verArgIdx + 1] ? process.argv[verArgIdx + 1] : undefined;
  const changelogs = loadMergedRepoChangelogs(rootDir, ver);
  process.stdout.write(`${JSON.stringify(changelogs, null, 2)}\n`);
}
