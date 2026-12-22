# Tudu Changelog

All notable changes to Tudu (Android KMP client & self-hosted Node.js server) are documented here.

## [Unreleased] - 2026-12-21 — 120Hz Popups, Opaque Pickers, Drag-to-Dismiss Sheets & Concentric Dock
- **Engine-Level Curved Scroll-Edge Dissolution, True Separable Gaussian Blur & Rim-Over-Content Layering:** Replaced opaque edge-fade rectangle overlays with `:tactile:compose`'s `Modifier.Node`-based `Modifier.curvedScrollEdgeFade` (zero `Modifier.composed`; 2-pass chained API 33+ AGSL separable integer-paired bilinear Gaussian `RenderEffect` covering 61x61 effective taps along G2 `ContinuousSquircleShape` curves with thermal-gated sigma + premultiplied alpha dissolution and `DstIn` fallback on API 29-32/JVM/iOS), moved child clipping ahead of the optical rim stroke in `Modifier.liquidGlass`, propagated inner concentric radii inside `TuduFloatingSheetModal`, removed the hard `12dp` top clip inset in `ConcentricLiquidGlassDock`, and wired smooth `ScrollState`/`LazyListState` curved edge fades across all sheets and scrollable glass dropdowns.
- **Engine-Level Opaque Mode for Date & Time Pickers:** Added `opaque: Boolean = false` to `TuduFrostedGlassSurface`, `Modifier.liquidGlassSurface`, `TuduFloatingSheetModal`, and `TuduFloatingDialogModal`, and enabled `opaque = true` on `TuduDatePickerModal` and `TuduTimePickerModal` for crisp opaque surfaces at 120 FPS.
- **Universal Drag-to-Dismiss Sheets & Blurred Nav Backdrop:** Every `TuduFloatingSheetModal` with a top handle now supports smooth vertical drag-to-dismiss with `HyperbolicRubberBand` resistance, flows up from the bottom nav bar, and blurs the underlying `FloatingBottomNavBar` so unblurred nav chrome never bleeds through the bottom of sheets.
- **Bottom-Locked Dock-Composer Morph Engine (`TuduBottomAnchoredMorphLayout`):** Replaced `animateContentSize` (`Alignment.TopStart`) + competing `AnimatedVisibility` shrink loops on `FloatingBottomNavBar` with `:tactile:compose`'s foundational `TuduBottomAnchoredMorphLayout` and `resolveDockFooterLayout` so closing any Tasks or Spend composer compresses and packs smoothly straight down into the bottom-locked nav bar (`0px` vertical jump) while `FloatingNavPill` expands back to normal width and `FloatingAddClosePill` rotates smoothly from `×` back into `+`.
- **Uniform Full-Surface Popup Blur & Pull-to-Refresh Sync:** Fixed `Modifier.liquidGlass` slice clipping + opaque base fill, added universal pull-to-refresh sync (`TuduPullToRefreshBox`) across all 4 tabs, immediate debounced in-process sync on task/rule changes, and balanced Self-Hosted Setup button spacing.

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
