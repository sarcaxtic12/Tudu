# Tudu Brand Identity & Full Vector Kit

Official brand guide and asset inventory for **Tudu** (`com.hyder.tudu`). Every vector mark in `brand/` was constructed programmatically in pure mathematical geometry (zero rasterized AI image generation) using Tudu's own `G2SquircleGeometry` (`smoothing = 0.60`), `tokens/tudu.tokens.json` color tokens, and bundled `Inter` font outlines.

---

## 1. Selected Emblem: Concept C: Triad Monolith

**Live Android Integration:**
- `mobile/androidApp/src/main/res/drawable/ic_launcher_background.xml`
- `mobile/androidApp/src/main/res/drawable/ic_launcher_foreground.xml`
- `mobile/androidApp/src/main/res/drawable/ic_launcher_monochrome.xml`
- `mobile/androidApp/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- `mobile/androidApp/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`
- `mobile/androidApp/src/main/AndroidManifest.xml` (`android:icon` & `android:roundIcon`)

**Master Vector Kit:** `brand/selected/triad-monolith/`

### Why Triad Monolith Won
1. **Non-Lettermark Distinctiveness:** Avoids generic `T` monograms while remaining immediately recognizable as a bespoke productivity and personal finance instrument.
2. **Three-Pillar Architecture:** Three precision-sliced planes represent **Tasks**, **Focus**, and **Spend** unified inside a single balanced square monolith.
3. **Micro-Scale Legibility:** Bold `62.2px` primary diagonal mass and `21.2px` parallel `45 deg` channels stay crisp down to `16px-24px` status-bar, notification, and favicon sizes, outperforming thin-stroke marks.
4. **Native Design-System Continuity:** Shares the exact `G2SquircleGeometry` (`smoothing = 0.60`), matte hairline-rim surface recipe, zero drop shadows, and Obsidian Charcoal / Light Porcelain polarity of `:tactile:compose` and `:core:designsystem`.

### Why Other Concepts Were Archived (`brand/rejected/`)
- **`concept-0-concentric-t-capsule/`:** Clean pill-dock monogram, but too close to a generic `T` initial icon.
- **`concept-a-concentric-aperture/`:** Strong Liquid Glass + FAB reference, but its hollow frame carries lower silhouette distinction at small notification sizes.
- **`concept-b-cadence-orbit/`:** Expressive stepped horological arc, but leans primarily toward Focus/timer imagery rather than balancing Tasks, Focus, and Spend equally.

---

## 2. Geometry & Optical Rules

- **Master Canvas:** `512 x 512` (`viewBox="0 0 512 512"`).
- **Concentric G2 Squircle Shell:**
  - Outer tile: `512 x 512`, `R = 114px`, `smoothing = 0.60`.
  - Inner matte plate: `28px` concentric inset (`456 x 456`), `R = 86px`, `smoothing = 0.60`, crisp hairline rim, zero drop shadow.
- **Triad Monolith Mark:**
  - Centered `228 x 228px` envelope (`x, y in [142, 370]`).
  - Parallel `45 deg` cuts along `x + y = 438, 468, 556, 586` producing a `62.23px` ascending center ribbon and `21.21px` channels.
  - Uniform `22px` circular vertex fillets.
  - Max radial reach `148.2px` <= `156.44px` (`66dp` safe zone on `108dp` Android 17 Adaptive Icon viewport), preventing clipping under Squircle, Circle, Rounded Square, and Teardrop masks.
- **Clear Space:** Maintain at least `25%` of emblem width around unframed marks and horizontal lockups.

---

## 3. Official Color System (Synced with `tokens/tudu.tokens.json`)

### Obsidian Charcoal (Dark: Primary)
| Role | Token | Hex | WCAG Contrast vs `#18191C` |
|---|---|---|---:|
| Outer Frame / Canvas | `bgOuter` / `bgCanvas` | `#0B0B0D` |: |
| Recessed Surface | `bgSurfaceLow` | `#121316` |: |
| Primary Matte Plate | `bgSurface1` | `#18191C` |: |
| Hairline Border | `borderHairline` | `#2C2E35` |: |
| Outer Outline / Rim | `borderOutline` | `#5C5D65` |: |
| Emblem Primary Planes | `textPrimary` | `#F4F5F7` | **16.11:1** (AAA) |
| Emblem Keystone Accent | `slateFocus` | `#849EC4` | **6.42:1** (AA+) |

### Light Porcelain (Light)
| Role | Token | Hex | WCAG Contrast vs `#FFFFFF` |
|---|---|---|---:|
| Outer Frame Tint | `bgOuter` | `#F1F0F5` |: |
| Canvas | `bgCanvas` | `#F9F9FF` |: |
| Primary Matte Plate | `bgSurface1` | `#FFFFFF` |: |
| Hairline Border | `borderHairline` | `#E6E4EC` |: |
| Outer Outline / Rim | `borderOutline` | `#D5D3DA` |: |
| Emblem Primary Planes | `textPrimary` | `#1B1B1F` | **17.17:1** (AAA) |
| Emblem Keystone Accent | `slateFocus` | `#1F4D8F` | **8.35:1** (AAA) |

### Monochrome / Android 13-17 Themed Icons
- Single solid ink fill (`#000000` in `ic_launcher_monochrome.xml`, dynamically tinted by the OS wallpaper palette; `#F4F5F7` on dark and `#1B1B1F` on light for print/watermarks).

---

## 4. Typography & Bundled Fonts

Tudu standardizes on **Inter** bundled directly in the repository (zero external CDN fetches):
- `mobile/core/designsystem/src/commonMain/composeResources/font/inter_regular.ttf` (`400`)
- `mobile/core/designsystem/src/commonMain/composeResources/font/inter_medium.ttf` (`500`)
- `mobile/core/designsystem/src/commonMain/composeResources/font/inter_semibold.ttf` (`600`)
- `mobile/core/designsystem/src/commonMain/composeResources/font/inter_bold.ttf` (`700`)

**Lockup Specification:**
- **Wordmark (`Tudu`):** `Inter SemiBold (600)`, tight negative tracking (`-0.028em`).
- **Descriptor (`TASKS · FOCUS · SPEND`):** `Inter Medium (500)`, uppercase, wide tracking (`+0.14em`), muted ink (`#9B9EA6` dark / `#5F5E62` light).
- **Numerics:** Enforce `fontFeatureSettings = "tnum"` on all timers, currency figures, version tags, and metrics.
- All wordmark `.svg` assets in `brand/` embed exact vector `<path>` glyph outlines extracted from the bundled `Inter` TTFs so they render identically in GitHub, browsers, Affinity Designer, and Figma without requiring local font installation.

---

## 5. Usage Guardrails
- **Do not** add drop shadows, neon glows, or glossy top-highlight stripes to the icon or lockup.
- **Do not** rotate, skew, or change the `45 deg` slice angle of Triad Monolith.
- **Do not** introduce colors outside the Obsidian Charcoal / Light Porcelain `TactileTokens` palette.
