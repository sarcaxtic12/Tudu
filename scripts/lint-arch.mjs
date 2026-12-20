#!/usr/bin/env node
/**
 * Deterministic architectural & boundary fitness gate for Tudu.
 * Checks:
 *  (a) Material 3 boundary:
 *      - material-icons-extended / compose.materialIconsExtended are forbidden in ALL mobile UI modules
 *        (including mobile/core/designsystem).
 *      - Material 3 imports/deps are allowed strictly internally inside mobile/core/designsystem/
 *        and forbidden in mobile/composeApp/ and mobile/feature* modules.
 *      - mobile/core/designsystem/build.gradle.kts must NEVER expose Material 3 via api(...).
 *  (b) Zero hardcoded secrets or personal local host paths across tracked repo files.
 *  (c) Zero process.env reads in server/src outside server/src/config.ts and server/src/index.ts.
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');

const IGNORED_DIRS = new Set([
  '.git',
  'node_modules',
  'dist',
  'build',
  '.gradle',
  '.kotlin',
  'Design html baseline',
]);

const TEXT_EXTENSIONS = new Set([
  '.ts',
  '.js',
  '.mjs',
  '.cjs',
  '.kt',
  '.kts',
  '.xml',
  '.json',
  '.toml',
  '.yml',
  '.yaml',
  '.sh',
  '.service',
  '.md',
  '.properties',
]);

const violations = [];

function walk(dir, callback) {
  if (!fs.existsSync(dir)) return;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (IGNORED_DIRS.has(entry.name)) continue;
    const fullPath = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      walk(fullPath, callback);
    } else if (entry.isFile()) {
      const ext = path.extname(entry.name);
      if (TEXT_EXTENSIONS.has(ext) || entry.name === '.gitignore' || entry.name === '.env.example') {
        callback(fullPath);
      }
    }
  }
}

function toPosixRel(fullPath) {
  return path.relative(ROOT, fullPath).split(path.sep).join('/');
}

function report(rule, relPath, lineNum, detail) {
  violations.push(`[${rule}] ${relPath}:${lineNum} — ${detail}`);
}

const MATERIAL3_PATTERNS = [
  /androidx\.compose\.material3/i,
  /material-icons-extended/i,
  /compose\.material3/i,
  /compose\.materialIconsExtended/i,
  /compose-material3/i,
];

const MATERIAL_ICONS_EXTENDED_PATTERNS = [
  /material-icons-extended/i,
  /compose\.materialIconsExtended/i,
];

const MATERIAL3_API_LEAK_PATTERN = /\bapi\s*\([^)]*(?:material3|compose\.material3|compose-material3)/i;

const SECRET_AND_PATH_PATTERNS = [
  { name: 'Google API key', regex: /AIza[0-9A-Za-z_-]{35}/ },
  { name: 'GitHub PAT', regex: /\b(?:ghp_[0-9A-Za-z]{36}|github_pat_[0-9A-Za-z_]{22,})\b/ },
  { name: 'Private key header', regex: /-----BEGIN [A-Z ]*PRIVATE KEY-----/ },
  { name: 'Hardcoded 64-hex TUDU_API_TOKEN', regex: /TUDU_API_TOKEN\s*=\s*[0-9a-f]{32,}/i },
  { name: 'Personal Windows path', regex: /[A-Za-z]:\\Users\\[A-Za-z0-9._-]+\\/ },
  { name: 'Personal Documents path', regex: /[A-Za-z]:\\Documents\\Projects\\/i },
];

const ALLOWED_PROCESS_ENV_FILES = new Set([
  'server/src/config.ts',
  'server/src/index.ts',
]);

walk(ROOT, (fullPath) => {
  const rel = toPosixRel(fullPath);
  const content = fs.readFileSync(fullPath, 'utf8');
  const lines = content.split(/\r?\n/);

  // Rule (a): Material 3 boundary across mobile UI modules
  const isDesignSystem = rel.startsWith('mobile/core/designsystem/');
  const isConsumerMobileUi =
    rel.startsWith('mobile/composeApp/') ||
    rel.startsWith('mobile/feature');

  if ((isDesignSystem || isConsumerMobileUi) && (rel.endsWith('.kt') || rel.endsWith('.kts'))) {
    lines.forEach((line, idx) => {
      const trimmed = line.trim();
      if (trimmed.startsWith('//') || trimmed.startsWith('*')) return;
      if (isDesignSystem) {
        for (const pattern of MATERIAL_ICONS_EXTENDED_PATTERNS) {
          if (pattern.test(line)) {
            report('NO-MATERIAL-ICONS', rel, idx + 1, `Forbidden material-icons-extended reference: ${trimmed}`);
          }
        }
        if (rel === 'mobile/core/designsystem/build.gradle.kts' && MATERIAL3_API_LEAK_PATTERN.test(line)) {
          report('NO-MATERIAL3-API-LEAK', rel, idx + 1, `Material 3 must use implementation(), never api(): ${trimmed}`);
        }
      } else {
        for (const pattern of MATERIAL3_PATTERNS) {
          if (pattern.test(line)) {
            report('NO-MATERIAL3', rel, idx + 1, `Forbidden Material 3 reference: ${trimmed}`);
          }
        }
      }
    });
  }

  // Rule (b): Zero hardcoded secrets or personal local paths (skip this script itself)
  if (rel !== 'scripts/lint-arch.mjs') {
    lines.forEach((line, idx) => {
      for (const { name, regex } of SECRET_AND_PATH_PATTERNS) {
        if (regex.test(line)) {
          report('NO-SECRETS-OR-LOCAL-PATHS', rel, idx + 1, `Matched ${name}`);
        }
      }
    });
  }

  // Rule (c): Zero process.env reads in server/src outside config.ts & index.ts
  if (rel.startsWith('server/src/') && rel.endsWith('.ts') && !ALLOWED_PROCESS_ENV_FILES.has(rel)) {
    lines.forEach((line, idx) => {
      if (/\bprocess\.env\b/.test(line)) {
        report('CONFIG-BOUNDARY', rel, idx + 1, 'Direct process.env read outside config.ts/index.ts');
      }
    });
  }
});

if (violations.length > 0) {
  console.error(`Architectural lint FAILED with ${violations.length} violation(s):`);
  for (const v of violations) {
    console.error(`  - ${v}`);
  }
  process.exit(1);
}

console.log('Architectural lint PASSED (0 violations across Material 3, secrets/paths, and config boundaries).');
