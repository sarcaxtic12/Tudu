# Tudu Changelog

All notable changes to Tudu (Android KMP client & self-hosted Node.js server) are documented here.

## [Unreleased] - 2026-12-21 — Tactile Glass, Merchant Rule Sync, Dynamic Task Headers & Changelogs
- **Merchant Rule Sync & Persistence:** "Save rule for future captures" in Transaction Detail and Pending Inbox now persists to local Room storage, enqueues a `user_merchant_rule` sync mutation to `labserver`, supports deletion sync, matches merchants case-insensitively on the server, and saves when tapping Done.
- **Dynamic Task Date Grouping:** Undated tasks are no longer grouped under Today. The Tasks screen now dynamically displays Today, Future, and No due date mini-headers only when matching tasks exist.
- **Tactile Liquid Glass Engine Polish:** Refined the AGSL/SkSL refraction bevel, G2-approximated corner SDF, tight grazing specular halo, and inner-clipped optical rim stroke across the floating dock, dropdowns, sheets, and popovers.
- **Unified Filter Tasks Popover & Pill System:** Upgraded the Tasks Filter dropdown to the latest frosted glass popover + pill-in-a-pill Priority switcher, and unified Server Controls refresh intervals and Block-End decision controls onto the pill system.
- **Universal Dropdowns for Multi-Option Settings:** Converted every multi-option cycling pill across Spend Settings, Preferences, Settings, and Spend Composer Account selection into anchored frosted glass dropdown menus.
- **Dedicated Updates & Changelogs Screen:** Promoted Updates to its own Menu Hub entry with detailed per-release changelogs powered by `CHANGELOG.md` and `/api/v1/app/latest-release`.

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
