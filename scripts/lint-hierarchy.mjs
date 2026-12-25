#!/usr/bin/env node
/**
 * Mechanical Engine Hierarchy, Anti-Deprecation & Sync-Contract Fitness Gate for Tudu.
 *
 * Enforces that mobile UI and sync code use the latest `:tactile:*` and `:core:designsystem`
 * engines instead of deprecated wrappers, hand-rolled overlays/shaders, dead buttons, or
 * drifted mobile<->server sync entity contracts.
 *
 * Documentation & extension guide: docs/ENGINE_HIERARCHY_AND_TESTING.md
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const DEFAULT_ROOT = path.resolve(__dirname, '..');

const IGNORED_DIRS = new Set([
  '.git',
  'node_modules',
  'dist',
  'build',
  '.gradle',
  '.kotlin',
  'Design html baseline',
]);

function walkKotlinFiles(dir, callback) {
  if (!fs.existsSync(dir)) return;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (IGNORED_DIRS.has(entry.name)) continue;
    const fullPath = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      walkKotlinFiles(fullPath, callback);
    } else if (entry.isFile() && entry.name.endsWith('.kt')) {
      callback(fullPath);
    }
  }
}

function toPosixRel(root, fullPath) {
  return path.relative(root, fullPath).split(path.sep).join('/');
}

function isCommentLine(trimmed) {
  return trimmed.startsWith('//') || trimmed.startsWith('*') || trimmed.startsWith('/*');
}

export function auditHierarchy(root = DEFAULT_ROOT) {
  const violations = [];
  const report = (rule, relPath, lineNum, detail, remediation) => {
    violations.push({
      rule,
      file: relPath,
      line: lineNum,
      detail,
      remediation,
    });
  };

  const mobileDir = path.join(root, 'mobile');
  const legacyShimPatterns = [
    { name: 'verticalScrollFadeMask', regex: /\bverticalScrollFadeMask\b/ },
    { name: 'glassBackdropSource', regex: /\bglassBackdropSource\b/ },
    { name: 'LocalGlassBackdropLayer', regex: /\bLocalGlassBackdropLayer\b/ },
    { name: 'pillPressFeedback', regex: /\bpillPressFeedback\b/ },
    { name: 'SettingsViewModel', regex: /\bSettingsViewModel\b/ },
    { name: 'PendingInboxSheet', regex: /\bPendingInboxSheet\b/ },
  ];

  walkKotlinFiles(mobileDir, (fullPath) => {
    const rel = toPosixRel(root, fullPath);
    const isTestFile =
      rel.includes('/src/commonTest/') ||
      rel.includes('/src/jvmTest/') ||
      rel.includes('/src/test/') ||
      rel.includes('/src/androidTest/');
    if (isTestFile) return;

    const isComposeAppMain = rel.startsWith('mobile/composeApp/src/commonMain/');
    const content = fs.readFileSync(fullPath, 'utf8');
    const lines = content.split(/\r?\n/);

    lines.forEach((line, idx) => {
      const trimmed = line.trim();
      if (isCommentLine(trimmed)) return;
      const lineNum = idx + 1;

      // 1. Zero Modifier.composed anywhere in mobile/
      if (/\bcomposed\s*\{/.test(line) || /import\s+androidx\.compose\.ui\.composed\b/.test(line)) {
        report(
          'NO-MODIFIER-COMPOSED',
          rel,
          lineNum,
          `Legacy Modifier.composed detected: ${trimmed}`,
          'Migrate to ModifierNodeElement + Modifier.Node (see docs/ENGINE_HIERARCHY_AND_TESTING.md).',
        );
      }

      // 2. Zero RoundedCornerShape anywhere in mobile/ production code
      if (/\bRoundedCornerShape\b/.test(line)) {
        report(
          'NO-ROUNDED-CORNER-SHAPE',
          rel,
          lineNum,
          `Raw RoundedCornerShape detected: ${trimmed}`,
          'Use ContinuousSquircleShape, ConcentricShape, CircleShape, or AppTheme.shapes.',
        );
      }

      // 3. Zero retired legacy wrappers / deleted ViewModels
      for (const { name, regex } of legacyShimPatterns) {
        if (regex.test(line)) {
          report(
            'NO-LEGACY-SHIMS',
            rel,
            lineNum,
            `Retired legacy symbol '${name}' referenced`,
            'Use the latest :tactile:compose / :core:designsystem primitive (curvedScrollEdgeFade, pillMotionFeedback, MenuViewModel).',
          );
        }
      }

      if (!isComposeAppMain) return;

      // 4. composeApp must use LocalTuduAnimationEngine — never AppTheme.motion, raw spring/tween/keyframes, or animateContentSize
      if (/\bAppTheme\.motion\b/.test(line)) {
        report(
          'ENGINE-ANIMATION-ONLY',
          rel,
          lineNum,
          `Legacy AppTheme.motion referenced in composeApp`,
          'Use LocalTuduAnimationEngine.current presets with .toComposeSpec(LocalTactileReducedMotion.current).',
        );
      }
      if (/\b(?:spring|tween|keyframes)\s*(?:<[^>]+>)?\s*\(/.test(line)) {
        report(
          'ENGINE-ANIMATION-ONLY',
          rel,
          lineNum,
          `Hardcoded Compose animation spec in composeApp: ${trimmed}`,
          'Select a centralized preset from LocalTuduAnimationEngine.current.',
        );
      }
      if (/\banimateContentSize\s*\(/.test(line)) {
        report(
          'ENGINE-ANIMATION-ONLY',
          rel,
          lineNum,
          `Legacy animateContentSize used in composeApp`,
          'Use TuduBottomAnchoredMorphLayout or TuduAnimationEngine-driven AnimatedVisibility.',
        );
      }

      // 5. composeApp must never use onGloballyPositioned (causes scroll recomposition thrash)
      if (/\bonGloballyPositioned\b/.test(line)) {
        report(
          'NO-SCROLL-RECOMP-ANCHORS',
          rel,
          lineNum,
          `Direct onGloballyPositioned in composeApp: ${trimmed}`,
          'Use rememberAnchorBoundsHolder() + Modifier.trackAnchorBounds(...) or TuduDropdown / TuduDoublePillDropdown.',
        );
      }

      // 6. Low-level blur/shader APIs belong strictly in :tactile:compose
      if (/\b(?:RuntimeShader|RenderEffect|BlurEffect|createPlatformBlurRenderEffect)\b/.test(line)) {
        report(
          'ENGINE-BLUR-LAYERING',
          rel,
          lineNum,
          `Low-level shader/blur API used directly in composeApp: ${trimmed}`,
          'Move blur/shader implementation into :tactile:compose:glass and call Modifier.liquidGlassBackdropBlur / liquidGlassSurface.',
        );
      }

      // 7. composeApp must route overlays through TuduModalOverlayHost, never raw Popup/Dialog
      if (/import\s+androidx\.compose\.ui\.window\.(?:Popup|Dialog)\b/.test(line)) {
        report(
          'NO-LEGACY-OVERLAYS',
          rel,
          lineNum,
          `Legacy window Popup/Dialog imported in composeApp`,
          'Use TuduFloatingSheetModal, TuduFloatingDialogModal, TuduConfirmationDialog, or TuduAnchoredDropdownOverlay.',
        );
      }

      // 8. Flag unmapped no-op onClick = {} buttons (ignoring explicit scrim tap-eaters)
      if (/\bonClick\s*=\s*\{\s*\}/.test(line) && !/intentional-noop/.test(line)) {
        const prevWindow = lines.slice(Math.max(0, idx - 4), idx + 1).join(' ');
        const isScrimTapEater = prevWindow.includes('indication = null');
        if (!isScrimTapEater) {
          report(
            'NO-DEAD-BUTTONS',
            rel,
            lineNum,
            `Empty onClick = {} handler detected: ${trimmed}`,
            'Wire a real action or mark intentional scrim/gate with // intentional-noop.',
          );
        }
      }

      // 9. Modal dismiss contract: TuduFloatingSheetModal / TuduFloatingDialogModal cannot have empty onDismiss = {} unless marked mandatory-gate
      if (/\bonDismiss\s*=\s*\{\s*\}/.test(line) && !/mandatory-gate/.test(line)) {
        const contextWindow = lines.slice(Math.max(0, idx - 3), idx + 6).join(' ');
        if (!contextWindow.includes('dismissOnBackdropTap = false')) {
          report(
            'MODAL-DISMISS-CONTRACT',
            rel,
            lineNum,
            `Modal has empty onDismiss = {} without mandatory-gate / dismissOnBackdropTap = false`,
            'Wire a real dismiss callback and close affordance (showCloseButton = true / TuduModalCloseButton).',
          );
        }
      }
    });
  });

  // 10. Mobile <-> Server Sync Entity Contract Parity
  const roomStorePath = path.join(
    root,
    'mobile/composeApp/src/commonMain/kotlin/com/hyder/tudu/data/local/RoomSyncLocalStore.kt',
  );
  const syncRoutesPath = path.join(root, 'server/src/routes/syncRoutes.ts');
  const syncRepoPath = path.join(root, 'server/src/storage/syncRepo.ts');

  if (fs.existsSync(roomStorePath) && fs.existsSync(syncRoutesPath) && fs.existsSync(syncRepoPath)) {
    const roomContent = fs.readFileSync(roomStorePath, 'utf8');
    const routesContent = fs.readFileSync(syncRoutesPath, 'utf8');
    const repoContent = fs.readFileSync(syncRepoPath, 'utf8');

    const outboxEntities = new Set();
    for (const m of roomContent.matchAll(/entityType\s*=\s*"([a-z_]+)"/g)) {
      outboxEntities.add(m[1]);
    }
    if (roomContent.includes('entityType = ENTITY_TYPE_USER_SETTINGS')) {
      outboxEntities.add('user_settings');
    }
    if (roomContent.includes('entityType = ENTITY_TYPE_USER_MERCHANT_RULE')) {
      outboxEntities.add('user_merchant_rule');
    }

    for (const entityType of outboxEntities) {
      if (!routesContent.includes(`'${entityType}'`)) {
        report(
          'SYNC-ENTITY-PARITY',
          'server/src/routes/syncRoutes.ts',
          1,
          `Mobile sync_outbox enqueues '${entityType}' which is missing from server syncRoutes.ts schema`,
          `Add '${entityType}' to syncMutationSchema in server/src/routes/syncRoutes.ts.`,
        );
      }
      if (!repoContent.includes(`case '${entityType}'`)) {
        report(
          'SYNC-ENTITY-PARITY',
          'server/src/storage/syncRepo.ts',
          1,
          `Mobile sync_outbox enqueues '${entityType}' which has no push case in server/src/storage/syncRepo.ts`,
          `Implement case '${entityType}' in server/src/storage/syncRepo.ts.`,
        );
      }
    }
  }

  return violations;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const violations = auditHierarchy(DEFAULT_ROOT);
  if (violations.length > 0) {
    console.error(`Hierarchy & engine fitness lint FAILED with ${violations.length} violation(s):`);
    for (const v of violations) {
      console.error(`  - [${v.rule}] ${v.file}:${v.line} — ${v.detail}`);
      console.error(`    Fix: ${v.remediation}`);
    }
    process.exit(1);
  }
  console.log(
    'Hierarchy & engine fitness lint PASSED (0 violations across Modifier.Node, Tactile Engine, overlays, anchors, dead buttons, and sync parity).',
  );
}
