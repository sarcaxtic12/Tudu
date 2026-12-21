# AI_PROJECT_HANDBOOK.md — Tudu Living Project Handbook

## 1. Mission & Product Summary
**Tudu** (`com.hyder.tudu`) is a calm, offline-first personal productivity and Canadian finance suite unifying **Tasks (Tab 1)**, **Focus / Work Segmenter (Tab 2)**, **Spend Ledger & Stats (Tab 3)**, and **Menu Hub (Tab 4)** in a single Android 17 KMP + Compose Multiplatform client synced to a lightweight self-hosted Node.js 22 + SQLite WAL server on `labserver`.

---

## 2. Phased Delivery Roadmap (Phases 0–6 Complete)

| Phase | Scope | Status & Exit Gate |
|---|---|---|
| **Phase 0** | Monorepo foundation, governance pack, Liquid Glass token contract, buildable `server/` + `mobile/` skeletons, mechanical lints, `ops/*`, path-filtered CI/CD. | **Complete** — `lint:arch`, server typecheck/tests, auto-version tests, clean-context audit green. |
| **Phase 1** | Core `server/` Node 22.14.0 SQLite WAL migrations, UUIDv7 + logical-date engine, transactional `sync_changelog` + `/api/v1/sync/*`, CAD rollover budget engine, and Canadian transaction 12-step normalization + dedup + 3-tier categorization pipeline. | **Complete** — Server sync, budget, and Canadian dedup unit/integration suites passing. |
| **Phase 2** | `:core:designsystem` Liquid Glass theme & concentric dock (initially M3 internal only; now 100% Zero M3 after the Tactile Engine Overhaul), `:shared` engines (`WorkSegmenterEngine`, `BudgetEngine`, `NotificationFilter`, `SyncOrchestrator`, `TuduSyncApiClient`), Room 3 KMP schema, transactional `sync_outbox`, and 95-day 5-check local eviction worker. | **Complete** — Shared engine, contrast/motion geometry, and Room 3 sync/eviction JVM tests passing. |
| **Phase 3** | **Tab 1 (Tasks)** & **Tab 2 (Focus / Work Segmenter)** end-to-end: high-priority pin, recurrence rollover, archive, Round-Robin + Focus scheduler, Hybrid Logarithmic timeline, Android 17 Live Updates Foreground Service, auto-overtime stopwatch + Block-End Decision Sheet, Tab 1 Est vs. Act calibration, and Settings. | **Complete** — End-to-end Tasks/Focus ViewModel tests, undo integrity, and Android live timer verified. |
| **Phase 4** | **Tab 3 (Spend Ledger & Spend Stats)** (zero pie/donut charts: bullet gauge w/ hatched overrun, cumulative pace w/ anti-occlusion scrub, 100% category strip, top merchants, 6-month columns + `Show Excluded`), Android 17 `NotificationListenerService` + Pending Inbox + CIBC CSV import, on-demand `>90d` keyset archive pager, R8 minification & resource shrinking, CI signed release APK publishing, and `labserver` production readiness. | **Complete** — R8 release APK build verified, CI signing/release pipeline wired, `lint:arch` and test suites green. |
| **Phases 5–6** | **Stitch Obsidian Charcoal & Full-Stack UI/UX Upgrade:** Obsidian Charcoal (`#0B0B0D` / `#18191C` / `#232429`) + recalibrated Light Porcelain & High-Contrast palettes; `monoSm` (`tnum`); 4-tab concentric dock (`Tasks \| Focus \| Spend \| Menu`) with `36dp` frosted `D1`/`D2` composer housing, circular progress ring Active Focus Timer mini-bar, pill-shaped task rows w/ two-tap subtask expansion; new primitives (`TuduDoublePillSelector`, `TuduGroupedCard`, `TuduSettingsRow` + `MenuDensityStyle`, `TuduSubtaskConnectorRow`, `TuduDestructivePill`, `TuduTagChip`); **Server SQLite Migration v2** & **Room Migration v3** (`tasks` time/reminder columns, 3-tier priority `High=1/Medium=2/None=3`, expanded `RecurrenceFrequency`, pinned `user_settings` w/ `<= 160 KB` avatar cap); Focus Break Bank & custom per-break overrides; **14 synced Spend Settings**; 4th-tab Menu Hub (`Profile`, `Account`, `Preferences`, `Settings`); fail-closed workspace export/import, spend reset, and manual hot backup endpoints (`GET /api/v1/workspace/export`, `POST /api/v1/workspace/import`, `POST /api/v1/spend/reset`, `POST /api/v1/admin/backup`); authoritative doc reconciliation (Phase 6B). | **Complete** — All 5 authoritative docs reconciled to live code; `lint:arch` and tests verified. *(v2 Year Wrapped remains explicitly deferred.)* |
| **v0.5 Polish** | **UI/UX Polish, Universal Version Pipeline, Pickers & Server Controls:** `package.json`-driven `AppBuildInfo` version footer; unscheduled task defaults (`TaskDraft.toTask(...)`) + 12 `ReminderPreset` options; universal `TuduDatePickerField`/`TuduTimePickerField` modals; live frosted glass dock backdrop (`TuduFrostedGlassSurface`), `1:1` circular icon-only nav tabs, horizontal `HorizontalPager` tab swipe, dock hidden on Menu subpages, left-aligned full-width `TuduDropdown` (`spreadContent`), `8dp` task list spacing, symmetric dual-arc `SYNC` icon; safe on-demand **Clear Cache** (`clearSyncedLocalCache()` + `PRAGMA incremental_vacuum`); `MenuSelfHostedSetupScreen.kt` & optional `MenuServerControlsScreen.kt` backed by isolated `tudu-host-helper` (`/run/tudu-host/control.sock`) and 6 fail-closed `/api/v1/admin/server/*` endpoints. | **Complete** — Living docs and automated checks green. |
| **Tactile UI/UX Engine Overhaul** | **4-Module Universal Tactile Engine (`mobile/tactile/`) & 100% Zero Material 3:** Added `:tactile:tokens` (W3C DTCG 2025.10 `$extensions` → generated `TactileTokens.kt` via `scripts/generate-tokens.mjs`), `:tactile:physics` (analytical springs, decay projection, hyperbolic rubber-band, impulse velocity, G² squircle geometry), `:tactile:haptics` (8 semantic `HapticToken` values, 4-tier Samsung/Android LRA ladder incl. API 36+ `BasicEnvelopeBuilder` PWLE, `30 ms` `HapticDebounceGate`), and `:tactile:compose` (`TuduAnimationEngine` w/ 8 single-source motion categories, `ContinuousSquircleShape` / `ConcentricShape`, 4-tier AGSL/SkSL Liquid Glass pipeline w/ `LiquidGlassBackdropState` & `AndroidGlassEnvironment`, root-scoped `TuduModalOverlayHost` w/ `NavigationBackHandler`). Rebuilt `TuduSlider` purely on `compose.foundation` and removed Material 3 across **ALL** `mobile/` modules (`lint:arch` enforced). Added Light Porcelain APCA scrim floor (`0.82`/`0.86`/`0.90`/`0.98`) + user-selectable **Glass Clarity** (`Regular \| Tinted \| Solid`), continuous single-instance `FloatingNavPill` morph (`56dp` resting / `48dp` composer), directional `TuduDatePickerModal` Calendar animations, `TuduChipFlowRow` + `compactVerticalApron`, and Meridian-style silent Server Controls live refresh (`1s \| 5s \| 10s \| Custom`, default `1s`) with `5 min` `SAMPLE_MIN_INTERVAL_MS` (`recordSampleIfDue`) throttle in `hostHealthService.ts`. | **Complete** — All 8 docs reconciled, `tokens:check`, `lint:arch`, and server/script checks green. |
| **Stability, Glass & In-App Updates** | **True Frosted Liquid Glass, Anchored Dropdowns & `labserver` In-App Updates:** Added `TuduAnchoredDropdownOverlay` inside `TuduModalOverlayHost` for real frosted blur + spring-animated dropdowns, 1:1 `HorizontalPager` drag-synced `FloatingNavPill` lens, directional Menu subpage transitions + dock vertical slide-out, progressive top/bottom vertical fade mask inside `D1`/`D2` composer sheets, 3-preset (`9:00 AM`, `2:00 PM`, `6:00 PM`) editable `TuduTimePickerModal` with pixel-centered colon, unified bottom-left `Clear` text button across Date & Time pickers, plain-language Custom Reminder units (`min before` / `hr before` / `day before`), and floating concentric `PullTasksPickerSheet`. Added fail-closed `GET /api/v1/app/latest-release` & `/apk` endpoints backed by `TUDU_RELEASES_DIR` + `CHANGELOG.md` release history (staged atomically by CI `deploy-labserver`), Android `FileProvider` + `REQUEST_INSTALL_PACKAGES` `AppUpdateBridge`, startup update popup, and standalone Menu `Check updates` screen (`MenuUpdatesScreen.kt`). Upgraded AGSL/SkSL liquid glass bevels/halos, inner-clipped optical rim strokes, bidirectional `user_merchant_rule` sync, dynamic `Today` / `Future` / `No due date` task headers, pill-system segmented controls, and universal `TuduDropdown` selectors across all multi-option settings. | **Complete** — Authoritative docs reconciled and `lint:arch` passing (0 violations). |

---

## 3. Operations Runbook (`labserver`)
All server ops scripts live in `ops/` and are designed to coexist safely with Pi-hole (`53/80/443`), Meridian V2 (`127.0.0.1:4100` + Funnel `:8443`), and SSH (`4422`):
1. **First-Time Runner Setup:** Run `ops/setup-github-runner.sh` on `labserver` to register the `labserver-tudu` runner (labels `self-hosted,Linux,X64,tudu-laptop`).
2. **Environment File:** Copy `server/.env.example` to your server `.env` location and generate a 256-bit `TUDU_API_TOKEN` (`openssl rand -hex 32`).
3. **Systemd Service:** Install `ops/tudu.service` to `/etc/systemd/system/tudu.service`, reload systemd, enable & start.
4. **Worldwide HTTPS:** Run `ops/setup-tailscale-funnel.sh` (refuses to run if `TUDU_API_TOKEN` is missing; binds Tailscale Funnel strictly to port `10000` → `http://127.0.0.1:4200`).
5. **Optional Host Helper (Server Controls):** Run `sudo ops/setup-host-helper.sh` on `labserver` to install `tudu-host-helper.service` and `/run/tudu-host/control.sock` with zero shell interpolation and a critical-service denylist (does not touch Meridian, Pi-hole, Tailscale, or SSH).
6. **Automated Deploys & Manual Backups:** Once the `tudu-laptop` self-hosted runner is online, set the GitHub Repository Variable `LABSERVER_DEPLOY_ENABLED=true` (see Section 4). Pushing to `main` then triggers `.github/workflows/ci.yml` → `scripts/auto-version.mjs` → `ops/deploy-ubuntu.sh` (atomic `VACUUM INTO` hot SQLite backup retaining last 7 → `npm ci` → build → systemd restart → `/api/health` version assertion). On-demand backups can also be triggered from the client via **`Menu → Backup`** (`POST /api/v1/admin/backup`).

---

## 4. Release APK Signing & GitHub Secrets Setup

Release builds run R8 code minification and resource shrinking (`mobile/androidApp/proguard-rules.pro`) after `mobile-ci` verifies KMP JVM tests and `:androidApp:testDebugUnitTest` (which enforces `MainActivity`'s `NavigationEventDispatcherOwner` launch contract and `compileSdk = 37` with `minorApiLevel = 1`). When signing environment variables are unset (local builds or unconfigured forks), Gradle builds an unsigned release APK seamlessly; when the 4 GitHub Repository Secrets below are configured, `mobile-ci` decodes the keystore into `${{ runner.temp }}`, signs the APK, deletes the temporary keystore in an `if: always()` step, and `release` publishes `Tudu-v<version>-release.apk` (or `Tudu-v<version>-release-unsigned.apk` as fallback).

### 1. Generate a One-Time Release Keystore
Store the resulting file outside the repository (never commit `*.keystore` or `*.jks`) and back it up in an encrypted password manager:
```bash
keytool -genkeypair -v \
  -storetype PKCS12 \
  -keystore tudu-release.keystore \
  -alias tudu-release \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000
```

### 2. Base64-Encode the Keystore
- **macOS / Linux:**
  ```bash
  base64 < tudu-release.keystore | tr -d '\n'
  ```
- **Windows PowerShell:**
  ```powershell
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("tudu-release.keystore")) | Set-Clipboard
  ```

### 3. Configure GitHub Repository Secrets
In GitHub (**Settings → Secrets and variables → Actions → New repository secret**), create these 4 secrets:

| Secret Name | Value |
|---|---|
| `TUDU_KEYSTORE_BASE64` | Single-line Base64 output from step 2 |
| `TUDU_KEYSTORE_PASSWORD` | Keystore password chosen in `keytool` |
| `TUDU_KEY_ALIAS` | Key alias (e.g., `tudu-release`) |
| `TUDU_KEY_PASSWORD` | Key password (for PKCS12, identical to `TUDU_KEYSTORE_PASSWORD`) |

### 4. Enable `labserver` Auto-Deploy (GitHub Repository Variable)
The `deploy-labserver` job is gated behind a repository variable so pushes to `main` and GitHub Releases succeed cleanly before the self-hosted runner is online. Once the `tudu-laptop` runner is registered and running on `labserver`, go to **Settings → Secrets and variables → Actions → Variables** and create:

| Variable Name | Value | Purpose |
|---|---|---|
| `LABSERVER_DEPLOY_ENABLED` | `true` | Enables automatic `deploy-labserver` runs on `main` pushes that touch `server/**` or `ops/**` |

---

## 5. Future v2 Feature: January 1 "Year Wrapped" (DO NOT BUILD IN v1)

> **Explicit Deferral Boundary:** Do NOT implement Wrapped UI, statistical correlation workers, or `wrapped_snapshots` generation during v1. v1's only responsibility is capturing the irreversible raw columns and `domain_events` (`schema_version = 1`) specified in [SPEC.md](SPEC.md).

### Architectural Design (For Future Q4 / v2 Build)
Because `labserver` retains 100% of operational history and `domain_events` permanently (while Android prunes operational rows at 95 days), v2 can compute rich, statistically rigorous annual reviews every **January 1 at 00:05 local time**:

1. **Versioned Analytics Tables (Tier 3 Extension):**
   - `metric_definitions`: SCD Type 2 registry (`metric_key`, `metric_version`, `display_name`, `status`, `formula_spec_json`, `valid_from`, `valid_to`) preventing formula changes or renames from corrupting historical reports.
   - `metric_rollups`: Incremental daily/monthly rollups (`period_type`, `period_key`, `metric_key`, `metric_version`, `value_num`, `value_json`, `backfilled`). Monthly rollups (~0.61 MB / 10 yrs) sync permanently to Android.
   - `wrapped_snapshots`: Self-describing frozen JSON artifacts (~50 KB/year) containing `year`, `generator_version`, `metric_versions_used`, and ordered self-describing cards (`card_type`, `card_schema_version`, `headline`, `primary_value_formatted`, `subtitle`, `chart_data`, `fallback_summary_lines`) so archived years render identically forever.

2. **High-Signal Metric Catalog:**
   - *Tasks:* Scheduled-Day Completion Rate, Priority Activation Latency (P50/P85), Lead/Cycle Time, Reschedule/Procrastination Rate & Zombie Index (`>=3` deferrals), Recurring Habit EWMA Strength, and Planning Fallacy accuracy (**MSA** & **SSPB** over `ln(actual/estimated)`).
   - *Focus:* Deep Focus Hours & Deep Share (`>=25m` uninterrupted spans), Circular 2-Hour Peak Productivity Windows (96 15-min circular bins avoiding unimodal lunch-trough failure), Overtime Flow Frequency & Yield, Break Adherence vs. Skip Rate, Early-Completion Time Saved, Pause Interruption Patterns.
   - *Spend:* Operating Budget vs. Actual, Banked Annual Savings vs. Sinking-Fund Reserve Change, Gross vs. Net Overspend, Rollover Velocity & Turnover, Off-Day Spend Ratio (ODSR) & Zero-Spend Day Rate, Top Merchants & Spend Concentration (**HHI**), Under-Budget Streaks.

3. **5-Step Statistical Safeguard Gate (Cross-Domain Insights):**
   To eliminate the 100% false-positive failure rate of naive 365-day pairwise correlations:
   - **Pre-Registered Hypothesis Registry (`m <= 12`):** Curated cross-domain hypotheses only (e.g., *The Flow Dividend*, *The Exhaustion Tax*, *The Friction Spiral*, *The Optimism Mirror*, *Chronotype Alignment Dividend*) plus deterministic *Remarkable Days Archive*.
   - **Day-of-Week Residualization & Stratification:** Subtract DoW means and stratify weekdays vs. weekends (excluding travel/holiday tags).
   - **Autocorrelation Adjustment:** AR(1) **Quenouille–Bartlett Effective Sample Size (ESS)** (`N_eff`) before Fisher-`z` inference.
   - **Zero-Inflated Nonparametric Testing:** Two-part hurdle rate + two-sided **Mann-Whitney U** + **Cliff's Delta (`δ`)** effect size (`|δ| >= 0.15` floor).
   - **Multiple-Testing Control:** **Benjamini–Hochberg FDR (`q = 0.10`)** + minimum `>= 15` observations per stratum, framed strictly as observed personal associations.
