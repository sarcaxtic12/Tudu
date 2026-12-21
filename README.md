# Tudu

Calm, offline-first personal productivity and Canadian finance suite (`com.hyder.tudu`) organized into a 4-tab layout (**Tasks**, **Focus**, **Spend**, and **Menu Hub**).

## Architecture at a Glance
- **Mobile (`mobile/`):** Kotlin Multiplatform (KMP) + Compose Multiplatform 1.13.0 targeting Android 17 (`compileSdk = 37`) with a compilable `iosMain` stub, custom Zero-Material3 Liquid Glass design system (`:core:designsystem`), universal `package.json`-driven app versioning (`AppBuildInfo`), Room SQLite 90-day sliding cache + 5-check local eviction gate, and on-device CIBC / Google Wallet `NotificationListenerService`.
- **Server (`server/`):** Single-process Node.js 22+ LTS TypeScript ESM monolith using Express 4 and built-in `node:sqlite` (WAL mode, `synchronous = FULL`), bound strictly to `127.0.0.1:4200` and exposed worldwide over HTTPS via Tailscale Funnel (`:10000`) with fail-closed Bearer token auth, plus optional `tudu-host-helper` Server Controls when connected to `labserver`.
- **CI/CD & Ops (`ops/`, `scripts/`, `.github/workflows/ci.yml`):** Path-filtered verification, Conventional Commits auto-versioning, R8-shrunk signed release `.apk` publishing (`Tudu-v<version>-release.apk`), and atomic SQLite-backed deploys via dedicated self-hosted runner `labserver-tudu`. See [AI_PROJECT_HANDBOOK.md](AI_PROJECT_HANDBOOK.md) for the GitHub Secrets signing setup.

## Documentation
- [AGENTS.md](AGENTS.md) — Engineering contract, hard guardrails, and verification commands.
- [ARCHITECTURE.md](ARCHITECTURE.md) — Codemap, port/Funnel invariants, and 3-tier 90-day sync contract.
- [SPEC.md](SPEC.md) — Full v1 functional & technical specification (Phases 1–4).
- [DESIGN.md](DESIGN.md) & [tokens/tudu.tokens.json](tokens/tudu.tokens.json) — Distilled Stitch Liquid Glass tokens and `AppMotionScheme` spring constants.
- [AI_PROJECT_HANDBOOK.md](AI_PROJECT_HANDBOOK.md) — Phased roadmap, `labserver` ops runbook, and v2 planning.

## Quick Verification
```bash
npm run lint:arch
npm run typecheck
npm run test:server
npm run test:scripts
cd mobile && gradle :shared:jvmTest :core:designsystem:jvmTest :composeApp:jvmTest :androidApp:testDebugUnitTest
```

## Future v2 Milestone: January 1 "Year Wrapped"
Planned strictly for **v2** (do not implement during v1 Phases 1–4): a frozen January 1 annual review (`metric_definitions`, `metric_rollups`, `wrapped_snapshots`) powered by permanent `labserver` retention and protected by Day-of-Week residualization, Quenouille ESS, Mann-Whitney U + Cliff's Delta, and Benjamini–Hochberg FDR. See [AI_PROJECT_HANDBOOK.md](AI_PROJECT_HANDBOOK.md) for the full v2 contract.
