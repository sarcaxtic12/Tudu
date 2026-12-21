#!/usr/bin/env node
/**
 * Build-time W3C DTCG 2025.10 token generator for Tudu.
 * Reads tokens/tudu.tokens.json and generates immutable Kotlin constants in
 * mobile/tactile/tokens/src/commonMain/kotlin/com/hyder/tudu/tactile/tokens/TactileTokens.kt.
 *
 * Usage:
 *   node scripts/generate-tokens.mjs          # Write generated Kotlin file
 *   node scripts/generate-tokens.mjs --check  # Verify zero drift (exits 1 on mismatch)
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');
const DEFAULT_TOKENS_PATH = path.join(ROOT, 'tokens', 'tudu.tokens.json');
const DEFAULT_OUTPUT_PATH = path.join(
  ROOT,
  'mobile',
  'tactile',
  'tokens',
  'src',
  'commonMain',
  'kotlin',
  'com',
  'hyder',
  'tudu',
  'tactile',
  'tokens',
  'TactileTokens.kt',
);

/**
 * Converts a CSS/DTCG hex color (#RRGGBB or #RRGGBBAA) into Android/Compose ARGB 0xAARRGGBBL literal.
 */
export function hexToComposeArgbLiteral(hex) {
  if (typeof hex !== 'string' || !hex.startsWith('#')) {
    throw new Error(`Invalid hex color token: ${String(hex)}`);
  }
  const raw = hex.slice(1).toUpperCase();
  if (raw.length === 6) {
    return `0xFF${raw}L`;
  }
  if (raw.length === 8) {
    // DTCG/CSS uses #RRGGBBAA; Compose Color(Long) expects 0xAARRGGBB.
    const rgb = raw.slice(0, 6);
    const alpha = raw.slice(6, 8);
    return `0x${alpha}${rgb}L`;
  }
  throw new Error(`Unsupported hex color length (${raw.length}): ${hex}`);
}

export function parseDimensionFloat(dimValue) {
  if (typeof dimValue !== 'string') {
    throw new Error(`Invalid dimension token: ${String(dimValue)}`);
  }
  const match = dimValue.trim().match(/^(-?\d+(?:\.\d+)?)(dp|sp|px)?$/i);
  if (!match) {
    throw new Error(`Cannot parse dimension value: ${dimValue}`);
  }
  const num = Number(match[1]);
  return Number.isInteger(num) ? `${num}.0f` : `${num}f`;
}

export function formatFloat(val) {
  if (typeof val !== 'number' || !Number.isFinite(val)) {
    throw new Error(`Invalid numeric token: ${String(val)}`);
  }
  return Number.isInteger(val) ? `${val}.0f` : `${val}f`;
}

export function formatDouble(val) {
  if (typeof val !== 'number' || !Number.isFinite(val)) {
    throw new Error(`Invalid numeric token: ${String(val)}`);
  }
  return Number.isInteger(val) ? `${val}.0` : `${val}`;
}

export function generateKotlinTokens(tokens) {
  const darkColors = tokens?.color?.dark ?? {};
  const lightColors = tokens?.color?.light ?? {};
  const radius = tokens?.radius ?? {};
  const spacing = tokens?.spacing ?? {};
  const glass = tokens?.glass ?? {};
  const typography = tokens?.typography?.scale ?? {};
  const ext = tokens?.$extensions ?? {};
  const spring = ext['com.hyder.tudu.spring'];
  const shape = ext['com.hyder.tudu.shape'];
  const glassExt = ext['com.hyder.tudu.glass'];
  const hapticExt = ext['com.hyder.tudu.haptic'];

  if (!spring || !shape || !glassExt || !hapticExt) {
    throw new Error('Missing required W3C DTCG $extensions (spring, shape, glass, haptic)');
  }

  const lines = [
    '// GENERATED FILE — DO NOT EDIT DIRECTLY.',
    '// Source of truth: tokens/tudu.tokens.json (W3C DTCG 2025.10).',
    '// Regenerate via: npm run tokens:generate',
    'package com.hyder.tudu.tactile.tokens',
    '',
    'data class SpringTokenSpec(',
    '    val dampingRatio: Float,',
    '    val stiffness: Float,',
    ')',
    '',
    'data class HapticTokenSpec(',
    '    val intensity: Float,',
    '    val sharpness: Float,',
    ')',
    '',
    'object TactileTokens {',
    '    object DarkColors {',
  ];

  for (const [key, entry] of Object.entries(darkColors)) {
    lines.push(`        const val ${key}: Long = ${hexToComposeArgbLiteral(entry.$value)}`);
  }
  lines.push('    }', '', '    object LightColors {');

  for (const [key, entry] of Object.entries(lightColors)) {
    lines.push(`        const val ${key}: Long = ${hexToComposeArgbLiteral(entry.$value)}`);
  }
  lines.push('    }', '', '    object RadiusDp {');

  for (const [key, entry] of Object.entries(radius)) {
    lines.push(`        const val ${key}: Float = ${parseDimensionFloat(entry.$value)}`);
  }
  lines.push('    }', '', '    object SpacingDp {');

  for (const [key, entry] of Object.entries(spacing)) {
    lines.push(`        const val ${key}: Float = ${parseDimensionFloat(entry.$value)}`);
  }
  lines.push('    }', '', '    object TypographySp {');

  for (const [key, entry] of Object.entries(typography)) {
    lines.push(`        const val ${key}: Float = ${parseDimensionFloat(entry.$value)}`);
  }
  lines.push('    }', '', '    object Glass {');

  for (const [key, entry] of Object.entries(glass)) {
    lines.push(`        const val ${key}Dp: Float = ${parseDimensionFloat(entry.$value)}`);
  }
  lines.push(
    `        const val darkRegularAlpha: Float = ${formatFloat(glassExt.darkRegularAlpha)}`,
    `        const val darkTintedAlpha: Float = ${formatFloat(glassExt.darkTintedAlpha)}`,
    `        const val lightRegularAlpha: Float = ${formatFloat(glassExt.lightRegularAlpha)}`,
    `        const val lightAdaptiveDarkAlpha: Float = ${formatFloat(glassExt.lightAdaptiveDarkAlpha)}`,
    `        const val lightTintedAlpha: Float = ${formatFloat(glassExt.lightTintedAlpha)}`,
    `        const val solidAlpha: Float = ${formatFloat(glassExt.solidAlpha)}`,
    `        const val rimBevelWidthDp: Float = ${formatFloat(glassExt.rimBevelWidthDp)}`,
    `        const val refractionIndex: Float = ${formatFloat(glassExt.refractionIndex)}`,
    `        const val dispersionMaxStrength: Float = ${formatFloat(glassExt.dispersionMaxStrength)}`,
    `        const val fresnelBaseReflectance: Float = ${formatFloat(glassExt.fresnelBaseReflectance)}`,
    `        const val sminBlendRadiusDp: Float = ${formatFloat(glassExt.sminBlendRadiusDp)}`,
    '    }',
    '',
    '    object Shape {',
    `        const val cornerSmoothing: Float = ${formatFloat(shape.cornerSmoothing)}`,
    `        const val concentricFallbackMinDp: Float = ${formatFloat(shape.concentricFallbackMinDp)}`,
    `        const val dockOuterArchDp: Float = ${formatFloat(shape.dockOuterArchDp)}`,
    `        const val dockInnerInsetDp: Float = ${formatFloat(shape.dockInnerInsetDp)}`,
    `        const val dockNavHeightDp: Float = ${formatFloat(shape.dockNavHeightDp)}`,
    `        const val dockInternalPaddingDp: Float = ${formatFloat(shape.dockInternalPaddingDp)}`,
    `        const val composerNavHeightDp: Float = ${formatFloat(shape.composerNavHeightDp)}`,
    '    }',
    '',
    '    object Spring {',
  );

  const springKeys = [
    'spatialExpressiveFast',
    'spatialExpressiveDefault',
    'spatialExpressiveSlow',
    'spatialStandardFast',
    'spatialStandardDefault',
    'spatialStandardSlow',
    'effectsFast',
    'effectsDefault',
    'effectsSlow',
  ];
  for (const key of springKeys) {
    const spec = spring[key];
    if (!spec) throw new Error(`Missing spring token: ${key}`);
    lines.push(
      `        val ${key}: SpringTokenSpec = SpringTokenSpec(dampingRatio = ${formatFloat(spec.dampingRatio)}, stiffness = ${formatFloat(spec.stiffness)})`,
    );
  }
  lines.push(
    `        const val overdragMaxDp: Float = ${formatFloat(spring.overdrag.dMaxDp)}`,
    `        const val overdragResistance: Float = ${formatFloat(spring.overdrag.resistance)}`,
    `        const val iosNormalDecayRate: Double = ${formatDouble(spring.decay.iosNormalRate)}`,
    `        const val iosFastDecayRate: Double = ${formatDouble(spring.decay.iosFastRate)}`,
    `        const val iosNormalFrictionMultiplier: Float = ${formatFloat(spring.decay.iosNormalFriction)}`,
    `        const val iosFastFrictionMultiplier: Float = ${formatFloat(spring.decay.iosFastFriction)}`,
    '    }',
    '',
    '    object Haptic {',
    `        const val minScrubCooldownMs: Long = ${Math.round(hapticExt.minScrubCooldownMs)}L`,
  );

  for (const [key, spec] of Object.entries(hapticExt.tokens ?? {})) {
    lines.push(
      `        val ${key}: HapticTokenSpec = HapticTokenSpec(intensity = ${formatFloat(spec.intensity)}, sharpness = ${formatFloat(spec.sharpness)})`,
    );
  }

  lines.push('    }', '}', '');
  return lines.join('\n');
}

export function runGenerator({
  tokensPath = DEFAULT_TOKENS_PATH,
  outputPath = DEFAULT_OUTPUT_PATH,
  checkOnly = false,
} = {}) {
  const raw = fs.readFileSync(tokensPath, 'utf8');
  const parsed = JSON.parse(raw);
  const generated = generateKotlinTokens(parsed);

  if (checkOnly) {
    if (!fs.existsSync(outputPath)) {
      return { ok: false, reason: `Missing generated token file: ${outputPath}` };
    }
    const existing = fs.readFileSync(outputPath, 'utf8').replace(/\r\n/g, '\n');
    if (existing !== generated) {
      return {
        ok: false,
        reason: 'Token drift detected: TactileTokens.kt does not match tokens/tudu.tokens.json. Run `npm run tokens:generate`.',
      };
    }
    return { ok: true, reason: 'Token parity verified (0 drift).' };
  }

  fs.mkdirSync(path.dirname(outputPath), { recursive: true });
  fs.writeFileSync(outputPath, generated, 'utf8');
  return { ok: true, reason: `Generated ${path.relative(ROOT, outputPath)}` };
}

const isDirectRun =
  process.argv[1] &&
  path.resolve(process.argv[1]) === path.resolve(fileURLToPath(import.meta.url));

if (isDirectRun) {
  const checkOnly = process.argv.includes('--check');
  const result = runGenerator({ checkOnly });
  if (!result.ok) {
    console.error(result.reason);
    process.exit(1);
  }
  console.log(result.reason);
}
