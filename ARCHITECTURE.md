# ARCHITECTURE.md — Tudu System Architecture

**Package ID:** `com.hyder.tudu` | **Complexity Tier:** Tier 2 Cohesive Monolith (`server/`) + Offline-First KMP Client (`mobile/`)

## 1. Monorepo Codemap
```
Tudu/
├── server/                 # Node.js 22+ LTS TypeScript ESM API + node:sqlite (WAL)
│   └── src/                # index.ts, app.ts, config.ts, version.ts, domain/*, services/hostHealthService.ts, routes/* (sync, spend, admin), storage/*
├── mobile/                 # Kotlin Multiplatform (KMP) + Compose Multiplatform 1.13.0
│   ├── shared/             # Domain models (TaskModels w/ 3-tier priority & expanded RRULE), UUIDv7, logical-date, WorkSegmenterEngine, BudgetEngine, SyncOrchestrator, Ktor client
│   ├── core/designsystem/  # AppTheme (Obsidian Charcoal / Light Porcelain / High Contrast), Liquid Glass primitives (TuduFrostedGlassSurface / LocalGlassBackdropLayer), TuduPickers.kt, ConcentricLiquidGlassDock (4-tab), AppMotionScheme (M3 internal implementation only)
│   ├── composeApp/         # Shared Compose UI (Tasks, Focus, Spend, Menu Hub incl. MenuSelfHostedSetupScreen.kt & MenuServerControlsScreen.kt), AppBuildInfo generated from package.json, Room 3 v3 DB, platform bridge contracts (androidMain/iosMain)
│   └── androidApp/         # Thin Android 17 (compileSdk = 37, minorApiLevel = 1) APK entry point (com.hyder.tudu)
├── tokens/                 # W3C DTCG 2025.10 design tokens (tudu.tokens.json)
├── ops/                    # systemd unit, atomic deploy, Tailscale Funnel (:10000), GitHub runner setup, tudu-host-helper.mjs / tudu-host-helper.service / setup-host-helper.sh
├── scripts/                # lint-arch.mjs (boundary gate), auto-version.mjs (Conventional Commits bumper)
├── .github/workflows/      # Path-filtered CI, APK release asset publish, self-hosted labserver deploy
└── Design html baseline/   # Read-only Stitch visual reference (do not modify)
```

## 2. Deployment, Ports & Coexistence Invariants (`labserver`)
- **Runtime:** Single-process Node.js 22+ LTS (`v22.14.0` on `labserver`), Express 4, TypeScript ESM (`strict: true`), built-in `node:sqlite`. Zero Docker, Postgres, Redis, or Caddy.
- **Port Isolation:** Tudu binds strictly to `127.0.0.1:4200`. Existing `labserver` services remain untouched: Pi-hole (`53/80/443`), Meridian V2 (`127.0.0.1:4100` + Tailscale Funnel `:8443`), SSH (`4422`).
- **Worldwide HTTPS:** Exposed via **Tailscale Funnel on port `10000`** (`https://<labserver-tailnet-host>:10000`, stored in gitignored `LOCAL_SERVER_INFO.md`), providing public CT-logged Let's Encrypt TLS (Android 17 Certificate Transparency compliant) without keeping the Tailscale VPN app active on Android.
- **Fail-Closed Auth:** Every `/api/*` endpoint except `GET /api/health` (`{ ok, version }`) requires `Authorization: Bearer <TUDU_API_TOKEN>` verified via constant-time HMAC-SHA256 (`crypto.timingSafeEqual`), paired with Helmet CSP/HSTS and strict failed-auth rate limiting.
- **Resource Caps (`ops/tudu.service`):** `MemoryHigh=200M`, `MemoryMax=250M`, `NODE_OPTIONS=--max-old-space-size=192`, `CPUQuota=30%`, `Nice=10`, `OOMScoreAdjust=300`, `NoNewPrivileges=true`, `PrivateTmp=true`, `ProtectSystem=full`.
- **Dedicated Runner:** Self-hosted GitHub Actions runner (`labserver-tudu`, labels `self-hosted,Linux,X64,tudu-laptop`), isolated from Meridian's runner.

## 3. Hard Architectural Boundaries
1. **Material 3 Boundary:** Material 3 is allowed strictly internally as an `implementation` dependency (never `api`) inside `mobile/core/designsystem` (used internally by `TuduSlider`). `mobile/composeApp` and all feature UI modules remain 100% Material-3-free, and `material-icons-extended` is forbidden everywhere (use custom Canvas `TuduIcons`). Enforced by `scripts/lint-arch.mjs`.
2. **iOS-Ready Platform Bridges:** `commonMain` defines interfaces (`AppHaptics`, `LiveTimerBridge`, `TransactionIngestSource`, `SecureTokenStore`); `androidMain` implements Android 17 services; `iosMain` compiles as clean stubs.
3. **Config Isolation:** Only `server/src/config.ts` and `server/src/index.ts` read `process.env`. Enforced by `scripts/lint-arch.mjs`.
4. **Stateless Android Capture:** `NotificationListenerService` writes raw CIBC/Wallet captures to local Room outbox (`raw_notification_outbox`) and flushes over HTTPS; normalization, deduplication, and 3-tier categorization (including Paid-Tier `gemini-3.5-flash-lite`) run strictly on `labserver` so API keys never touch the handset.
5. **Android Launch & Predictive Back Contract:** `mobile/androidApp` requires `androidx.activity:activity-compose >= 1.12` (pinned to `1.13.1`) so `ComponentActivity` / `MainActivity` implements `androidx.navigationevent.NavigationEventDispatcherOwner` and registers `ViewTreeNavigationEventDispatcherOwner` before the first Compose frame calls `NavigationBackHandler`, uses `@android:style/Theme.DeviceDefault.NoActionBar` (zero Material 3), and lazily initializes Ktor CIO on cold start. `compileSdk` is configured as `release(37) { minorApiLevel = 1 }`.
6. **Privileged Host-Helper Isolation:** Optional `labserver` Server Controls run through the isolated `tudu-host-helper` daemon (`ops/tudu-host-helper.mjs`) over Unix domain socket `/run/tudu-host/control.sock` with `allowHalfOpen: true` and **zero shell interpolation**. A hard critical-service denylist protects Meridian, Pi-hole, Tailscale, and SSH from modification. `TUDU_HOST_HELPER_SOCKET` and `TUDU_ALLOWED_SERVICES` are read strictly in `server/src/config.ts`.

## 4. 3-Tier Data & Offline-First 90-Day Sync Contract
- **Server SQLite (`node:sqlite`, Schema v2):** `PRAGMA journal_mode = WAL`, `PRAGMA synchronous = FULL` (power-loss durability), `PRAGMA foreign_keys = ON`, `PRAGMA busy_timeout = 5000`, `PRAGMA cache_size = -16000`, serialized writes via `BEGIN IMMEDIATE`. Hot backups use atomic `VACUUM INTO` (retain 7), invokable automatically on deploy or manually via `POST /api/v1/admin/backup` (`Menu → Backup`).
- **3-Tier Hybrid Retention:**
  - *Tier 1 (Operational Tables):* Tasks (with v2 `due_time_local`, `reminder_preset`, `reminder_custom_value`, `reminder_custom_unit`, 3-tier priority), focus segments/pauses, envelopes, budgets, transactions, raw notification events, merchant rules/cache. Permanent 100% retention on `labserver`.
  - *Tier 2 (Append-Only `domain_events` + `sync_changelog`):* Written inside the same ACID transaction as Tier 1 (`schema_version = 1`, `server_seq` monotonic cursor).
  - *Tier 3 (Pinned Entities & Future v2 Wrapped):* **`user_settings`** (singleton `id='default'`, avatar capped at `<= 160 KB`), `balance_checkpoints`, and `monthly_metric_rollups` are permanently pinned on Android and synced bidirectionally; `metric_definitions` & frozen `wrapped_snapshots` remain deferred to v2.
- **Android 90-Day Cache & 5-Check Eviction Gate (Room 3 Schema v3):**
  - Room DB initialized with `PRAGMA auto_vacuum = INCREMENTAL;` before table creation.
  - Migrations: `TUDU_MIGRATION_1_2` (`raw_notification_outbox`), `TUDU_MIGRATION_2_3` (`tasks` time/reminder columns, priority `4 → 3`, pinned `user_settings` table).
  - All user mutations commit locally + append to `sync_outbox` (UUIDv7 `mutation_id`) in one `@Transaction`.
  - Nightly WorkManager eviction hard-deletes synced operational rows `< local_today - 95 days` **bypassing `sync_outbox`** only when: (1) `< 95d`, (2) `sync_state = 'synced'`, (3) no unacked `sync_outbox` row, (4) `server_seq <= last_confirmed_pull_seq`, (5) not a pinned table (`user_settings`, `balance_checkpoints`, `monthly_metric_rollups`, etc.).
  - On-demand **Clear Cache** (`clearSyncedLocalCache()`) in `Menu → Account → Local Storage` safely purges synced local cache rows while **bypassing `sync_outbox`** (never sending deletes to `labserver`) and runs `PRAGMA incremental_vacuum` to reclaim disk space.
  - Scrolling past 90 days transitions seamlessly from Room to server composite keyset pagination `(logical_date DESC, id DESC)` with an offline footer pill when unreachable.
