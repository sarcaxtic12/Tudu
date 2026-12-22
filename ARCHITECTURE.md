# ARCHITECTURE.md — Tudu System Architecture

**Package ID:** `com.hyder.tudu` | **Complexity Tier:** Tier 2 Cohesive Monolith (`server/`) + Offline-First KMP Client (`mobile/`)

## 1. Monorepo Codemap
```
Tudu/
├── server/                 # Node.js 22+ LTS TypeScript ESM API + node:sqlite (WAL)
│   └── src/                # index.ts, app.ts, config.ts, version.ts, domain/*, services/hostHealthService.ts, routes/* (sync, spend, admin), storage/*
├── mobile/                 # Kotlin Multiplatform (KMP) + Compose Multiplatform 1.13.0 (100% Zero Material 3)
│   ├── tactile/            # 4-module universal tactile UI/UX engine (zero Material 3)
│   │   ├── tokens/         # Generated immutable Kotlin constants (TactileTokens.kt) from tokens/tudu.tokens.json
│   │   ├── physics/        # Pure Kotlin commonMain analytical springs, decay, rubber-band & G² squircle geometry
│   │   ├── haptics/        # KMP expect/actual TactileHapticsEngine, 4-tier Android/Samsung LRA ladder & 30ms debounce gate
│   │   └── compose/        # TuduAnimationEngine, ContinuousSquircleShape/ConcentricShape, 4-tier AGSL/SkSL Liquid Glass, TuduModalOverlayHost, TuduAnchoredDropdownOverlay
│   ├── shared/             # Domain models (TaskModels w/ 3-tier priority & expanded RRULE), UUIDv7, logical-date, WorkSegmenterEngine, BudgetEngine, SyncOrchestrator, Ktor client
│   ├── core/designsystem/  # AppTheme (Obsidian Charcoal / Light Porcelain / High Contrast, Glass Clarity), foundation-only TuduSlider, TuduPickers, TuduChipFlowRow, FloatingNavPill dock
│   ├── composeApp/         # Shared Compose UI (Tasks, Focus, Spend, Menu Hub incl. MenuSelfHostedSetupScreen.kt & MenuServerControlsScreen.kt), AppBuildInfo, Room 3 v3 DB, platform bridges
│   └── androidApp/         # Thin Android 17 (compileSdk = 37, minorApiLevel = 1) APK entry point (com.hyder.tudu)
├── brand/                  # Official Triad Monolith vector brand kit (selected/ + rejected/ archives, BRAND_KIT.md, brand-tokens.json)
├── tokens/                 # W3C DTCG 2025.10 design tokens (tudu.tokens.json w/ com.hyder.tudu.* $extensions)
├── ops/                    # systemd unit, atomic deploy, Tailscale Funnel (:10000), GitHub runner setup, tudu-host-helper.*
├── scripts/                # lint-arch.mjs (boundary gate), generate-tokens.mjs (DTCG→Kotlin), auto-version.mjs
├── .github/workflows/      # Path-filtered CI, APK release asset publish, self-hosted labserver deploy
└── Design html baseline/   # Read-only Stitch visual reference (do not modify)
```

## 2. Deployment, Ports & Coexistence Invariants (`labserver`)
- **Runtime:** Single-process Node.js 22+ LTS (`v22.14.0` on `labserver`), Express 4, TypeScript ESM (`strict: true`), built-in `node:sqlite`. Zero Docker, Postgres, Redis, or Caddy.
- **Port Isolation:** Tudu binds strictly to `127.0.0.1:4200`. Existing `labserver` services remain untouched: Pi-hole (`53/80/443`), Meridian V2 (`127.0.0.1:4100` + Tailscale Funnel `:8443`), SSH (`4422`).
- **Worldwide HTTPS:** Exposed via **Tailscale Funnel on port `10000`** (`https://<labserver-tailnet-host>:10000`, stored in gitignored `LOCAL_SERVER_INFO.md`), providing public CT-logged Let's Encrypt TLS (Android 17 Certificate Transparency compliant) without keeping the Tailscale VPN app active on Android.
- **Fail-Closed Auth:** Every `/api/*` endpoint except `GET /api/health` (`{ ok, version }`) requires `Authorization: Bearer <TUDU_API_TOKEN>` verified via constant-time HMAC-SHA256 (`crypto.timingSafeEqual`), paired with Helmet CSP/HSTS and strict failed-auth rate limiting.
- **In-App Releases & Changelogs:** `GET /api/v1/app/latest-release` & `GET /api/v1/app/latest-release/apk` serve fail-closed Bearer-authenticated release metadata, structured `CHANGELOG.md` release history (`changelogs`), and APK artifacts from `TUDU_RELEASES_DIR` (configured strictly in `server/src/config.ts`, staged atomically by CI `deploy-labserver` on mobile/server releases).
- **Resource Caps (`ops/tudu.service`):** `MemoryHigh=200M`, `MemoryMax=250M`, `NODE_OPTIONS=--max-old-space-size=192`, `CPUQuota=30%`, `Nice=10`, `OOMScoreAdjust=300`, `NoNewPrivileges=true`, `PrivateTmp=true`, `ProtectSystem=full`.
- **Dedicated Runner:** Self-hosted GitHub Actions runner (`labserver-tudu`, labels `self-hosted,Linux,X64,tudu-laptop`), isolated from Meridian's runner.

## 3. Hard Architectural Boundaries
1. **100% Zero Material 3 Everywhere:** Material 3 (`androidx.compose.material3`, `compose.material3`, `compose-material3`) and `material-icons-extended` are completely removed from `:core:designsystem` (`TuduSlider` is rebuilt purely on `compose.foundation`) and forbidden across **ALL** `mobile/` modules (`:tactile:*`, `:core:designsystem`, `:composeApp`, `:androidApp`, `:feature*`). Enforced by `scripts/lint-arch.mjs`.
2. **4-Module Tactile Engine (`:tactile:*`):** `:tactile:tokens` compiles W3C DTCG 2025.10 tokens via `scripts/generate-tokens.mjs` (zero runtime JSON parsing); `:tactile:physics` provides pure Kotlin analytical springs, exponential decay projection, hyperbolic rubber-banding, impulse velocity tracking, and G² squircle geometry; `:tactile:haptics` abstracts 8 semantic `HapticToken` values over a 4-tier Android/Samsung LRA capability ladder (API 36+ `BasicEnvelopeBuilder` PWLE -> probed `VibrationEffect.Composition`/predefined clicks -> zero-permission One UI HAL constants -> legacy/ERM buzz protection) with a `30 ms` `HapticDebounceGate`; `:tactile:compose` owns `TuduAnimationEngine` (8 centralized motion categories), `ContinuousSquircleShape`/`ConcentricShape`, the 4-tier AGSL/SkSL Liquid Glass pipeline (`HIGH` -> `BALANCED` -> `FROSTED_BLUR` -> `STATIC_MATTE`) driven by `LiquidGlassBackdropState` & `AndroidGlassEnvironment` (thermal, cross-window blur, high-contrast checks), and root-scoped `TuduModalOverlayHost` (`LocalTuduModalOverlayHost`, `TuduOverlayModal`, `TuduAnchoredDropdownOverlay`) with `NavigationBackHandler` predictive back.
3. **iOS-Ready Platform Bridges:** `commonMain` defines interfaces (`AppHaptics`, `LiveTimerBridge`, `TransactionIngestSource`, `SecureTokenStore`, `AppUpdateBridge`); `androidMain` implements Android 17 services (incl. `FileProvider` + `REQUEST_INSTALL_PACKAGES` `AppUpdateBridge` for in-app APK installs); `iosMain` compiles as clean stubs.
4. **Config Isolation:** Only `server/src/config.ts` and `server/src/index.ts` read `process.env`. Enforced by `scripts/lint-arch.mjs`.
5. **Stateless Android Capture:** `NotificationListenerService` writes raw CIBC/Wallet captures to local Room outbox (`raw_notification_outbox`) and flushes over HTTPS; normalization, deduplication, and 3-tier categorization (including Paid-Tier `gemini-3.5-flash-lite`) run strictly on `labserver` so API keys never touch the handset.
6. **Android Launch & Predictive Back Contract:** `mobile/androidApp` requires `androidx.activity:activity-compose >= 1.12` (pinned to `1.13.1`) so `ComponentActivity` / `MainActivity` implements `androidx.navigationevent.NavigationEventDispatcherOwner` before the first Compose frame calls `NavigationBackHandler`, uses `@android:style/Theme.DeviceDefault.NoActionBar`, and lazily initializes Ktor CIO on cold start. `compileSdk` is configured as `release(37) { minorApiLevel = 1 }`.
7. **Privileged Host-Helper Isolation:** Optional `labserver` Server Controls run through `tudu-host-helper` (`ops/tudu-host-helper.mjs`) over Unix domain socket `/run/tudu-host/control.sock` with `allowHalfOpen: true` and **zero shell interpolation**, protecting critical services via denylist. Client polls silently (`1s | 5s | 10s | Custom`, default `1s`) while `server/src/services/hostHealthService.ts` throttles 24h ring-buffer history writes via `SAMPLE_MIN_INTERVAL_MS` (5 min, `recordSampleIfDue`).

## 4. 3-Tier Data & Offline-First 90-Day Sync Contract
- **Server SQLite (`node:sqlite`, Schema v2):** `PRAGMA journal_mode = WAL`, `PRAGMA synchronous = FULL` (power-loss durability), `PRAGMA foreign_keys = ON`, `PRAGMA busy_timeout = 5000`, `PRAGMA cache_size = -16000`, serialized writes via `BEGIN IMMEDIATE`. Hot backups use atomic `VACUUM INTO` (retain 7), invokable on deploy or via `POST /api/v1/admin/backup` (`Menu → Backup`).
- **3-Tier Hybrid Retention:**
  - *Tier 1 (Operational Tables):* Tasks (v2 `due_time_local`, `reminder_preset`, `reminder_custom_value`, `reminder_custom_unit`, 3-tier priority), focus segments/pauses, envelopes, budgets, transactions, raw notification events, merchant rules/cache. Permanent 100% retention on `labserver`.
  - *Tier 2 (Append-Only `domain_events` + `sync_changelog`):* Written inside the same ACID transaction as Tier 1 (`schema_version = 1`, `server_seq` monotonic cursor).
  - *Tier 3 (Pinned Entities & Future v2 Wrapped):* **`user_settings`** (singleton `id='default'`, avatar `<= 160 KB`), `balance_checkpoints`, and `monthly_metric_rollups` are permanently pinned on Android and synced bidirectionally; `metric_definitions` & `wrapped_snapshots` remain deferred to v2.
- **Android 90-Day Cache & 5-Check Eviction Gate (Room 3 Schema v3):**
  - Room DB initialized with `PRAGMA auto_vacuum = INCREMENTAL;` before table creation. Migrations: `TUDU_MIGRATION_1_2` (`raw_notification_outbox`), `TUDU_MIGRATION_2_3` (`tasks` time/reminder columns, priority `4 → 3`, pinned `user_settings`).
  - All user mutations commit locally + append to `sync_outbox` (UUIDv7 `mutation_id`) in one `@Transaction`.
  - Nightly WorkManager eviction hard-deletes synced operational rows `< local_today - 95 days` **bypassing `sync_outbox`** only when: (1) `< 95d`, (2) `sync_state = 'synced'`, (3) no unacked `sync_outbox` row, (4) `server_seq <= last_confirmed_pull_seq`, (5) not a pinned table.
  - On-demand **Clear Cache** (`clearSyncedLocalCache()`) in `Menu → Account → Local Storage` purges synced cache rows **bypassing `sync_outbox`** and runs `PRAGMA incremental_vacuum`.
  - Scrolling past 90 days transitions seamlessly from Room to server composite keyset pagination `(logical_date DESC, id DESC)` with an offline footer pill when unreachable.
