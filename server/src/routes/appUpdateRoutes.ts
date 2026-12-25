import fs from 'node:fs';
import path from 'node:path';
import { Router, type Request, type Response } from 'express';

const METADATA_FILENAME = 'latest-release.json';
const MAX_CHANGELOG_ENTRIES = 25;

interface ChangelogEntry {
  readonly version: string;
  readonly date: string;
  readonly title: string;
  readonly changes: readonly string[];
}

interface ParsedChangelogEntry extends ChangelogEntry {
  readonly isUnreleased?: boolean;
}

interface ResolvedRelease {
  readonly version: string;
  readonly tag: string;
  readonly apkPath: string;
  readonly sha256: string;
  readonly sizeBytes: number;
  readonly publishedAt: string;
  readonly notes: string;
  readonly changelogs: readonly ChangelogEntry[];
}

function normalizeSemver(raw: string): string {
  return raw.trim().replace(/^v/i, '');
}

function parseSemverTuple(raw: string): [number, number, number] | null {
  const cleaned = normalizeSemver(raw).split('-')[0]?.split('+')[0] ?? '';
  const match = /^(\d+)\.(\d+)\.(\d+)$/.exec(cleaned);
  if (!match) return null;
  return [Number(match[1]), Number(match[2]), Number(match[3])];
}

function compareSemverDesc(a: string, b: string): number {
  const ta = parseSemverTuple(a);
  const tb = parseSemverTuple(b);
  if (ta && tb) {
    if (ta[0] !== tb[0]) return tb[0] - ta[0];
    if (ta[1] !== tb[1]) return tb[1] - ta[1];
    return tb[2] - ta[2];
  }
  if (ta && !tb) return -1;
  if (!ta && tb) return 1;
  return b.localeCompare(a);
}

function cleanCommitHighlight(raw: string): string {
  return raw
    .trim()
    .replace(/^[a-z]+(\([^)]+\))?!?:\s*/i, '')
    .replace(/\s*\[skip (?:ci|release)\]\s*/gi, '')
    .replace(/\*\*([^*]+)\*\*/g, '$1')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/^([a-z])/, (ch) => ch.toUpperCase())
    .trim();
}

function parseChangelogMarkdown(markdown: string, currentVersion?: string): ParsedChangelogEntry[] {
  const entries: ParsedChangelogEntry[] = [];
  const lines = markdown.split(/\r?\n/);
  let current: {
    version: string;
    date: string;
    title: string;
    changes: string[];
    isUnreleased: boolean;
  } | null = null;

  for (const rawLine of lines) {
    const line = rawLine.trim();
    const headerMatch =
      /^##\s+\[([^\]]+)\](?:\s*-\s*(\d{4}-\d{2}-\d{2}))?(?:\s*[—–-]\s*(.+))?$/.exec(line);
    if (headerMatch) {
      if (current && current.changes.length > 0) {
        entries.push(current);
      }
      const rawVer = headerMatch[1]?.trim() ?? '';
      const isUnreleased = rawVer.toLowerCase() === 'unreleased';
      const resolvedVer = isUnreleased
        ? currentVersion
          ? normalizeSemver(currentVersion)
          : 'unreleased'
        : normalizeSemver(rawVer);
      current = {
        version: resolvedVer,
        date: headerMatch[2]?.trim() ?? '',
        title: headerMatch[3]?.trim() ?? '',
        changes: [],
        isUnreleased,
      };
      continue;
    }

    if (current && (line.startsWith('- ') || line.startsWith('* '))) {
      const cleaned = line
        .slice(2)
        .replace(/\*\*([^*]+)\*\*/g, '$1')
        .replace(/`([^`]+)`/g, '$1')
        .trim();
      if (cleaned.length > 0) {
        current.changes.push(cleaned);
      }
    }
  }

  if (current && current.changes.length > 0) {
    entries.push(current);
  }
  return entries;
}

function parseReleasesJson(rawJson: string): ChangelogEntry[] {
  try {
    const parsed = JSON.parse(rawJson) as { releases?: unknown };
    if (!parsed || !Array.isArray(parsed.releases)) return [];
    const entries: ChangelogEntry[] = [];
    for (const item of parsed.releases) {
      if (typeof item !== 'object' || item === null || Array.isArray(item)) continue;
      const rec = item as Record<string, unknown>;
      const rawVersion = typeof rec.version === 'string'
        ? rec.version
        : typeof rec.tag === 'string'
          ? rec.tag
          : '';
      const version = normalizeSemver(rawVersion);
      if (!version) continue;
      const date = typeof rec.date === 'string' ? rec.date.trim() : '';
      const title = typeof rec.title === 'string' ? rec.title.trim() : '';
      const rawHighlights = Array.isArray(rec.highlights) ? rec.highlights : [];
      const seen = new Set<string>();
      const changes: string[] = [];
      for (const h of rawHighlights) {
        if (typeof h !== 'string') continue;
        const cleaned = cleanCommitHighlight(h);
        if (cleaned.length > 0 && !seen.has(cleaned.toLowerCase())) {
          seen.add(cleaned.toLowerCase());
          changes.push(cleaned);
        }
      }
      if (changes.length > 0) {
        entries.push({ version, date, title, changes });
      }
    }
    return entries;
  } catch (err) {
    console.warn('[appUpdateRoutes] Failed to parse releases.json:', (err as Error).message);
    return [];
  }
}

function mergeChangelogSources(
  releaseEntries: readonly ChangelogEntry[],
  changelogEntries: readonly ParsedChangelogEntry[],
  embeddedEntries: readonly ChangelogEntry[] = [],
): ChangelogEntry[] {
  const byVersion = new Map<string, ChangelogEntry>();

  // 1. Lowest priority: embedded metadata from latest-release.json (can go stale on non-mobile deploys)
  for (const entry of embeddedEntries) {
    const ver = normalizeSemver(entry.version);
    if (!ver || ver.toLowerCase() === 'unreleased' || entry.changes.length === 0) continue;
    byVersion.set(ver, {
      version: ver,
      date: entry.date,
      title: entry.title,
      changes: entry.changes,
    });
  }

  // 2. Authoritative per-release commit manifest from releases.json
  for (const entry of releaseEntries) {
    const ver = normalizeSemver(entry.version);
    if (!ver || entry.changes.length === 0) continue;
    const prev = byVersion.get(ver);
    byVersion.set(ver, {
      version: ver,
      date: entry.date || prev?.date || '',
      title: entry.title || prev?.title || '',
      changes: entry.changes,
    });
  }

  // 3. Curated CHANGELOG.md sections (preferred for exact versioned releases; stale [Unreleased] never overrides a real release)
  for (const entry of changelogEntries) {
    const ver = normalizeSemver(entry.version);
    if (!ver || ver.toLowerCase() === 'unreleased' || entry.changes.length === 0) continue;
    const prev = byVersion.get(ver);
    if (entry.isUnreleased && prev) continue;
    byVersion.set(ver, {
      version: ver,
      date: entry.date || prev?.date || '',
      title: entry.title || prev?.title || '',
      changes: entry.changes,
    });
  }

  return Array.from(byVersion.values())
    .sort((a, b) => compareSemverDesc(a.version, b.version))
    .slice(0, MAX_CHANGELOG_ENTRIES);
}

function readFirstExistingFile(relativeFilename: string): string | null {
  const candidates = [
    path.resolve(process.cwd(), relativeFilename),
    path.resolve(process.cwd(), '..', relativeFilename),
  ];
  for (const candidate of candidates) {
    try {
      if (fs.existsSync(candidate)) {
        return fs.readFileSync(candidate, 'utf8');
      }
    } catch (err) {
      console.warn(`[appUpdateRoutes] Could not read ${candidate}:`, (err as Error).message);
    }
  }
  return null;
}

function loadRepoChangelogs(
  currentVersion?: string,
  embeddedEntries: readonly ChangelogEntry[] = [],
): ChangelogEntry[] {
  const releasesContent = readFirstExistingFile('releases.json');
  const changelogContent = readFirstExistingFile('CHANGELOG.md');
  const releaseEntries = releasesContent ? parseReleasesJson(releasesContent) : [];
  const changelogEntries = changelogContent
    ? parseChangelogMarkdown(changelogContent, currentVersion)
    : [];
  return mergeChangelogSources(releaseEntries, changelogEntries, embeddedEntries);
}

function parseChangelogsArray(raw: unknown): ChangelogEntry[] {
  if (!Array.isArray(raw)) return [];
  const result: ChangelogEntry[] = [];
  for (const item of raw) {
    if (typeof item !== 'object' || item === null || Array.isArray(item)) continue;
    const rec = item as Record<string, unknown>;
    const version = typeof rec.version === 'string' ? normalizeSemver(rec.version) : '';
    if (!version) continue;
    const date = typeof rec.date === 'string' ? rec.date.trim() : '';
    const title = typeof rec.title === 'string' ? rec.title.trim() : '';
    const changes = Array.isArray(rec.changes)
      ? rec.changes.filter((c): c is string => typeof c === 'string' && c.trim().length > 0)
      : [];
    result.push({ version, date, title, changes });
  }
  return result;
}

function isSafeFilename(raw: string): boolean {
  if (raw.length === 0 || raw === '.' || raw === '..') {
    return false;
  }
  if (raw.includes('/') || raw.includes('\\') || raw.includes('\0')) {
    return false;
  }
  return path.basename(raw) === raw;
}

function resolveLatestRelease(releasesDir: string): ResolvedRelease | null {
  const resolvedDir = path.resolve(releasesDir);
  const metadataPath = path.join(resolvedDir, METADATA_FILENAME);

  if (!fs.existsSync(metadataPath)) {
    return null;
  }

  let rawJson: string;
  try {
    rawJson = fs.readFileSync(metadataPath, 'utf8');
  } catch (err) {
    console.warn(`[appUpdateRoutes] Failed to read ${metadataPath}:`, (err as Error).message);
    return null;
  }

  let parsed: unknown;
  try {
    parsed = JSON.parse(rawJson);
  } catch (err) {
    console.warn(`[appUpdateRoutes] Invalid JSON in ${metadataPath}:`, (err as Error).message);
    return null;
  }

  if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
    return null;
  }

  const record = parsed as Record<string, unknown>;
  const version = typeof record.version === 'string' ? normalizeSemver(record.version) : '';
  const tag = typeof record.tag === 'string' ? record.tag.trim() : '';
  const apkFilename = typeof record.apkFilename === 'string' ? record.apkFilename.trim() : '';
  const sha256 = typeof record.sha256 === 'string' ? record.sha256.trim() : '';
  const publishedAt = typeof record.publishedAt === 'string' ? record.publishedAt : '';
  const notes = typeof record.notes === 'string' ? record.notes : '';

  if (!version || !tag || !sha256 || !isSafeFilename(apkFilename)) {
    return null;
  }

  const safeName = path.basename(apkFilename);
  const resolvedApk = path.resolve(resolvedDir, safeName);
  if (!resolvedApk.startsWith(`${resolvedDir}${path.sep}`)) {
    return null;
  }

  let stat: fs.Stats;
  try {
    stat = fs.statSync(resolvedApk);
  } catch (err) {
    console.warn(`[appUpdateRoutes] Release APK missing at ${resolvedApk}:`, (err as Error).message);
    return null;
  }

  if (!stat.isFile()) {
    return null;
  }

  const sizeBytes =
    typeof record.sizeBytes === 'number' &&
    Number.isFinite(record.sizeBytes) &&
    record.sizeBytes >= 0
      ? record.sizeBytes
      : stat.size;

  const embeddedChangelogs = parseChangelogsArray(record.changelogs);
  const changelogs = loadRepoChangelogs(version, embeddedChangelogs);
  const matchingEntry = changelogs.find((c) => normalizeSemver(c.version) === version) ?? changelogs[0];
  const resolvedNotes =
    notes.trim().length > 0
      ? notes
      : matchingEntry?.changes.map((c) => `• ${c}`).join('\n') ?? '';

  return {
    version,
    tag,
    apkPath: resolvedApk,
    sha256,
    sizeBytes,
    publishedAt,
    notes: resolvedNotes,
    changelogs,
  };
}

export function createAppUpdateRouter(releasesDir: string): Router {
  const router = Router();

  router.get('/latest-release', (_req: Request, res: Response) => {
    res.setHeader('Cache-Control', 'no-store');
    const release = resolveLatestRelease(releasesDir);
    if (!release) {
      const changelogs = loadRepoChangelogs();
      res.status(200).json({ available: false, changelogs });
      return;
    }

    res.status(200).json({
      available: true,
      version: release.version,
      tag: release.tag,
      sha256: release.sha256,
      sizeBytes: release.sizeBytes,
      publishedAt: release.publishedAt,
      notes: release.notes,
      changelogs: release.changelogs,
    });
  });

  router.get('/latest-release/apk', (_req: Request, res: Response) => {
    const release = resolveLatestRelease(releasesDir);
    if (!release) {
      res.status(404).json({ error: 'RELEASE_APK_NOT_FOUND' });
      return;
    }

    let stat: fs.Stats;
    try {
      stat = fs.statSync(release.apkPath);
      if (!stat.isFile()) {
        res.status(404).json({ error: 'RELEASE_APK_NOT_FOUND' });
        return;
      }
    } catch (err) {
      console.warn('[appUpdateRoutes] Failed to stat APK:', (err as Error).message);
      res.status(404).json({ error: 'RELEASE_APK_NOT_FOUND' });
      return;
    }

    const safeVersion = release.version.replace(/[^0-9A-Za-z._-]/g, '') || 'latest';
    res.setHeader('Content-Type', 'application/vnd.android.package-archive');
    res.setHeader('Content-Length', String(stat.size));
    res.setHeader('Content-Disposition', `attachment; filename="Tudu-v${safeVersion}.apk"`);
    res.setHeader('X-Apk-Sha256', release.sha256);
    res.setHeader('Cache-Control', 'no-store');

    const stream = fs.createReadStream(release.apkPath);
    stream.on('error', () => {
      if (!res.headersSent) {
        res.status(404).json({ error: 'RELEASE_APK_NOT_FOUND' });
      } else {
        res.end();
      }
    });
    stream.pipe(res);
  });

  return router;
}
