# DESIGN.md — Tudu Liquid Glass Design System Contract

> **Visual Reference:** Grounded directly in the read-only HTML baseline at `Design html baseline/stitch_tudu_calm_productivity_app/` and the Pill-First UI/UX & Motion Architecture.
> **Machine-Readable Tokens:** [tokens/tudu.tokens.json](tokens/tudu.tokens.json) (W3C DTCG 2025.10).

---

## 1. Visual Philosophy & Non-Negotiables
- **Calm, Institutional, Zero-Neon:** Matte 2D content cards with `20dp` rounded corners and crisp `1dp` hairline borders (`rgba(255,255,255,0.06)` dark / `#C7C6CB` at 40% light). No heavy drop shadows on content cards; elevation comes from surface stepping and hairline rims.
- **Material 3 Boundary:** Material 3 is allowed strictly internally (`implementation` only, never `api`) inside `:core:designsystem` to power vetted interaction mechanics. `composeApp` and all feature UI modules remain 100% Material-3-free, and `material-icons-extended` is forbidden everywhere (use custom Canvas `TuduIcons`). See [docs/UI_UX_GUIDELINES.md](docs/UI_UX_GUIDELINES.md) for the universal primitive contract.
- **Typography (`Inter` + Tabular Numerals):** Bundle `Inter` (`400, 500, 600, 700`) via Compose Resources. Every countdown timer, overtime stopwatch, CAD currency figure, date count, and chart axis MUST enforce `fontFeatureSettings = "tnum"`.
- **Theme Polarity:** Ship **Dark Charcoal** + **Light Porcelain** + **System** toggle (plus high-contrast accessibility option).
- **Zero Pie/Donut Charts:** Spend Stats strictly uses Cleveland–McGill-ranked linear bullet bars, cumulative pace lines, 100% horizontal pill strips, and aligned horizontal/vertical bars with CVD-safe hues and 45° diagonal hatching.

---

## 2. Authoritative Color Tokens (Extracted from Stitch Baseline + CVD-Safe Finance)

### Dark Charcoal (Primary)
| Token | Hex / Value | Stitch HTML Source Role |
|---|---|---|
| `bgOuter` | `#0D0E11` | `surface-container-lowest` (outermost frame / scrim base) |
| `bgCanvas` | `#121316` | `surface` / `background` (root viewport canvas; non-pure-black) |
| `bgSurfaceLow` | `#1B1B1F` | `surface-container-low` (HTML `.matte-card` fill) |
| `bgSurface1` | `#1F1F23` | `surface-container` (PRD card surface, active timeline card, glass dock base) |
| `bgSurface2` | `#292A2D` | `surface-container-high` (frosted pills, chips, icon circles) |
| `bgSurface3` | `#343538` | `surface-container-highest` (active tab lens, progress tracks) |
| `borderHairline` | `rgba(255,255,255,0.06)` | `.matte-card` 1dp border (`outline-variant` `#444749` at 15–30%) |
| `borderGlassRim` | `rgba(255,255,255,0.14)` | Crisp `1dp` lighter outer outline on translucent pills (`0.16` on active pills) |
| `textPrimary` | `#E3E2E6` | `on-surface` (body/headings; `#FFFFFF` reserved for hero timer/inverted CTA) |
| `textSecondary` | `#C4C7C9` | `on-surface-variant` (subtitles, timestamps, metadata) |
| `textMuted` | `#9E9FA2` | Calm neutral silver (lifted from `#8E9193` for WCAG 2.2 AA `>=4.5:1` across `bgSurface1..3` & APCA `>=49`) |
| `accentPrimary` | `#C0C7D5` | `secondary` (calm slate-silver focus/pace accent) |
| `priorityPin` | `#F2BE71` | `tertiary-fixed-dim` (muted amber pin, `+02:14` overtime, `N Pending` dot) |
| `priorityUrgent` | `#FFB4AB` | `error` (muted rose overdue pill w/ `#93000A` at 35% bg) |
| `timerActive` | `#D4DAE6` | Calm frosted slate-white active focus block progress & highlight (replaces neon violet) |
| `financeSafe` | `#A3D1C4` | Desaturated sage-teal under-budget / safe-to-spend (CVD-safe lightness separation; replaces neon cyan) |
| `financeWarn` | `#F2BE71` | Overtime stopwatch & pace caution (muted amber) |
| `financeOver` | `#D48682` | Desaturated terracotta-rose over-budget deficit & 45°-hatched overrun tail (anchored to Stitch `#C97A7E`, lifted for AA; hatch `rgba(201,122,126,0.25)`) |
| `financeBanked` | `#85A5CC` | Desaturated steel-blue banked annual savings / rollover surplus (replaces bright ice-cyan) |

### Light Porcelain
| Token | Hex / Value | Stitch HTML Source Role |
|---|---|---|
| `bgCanvas` | `#F9F9FF` | `surface` / `background` (Porcelain canvas) |
| `bgSurface1` | `#FFFFFF` | `surface-container-lowest` (matte cards) |
| `bgSurfaceLow` | `#F0F3FF` | `surface-container-low` (readout strip, Banked YTD pill) |
| `bgSurface2` | `#E7EEFE` | `surface-container` (bottom nav dock glass base) |
| `bgSurface3` | `#DCE2F3` | `surface-container-highest` (active tab lens, tracks) |
| `borderHairline` | `rgba(199,198,203,0.40)` | `outline-variant` (`#C7C6CB` at 40%) |
| `textPrimary` | `#151C27` | `on-surface` (deep slate ink; `#000000` for primary CTA) |
| `textSecondary` | `#46464A` | `on-surface-variant` |
| `textMuted` | `#5B5D62` | Calm slate outline (darkened from `#76777B` to pass WCAG 2.2 AA `>=5.0:1` across all porcelain surfaces) |
| `accentPrimary` | `#354F73` | Calm institutional slate-navy focus anchor |
| `priorityPin` | `#945B00` | Pinned high-priority golden-ochre (CVD-separated from over-budget crimson) |
| `priorityUrgent` | `#9E1420` | Overdue & critical alerts (deep institutional burgundy) |
| `timerActive` | `#2D3748` | Monochrome charcoal-slate active focus block accent |
| `financeSafe` | `#3A665E` | Under-budget / safe-to-spend (Stitch sage-teal) |
| `financeWarn` | `#945B00` | Overtime & pace caution (golden-ochre) |
| `financeOver` | `#9E1420` | Over-budget & 45°-hatched tail (`rgba(186,26,26,0.14)`) |
| `financeBanked` | `#304962` | Banked annual savings (`on-tertiary-fixed-variant` + `#AFC9E8`) |

> **Baseline Reconciliation Note:** Stitch's `tudu_spend_stats_dark/code.html` rendered cards at `12px` (`rounded-xl`) and `tudu_spend_ledger` at `16px` (`rounded-2xl`); Tudu v1 standardizes all primary content cards to **`20dp`** per the PRD and Tasks/Focus/Light Stats screens.

---

## 3. Liquid Glass & Floating Navigation Chrome
- **Surface Recipe (No Top Specular Highlight Line):**
  - Every pill and dock surface uses a **pure translucent tinted backdrop** paired with a **crisp `1dp` lighter outer outline** (`borderGlassRim`). Do **not** draw top-of-pill specular highlight lines.
  - Dark Dock & Pills: `#1F1F23` at `72%–78%` alpha, `20–24dp` backdrop blur (graceful frosted fallback on older Android), `1dp` lighter outer outline `rgba(255,255,255,0.14)`.
  - Active Tab Lens: `rgba(255,255,255,0.12)` dark / `rgba(220,226,243,0.80)` light with subtle `1dp` outer outline (`rgba(255,255,255,0.16)` dark).
  - Light Porcelain Glass: `bgSurface2` at `70%` alpha with `20dp` blur + `180%` saturation and a crisp `1dp` lighter outer outline.
- **Floating Left-Shifted Pill Navbar & Primary Action:**
  - Bottom-anchored **floating left-shifted pill navbar** with **active-only labels** (inactive tabs display icon only; active tab expands smoothly to reveal its label).
  - Paired on **Tasks** and **Spend** with a separate **`56dp` circular `+` pill** (`CircleShape`, `width == height`) separated by a clean gap on the trailing side.
  - Lower Nav Pill: `60dp` tall, `6dp` padding around `48dp`-tall tab capsules (`R_inner = 24dp`, `R_outer = 30dp`), strictly clearing Android's `48×48dp` touch target.
- **Compact Floating Active Timer Mini-Bar:**
  - When a Focus session is active off-tab, float a compact mini-bar above the nav pill showing the block title, tabular `MM:SS` countdown (`tnum`), and direct Pause/Resume control, using the same translucent tinted backdrop + `1dp` lighter outer outline.
- **Bottom Sheet Corners:** `28dp` (`rounded-t-[28px]`).

---

## 4. `AppMotionScheme` — Verified Unit-Mass Spring Physics (`m = 1.0`)

Defined directly in `mobile/core/designsystem` using `androidx.compose.animation.core.spring(dampingRatio, stiffness)` (zero Material 3 dependency). Wrap with `LocalReducedMotion` so all spatial springs degrade to instant snaps when Android `ANIMATOR_DURATION_SCALE == 0f` or iOS Reduce Motion is active.

| Token | Category | Damping (`ζ`) | Stiffness (`k`) | Settle (1%) | Primary Choreography |
|---|---|---:|---:|---:|---|
| `spatialFast` | Expressive | `0.6` | `800f` | `221 ms` | Active nav capsule glide, priority pin snap, `PillPressIndication` (`0.97f`) |
| `spatialDefault` | Expressive | `0.8` | `380f` | `326 ms` | Dock expand (`D0 → D1/D2`), Block-End Decision Sheet rise, card expand |
| `spatialSlow` | Expressive | `0.8` | `200f` | `449 ms` | Ledger ↔ Stats viewport transition, midnight archive reveal |
| `standardFast` | Standard | `0.9` | `1400f` | `137 ms` | Checkbox ring fill, chip toggles, quick-extend pill tap |
| `standardDefault` | Standard | `0.9` | `700f` | `194 ms` | Dock collapse (`D2/D1 → D0`), list re-sort, inbox swipe-merge |
| `effectsFast` | Critical | `1.0` | `3800f` | `108 ms` | Nav pill fade-out on drag/IME open, 8% press ink-wash |
| `effectsDefault` | Critical | `1.0` | `1600f` | `166 ms` | Modal scrim opacity, overtime amber rim glow, theme crossfade |
| `effectsSlow` | Critical | `1.0` | `800f` | `234 ms` | Chart highlight dim-out, empty-state reveal |

- **Hyperbolic Overdrag Resistance:** `y(Δ) = 48 * (1 - 1 / (0.55 * Δ / 48 + 1))` dp (`d_max = 48dp`).
- **Three-Phase State Deferral:** All animated offsets, drag deltas, and chart scrub positions MUST be read inside Layout/Draw lambdas (`Modifier.offset { }`, `Modifier.graphicsLayer { }`, `Modifier.drawWithCache { }`).
