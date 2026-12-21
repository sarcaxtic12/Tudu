# Tudu Changelog

All notable changes to Tudu (Android KMP client & self-hosted Node.js server) are documented here.

## [Unreleased] - 2026-12-21 — Full-Surface Popup Blur, Instant Sync, Pull-to-Refresh & Polish
- **Uniform Full-Surface Popup Blur:** Fixed `Modifier.liquidGlass` slice clipping (`sliceLayer.clip = true`) and full-slice opaque base fill so dropdowns and popovers blur uniformly from top to bottom without bottom transparency, and refreshed backdrop captures on overlay open.
- **Universal Pull-to-Refresh Sync:** Added zero-Material-3 `TuduPullToRefreshBox` (powered by `HyperbolicRubberBand` and haptic detents) across all 4 top-level pages (Tasks, Focus, Spend, Menu) so pulling down from any page immediately pushes and pulls changes with `labserver`.
- **Immediate In-Process Sync:** Upgraded `AndroidSyncTrigger.requestImmediateSync()` to run a debounced (`300ms`) in-process sync immediately when adding/updating tasks or merchant rules, with WorkManager as offline retry fallback.
- **Self-Hosted Setup Layout & 120 FPS Sheets:** Aligned Self-Hosted Setup action pills into balanced equal-width 2-column rows, eliminated redundant full-screen double-blur lag on dimmed sheets, and faded outer composer sheet chrome cleanly during dock open/close transitions.
- **Merchant Rule Sync & Persistence:** "Save rule for future captures" in Transaction Detail and Pending Inbox now persists to local Room storage, syncs `user_merchant_rule` bidirectionally with `labserver`, reflects existing rule state on reopen, and saves when tapping Done.
- **Dynamic Task Date Grouping:** Undated tasks are no longer grouped under Today. The Tasks screen now dynamically displays Today, Future, and No due date mini-headers only when matching tasks exist.
- **Universal Dropdowns & Updates Changelogs:** Converted multi-option controls across Spend Settings, Preferences, Settings, and Spend Composer into anchored frosted glass dropdowns, unified pill segmented switchers, and added a dedicated Menu `Check updates` screen with detailed changelogs.

## [0.5.3] - 2026-12-20 — True Frosted Liquid Glass & In-App Updates
- **Anchored Frosted Dropdowns:** Introduced `TuduAnchoredDropdownOverlay` inside `TuduModalOverlayHost` with real frosted blur and spring physics.
- **Drag-Synced Floating Dock:** Added 1:1 `HorizontalPager` drag-synced `FloatingNavPill` lens and directional Menu subpage transitions.
- **In-App APK Releases:** Added fail-closed `/api/v1/app/latest-release` and `/apk` endpoints on `labserver` with Android `FileProvider` install flow.
- **Time Picker & Reminders:** Added 3-preset editable `TuduTimePickerModal`, unified bottom-left `Clear` button, and plain-language custom reminder units.

## [0.5.0] - 2026-12-19 — Tactile UI/UX Engine Overhaul & Zero Material 3
- **4-Module Tactile Engine:** Built `:tactile:tokens`, `:tactile:physics`, `:tactile:haptics`, and `:tactile:compose` with W3C DTCG token generation and 4-tier AGSL/SkSL Liquid Glass.
- **100% Zero Material 3:** Rebuilt `TuduSlider` purely on `compose.foundation` and enforced zero Material 3 across all mobile modules.
- **Glass Clarity & APCA Scrim Floors:** Added Regular, Tinted, and Solid clarity presets with APCA-verified Light Porcelain contrast floors.
- **Server Controls & Live Telemetry:** Added silent live polling (`1s | 5s | 10s | Custom`) and isolated `tudu-host-helper` service controls.
