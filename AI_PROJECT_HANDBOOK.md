# AI_PROJECT_HANDBOOK.md — Tudu Living Project Handbook

## 1. Mission & Product Summary
**Tudu** (`com.hyder.tudu`) is a calm, offline-first personal productivity and Canadian finance suite unifying **Tasks (Tab 1)**, **Focus / Work Segmenter (Tab 2)**, and **Spend Ledger & Stats (Tab 3)** in a single Android 17 KMP + Compose Multiplatform client synced to a lightweight self-hosted Node.js 22 + SQLite WAL server on `labserver`.

---

## 2. Phased Delivery Roadmap

| Phase | Scope | Exit Gate |
|---|---|---|
| **Phase 0 (Complete)** | Monorepo foundation, governance pack, Liquid Glass token contract, buildable `server/` + `mobile/` skeletons, mechanical lints, `ops/*`, path-filtered CI/CD. | `lint:arch`, server typecheck/tests, auto-version tests, clean-context audit green. |
| **Phase 1** | Core database migrations (`node:sqlite` WAL + Room 3 KMP), UUIDv7 + logical-date engine, transactional `sync_outbox` / `sync_changelog`, 90-day eviction worker (5-check gate), `:core:designsystem` Liquid Glass dock & theme, **Tab 1 (Tasks)** end-to-end. | Tasks CRUD, high-priority pin, recurrence rollover, midnight archive, offline sync + eviction integration test passing. |
| **Phase 2** | **Tab 2 (Focus / Work Segmenter)**: Round-Robin + Focus scheduler, Hybrid Logarithmic timeline, customizable breaks, overflow/late-start/pause/tail-merge rules, Android 16/17 Live Updates Foreground Service, auto-overtime stopwatch + Block-End Decision Sheet, Tab 1 calibration link. | End-to-end timer session + overtime decision sheet + Tab 1 Est vs. Act archive verified. |
| **Phase 3** | **Tab 3 (Spend Ledger & Notification Engine)**: CAD integer-cent rollover budgets, off-day & monthly overrun prompts, Excluded Large Purchase Pile, Android 17 `NotificationListenerService` (CIBC + Wallet) + Setup Checklist, server 12-step normalization, discriminator-guarded 1-to-1 dedup, 3-tier categorization (`gemini-3.5-flash-lite`), Top-Bar Pending Inbox + `Approve All`, CIBC CSV import. | Verified Canadian dedup suite (gas holds, transit `$1`, tips, FX spread, two identical coffees) + live inbox approval flow. |
| **Phase 4** | **Tab 3 (Spend Stats)** (zero pie/donut charts: bullet gauge w/ hatched overrun, cumulative pace w/ anti-occlusion scrub, 100% category strip, top merchants, 6-month columns + `Show Excluded`), on-demand `>90d` keyset archive pager, Settings & polish. | Full E2E QA on Android 17 device, `labserver` production deploy on Funnel `:10000`, APK release published. |

---

## 3. Operations Runbook (`labserver`)
All server ops scripts live in `ops/` and are designed to coexist safely with Pi-hole (`53/80/443`), Meridian V2 (`127.0.0.1:4100` + Funnel `:8443`), and SSH (`4422`):
1. **First-Time Runner Setup:** Run `ops/setup-github-runner.sh` on `labserver` to register `/home/hyder/actions-runner-tudu` (`labserver-tudu`, labels `self-hosted,Linux,X64,tudu-laptop`).
2. **Environment File:** Copy `server/.env.example` to `/home/hyder/tudu/server/.env` and generate a 256-bit `TUDU_API_TOKEN` (`openssl rand -hex 32`).
3. **Systemd Service:** Install `ops/tudu.service` to `/etc/systemd/system/tudu.service`, reload systemd, enable & start.
4. **Worldwide HTTPS:** Run `ops/setup-tailscale-funnel.sh` (refuses to run if `TUDU_API_TOKEN` is missing; binds Tailscale Funnel strictly to port `10000` → `http://127.0.0.1:4200`).
5. **Automated Deploys:** Pushing to `main` triggers `.github/workflows/ci.yml` → `scripts/auto-version.mjs` → `ops/deploy-ubuntu.sh` (atomic `VACUUM INTO` hot SQLite backup retaining last 7 → `npm ci` → build → systemd restart → `/api/health` version assertion).

---

## 4. Future v2 Feature: January 1 "Year Wrapped" (DO NOT BUILD IN v1)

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
