# AGENTS.md — Tudu Engineering Contract

## 1. Live Code Precedence
Live code, passing tests, and `mobile/gradle/libs.versions.toml` / `package.json` always outrank prose docs. If a doc disagrees with live code, update the doc in the same PR. Never invent unverified APIs, ports, or package versions.

## 2. Project Map & Authoritative Docs
- [ARCHITECTURE.md](ARCHITECTURE.md) — Monorepo codemap, Tier 2 monolith & offline-first KMP boundaries, port/Funnel invariants, 3-tier storage & 90-day sync contract.
- [SPEC.md](SPEC.md) — Falsifiable functional & technical specification for Phases 1–4 (Tasks, Focus, Spend, API routes, SQLite DDL, Canadian dedup/categorization).
- [DESIGN.md](DESIGN.md) & [tokens/tudu.tokens.json](tokens/tudu.tokens.json) — Distilled Stitch Liquid Glass tokens (Dark Charcoal + Light Porcelain), concentric dock geometry, `AppMotionScheme` springs.
- [docs/UI_UX_GUIDELINES.md](docs/UI_UX_GUIDELINES.md) — Universal `:core:designsystem` primitive contract, control signifiers, pill geometry, and plain-language copywriting rules.
- [AI_PROJECT_HANDBOOK.md](AI_PROJECT_HANDBOOK.md) — Living phase roadmap (Phases 0–4), ops runbook, and **Future v2: January 1 Year Wrapped** spec (do NOT build v2 in v1).
- `Design html baseline/` — **Read-only** visual reference. Never delete, move, or overwrite files inside it.

## 3. Hard Guardrails (Mechanical & Architectural)
- **Material 3 Boundary:** Material 3 is allowed strictly internally (`implementation` only, never `api`) inside `mobile/core/designsystem`. It is strictly forbidden in `mobile/composeApp` and all feature modules, and `material-icons-extended` is forbidden everywhere (use custom Canvas `TuduIcons`). Consumer modules use `AppTheme` and `:core:designsystem` primitives.
- **Android Launch & Predictive Back Contract:** Keep `androidx.activity:activity-compose >= 1.12` (currently `1.13.1`) in `mobile/gradle/libs.versions.toml` so `ComponentActivity`/`MainActivity` implements `androidx.navigationevent.NavigationEventDispatcherOwner` before the first Compose frame invokes `NavigationBackHandler`, and keep `android:theme="@android:style/Theme.DeviceDefault.NoActionBar"` in `AndroidManifest.xml` (zero Material 3).
- **Fail-Closed Server Auth:** Every `/api/*` route except `GET /api/health` (`{ ok, version }`) MUST enforce `Authorization: Bearer <TUDU_API_TOKEN>` via constant-time HMAC-SHA256 (`crypto.timingSafeEqual`).
- **Centralized Config:** Never read `process.env` outside `server/src/config.ts` and `server/src/index.ts`.
- **Strict Binding & Port Isolation:** Tudu binds strictly to `127.0.0.1:4200` and exposes worldwide HTTPS only via Tailscale Funnel on port `10000`. Never touch Pi-hole (`53/80/443`), Meridian (`4100` / `:8443`), or SSH (`4422`).
- **No Secrets in Git:** Never commit `.env`, `LOCAL_SERVER_INFO.md`, `*.db`, `*.keystore`, `*.jks`, `local.properties`, tokens, live Tailnet hostnames, or local developer workstation paths (`C:\Users\...`).
- **Zero Floating-Point Money:** Store all CAD/FX amounts as integer minor units (`amount_minor` / `amount_cents`).
- **Offline-First 90-Day Eviction Safety:** Local Android eviction MUST bypass `sync_outbox` completely and pass the 5-check safety gate so local pruning NEVER sends deletes to `labserver`.
- **Proportional Complexity:** Keep `server/` a cohesive single-process Node 22 ESM monolith (`node:sqlite` WAL). No Postgres, Redis, Caddy, Docker, or speculative abstractions.

## 4. Verification Commands
Run these from the repo root before completing any change:
```bash
# Mechanical architecture & boundary checks
npm run lint:arch

# Server typecheck, build & unit tests
npm run typecheck
npm run test:server

# Auto-versioning script tests
npm run test:scripts

# Mobile JVM & Android unit tests (requires JDK 17+, Android SDK 37.1, and Gradle 9.5.0)
cd mobile && gradle :shared:jvmTest :core:designsystem:jvmTest :composeApp:jvmTest :androidApp:testDebugUnitTest
```
*(On Windows PowerShell with restricted execution policy, invoke `npm.cmd` instead of `npm`.)*

## 5. Anti-Slop Checklist
- No unused dependencies, dead helper abstractions, or placeholder `TODO` stubs in production paths.
- No pie or donut charts in Spend Stats (use bullet bars, cumulative pace, and horizontal bars).
- Every ticking timer, CAD currency figure, and chart axis MUST enforce `fontFeatureSettings = "tnum"`.
- Defer all animated offsets/drag/scrub reads to Layout/Draw phases (`Modifier.offset { }`, `Modifier.graphicsLayer { }`, `Modifier.drawWithCache { }`).
- Conventional Commits (`feat:`, `fix:`, `chore:`, `docs:`, `refactor:`, `test:`) are required so `scripts/auto-version.mjs` computes semver releases cleanly.
