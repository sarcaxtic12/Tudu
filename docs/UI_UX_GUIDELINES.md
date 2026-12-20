# Tudu UI/UX Guidelines

Concise operational contract for every mobile screen in `mobile/composeApp` and future `mobile/feature*` modules. Pairs with [DESIGN.md](../DESIGN.md) (tokens & motion physics) and [AGENTS.md](../AGENTS.md) (engineering guardrails).

---

## 1. Universal Primitive Contract

- Always call `:core:designsystem` primitives:
  - `TuduPill` — interactive or status pill surface.
  - `TuduDropdown` — option selector backed by a menu.
  - `TuduModeTogglePill` — direct two-state mode switcher.
  - `TuduSwitch` — immediate-effect boolean toggle.
  - `TuduSlider` — continuous/stepped numeric control.
  - `TuduHelpPopover` — inline `?` explanation beside complex headers.
- Never hand-craft ad-hoc pill borders, toggles, dropdowns, or sliders in `composeApp` or feature modules.
- **Material 3 Boundary:** Material 3 is allowed strictly as an `implementation` dependency inside `mobile/core/designsystem` (never `api`). `composeApp` and feature modules must never import Material 3. `material-icons-extended` is forbidden everywhere — use custom Canvas `TuduIcons`.

---

## 2. Control Signifiers & Behavior

- **Downward chevron (`⌄`) = Dropdown Menu:** Opens a selectable menu anchored to the control. Rotates `180°` while open (phase-deferred rotation).
- **Dual-arrow swap (`⇄`) = Direct Mode Toggle:** Immediately switches between two peer modes on tap without opening a menu (e.g., `Basic ↔ Advanced`, `Round-Robin ↔ Focus Mode`).
- **Switches take immediate effect:** Persist immediately on toggle. Never pair a switch with a separate `Save` button.
- **Primary floating actions:** Floating left-shifted pill navbar shows labels only for the active tab, paired with a separate `56dp` circular `+` pill on Tasks/Spend. When a focus timer is running off-tab, show the compact floating active timer mini-bar.

---

## 3. Pill Visual & Geometry Rules

- **Surface recipe:** Translucent tinted backdrop + crisp `1dp` lighter outer outline.
- **Zero top-of-pill highlight line:** Do not draw an inset top specular edge line on pills, dock capsules, or nav chrome.
- **Icon-only pills:** Must be strictly circular (`width == height`, `CircleShape`).
- **Touch targets:** Minimum `48×48dp` interactive hit target on every control (use transparent touch apron if the visual pill is smaller).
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
- **Theme parity:** Check **Light Porcelain**, **Dark Charcoal**, and **High-Contrast** modes for legibility, outline visibility, and WCAG contrast.
- **Zero M3 leakage:** Run `npm run lint:arch` to confirm `composeApp` / feature modules remain Material-3-free and `:core:designsystem` exposes zero `api` M3 deps.
