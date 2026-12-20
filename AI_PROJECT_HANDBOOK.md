# AI_PROJECT_HANDBOOK.md — Tudu Living Project Handbook

## 1. Mission & Product Summary
**Tudu** (`com.hyder.tudu`) is a calm, offline-first personal productivity and Canadian finance suite unifying **Tasks (Tab 1)**, **Focus / Work Segmenter (Tab 2)**, and **Spend Ledger & Stats (Tab 3)** in a single Android 17 KMP + Compose Multiplatform client synced to a lightweight self-hosted Node.js 22 + SQLite WAL server on `labserver`.

---

## 2. Phased Delivery Roadmap (v1 Complete)

| Phase | Scope | Status & Exit Gate |
|---|---|---|
| **Phase 0** | Monorepo foundation, governance pack, Liquid Glass token contract, buildable `server/` + `mobile/` skeletons, mechanical lints, `ops/*`, path-filtered CI/CD. | **Complete** — `lint:arch`, server typecheck/tests, auto-version tests, clean-context audit green. |
| **Phase 1** | Core `server/` Node 22.14.0 SQLite WAL migrations, UUIDv7 + logical-date engine, transactional `sync_changelog` + `/api/v1/sync/*`, CAD rollover budget engine, and Canadian transaction 12-step normalization + dedup + 3-tier categorization pipeline. | **Complete** — Server sync, budget, and Canadian dedup unit/integration suites passing. |
| **Phase 2** | `:core:designsystem` Zero-Material3 Liquid Glass theme & concentric dock, `:shared` engines (`WorkSegmenterEngine`, `BudgetEngine`, `NotificationFilter`, `SyncOrchestrator`, `TuduSyncApiClient`), Room 3 KMP schema, transactional `sync_outbox`, and 95-day 5-check local eviction worker. | **Complete** — Shared engine, contrast/motion geometry, and Room 3 sync/eviction JVM tests passing. |
| **Phase 3** | **Tab 1 (Tasks)** & **Tab 2 (Focus / Work Segmenter)** end-to-end: high-priority pin, recurrence rollover, archive, Round-Robin + Focus scheduler, Hybrid Logarithmic timeline, Android 17 Live Updates Foreground Service, auto-overtime stopwatch + Block-End Decision Sheet, Tab 1 Est vs. Act calibration, and Settings. | **Complete** — End-to-end Tasks/Focus ViewModel tests, undo integrity, and Android live timer verified. |
| **Phase 4** | **Tab 3 (Spend Ledger & Spend Stats)** (zero pie/donut charts: bullet gauge w/ hatched overrun, cumulative pace w/ anti-occlusion scrub, 100% category strip, top merchants, 6-month columns + `Show Excluded`), Android 17 `NotificationListenerService` + Pending Inbox + CIBC CSV import, on-demand `>90d` keyset archive pager, R8 minification & resource shrinking, CI signed release APK publishing, and `labserver` production readiness. | **Complete (v1 Complete)** — R8 release APK build verified, CI signing/release pipeline wired, `lint:arch` and test suites green. *(v2 Year Wrapped remains explicitly deferred.)* |

---

## 3. Operations Runbook (`labserver`)
All server ops scripts live in `ops/` and are designed to coexist safely with Pi-hole (`53/80/443`), Meridian V2 (`127.0.0.1:4100` + Funnel `:8443`), and SSH (`4422`):
1. **First-Time Runner Setup:** Run `ops/setup-github-runner.sh` on `labserver` to register `/home/hyder/actions-runner-tudu` (`labserver-tudu`, labels `self-hosted,Linux,X64,tudu-laptop`).
2. **Environment File:** Copy `server/.env.example` to `/home/hyder/tudu/server/.env` and generate a 256-bit `TUDU_API_TOKEN` (`openssl rand -hex 32`).
3. **Systemd Service:** Install `ops/tudu.service` to `/etc/systemd/system/tudu.service`, reload systemd, enable & start.
4. **Worldwide HTTPS:** Run `ops/setup-tailscale-funnel.sh` (refuses to run if `TUDU_API_TOKEN` is missing; binds Tailscale Funnel strictly to port `10000` → `http://127.0.0.1:4200`).
5. **Automated Deploys:** Once the `tudu-laptop` self-hosted runner is online, set the GitHub Repository Variable `LABSERVER_DEPLOY_ENABLED=true` (see Section 4). Pushing to `main` then triggers `.github/workflows/ci.yml` → `scripts/auto-version.mjs` → `ops/deploy-ubuntu.sh` (atomic `VACUUM INTO` hot SQLite backup retaining last 7 → `npm ci` → build → systemd restart → `/api/health` version assertion).

---

## 4. Release APK Signing & GitHub Secrets Setup

Release builds run R8 code minification and resource shrinking (`mobile/androidApp/proguard-rules.pro`) after `mobile-ci` verifies KMP JVM tests and `:androidApp:testDebugUnitTest` (which enforces `MainActivity`'s `NavigationEventDispatcherOwner` launch contract). When signing environment variables are unset (local builds or unconfigured forks), Gradle builds an unsigned release APK seamlessly; when the 4 GitHub Repository Secrets below are configured, `mobile-ci` decodes the keystore into `${{ runner.temp }}`, signs the APK, deletes the temporary keystore in an `if: always()` step, and `release` publishes `Tudu-v<version>-release.apk` (or `Tudu-v<version>-release-unsigned.apk` as fallback).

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

> **Explicit Deferral Boundary:** Do NOT implement Wrapped UI, statistical correlation workers, or `wrapped_snapshots` generation during Phases 1–4. v1's only responsibility is capturing the irreversible raw columns and `domain_events` (`schema_version = 1`) specified in [SPEC.md](SPEC.md).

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
