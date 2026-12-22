# DESIGN.md — Tudu Liquid Glass Design System Contract

> **Visual Reference:** Grounded directly in the read-only HTML baseline at `Design html baseline/`, the Obsidian Charcoal & Full-Stack UI/UX Upgrade (Phases 1–6), and the Tactile UI/UX Engine Overhaul (`mobile/tactile/`).
> **Brand Identity & App Icon:** [brand/BRAND_KIT.md](brand/BRAND_KIT.md) & [brand/brand-tokens.json](brand/brand-tokens.json) (Selected **Triad Monolith** emblem wired into `mobile/androidApp/src/main/res/` + archived explorations in `brand/rejected/`).
> **Machine-Readable Tokens:** [tokens/tudu.tokens.json](tokens/tudu.tokens.json) (W3C DTCG 2025.10 with `com.hyder.tudu.spring`, `shape`, `glass`, `haptic` `$extensions`), compiled to immutable Kotlin constants (`TactileTokens.kt`) in `:tactile:tokens` via `scripts/generate-tokens.mjs` (`npm run tokens:generate` / `npm run tokens:check`). Zero runtime JSON parsing.

---

## 1. Visual Philosophy & Non-Negotiables
- **Calm, Institutional, Zero-Neon:** Matte 2D content cards with `20dp` rounded corners and crisp `1dp` hairline borders (`#2C2E35` dark / `#E6E4EC` light). **Zero drop shadows** on content cards; elevation comes strictly from surface stepping and hairline rims.
- **100% Zero Material 3 Everywhere:** Material 3 (`androidx.compose.material3`, `compose.material3`, `compose-material3`) and `material-icons-extended` are completely removed from `:core:designsystem` (`TuduSlider` is rebuilt purely on `compose.foundation`) and forbidden across ALL `mobile/` modules (`:tactile:*`, `:core:designsystem`, `:composeApp`, `:androidApp`, `:feature*`), enforced by `scripts/lint-arch.mjs`. Use custom Canvas `TuduIcons`. See [docs/UI_UX_GUIDELINES.md](docs/UI_UX_GUIDELINES.md) for the universal primitive contract.
- **Typography (`Inter` + Tabular Numerals + `monoSm`):** Bundle `Inter` (`400, 500, 600, 700`) via Compose Resources. Every countdown timer, overtime stopwatch, CAD currency figure, date count, badge count, and chart axis MUST enforce `fontFeatureSettings = "tnum"`. `monoSm` (`FontFamily.Monospace`, `12sp`, `FontWeight.Medium`, `tnum`) is used for structured readouts and IDs/metrics.
- **Theme Polarity & Accessibility:** Ship **Obsidian Charcoal (Dark)**, **Light Porcelain (Light)**, and **System** polarity modes, plus **High-Contrast** variants (`DarkHighContrastColors`, `LightHighContrastColors`).
- **Zero Pie/Donut Charts:** Spend Stats strictly uses Cleveland–McGill-ranked linear bullet bars, cumulative pace lines, 100% horizontal pill strips, and aligned horizontal/vertical bars with CVD-safe hues and 45° diagonal hatching.

---

## 2. Authoritative Color Tokens (`tokens/tudu.tokens.json` & `AppTheme.kt`)

### Obsidian Charcoal (Dark — Primary)
| Token | Hex / Value | Role |
|---|---|---|
| `bgOuter` / `bgCanvas` | `#0B0B0D` | Root viewport canvas & outer frame |
| `bgSurfaceLow` | `#121316` | Subtle recessed surface container |
| `bgSurface1` | `#18191C` | Primary matte card surface, pill base, sheet base |
| `bgSurface2` | `#232429` | Nested strips, inner pills, chips, active tab lens |
| `bgSurface3` | `#2C2E35` | Progress tracks, elevated pressed fills |
| `borderHairline` | `#2C2E35` | `1dp` matte card & divider hairline |
| `borderOutline` / `borderOutlineVariant` / `borderGlassRim` | `#5C5D65` | Crisp `1dp` outer outline on translucent pills & rims (`2dp` on `D1`/`D2` composer housing) |
| `textPrimary` | `#F4F5F7` | Body/headings (`textHero` `#FFFFFF` for hero timer) |
| `textSecondary` | `#C4C7CE` | Subtitles, timestamps, metadata |
| `textMuted` | `#9B9EA6` | Muted labels, inactive dock icons |
| `primaryAction` | `#ECEEF2` | Monochrome inverted primary CTA fill (`onPrimaryAction` `#0B0B0D`) |
| `accentPrimary` / `priorityAccent` / `priorityPin` / `financeWarn` | `#C4D0E0` | Cool steel-silver priority & pace accent (`priorityContainer` `#20252E`) |
| `sagePositive` / `financeSafe` | `#74B490` | Institutional sage under-budget / safe / completed (`sageContainer` `#16261E`) |
| `alertAccent` / `priorityUrgent` / `financeOver` | `#C2A6BC` | Desaturated mauve-ash overdue, destructive & overrun (`alertContainer` / `priorityUrgentContainer` `#261F25`, `financeOverHatch` `#C2A6BC40`) |
| `slateFocus` / `timerActive` / `financeBanked` | `#849EC4` | Institutional slate-blue active focus ring, selected tags & banked savings (`slateContainer` `#19212C`) |
| `glassDockBase` | `#18191CF2` | Floating dock translucent base (`95%` alpha) |
| `glassActiveLens` | `#232429` | Active gliding capsule inside floating dock |

### Dark High Contrast (`DarkHighContrastColors` overrides)
| Token | Hex / Value |
|---|---|
| `borderHairline` | `#474A54` |
| `borderOutline` / `borderOutlineVariant` / `borderGlassRim` | `#838590` |
| `textPrimary` | `#FFFFFF` |
| `textSecondary` | `#DCE0E8` |
| `textMuted` | `#B8BBC4` |
| `glassDockBase` | `#18191CFA` |
| `glassActiveLens` | `#2C2E35` |

### Light Porcelain (Light)
| Token | Hex / Value | Role |
|---|---|---|
| `bgOuter` | `#F1F0F5` | Outer frame tint |
| `bgCanvas` | `#F9F9FF` | Porcelain root viewport canvas |
| `bgSurfaceLow` | `#F4F4FA` | Subtle recessed container |
| `bgSurface1` | `#FFFFFF` | Primary matte card surface, pill base |
| `bgSurface2` | `#F1F0F5` | Nested strips, inner pills, active tab lens |
| `bgSurface3` | `#E6E4EC` | Tracks, pressed fills |
| `borderHairline` | `#E6E4EC` | `1dp` matte card & divider hairline |
| `borderOutline` / `borderOutlineVariant` / `borderGlassRim` | `#D5D3DA` | Crisp `1dp` outer outline on translucent pills & rims |
| `textPrimary` | `#1B1B1F` | Deep ink body/headings (`textHero` `#000000`) |
| `textSecondary` | `#444348` | Subtitles, metadata |
| `textMuted` | `#5F5E62` | Muted labels, inactive dock icons |
| `primaryAction` | `#1B1B1F` | Inverted primary CTA fill (`onPrimaryAction` `#FFFFFF`) |
| `accentPrimary` / `priorityAccent` / `priorityPin` / `financeWarn` | `#566370` | Slate-grey priority & pace (`priorityContainer` `#EAEEF2`) |
| `sagePositive` / `financeSafe` | `#1F6B4C` | Deep institutional sage (`sageContainer` `#E3F2EC`) |
| `alertAccent` / `priorityUrgent` / `financeOver` | `#6C2847` | Deep institutional plum-burgundy (`alertContainer` / `priorityUrgentContainer` `#F6E9EF`, `financeOverHatch` `#6C284733`) |
| `slateFocus` / `timerActive` / `financeBanked` | `#1F4D8F` | Deep institutional slate-blue (`slateContainer` `#E5EEFA`) |
| `glassDockBase` | `#FFFFFFF2` | Floating dock translucent base |
| `glassActiveLens` | `#F1F0F5` | Active gliding capsule inside floating dock |

### Light High Contrast (`LightHighContrastColors` overrides)
| Token | Hex / Value |
|---|---|
| `borderHairline` | `#A8A6B0` |
| `borderOutline` / `borderOutlineVariant` / `borderGlassRim` | `#6E6D74` |
| `textPrimary` | `#0B0B0D` |
| `textSecondary` | `#2B2B30` |
| `textMuted` | `#47464B` |
| `glassDockBase` | `#FFFFFFFA` |
| `glassActiveLens` | `#E6E4EC` |

---

## 3. Concentric Geometry, Radii & Typography Scale

### Concentric Corner Radii (`AppShapes` & `tokens/tudu.tokens.json`)
| Token | Value | Usage |
|---|---|---|
| `sheetOuter` | `36dp` | Frosted `D1`/`D2` composer housing wrapping content + embedded nav footer |
| `dockOuter` | `30dp` | Token outer dock radius |
| `sheetTop` | `28dp` | Top corners of bottom sheets |
| `nestedStrip` | `24dp` | Nested strips inside composer/cards (`dockInnerTab` also `24dp`) |
| `card` | `20dp` | Primary matte content cards (`TuduMatteCard`, `TuduGroupedCard`) |
| `popover` | `16dp` | Dropdown & help popovers |
| `subRow` | `14dp` | Compact settings/list rows (`COMPACT_LIST`) |
| `subCard` | `12dp` | Nested sub-cards, rectangular segmented switchers, text fields |
| `segment` | `8dp` | Inner lens of compact rectangular segmented switchers |
| `checkbox` | `6dp` | Square checkbox rounding |
| `pill` | `9999dp` / `CircleShape` | Task rows, subtask connector rows, interactive pills, dock capsule, circular FAB |

### Typography Scale (`AppTypography`, `Inter` bundled + `tnum` on numerics)
- `timerHero`: `44sp / 48sp`, SemiBold, `-0.8sp`, `tnum`
- `displayLg`: `32sp / 38sp`, SemiBold, `-0.6sp`, `tnum`
- `headlineLg`: `24sp / 30sp`, SemiBold, `-0.35sp`
- `headlineMd`: `20sp / 26sp`, SemiBold, `-0.2sp`
- `headlineSm`: `18sp / 24sp`, Medium, `-0.15sp`
- `titleLg`: `16sp / 22sp`, SemiBold
- `titleMd`: `15sp / 20sp`, Medium
- `bodyLg`: `16sp / 24sp`, Normal
- `bodyMd`: `14sp / 20sp`, Normal
- `bodySm`: `13sp / 18sp`, Normal
- `labelLg`: `13sp / 18sp`, Medium, `0.1sp`, `tnum`
- `labelMd`: `12sp / 16sp`, Medium, `0.2sp`, `tnum`
- `labelSm`: `11sp / 14sp`, Medium, `0.25sp`, `tnum`
- `monoSm`: `12sp / 16sp`, `FontFamily.Monospace`, Medium, `tnum`

---

## 4. 4-Tier Liquid Glass, 4-Tab Concentric Dock & Component Patterns
- **Surface Recipe & Real AGSL/SkSL 4-Tier Liquid Glass (`:tactile:compose`):**
  - Every pill and dock surface uses a **pure translucent tinted backdrop** paired with a **crisp `1dp` outer outline** (`borderOutline` / `borderGlassRim`). Do **not** draw top-of-pill specular highlight lines.
  - Glass blur tokens: `darkBlurRadius = 22dp`, `lightBlurRadius = 20dp`, `sheetBlurRadius = 40dp`, `dockGlassBlurRadius = 18dp`, `modalBackdropBlurRadius = 7dp`, `hairlineWidth = 1dp` (honoring `LocalReducedTransparency` / `LocalSupportsGlassBlur`).
  - **4-Tier Runtime Pipeline:** `HIGH` (API 33+ lens-after-blur AGSL/SkSL `RuntimeShader` with `TORIC`/`SMOOTH`/`DROPLET` rim profiles + motion-gated dispersion) → `BALANCED` → `FROSTED_BLUR` (API 31–32) → `STATIC_MATTE` (API 29–30, High Contrast, `Solid` clarity, or severe thermal throttling), coordinated by `LiquidGlassBackdropState` and `AndroidGlassEnvironment` (`PowerManager` thermal headroom + `WindowManager.isCrossWindowBlurEnabled` + `AccessibilityManager.isHighContrastTextEnabled`).
  - **Light Porcelain APCA Scrim Floor & Glass Clarity:** Light Porcelain glass surfaces enforce strict contrast scrim floors (`0.82` regular / `0.86` adaptive / `0.90` tinted / `0.98` solid) clearing **APCA `|Lc| >= 75`** and **WCAG `>= 4.5:1`** over worst-case dark scrolling backdrops. Users can select **Glass Clarity** (`Regular | Tinted | Solid`) in `Menu → Settings`.
  - **Continuous G² Geometry:** `ContinuousSquircleShape` renders exact G² curvature-continuous 60% smoothing, and `ConcentricShape` derives inner corner radii dynamically from `LocalConcentricContainerRadius`.
  - **Root-Scoped Glass Overlays (`TuduModalOverlayHost` & `TuduAnchoredDropdownOverlay`):** All modals, pickers, dialogs, and anchored glass dropdowns (`TuduAnchoredDropdownOverlay`) render through `LocalTuduModalOverlayHost` / `TuduOverlayModal` as siblings above the live glass backdrop with true frosted blur, spring animation, and `NavigationBackHandler` predictive back support.
- **4-Tab Concentric Floating Dock (`Tasks | Focus | Spend | Menu`):**
  - `TuduTab` defines 4 tabs: `TASKS`, `FOCUS`, `SPEND`, `MENU`, with horizontal top-level tab swipe via `HorizontalPager` and a 1:1 drag-synced `FloatingNavPill` active lens tracking the pager offset continuously.
  - **Continuous `FloatingNavPill` Morph:** A single `FloatingNavPill` instance continuously morphs between the resting `56dp` 4-tab nav bar (`4dp` internal padding, `48dp` tab capsules clearing the `48×48dp` minimum touch target; active tab reveals icon + label while inactive tabs stay icon-only, with optional tabular badge counts) and the compressed `48dp` composer nav bar, driven by the `dockComposer` category in `TuduAnimationEngine`. Token constants in `AppSpacing` reserve `dockNavHeight = 60dp`, `dockInternalPadding = 6dp`.
  - **`1:1` Circular Icon-Only Tab Invariant:** `resolveIconOnlyTabSize` enforces strict square/circular icon-only tabs (`48dp` resting, `40dp` compressed composer).
  - **Menu Subpages:** Use directional transitions when navigating into/out of Menu subpages and slide the floating bottom dock out vertically while inside a subpage.
  - **Centered vs. Contextual FAB:** On **Focus** and **Menu**, the 4-tab nav pill rests centered alone. On **Tasks** (`ADD_GEOMETRIC`) and **Spend** (`ADD_CARD`), it pairs with a separate circular contextual FAB (`TuduPillSize.FAB` `56dp` diameter in `ConcentricLiquidGlassDock.kt`; design baseline `60dp`).
- **Frosted `D1`/`D2` Concentric Composer Sheets (`36dp` `sheetOuter`):**
  - When `isComposerOpen && composerContent != null`, a single concentric `36dp` frosted housing (`bgSurface1` at `86%` alpha, `2dp` `borderOutline` rim) wraps BOTH the composer content (up to `92%` height with scroll when `composerIsFullHeight` and a progressive top/bottom vertical fade mask inside scrollable `D1`/`D2` composer sheets) AND an embedded footer row containing: the morphed compressed icon-only `FloatingNavPill`, optional contextual `composerFooterAction` pill, animated primary submit pill, and circular `×` close pill.
  - Predictive back via `NavigationBackHandler` cleanly closes the open composer.
- **Active Focus Timer Mini-Bar:**
  - Floating full-width pill above the resting dock when a Focus block is active off-tab, featuring the block title, tabular `MM:SS` readout, and a **`36dp` circular Canvas progress ring** (`2.5dp` stroke in `slateFocus`, shifting to `alertAccent` on overtime) wrapping the inline Pause/Play button inside a `48dp` hit target.
- **Pill-Shaped Task Rows, Chip Flow, Dropdowns, Icons & Pickers:**
  - Task rows render as rounded full pills (`CircleShape` / `9999dp`) with tightened `8dp` vertical list spacing; tasks with subtasks support two-tap expansion revealing indented `TuduSubtaskConnectorRow` pill rows with `↳` (`SUBDIRECTORY_ARROW`) connectors.
  - Wrapped chip groups (Base Tags, Server Controls) use `TuduChipFlowRow` with `compactVerticalApron` to eliminate double vertical apron spacing.
  - Full-width `TuduDropdown` rows use `spreadContent` for left-aligned labels and right-aligned chevrons.
  - The custom Canvas `SYNC` icon uses symmetric dual arcs.
  - Date and time inputs use `TuduDatePickerModal` and `TuduTimePickerModal` (zero freeform text-field dates/times). `TuduDatePickerModal` features unique Calendar animations: directional month slide + `0.97f` depth scale + fade + spring-gliding day selection indicator. `TuduTimePickerModal` offers 3 quick presets (`9:00 AM`, `2:00 PM`, `6:00 PM`) plus editable Hour/Minute controls separated by a pixel-centered colon. Both Date and Time pickers share a unified bottom-left `Clear` text button.

---

## 5. `TuduAnimationEngine`, Physics Kernel & Haptics (`:tactile:*`)

All motion is centralized in `:tactile:compose` via **`TuduAnimationEngine`** (`LocalTuduAnimationEngine`), backed by pure Kotlin analytical physics in `:tactile:physics` (`AnalyticalSpring`, `ExponentialDecayProjector`, `HyperbolicRubberBand`, `ImpulseVelocityTracker`, `G2SquircleGeometry`) and immutable tokens in `:tactile:tokens`. Updating a preset inside `TuduAnimationEngine` propagates everywhere automatically.

- **8 Single-Source-of-Truth Motion Categories:** `buttons`, `pages`, `popups`, `dockComposer`, `calendar`, `lists`, `numerics`, `feedback`.
- **Verified Unit-Mass Spring Physics (`m = 1.0`, zero Material 3 dependency):** All spatial and effects springs honor `LocalReducedMotion` and degrade to instant `snap()` when Android `ANIMATOR_DURATION_SCALE == 0f` or iOS Reduce Motion is active.

| Token | Category | Damping (`ζ`) | Stiffness (`k`) | Settle (1%) | Primary Choreography |
|---|---|---:|---:|---:|---|
| `spatialFast` | Expressive | `0.6` | `800f` | `221 ms` | Active nav capsule glide, priority pin snap, `PillPressIndication`, `TuduSwitch` stretch |
| `spatialDefault` | Expressive | `0.8` | `380f` | `326 ms` | Dock morph (`D0 → D1/D2`), Block-End Decision Sheet rise, card expand |
| `spatialSlow` | Expressive | `0.8` | `200f` | `449 ms` | Ledger ↔ Stats viewport transition, midnight archive reveal |
| `standardFast` | Standard | `0.9` | `1400f` | `137 ms` | Checkbox ring fill, chip toggles, chevron rotation |
| `standardDefault` | Standard | `0.9` | `700f` | `194 ms` | Dock collapse (`D2/D1 → D0`), list re-sort, inbox swipe-merge |
| `effectsFast` | Critical | `1.0` | `3800f` | `108 ms` | Nav pill fade-out on drag/IME open, 8% press ink-wash |
| `effectsDefault` | Critical | `1.0` | `1600f` | `166 ms` | Modal scrim opacity, overtime rim glow, theme crossfade |
| `effectsSlow` | Critical | `1.0` | `800f` | `234 ms` | Chart highlight dim-out, empty-state reveal |

- **4-Tier LRA Haptics (`:tactile:haptics`):** `TactileHapticsEngine` exposes 8 semantic `HapticToken` values over a 4-tier Samsung/Android LRA capability ladder (API 36+ `BasicEnvelopeBuilder` PWLE envelopes → probed `VibrationEffect.Composition` / predefined clicks with `USAGE_TOUCH` / `USAGE_ALARM` → zero-permission One UI HAL constants → legacy/ERM buzz protection) with a **`30 ms` `HapticDebounceGate`** for continuous scrubbing.
- **Hyperbolic Overdrag Resistance (`HyperbolicRubberBand`):** `y(Δ) = 48 * (1 - 1 / (0.55 * Δ / 48 + 1))` dp (`d_max = 48dp`).
- **Three-Phase State Deferral:** All animated offsets, drag deltas, and chart scrub positions MUST be read inside Layout/Draw lambdas (`Modifier.offset { }`, `Modifier.graphicsLayer { }`, `Modifier.drawWithCache { }`).
