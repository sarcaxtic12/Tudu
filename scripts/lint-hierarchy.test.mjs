import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';
import { auditHierarchy } from './lint-hierarchy.mjs';

function makeTempRepo(files) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'tudu-hierarchy-lint-'));
  for (const [rel, content] of Object.entries(files)) {
    const full = path.join(dir, rel);
    fs.mkdirSync(path.dirname(full), { recursive: true });
    fs.writeFileSync(full, content, 'utf8');
  }
  return dir;
}

test('auditHierarchy catches Modifier.composed, legacy shims, raw animations, scroll anchors, and dead buttons', () => {
  const root = makeTempRepo({
    'mobile/composeApp/src/commonMain/kotlin/BadScreen.kt': `
      import androidx.compose.ui.composed
      import androidx.compose.ui.window.Popup
      fun Bad() {
        val m = Modifier.composed { this }.onGloballyPositioned { }
        val s = spring<Float>()
        val x = AppTheme.motion.effectsFast
        TuduPill(onClick = {})
        Modifier.verticalScrollFadeMask()
        val r = RuntimeShader("")
      }
    `,
  });
  try {
    const violations = auditHierarchy(root);
    const rules = new Set(violations.map((v) => v.rule));
    assert.ok(rules.has('NO-MODIFIER-COMPOSED'));
    assert.ok(rules.has('NO-LEGACY-OVERLAYS'));
    assert.ok(rules.has('NO-SCROLL-RECOMP-ANCHORS'));
    assert.ok(rules.has('ENGINE-ANIMATION-ONLY'));
    assert.ok(rules.has('NO-DEAD-BUTTONS'));
    assert.ok(rules.has('NO-LEGACY-SHIMS'));
    assert.ok(rules.has('ENGINE-BLUR-LAYERING'));
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test('auditHierarchy catches mobile->server sync entity drift', () => {
  const root = makeTempRepo({
    'mobile/composeApp/src/commonMain/kotlin/com/hyder/tudu/data/local/RoomSyncLocalStore.kt': `
      val e = SyncOutboxEntity(entityType = "phantom_entity")
    `,
    'server/src/routes/syncRoutes.ts': `const entities = ['task'];`,
    'server/src/storage/syncRepo.ts': `switch(m.entity_type) { case 'task': break; }`,
  });
  try {
    const violations = auditHierarchy(root);
    assert.equal(violations.filter((v) => v.rule === 'SYNC-ENTITY-PARITY').length, 2);
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test('auditHierarchy passes cleanly on live Tudu repository', () => {
  const violations = auditHierarchy();
  assert.deepEqual(violations, []);
});
