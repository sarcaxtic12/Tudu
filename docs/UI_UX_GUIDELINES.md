# Tudu UI/UX Guidelines

Concise operational contract for every mobile screen in `mobile/composeApp` and future `mobile/feature*` modules. Pairs with [DESIGN.md](../DESIGN.md) (tokens & motion physics) and [AGENTS.md](../AGENTS.md) (engineering guardrails).

---

## 1. Universal Primitive Contract

Always call `:core:designsystem` primitives — never hand-craft ad-hoc pill borders, toggles, dropdowns, sliders, or settings rows in `composeApp` or feature modules:

- `TuduPill` — interactive or status pill surface (`SM=32dp`, `MD=40dp`, `LG=48dp`, `FAB=56dp`; variants `GLASS`, `PRIMARY`, `TONAL`, `OUTLINED`, `DANGER`, `GHOST`).
- `TuduDropdown` / `TuduDropdownPill` — option selector backed by a translucent tinted menu (`popover` `16dp`); full-width dropdowns use `spreadContent` for left-label / right-chevron alignment.
- `TuduDatePickerField` / `TuduDatePickerModal` — universal date selection field and modal picker (no raw date text fields).
- `TuduTimePickerField` / `TuduTimePickerModal` — universal time selection field and modal picker (no raw time text fields).
- `TuduFrostedGlassSurface` — live frosted glass backdrop surface backed by `LocalGlassBackdropLayer` and `BlurEffect`.
- `TuduModeTogglePill` — direct two-state mode switcher (`⇄` `MODE_SWAP` glyph).
- `TuduSwitch` — immediate-effect magnetic spring boolean toggle (supports tap & 1:1 horizontal drag scrub).
- `TuduSlider` — continuous/stepped numeric control (wraps internal M3 `Slider` with zero M3 types exposed).
- `TuduHelpPopover` — inline `?` explanation beside complex headers.
- `TuduDoublePillSelector` — outer `CircleShape` housing with left label and nested inner outlined value pill (`CHEVRON_DOWN` for dropdowns or `CHEVRONS_UP_DOWN` when `isCycle = true`).
- `TuduGroupedCard` — grouped settings/menu container adapting to `MenuDensityStyle` (`GROUPED_CARDS`, `COMPACT_LIST`, `MINIMAL`).
- `TuduSettingsRow` — settings/menu row supporting leading icon, title, optional subtitle (hidden in `COMPACT_LIST`), top hairline divider (omitted in `MINIMAL`), tap action, and trailing slot across all 3 `MenuDensityStyle` modes.
- `TuduSubtaskConnectorRow` — indented `↳` (`SUBDIRECTORY_ARROW`) full-pill subtask row (both toggleable view-mode overload and editable composer overload with circular `×` remove pill).
- `TuduDestructivePill` — isolated destructive full-pill action using institutional mauve-ash `alertContainer` fill, `alertAccent` foreground, and `1dp` `alertAccent` (`40%` alpha) outline.
- `TuduTagChip` — selectable context tag pill chip (`slateContainer`/`slateFocus` when active, `bgSurface2`/`textSecondary` when idle) with optional `+ Tag` trigger (`isAddTrigger = true`).
- `FloatingBottomNavBar` — 4-tab concentric dock (`Tasks | Focus | Spend | Menu`) with resting contextual FAB (`Tasks`/`Spend`), centered dock (`Focus`/`Menu`), `36dp` frosted `D1`/`D2` composer housing, and circular progress ring Active Focus Timer mini-bar.

- **Material 3 Boundary:** Material 3 is allowed strictly as an `implementation` dependency inside `mobile/core/designsystem` (never `api`). `composeApp` and feature modules must never import Material 3. `material-icons-extended` is forbidden everywhere — use custom Canvas `TuduIcons`.

---

## 2. Control Signifiers & Behavior

- **Downward chevron (`⌄`) = Dropdown Menu:** Opens a selectable menu anchored to the control. Rotates `180°` while open (phase-deferred rotation).
- **Dual-arrow swap (`⇄`) / up-down chevrons = Direct Mode Toggle / Cycle:** Immediately switches or cycles values on tap without opening a menu (e.g., `Basic ↔ Advanced`, `Round-Robin ↔ Focus Mode`, `TuduDoublePillSelector(isCycle = true)`).
- **Switches take immediate effect:** Persist immediately on toggle. Never pair a switch with a separate `Save` button.
- **4-tab floating dock & contextual FAB:** Active tab displays icon + label; inactive tabs stay icon-only with optional tabular badge counts, honoring the strict `1:1` circular invariant on icon-only nav tabs (`48dp` resting, `40dp` compressed composer). Top-level tabs support horizontal swipe (`HorizontalPager`). The dock pairs with a contextual circular FAB on **Tasks** (`ADD_GEOMETRIC`) and **Spend** (`ADD_CARD`), rests centered alone on **Focus** and **Menu**, and hides on Menu subpages.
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
- **Theme parity:** Check **Obsidian Charcoal (Dark)**, **Light Porcelain (Light)**, and **High-Contrast** modes for legibility, outline visibility, and WCAG contrast.
- **Zero M3 leakage:** Run `npm run lint:arch` to confirm `composeApp` / feature modules remain Material-3-free and `:core:designsystem` exposes zero `api` M3 deps.
