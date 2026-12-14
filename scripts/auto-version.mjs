#!/usr/bin/env node
/**
 * Zero-PAT Conventional Commits semver bumper for Tudu.
 * Updates server/src/version.ts, server/package.json, package.json, and releases.json.
 * Designed to run in GitHub Actions with default GITHUB_TOKEN or locally with --dry-run.
 */
import { execSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');

export function determineBump(commitMessages) {
  let bump = null;
  for (const raw of commitMessages) {
    const msg = raw.trim();
    if (!msg || /\[skip release\]/i.test(msg)) continue;
    if (/^[a-z]+(\([^)]+\))?!:/.test(msg) || /\bBREAKING CHANGE:/m.test(msg)) {
      return 'major';
    }
    if (/^feat(\([^)]+\))?:/.test(msg)) {
      bump = 'minor';
    } else if (/^(fix|perf|refactor)(\([^)]+\))?:/.test(msg) && bump === null) {
      bump = 'patch';
    }
  }
  return bump;
}

export function bumpSemver(current, bump) {
  const match = /^(\d+)\.(\d+)\.(\d+)$/.exec(current.trim());
  if (!match) {
    throw new Error(`Invalid semver string: ${current}`);
  }
  const major = Number(match[1]);
  const minor = Number(match[2]);
  const patch = Number(match[3]);
  switch (bump) {
    case 'major':
      return `${major + 1}.0.0`;
    case 'minor':
      return `${major}.${minor + 1}.0`;
    case 'patch':
      return `${major}.${minor}.${patch + 1}`;
    default:
      return current;
  }
}

export function formatVersionTs(version) {
  return `export const APP_VERSION = '${version}';\n`;
}

function readCurrentVersion() {
  const versionTsPath = path.join(ROOT, 'server', 'src', 'version.ts');
  const content = fs.readFileSync(versionTsPath, 'utf8');
  const match = /APP_VERSION\s*=\s*'(\d+\.\d+\.\d+)'/.exec(content);
  if (!match) {
    throw new Error('Could not parse APP_VERSION from server/src/version.ts');
  }
  return match[1];
}

function getCommitsSinceLastTag() {
  let range = 'HEAD';
  try {
    const lastTag = execSync('git describe --tags --abbrev=0', {
      cwd: ROOT,
      encoding: 'utf8',
      stdio: ['ignore', 'pipe', 'ignore'],
    }).trim();
    if (lastTag) {
      range = `${lastTag}..HEAD`;
    }
  } catch {
    // No tags yet; inspect full history.
  }

  const raw = execSync(`git log ${range} --pretty=format:%B%x1e`, {
    cwd: ROOT,
    encoding: 'utf8',
  });
  return raw
    .split('\x1e')
    .map((entry) => entry.trim())
    .filter(Boolean);
}

function writeJsonVersion(relPath, nextVersion) {
  const fullPath = path.join(ROOT, relPath);
  const pkg = JSON.parse(fs.readFileSync(fullPath, 'utf8'));
  pkg.version = nextVersion;
  fs.writeFileSync(fullPath, `${JSON.stringify(pkg, null, 2)}\n`, 'utf8');
}

function updateReleasesManifest(nextVersion, commits) {
  const manifestPath = path.join(ROOT, 'releases.json');
  const manifest = fs.existsSync(manifestPath)
    ? JSON.parse(fs.readFileSync(manifestPath, 'utf8'))
    : { latest: nextVersion, releases: [] };

  manifest.latest = nextVersion;
  manifest.releases.unshift({
    version: nextVersion,
    tag: `v${nextVersion}`,
    date: new Date().toISOString().slice(0, 10),
    highlights: commits.map((c) => c.split(/\r?\n/)[0]).slice(0, 20),
  });
  fs.writeFileSync(manifestPath, `${JSON.stringify(manifest, null, 2)}\n`, 'utf8');
}

function writeGithubOutput(key, value) {
  const outputPath = process.env.GITHUB_OUTPUT;
  if (outputPath) {
    fs.appendFileSync(outputPath, `${key}=${value}\n`, 'utf8');
  }
}

function main() {
  const dryRun = process.argv.includes('--dry-run');
  const currentVersion = readCurrentVersion();
  const commits = getCommitsSinceLastTag();
  const bump = determineBump(commits);

  if (!bump) {
    console.log(`No release-worthy conventional commits since ${currentVersion}.`);
    writeGithubOutput('released', 'false');
    return;
  }

  const nextVersion = bumpSemver(currentVersion, bump);
  const tag = `v${nextVersion}`;
  console.log(`Computed ${bump} bump: ${currentVersion} -> ${nextVersion} (${tag})`);

  if (!dryRun) {
    fs.writeFileSync(
      path.join(ROOT, 'server', 'src', 'version.ts'),
      formatVersionTs(nextVersion),
      'utf8',
    );
    writeJsonVersion('server/package.json', nextVersion);
    writeJsonVersion('package.json', nextVersion);
    updateReleasesManifest(nextVersion, commits);
  }

  writeGithubOutput('released', 'true');
  writeGithubOutput('version', nextVersion);
  writeGithubOutput('tag', tag);
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main();
}
