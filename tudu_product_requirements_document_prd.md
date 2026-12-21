# Tudu — Product Requirements Document (PRD)

## 1. Overview & Vision
**Tudu** (`com.hyder.tudu`) is a calm, institutional, offline-first personal productivity and Canadian finance Android application (390×844 primary viewport) unifying daily task execution, structured focus sessions, mindful spending, and self-hosted workspace controls under a single distraction-free interface.

- **Core Philosophy:** Calm, institutional clarity. Zero neon accents, zero cluttered grids, zero manipulative gamification, and **100% Zero Material 3** across the entire mobile codebase.
- **Target Platform:** Android 17 (`compileSdk = 37`, `minorApiLevel = 1`, KMP + Compose Multiplatform 1.13.0) with a compilable `iosMain` stub, backed by a single-process Node.js 22+ LTS (`node:sqlite` WAL) self-hosted server.
- **Visual Language:** Matte 2D content cards (`20dp` corner radius, crisp `1dp` hairline borders, zero drop shadows), G² curvature-continuous `ContinuousSquircleShape` / `ConcentricShape` geometry, `Inter` with strict tabular numerals (`tnum`) for all timers/dates/currency, and a unified 4-tab concentric **Liquid Glass** navigation dock powered by a real 4-tier AGSL/SkSL shader pipeline.
- **Themes & Glass Clarity:**
  - **Obsidian Charcoal (Dark — Primary):** Canvas `#0B0B0D`, primary matte cards `#18191C`, nested surfaces `#232429`, crisp off-white typography `#F4F5F7`.
  - **Light Porcelain (Light):** Canvas `#F9F9FF`, pure white matte cards `#FFFFFF`, deep ink typography `#1B1B1F`, enforcing **APCA `|Lc| >= 75` / WCAG `>= 4.5:1`** scrim floors (`0.82` regular / `0.86` adaptive / `0.90` tinted / `0.98` solid).
  - **High-Contrast Modes:** Dedicated `DarkHighContrastColors` and `LightHighContrastColors` overrides, plus user-selectable **Glass Clarity** (`Regular | Tinted | Solid`) in `Menu → Settings`.

---

## 2. Information Architecture & Navigation
Tudu is organized around a persistent **4-Tab Bottom-Anchored Concentric Liquid Glass Dock** (`Tasks | Focus | Spend | Menu`) supporting horizontal `HorizontalPager` swipe and a single-instance `FloatingNavPill` that continuously morphs between resting `56dp` (`4dp` internal padding) and compressed `48dp` composer states:
1. **Tasks** — Daily priority execution, subtask expansion, unscheduled defaults, and calibration archive (paired with contextual `ADD_GEOMETRIC` circular FAB).
2. **Focus** — Structured time-blocking, round-robin/focus execution, Break Bank, and live overtime decision sheet (centered dock).
3. **Spend** — Chronological CAD integer-cents ledger, daily rollover budgeting, notification capture inbox, and zero-pie-chart analytics (paired with contextual `ADD_CARD` circular FAB).
4. **Menu Hub** — `Profile`, `Account` (with safe on-demand **Clear Cache**), `Self-Hosted Setup`, optional `Server Controls`, `Preferences` (incl. **Glass Clarity**), and `Settings` (dock hides inside Menu subpages).

---

## 3. Core Modules & Features

### 3.1 Tab 1: Tasks
- **Purpose:** Capture, estimate, and prioritize daily tasks without visual overwhelm.
- **Key Components:**
  - **Pill-Shaped Task Rows:** Full-pill rows (`CircleShape`, `8dp` vertical spacing) with **3-tier priority** (`High`, `Medium`, `None`), high-priority auto-pinning, and two-tap expansion revealing indented `TuduSubtaskConnectorRow` (`↳`) subtask pills.
  - **Unscheduled Defaults & Pickers:** New tasks default to no due date/time/reminder; 12 `ReminderPreset` options; universal `TuduDatePickerModal` (directional month slide, `0.97f` depth scale, fade, spring-gliding day indicator) and `TuduTimePickerModal` rendered inside `TuduModalOverlayHost`.
  - **Tag Chips:** `TuduTagChip` groups wrapped in `TuduChipFlowRow` with `compactVerticalApron` for consistent spacing.
  - **Archive Summary Pill:** Logical-day cutoff archive comparing `estimated_sec` vs. `actual_active_sec` (Reference-Class Forecasting).
  - **Concentric `D1`/`D2` Composer Housing:** `36dp` frosted housing wrapping the composer and embedded morphed `FloatingNavPill` + submit + close pills.

### 3.2 Tab 2: Focus (Work Segmenter)
- **Purpose:** Execute deep work in structured, interleaved blocks with automatic or custom breaks.
- **Key Components:**
  - **Round-Robin & Focus Modes:** Daily work window with interleaved blocks, drag reorder, and Hybrid Logarithmic block scaling (`68dp–156dp`).
  - **Break Bank & Per-Break Overrides:** Auto-placed Break Connector Pills with custom durations (`5m | 10m | 15m | custom | Skip`) and unused break time banking.
  - **Live Timer & Active Mini-Bar:** Android 17 `Notification.ProgressStyle` Live Updates plus off-tab floating mini-bar with a `36dp` circular Canvas progress ring wrapping the Pause/Play button.
  - **Block-End Decision Sheet:** Frosted `28dp` top-corner bottom sheet (zero drop shadows, zero top specular line) with 3-row compact layout: header context + live tabular `+MM:SS` overtime pill, `Extend v` / `Adjust v` dropdown pills, and full-width monochrome primary CTA.

### 3.3 Tab 3: Spend
- **Top Utility Bar:** Segmented switcher (`Ledger | Stats`), `N Pending` review inbox pill (1-tap `Approve All`, inline category/split editing, ambiguous match diff cards), and month selector in Stats mode.
- **Ledger Mode:** CAD integer-cents (`amount_minor`) rollover hero card with `Day | Week | Month` switcher, horizontal pace bar with pace notch, chronological ledger feed, excluded large purchase pile, and CIBC/Wallet `NotificationListenerService` capture pipeline.
- **Stats Mode (Zero Pie/Donut Charts):** CVD-safe charts with 45° diagonal overrun hatching: (1) Rollover & Banked Savings Hero bullet bar, (2) Cumulative Daily Spend Pace with anti-occlusion scrub header, (3) 100% horizontal category strip + top 5 bars, (4) Top Merchants leaderboard, and (5) 6-Month comparison columns + `Show Excluded` toggle.

### 3.4 Tab 4: Menu Hub
- **Profile & Account:** Synced `user_settings` singleton (`avatar <= 160 KB`), workspace export/import, manual hot SQLite backup (`POST /api/v1/admin/backup`), safe on-demand **Clear Cache** (`clearSyncedLocalCache()` bypassing `sync_outbox`), and Danger Zone actions.
- **Self-Hosted Setup & Server Controls:** Keystore-backed Bearer auth setup and optional `labserver` telemetry backed by isolated `tudu-host-helper`, featuring **Meridian-style live silent auto-polling** (`1s | 5s | 10s | Custom`, default `1s`, no `Manual`) with a 5-minute `SAMPLE_MIN_INTERVAL_MS` throttle (`recordSampleIfDue`) protecting the 24h average ring buffer.
- **Preferences & Settings:** Theme polarity, **Glass Clarity** (`Regular | Tinted | Solid`), High Contrast, Reduced Motion/Transparency, `MenuDensityStyle`, logical day cutoff, Focus settings, and 14 synced Spend Settings.

---

## 4. Universal Tactile Engine & Technical Constraints
- **4-Module Tactile Engine (`mobile/tactile/`):**
  - `:tactile:tokens` — W3C DTCG 2025.10 (`tokens/tudu.tokens.json`) compiled to immutable `TactileTokens.kt` via `scripts/generate-tokens.mjs`.
  - `:tactile:physics` — Pure Kotlin analytical springs, exponential decay projection, hyperbolic rubber-band overdrag (`d_max = 48dp`), impulse velocity tracking, and G² squircle geometry.
  - `:tactile:haptics` — 8 semantic `HapticToken` values over a 4-tier Samsung/Android LRA capability ladder (API 36+ `BasicEnvelopeBuilder` PWLE → probed `VibrationEffect.Composition` → One UI HAL constants → ERM buzz protection) + `30 ms` `HapticDebounceGate`.
  - `:tactile:compose` — Centralized `TuduAnimationEngine` (8 motion categories), `ContinuousSquircleShape` / `ConcentricShape`, 4-tier AGSL/SkSL Liquid Glass (`HIGH` → `BALANCED` → `FROSTED_BLUR` → `STATIC_MATTE`) driven by `LiquidGlassBackdropState` & `AndroidGlassEnvironment`, and root-scoped `TuduModalOverlayHost` with `NavigationBackHandler` predictive back.
- **100% Zero Material 3 Everywhere:** Enforced mechanically by `scripts/lint-arch.mjs` across all `mobile/` modules (`TuduSlider` uses pure `compose.foundation`).
- **Typography & Phase Deferral:** `Inter` with strict `fontFeatureSettings = "tnum"` on all numeric readouts; animated offsets/drag/scrub reads deferred to Layout/Draw phases.
- **Offline-First Storage & Privacy:** Client UUIDv7 PKs, 90-day sliding Room 3 cache with 5-check eviction safety gate bypassing `sync_outbox`, permanent server retention (`node:sqlite` WAL, `synchronous = FULL`), and fail-closed Bearer auth over Tailscale Funnel (`:10000`).
