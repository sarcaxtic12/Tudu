# AGENTS.md — Tudu Engineering Contract

## 1. Live Code Precedence
Live code, passing tests, and `mobile/gradle/libs.versions.toml` / `package.json` always outrank prose docs. If a doc disagrees with live code, update the doc in the same PR. Never invent unverified APIs, ports, or package versions.

## 2. Project Map & Authoritative Docs
- [ARCHITECTURE.md](ARCHITECTURE.md) — Monorepo codemap, Tier 2 monolith, 4-module `:tactile:*` engine, port/Funnel invariants, 3-tier storage & 90-day sync contract.
- [SPEC.md](SPEC.md) — Falsifiable functional & technical specification for Phases 1–4 (Tasks, Focus, Spend, Menu, API routes, SQLite DDL, Canadian dedup/categorization).
- [DESIGN.md](DESIGN.md) & [tokens/tudu.tokens.json](tokens/tudu.tokens.json) — W3C DTCG 2025.10 Liquid Glass tokens (`TactileTokens.kt`), APCA scrim floors, concentric dock geometry, and `TuduAnimationEngine` presets.
- [docs/UI_UX_GUIDELINES.md](docs/UI_UX_GUIDELINES.md) — Universal `:core:designsystem` & `:tactile:*` primitive contract, control signifiers, pill geometry, and plain-language copywriting rules.
- [docs/ENGINE_HIERARCHY_AND_TESTING.md](docs/ENGINE_HIERARCHY_AND_TESTING.md) — Strict 4-layer engine hierarchy, low-level placement rules (blur, anchors, shaders, modals), mechanical `lint:hierarchy` rules, and instructions for extending wiring tests.
- [AI_PROJECT_HANDBOOK.md](AI_PROJECT_HANDBOOK.md) — Living phase roadmap (Phases 0–6, v0.5, Tactile Engine Overhaul), ops runbook, and **Future v2: January 1 Year Wrapped** spec (do NOT build v2 in v1).
- `Design html baseline/` — **Read-only** visual reference. Never delete, move, or overwrite files inside it.

## 3. Hard Guardrails (Mechanical & Architectural)
- **Zero Material 3 Everywhere:** Material 3 (`androidx.compose.material3`, `compose.material3`, `compose-material3`) and `material-icons-extended` are strictly forbidden across **ALL** `mobile/` modules (`:tactile:*`, `:core:designsystem`, `:composeApp`, `:androidApp`, `:feature*`), enforced by `scripts/lint-arch.mjs`. Use `AppTheme`, `:tactile:*`, `:core:designsystem` primitives, and custom Canvas `TuduIcons`.
- **Single-Source Token Generation:** Never hand-edit generated `TactileTokens.kt`. Edit `tokens/tudu.tokens.json` and run `npm run tokens:generate` (verified by `npm run tokens:check`).
- **Android Launch & Predictive Back Contract:** Keep `androidx.activity:activity-compose >= 1.12` (currently `1.13.1`) in `mobile/gradle/libs.versions.toml` so `ComponentActivity`/`MainActivity` implements `androidx.navigationevent.NavigationEventDispatcherOwner` before the first Compose frame invokes `NavigationBackHandler`, and keep `android:theme="@android:style/Theme.DeviceDefault.NoActionBar"` in `AndroidManifest.xml`.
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
# Token drift check, architectural boundary & engine hierarchy fitness checks
npm run tokens:check
npm run lint:arch
npm run lint:hierarchy

# Server typecheck, build & unit tests
npm run typecheck
npm run test:server

# Auto-versioning & token generator script tests
npm run test:scripts

# Mobile JVM & Android unit tests (requires JDK 17+, Android SDK 37.1, and Gradle 9.5.0)
cd mobile && gradle :tactile:tokens:jvmTest :tactile:physics:jvmTest :tactile:haptics:jvmTest :tactile:compose:jvmTest :shared:jvmTest :core:designsystem:jvmTest :composeApp:jvmTest :androidApp:testDebugUnitTest
```
*(On Windows PowerShell with restricted execution policy, invoke `npm.cmd` instead of `npm`.)*

## 5. Anti-Slop Checklist
- No unused dependencies, dead helper abstractions, or placeholder `TODO` stubs in production paths.
- No pie or donut charts in Spend Stats (use bullet bars, cumulative pace, and horizontal bars).
- Every ticking timer, CAD currency figure, and chart axis MUST enforce `fontFeatureSettings = "tnum"`.
- Defer all animated offsets/drag/scrub reads to Layout/Draw phases (`Modifier.offset { }`, `Modifier.graphicsLayer { }`, `Modifier.drawWithCache { }`).
- Conventional Commits (`feat:`, `fix:`, `chore:`, `docs:`, `refactor:`, `test:`) are required so `scripts/auto-version.mjs` computes semver releases cleanly.
