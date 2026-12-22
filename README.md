# Tudu

Calm, offline-first personal productivity and Canadian finance suite (`com.hyder.tudu`) organized into a 4-tab layout (**Tasks**, **Focus**, **Spend**, and **Menu Hub**).

## Architecture at a Glance
- **Mobile (`mobile/`):** Kotlin Multiplatform (KMP) + Compose Multiplatform 1.13.0 targeting Android 17 (`compileSdk = 37`, `minorApiLevel = 1`) with a compilable `iosMain` stub, **100% Zero Material 3 everywhere** (`TuduSlider` rebuilt on `compose.foundation`), a **4-module Universal Tactile Engine** (`:tactile:tokens`, `:tactile:physics`, `:tactile:haptics`, `:tactile:compose` featuring `TuduAnimationEngine`, G² squircles, 4-tier AGSL/SkSL Liquid Glass with APCA scrim floors & user-selectable Glass Clarity, 4-tier LRA haptics, and `TuduModalOverlayHost`), universal `package.json`-driven app versioning (`AppBuildInfo`), Room SQLite 90-day sliding cache + 5-check local eviction gate, and on-device CIBC / Google Wallet `NotificationListenerService`.
- **Server (`server/`):** Single-process Node.js 22+ LTS TypeScript ESM monolith using Express 4 and built-in `node:sqlite` (WAL mode, `synchronous = FULL`), bound strictly to `127.0.0.1:4200` and exposed worldwide over HTTPS via Tailscale Funnel (`:10000`) with fail-closed Bearer token auth, plus optional `tudu-host-helper` Server Controls with live silent auto-polling (`1s | 5s | 10s | Custom`, default `1s`) and 5-minute 24h history throttling (`SAMPLE_MIN_INTERVAL_MS`).
- **CI/CD & Ops (`ops/`, `scripts/`, `.github/workflows/ci.yml`):** Path-filtered verification, W3C DTCG 2025.10 token codegen (`npm run tokens:generate` / `npm run tokens:check`), Conventional Commits auto-versioning, R8-shrunk signed release `.apk` publishing (`Tudu-v<version>-release.apk`), and atomic SQLite-backed deploys via dedicated self-hosted runner `labserver-tudu`. See [AI_PROJECT_HANDBOOK.md](AI_PROJECT_HANDBOOK.md) for the GitHub Secrets signing setup.

## Documentation
- [AGENTS.md](AGENTS.md) — Engineering contract, hard guardrails, and verification commands.
- [ARCHITECTURE.md](ARCHITECTURE.md) — Codemap, 4-module `:tactile:*` engine, port/Funnel invariants, and 3-tier 90-day sync contract.
- [SPEC.md](SPEC.md) — Full v1 functional & technical specification (Phases 1–4 + Tactile Engine Overhaul).
- [DESIGN.md](DESIGN.md) & [tokens/tudu.tokens.json](tokens/tudu.tokens.json) — W3C DTCG 2025.10 Liquid Glass tokens (`TactileTokens.kt`), APCA scrim floors, and `TuduAnimationEngine` spring presets.
- [brand/BRAND_KIT.md](brand/BRAND_KIT.md) & [brand/brand-tokens.json](brand/brand-tokens.json) — Official **Triad Monolith** vector identity, Android 17 Adaptive Icon assets, typography/color specs, and archived concept explorations.
- [docs/UI_UX_GUIDELINES.md](docs/UI_UX_GUIDELINES.md) — Universal `:tactile:*` & `:core:designsystem` primitive contract and plain-language copywriting rules.
- [AI_PROJECT_HANDBOOK.md](AI_PROJECT_HANDBOOK.md) — Phased roadmap, `labserver` ops runbook, and v2 planning.
- [tudu_product_requirements_document_prd.md](tudu_product_requirements_document_prd.md) — Product Requirements Document (PRD).

## Quick Verification
```bash
npm run tokens:check
npm run lint:arch
npm run typecheck
npm run test:server
npm run test:scripts
cd mobile && gradle :tactile:tokens:jvmTest :tactile:physics:jvmTest :tactile:haptics:jvmTest :tactile:compose:jvmTest :shared:jvmTest :core:designsystem:jvmTest :composeApp:jvmTest :androidApp:testDebugUnitTest
```

## Future v2 Milestone: January 1 "Year Wrapped"
Planned strictly for **v2** (do not implement during v1 Phases 1–4): a frozen January 1 annual review (`metric_definitions`, `metric_rollups`, `wrapped_snapshots`) powered by permanent `labserver` retention and protected by Day-of-Week residualization, Quenouille ESS, Mann-Whitney U + Cliff's Delta, and Benjamini–Hochberg FDR. See [AI_PROJECT_HANDBOOK.md](AI_PROJECT_HANDBOOK.md) for the full v2 contract.
