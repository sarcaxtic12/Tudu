# Engine Hierarchy, Low-Level System Placement & Mechanical Testing Guide

> **Authoritative contract for human maintainers and AI coding agents.**
> Every new UI surface, animation, optical effect, modal, dropdown, or sync entity MUST follow this hierarchy and pass `npm run lint:hierarchy` + `EngineHierarchyAndWiringContractTest` before merging.

---

## 1. Strict 4-Layer Mobile Hierarchy

```
Layer 4: :androidApp / :composeApp  (Feature screens, ViewModels, Room 3, platform bridges)
            │  MUST ONLY consume Layer 2 & Layer 3 APIs — NEVER hand-roll shaders, blur caches,
            │  onGloballyPositioned anchors, raw spring()/tween(), or legacy Popup/Dialog.
            ▼
Layer 3: :shared                    (Pure KMP domain engines, SyncOrchestrator, DTOs, bridges)
            │
            ▼
Layer 2: :core:designsystem         (AppTheme, TuduPill, TuduDropdown, TuduDoublePillDropdown,
            │                        TuduFloatingSheetModal, TuduFloatingDialogModal,
            │                        TuduConfirmationDialog, TuduModalCloseButton,
            │                        TuduPickers, FloatingBottomNavBar)
            ▼
Layer 1: :tactile:*                 (Universal zero-Material-3 tactile & optical engine)
            ├── :tactile:tokens     (Generated W3C DTCG 2025.10 constants: TactileTokens.kt)
            ├── :tactile:physics    (AnalyticalSpring, Decay, HyperbolicRubberBand, G² Squircle)
            ├── :tactile:haptics    (4-tier Android/Samsung LRA ladder + 30ms debounce gate)
            └── :tactile:compose    (Modifier.liquidGlass [Modifier.Node], liquidGlassBackdropBlur,
                                     curvedScrollEdgeFade [Modifier.Node + 2-pass AGSL],
                                     TuduAnimationEngine, TuduBottomAnchoredMorphLayout,
                                     TuduModalOverlayHost, AnchorBoundsHolder [Modifier.Node])
```

**Core Rule:** Whenever a low-level capability touches GPU shaders, `RenderEffect`, `GraphicsLayer`, `Modifier.Node`, pointer/scroll physics, coordinate tracking, or modal layering, implement it ONCE at Layer 1 (`:tactile:compose`) or Layer 2 (`:core:designsystem`) — NEVER inside a feature screen in `:composeApp`.

---

## 2. Low-Level Engine & System Implementation Catalog

### A. Implemented at Engine Level (`:tactile:compose`)
| Capability | Engine Primitive | Why It Lives at Layer 1 |
|---|---|---|
| **Optical Liquid Glass Surface** | `Modifier.liquidGlass` (`ModifierLiquidGlass.kt`) | Zero-`Modifier.composed` `Modifier.Node` sampling `LocalLiquidGlassBackdropState` with cached `Outline`/`Path`/`Brush` and `LocalGraphicsContext` slice layer management. |
| **Modal Backdrop Blur & Scroll Bridge** | `Modifier.liquidGlassBackdropBlur` & `LiquidGlassBackdropState.rememberScrollNotifier` (`BackdropBlurModifier.kt`) | Draw-phase cached `RenderEffect` blur outside `liquidGlassBackdrop` (prevents double-blur & root recomposition). Never instantiate `RenderEffect` or `RuntimeShader` in `:composeApp`. |
| **Curved Scroll-Edge Dissolution & Blur** | `Modifier.curvedScrollEdgeFade` (`CurvedScrollEdgeFade.kt`) | `Modifier.Node` + 2-pass 6-pair (`13-tap/pass`) separable AGSL Gaussian + G² superellipse alpha fade (`DstIn` fallback on API 29-32/JVM/iOS). Replaces legacy `verticalScrollFadeMask`. |
| **Zero-Recomposition Anchor Tracking** | `rememberAnchorBoundsHolder()` + `Modifier.trackAnchorBounds` (`AnchorBoundsHolder.kt`) | Stores `LayoutCoordinates` in a non-state `Modifier.Node` reference and resolves `boundsInRoot()` on demand when tapped. Eliminates scroll recomposition thrash caused by `onGloballyPositioned` -> `MutableState`. |
| **Tactile Press Scale + Ink Wash** | `Modifier.tactilePress` (`TuduAnimationEngine.kt`) | Zero-`Modifier.composed` `Modifier.Node` handling scale spring + draw-phase ink wash. Powers `:core:designsystem`'s `Modifier.pillMotionFeedback`. |
| **Centralized Motion Presets** | `LocalTuduAnimationEngine` (`TuduAnimationEngine.kt`) | Single source of truth for all 8 motion categories (`buttons`, `pages`, `popups`, `dockComposer` incl. `sizeSpring`, `calendar`, `lists`, `numeric`, `feedback`). |
| **Bottom-Anchored Sheet Morph** | `TuduBottomAnchoredMorphLayout` (`BottomAnchoredMorphLayout.kt`) | Single authoritative height & footer-packing morph driver (exposes `onResizingChanged` so heavy edge shaders pause during height morphs). |
| **Root Overlay & Predictive Back Host** | `TuduModalOverlayHost`, `TuduOverlayModal`, `TuduAnchoredDropdownOverlay` | Renders all modals, pickers, dialogs, and anchored menus as siblings above the live glass backdrop with `NavigationBackHandler`. |

### B. Implemented at Design System Level (`:core:designsystem`)
| Capability | System Primitive | Contract |
|---|---|---|
| **Modal Sheets & Dialogs with Close Chrome** | `TuduFloatingSheetModal`, `TuduFloatingDialogModal`, `TuduConfirmationDialog`, `TuduModalCloseButton` (`TuduSheets.kt`) | Standardized `title`, `subtitle`, `headerTrailing`, and top-right `×` `TuduModalCloseButton` (`48dp` hit target). Every dismissible modal MUST expose a clear close affordance. |
| **Frosted Anchored Dropdowns** | `TuduDropdown`, `TuduDropdownPill`, `TuduDoublePillDropdown` (`TuduPrimitives.kt`) | Built on `rememberAnchorBoundsHolder()` + `TuduAnchoredDropdownOverlay` + `curvedScrollEdgeFade`. Feature screens must never hand-roll dropdown menus. |
| **Opaque Date & Time Pickers** | `TuduDatePickerModal`, `TuduTimePickerModal` (`TuduPickers.kt`) | Hosted on `TuduFloatingDialogModal(opaque = true)` with top-right close button and unified bottom-left `Clear`. |

### C. Future Engine-Level Extraction Roadmap (Next Candidates)
When touching or adding new features in these areas, extract them down to Layer 1/2 rather than copying code in `:composeApp`:
1. **Swipe-to-Dismiss Sheet Physics Modifier (`:tactile:compose:motion`):** Extract `TuduSheets.kt`'s `detectVerticalDragGestures` + `HyperbolicRubberBand` + snapback `Animatable` into `Modifier.tactileVerticalDismiss(...)` so custom drawers/trays reuse identical rubber-band feel.
2. **Pull-to-Refresh Physics Driver (`:tactile:compose:motion`):** Separate `TuduPullToRefreshBox`'s `NestedScrollConnection` + `HyperbolicRubberBand` + `HapticToken.THRESHOLD_ARM` driver into `:tactile:compose:motion` while keeping the themed `TuduPill` indicator slot in `:core:designsystem`.
3. **Standardized Accordion Container (`:core:designsystem`):** Extract collapsible section cards (`YesterdayArchiveAccordion`, `ExcludedLargePurchasesSection`, `SpendSettingsScreen` expandable cards, `RawCaptureEntryCard`) into a single `TuduAccordionCard` driven by `TuduAnimationEngine.lists.placementSpring`.
4. **Reusable Status Badge & Progress Track (`:core:designsystem`):** Unify repeated `Box(CircleShape)` status micro-badges (`Installed`, `Available`, `New`, `Synced`) and `6dp` progress bars into `TuduBadge` and `TuduProgressBar`.
5. **Single Haptics Abstraction (`:tactile:haptics`):** Once all remaining `AppHaptics` callers migrate to `LocalTactileHaptics.current.perform(HapticToken.*)`, retire `LocalTuduHaptics` / `TuduHapticFeedback` completely.

---

## 3. Mechanical Hierarchy & Wiring Enforcement Tests

We enforce this hierarchy **mechanically** in local runs and GitHub CI — never relying on prose alone.

### A. Static Hierarchy & Sync-Parity Gate (`scripts/lint-hierarchy.mjs`)
Run locally via `npm run lint:hierarchy` (also executed in `npm test` and CI `arch-lint` in `< 1s`):

| Rule ID | Scope | What It Catches |
|---|---|---|
| `NO-MODIFIER-COMPOSED` | `mobile/**/*.kt` | Any `Modifier.composed` usage (must use `ModifierNodeElement` + `Modifier.Node`). |
| `NO-ROUNDED-CORNER-SHAPE` | `mobile/**/*.kt` | Any raw `RoundedCornerShape` (must use `ContinuousSquircleShape`, `ConcentricShape`, `CircleShape`, `AppTheme.shapes`). |
| `NO-LEGACY-SHIMS` | `mobile/**/*.kt` | Any reference to retired APIs (`verticalScrollFadeMask`, `glassBackdropSource`, `LocalGlassBackdropLayer`, `pillPressFeedback`, `SettingsViewModel`, `PendingInboxSheet`). |
| `ENGINE-ANIMATION-ONLY` | `composeApp/commonMain` | Any `AppTheme.motion`, hardcoded `spring()`/`tween()`/`keyframes()`, or `animateContentSize` (must use `LocalTuduAnimationEngine.current` or `TuduBottomAnchoredMorphLayout`). |
| `NO-SCROLL-RECOMP-ANCHORS` | `composeApp/commonMain` | Any direct `onGloballyPositioned` in feature UI (must use `rememberAnchorBoundsHolder()` + `trackAnchorBounds` or `TuduDropdown`/`TuduDoublePillDropdown`). |
| `ENGINE-BLUR-LAYERING` | `composeApp/commonMain` | Any `RuntimeShader`, `RenderEffect`, `BlurEffect`, or `createPlatformBlurRenderEffect` in feature code (must live in `:tactile:compose:glass`). |
| `NO-LEGACY-OVERLAYS` | `composeApp/commonMain` | Any `androidx.compose.ui.window.Popup` or `Dialog` import (must use `TuduModalOverlayHost` primitives). |
| `NO-DEAD-BUTTONS` | `composeApp/commonMain` | Any unmapped empty `onClick = {}` handler (ignoring explicit scrim eat-taps with `indication = null` or `// intentional-noop`). |
| `MODAL-DISMISS-CONTRACT` | `composeApp/commonMain` | Any modal with empty `onDismiss = {}` unless explicitly marked `// mandatory-gate:` / `dismissOnBackdropTap = false`. |
| `SYNC-ENTITY-PARITY` | `RoomSyncLocalStore.kt` ↔ `server/src/` | Every `entityType` enqueued in mobile `sync_outbox` MUST exist in both `server/src/routes/syncRoutes.ts` and `server/src/storage/syncRepo.ts`. |

Self-tested by `scripts/lint-hierarchy.test.mjs` (`npm run test:scripts`).

### B. Behavioral Wiring Contract Tests (`EngineHierarchyAndWiringContractTest.kt`)
Located at `mobile/composeApp/src/jvmTest/kotlin/com/hyder/tudu/app/EngineHierarchyAndWiringContractTest.kt`. Verifies runtime ViewModel/Room/Bridge contracts:
- In-app updater cached-APK `"Install"` flow (zero re-download after cancelled Android Package Installer).
- `sync_outbox` dead-letter recovery after 5 failed attempts (prevents permanent head-of-line sync freeze).
- Room entity full-field `equals()` sensitivity so Flow `distinctUntilChanged()` never drops updates.
- Pull sync authoritative `server_seq` precedence and sparse `user_settings` tombstone guard.

---

## 4. Mandatory Checklist for Future Agents Adding Features

Whenever you add a new **screen, button, modal, dropdown, engine primitive, or sync entity**:
1. **Use Layer 1/2 primitives only**: Check Section 2 before writing any custom glass, blur, dropdown, picker, dialog, or animation code. If a new low-level capability is needed, implement it in `:tactile:compose` or `:core:designsystem` first and add it to Section 2.
2. **Retire old wrappers**: If you supersede an existing wrapper or ViewModel, delete it in the same PR and add its symbol name to `legacyShimPatterns` in `scripts/lint-hierarchy.mjs`.
3. **Add a behavioral wiring test**: Add a focused test method to `EngineHierarchyAndWiringContractTest.kt` (or the feature's `*ViewModelTest.kt`) asserting that every new button/toggle/modal/sync route performs its real mutation or bridge call end-to-end.
4. **Verify mechanically**: Run `npm run tokens:check && npm run lint:arch && npm run lint:hierarchy && npm run test:scripts` plus the Gradle JVM test suite before committing.
