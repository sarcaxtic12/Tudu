import fs from 'node:fs';
import path from 'node:path';
import { Router, type Request, type Response } from 'express';

const METADATA_FILENAME = 'latest-release.json';

interface ChangelogEntry {
  readonly version: string;
  readonly date: string;
  readonly title: string;
  readonly changes: readonly string[];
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

function parseChangelogMarkdown(markdown: string, currentVersion?: string): ChangelogEntry[] {
  const entries: ChangelogEntry[] = [];
  const lines = markdown.split(/\r?\n/);
  let current: { version: string; date: string; title: string; changes: string[] } | null = null;

  for (const rawLine of lines) {
    const line = rawLine.trim();
    const headerMatch = /^##\s+\[([^\]]+)\](?:\s*-\s*(\d{4}-\d{2}-\d{2}))?(?:\s*[—–-]\s*(.+))?$/.exec(line);
    if (headerMatch) {
      if (current && current.changes.length > 0) {
        entries.push(current);
      }
      const rawVer = headerMatch[1]?.trim() ?? '';
      const resolvedVer =
        rawVer.toLowerCase() === 'unreleased' && currentVersion ? currentVersion : rawVer;
      current = {
        version: resolvedVer,
        date: headerMatch[2]?.trim() ?? '',
        title: headerMatch[3]?.trim() ?? '',
        changes: [],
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
  return entries.slice(0, 15);
}

function loadRepoChangelogs(currentVersion?: string): ChangelogEntry[] {
  const candidates = [
    path.resolve(process.cwd(), 'CHANGELOG.md'),
    path.resolve(process.cwd(), '..', 'CHANGELOG.md'),
  ];
  for (const candidate of candidates) {
    try {
      const content = fs.readFileSync(candidate, 'utf8');
      const parsed = parseChangelogMarkdown(content, currentVersion);
      if (parsed.length > 0) {
        return parsed;
      }
    } catch {
      // Try next candidate
    }
  }
  return [];
}

function parseChangelogsArray(raw: unknown): ChangelogEntry[] {
  if (!Array.isArray(raw)) return [];
  const result: ChangelogEntry[] = [];
  for (const item of raw) {
    if (typeof item !== 'object' || item === null || Array.isArray(item)) continue;
    const rec = item as Record<string, unknown>;
    const version = typeof rec.version === 'string' ? rec.version.trim() : '';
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

  let rawJson: string;
  try {
    rawJson = fs.readFileSync(metadataPath, 'utf8');
  } catch {
    return null;
  }

  let parsed: unknown;
  try {
    parsed = JSON.parse(rawJson);
  } catch {
    return null;
  }

  if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
    return null;
  }

  const record = parsed as Record<string, unknown>;
  const version = typeof record.version === 'string' ? record.version.trim() : '';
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
  } catch {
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
  const changelogs =
    embeddedChangelogs.length > 0 ? embeddedChangelogs : loadRepoChangelogs(version);
  const resolvedNotes =
    notes.trim().length > 0
      ? notes
      : changelogs[0]?.changes.map((c) => `• ${c}`).join('\n') ?? '';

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
    } catch {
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
