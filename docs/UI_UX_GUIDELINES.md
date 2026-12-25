# Tudu UI/UX Guidelines

Concise operational contract for every mobile screen in `mobile/composeApp` and future `mobile/feature*` modules. Pairs with [DESIGN.md](../DESIGN.md) (tokens & motion physics) and [AGENTS.md](../AGENTS.md) (engineering guardrails).

---

## 1. Universal Primitive Contract

Always call `:tactile:*` and `:core:designsystem` primitives — never hand-craft ad-hoc pill borders, toggles, dropdowns, sliders, modals, chip rows, or settings rows in `composeApp` or feature modules:

- `TuduPill` — interactive or status pill surface (`SM=32dp`, `MD=40dp`, `LG=48dp`, `FAB=56dp`; variants `GLASS`, `PRIMARY`, `TONAL`, `OUTLINED`, `DANGER`, `GHOST`).
- `TuduDropdown` / `TuduDropdownPill` / `TuduDoublePillDropdown` — zero-recomposition option selectors backed by `rememberAnchorBoundsHolder()` + `TuduAnchoredDropdownOverlay` for real frosted blur and spring animation (`popover` `16dp`); full-width dropdowns use `spreadContent` for left-label / right-chevron alignment.
- `TuduDatePickerField` / `TuduDatePickerModal` — universal date selection field and modal picker (no raw date text fields), hosted on `TuduFloatingDialogModal(opaque = true, showCloseButton = true)` with directional month slide, `0.97f` depth scale, fade, spring-gliding day selection indicator, and a unified bottom-left `Clear` text button.
- `TuduTimePickerField` / `TuduTimePickerModal` — universal time selection field and modal picker hosted on `TuduFloatingDialogModal(opaque = true)` with top-right close button, 3 quick presets (`9:00 AM`, `2:00 PM`, `6:00 PM`), editable Hour/Minute fields with a pixel-centered colon, and a unified bottom-left `Clear` text button.
- Custom Reminder units use plain-language labels (`min before` / `hr before` / `day before`).
- `TuduFloatingSheetModal` & `Modifier.curvedScrollEdgeFade` — universal floating concentric `36dp` (`sheetOuter`, `2dp` rim) modal sheet routed through `TuduOverlayModal` + `TuduFrostedGlassSurface` + inner `ProvideConcentricContainerRadius` with full `statusBarsPadding()`, `navigationBarsPadding()`, `imePadding()` clearance, universal drag-to-dismiss on the top handle (`HyperbolicRubberBand` + `graphicsLayer`), standardized optional `title`/`subtitle`/`showCloseButton` (`TuduModalCloseButton`), `opaque: Boolean = false` engine mode, and `Modifier.Node`-based G2 curve-following scroll-edge alpha dissolution + 2-pass separable Gaussian progressive blur (`Modifier.curvedScrollEdgeFade`, 6-pair bilinear Gaussian AGSL `RenderEffect` with thermal-gated sigma and pure `DstIn` fallback on API 29-32/JVM/iOS).
- `TuduFloatingDialogModal` & `TuduConfirmationDialog` — universal centered concentric `36dp` (`sheetOuter`, `1dp` rim) dialogs routed through `TuduOverlayModal` + `TuduFrostedGlassSurface` + `ProvideConcentricContainerRadius` with standardized `title` + top-right `TuduModalCloseButton` (`showCloseButton = true` by default when titled).
- `TuduFrostedGlassSurface` — live frosted glass backdrop surface powered by the `:tactile:compose` 4-tier AGSL/SkSL pipeline (`HIGH` → `BALANCED` → `FROSTED_BLUR` → `STATIC_MATTE`), `LiquidGlassBackdropState`, `AndroidGlassEnvironment`, and Light Porcelain APCA scrim floors (`0.82` regular / `0.86` adaptive / `0.90` tinted / `0.98` solid).
- `TuduModalOverlayHost` / `TuduOverlayModal` (`LocalTuduModalOverlayHost`) — root-scoped glass modal/picker/dialog host rendering overlays as siblings above the live glass backdrop with `NavigationBackHandler` predictive back.
- `TuduAnimationEngine` (`LocalTuduAnimationEngine`) & `TuduBottomAnchoredMorphLayout` — centralized single-source-of-truth motion engine with 8 categories (`buttons`, `pages`, `popups`, `dockComposer`, `calendar`, `lists`, `numerics`, `feedback`) plus bottom-locked concentric morphing (`resolveBottomAnchoredMorphMetrics` / `resolveDockFooterLayout`) so popups compress and pack down into the dock with zero vertical jump while the nav bar expands back to normal width.
- `ContinuousSquircleShape` / `ConcentricShape` (`LocalConcentricContainerRadius`, `resolveConcentricOuterRadius`, `rememberConcentricOuterShape`) — exact G² 60% smoothing, concentric inner radii (`R_outer - padding`), and concentric outer card/shell radii (`R_inner + padding`) for cards wrapping full-pill controls.
- `TuduModeTogglePill` — direct two-state mode switcher (`⇄` `MODE_SWAP` glyph).
- `TuduSwitch` — immediate-effect magnetic spring boolean toggle (supports tap & 1:1 horizontal drag scrub).
- `TuduSlider` — continuous/stepped numeric control rebuilt purely on `compose.foundation` (100% zero Material 3).
- `TuduHelpPopover` — inline `?` explanation beside complex headers, anchored inside `TuduModalOverlayHost` (`TuduAnchoredDropdownOverlay`) with live frosted blur (`popover` `16dp`) and `ProvideConcentricContainerRadius` (matching dropdowns and the Tasks Filter popover).
- `TuduDoublePillSelector` — outer `CircleShape` housing with left label and nested inner outlined value pill (`CHEVRON_DOWN` for dropdowns or `CHEVRONS_UP_DOWN` when `isCycle = true`).
- `TuduGroupedCard` — grouped settings/menu container adapting to `MenuDensityStyle` (`GROUPED_CARDS`, `COMPACT_LIST`, `MINIMAL`), with optional `shape` override (e.g., `rememberConcentricOuterShape` when wrapping full-pill controls such as Server Power Controls).
- `TuduSettingsRow` — settings/menu row supporting leading icon, title, optional subtitle (hidden in `COMPACT_LIST`), top hairline divider (omitted in `MINIMAL`), tap action, and trailing slot across all 3 `MenuDensityStyle` modes.
- `TuduSubtaskConnectorRow` — indented `↳` (`SUBDIRECTORY_ARROW`) full-pill subtask row (both toggleable view-mode overload and editable composer overload with circular `×` remove pill).
- `TuduDestructivePill` — isolated destructive full-pill action using institutional mauve-ash `alertContainer` fill, `alertAccent` foreground, and `1dp` `alertAccent` (`40%` alpha) outline.
- `TuduTagChip` & `TuduChipFlowRow` — selectable context tag pill chip (`slateContainer`/`slateFocus` when active, `bgSurface2`/`textSecondary` when idle) with optional `+ Tag` trigger (`isAddTrigger = true`). Wrap chip rows with `TuduChipFlowRow` + `compactVerticalApron` to avoid double vertical apron spacing (e.g., Base Tags, Server Controls).
- `TuduPullToRefreshBox` — zero-Material-3 pull-to-refresh wrapper powered by `HyperbolicRubberBand`, `THRESHOLD_ARM`/`CONFIRM_CALM` haptics, and draw-phase `graphicsLayer` frosted sync pill across all 4 top-level tabs (`Tasks | Focus | Spend | Menu`).
- `FloatingBottomNavBar` / `FloatingNavPill` — single-instance 4-tab concentric dock (`Tasks | Focus | Spend | Menu`) continuously morphing between resting `56dp` (`4dp` padding) and compressed `48dp` composer states via `dockComposer`, paired with resting contextual FAB (`Tasks`/`Spend`), centered dock (`Focus`/`Menu`), `36dp` frosted `D1`/`D2` composer housing, and circular progress ring Active Focus Timer mini-bar.

- **100% Zero Material 3 Boundary:** Material 3 and `material-icons-extended` are completely removed from `:core:designsystem` and forbidden across **ALL** `mobile/` modules (`:tactile:*`, `:core:designsystem`, `:composeApp`, `:androidApp`, `:feature*`). Use custom Canvas `TuduIcons`.

---

## 2. Control Signifiers & Behavior

- **Downward chevron (`⌄`) = Dropdown Menu:** Opens a selectable frosted glass menu anchored to the control (`TuduDropdown` / `TuduAnchoredDropdownOverlay`). Use dropdowns for every multi-option setting (`> 1` choice) across Spend Settings, Preferences, Settings, and composers. Rotates `180°` while open (phase-deferred rotation).
- **Dual-arrow swap (`⇄`) / up-down chevrons = Direct Mode Toggle / Cycle:** Immediately switches or cycles values on tap without opening a menu (e.g., `Basic ↔ Advanced`, `Round-Robin ↔ Focus Mode`, `TuduDoublePillSelector(isCycle = true)`).
- **Switches and option selectors take immediate effect:** Persist immediately on toggle or selection across Preferences, Settings, and Spend Settings (serialized cleanly to Room + `sync_outbox`). Never pair settings switches with a separate `Save` button.
- **4-tab floating dock & contextual FAB:** Active tab displays icon + label; inactive tabs stay icon-only with optional tabular badge counts, honoring the strict `1:1` circular invariant on icon-only nav tabs (`48dp` resting, `40dp` compressed composer). Top-level tabs support horizontal swipe (`HorizontalPager`). The dock pairs with a contextual circular FAB on **Tasks** (`ADD_GEOMETRIC`) and **Spend** (`ADD_CARD`), rests centered alone on **Focus** and **Menu**, and hides on Menu subpages and full-screen Spend Settings (both rendered inside the live `liquidGlassBackdrop` container so overlays blur them cleanly).
- **Menu version footer:** Render the dynamic version footer (`Tudu vX.Y.Z`) at the bottom of the Menu root screen.
- **Concentric `D1`/`D2` composer sheets:** Opening a composer wraps both composer fields and the embedded compressed icon-only 4-tab nav + optional footer action + submit pill + `×` close pill inside a single `36dp` (`sheetOuter`) frosted housing.
- **Active Focus Timer mini-bar:** When a focus timer is running off-tab, float the compact pill above the resting dock with a `36dp` circular Canvas progress ring (`slateFocus`, or `alertAccent` on overtime) wrapping the inline Pause/Play control.
- **Pill-shaped task rows:** Task rows render as rounded-full pills (`CircleShape`) and support two-tap subtask expansion using indented `TuduSubtaskConnectorRow` pills.

---

## 3. Pill Visual & Geometry Rules

- **Surface recipe:** Translucent tinted backdrop + crisp `1dp` outer outline. **Zero drop shadows** on cards and pills.
- **Zero top-of-pill highlight line:** Do not draw an inset top specular edge line on pills, dock capsules, or nav chrome.
- **Icon-only pills:** Must be strictly circular (`width == height`, `CircleShape`).
- **Touch targets:** Minimum `48×48dp` interactive hit target on every control (use transparent vertical touch apron when visual pill height is smaller, e.g. `SM=32dp`, `MD=40dp`, `TuduDoublePillSelector=38dp`).
- **Optical horizontal padding:** Give pill labels balanced leading/trailing padding, slightly wider on the text side when paired with an icon or chevron.

---

## 4. Plain-Language Copywriting

- Write calm, human language. Ban internal engineering or schema jargon in visible UI:
  - Avoid `"Logical day cutoff"` → use `"Day resets at"`.
  - Avoid `"Late-start silent threshold"` → use `"Late-start grace window"`.
  - Avoid `"Sync outbox pending"` / `"Row tombstoned"` → use `"Waiting to sync"` / `"Removed"`.
- Use **verb-first CTAs** (`"Start focus"`, `"Add task"`, `"Log expense"`, `"Reset budget"`).
- Pair complex settings or scheduling sections with an inline `?` `TuduHelpPopover` placed right beside the section header so controls stay uncluttered.

---

## 5. Verification Checklist

Before completing any UI change, verify:

- **Tabular numerals:** Every timer, stopwatch, currency figure, count, and numeric readout sets `fontFeatureSettings = "tnum"`.
- **Phase-deferred animations:** Read animated offsets, scales, rotations, alpha, and drag/scrub deltas inside Layout/Draw phases (`Modifier.offset { }`, `Modifier.graphicsLayer { }`, `Modifier.drawWithCache { }`).
- **Theme parity & Glass Clarity:** Check **Obsidian Charcoal (Dark)**, **Light Porcelain (Light)** (verifying APCA `|Lc| >= 75` / WCAG `>= 4.5:1` scrim floors across `Regular | Tinted | Solid` clarity presets), and **High-Contrast** modes for legibility and outline visibility.
- **Zero M3, Hierarchy & Token Drift Check:** Run `npm run tokens:check`, `npm run lint:arch`, and `npm run lint:hierarchy` (see [ENGINE_HIERARCHY_AND_TESTING.md](ENGINE_HIERARCHY_AND_TESTING.md)) to confirm `TactileTokens.kt` is in sync with `tokens/tudu.tokens.json`, zero legacy wrappers/shaders/`Modifier.composed` exist, and ALL `mobile/` modules remain 100% Material-3-free.
