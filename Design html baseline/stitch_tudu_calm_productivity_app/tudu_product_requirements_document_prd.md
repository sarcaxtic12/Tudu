# Tudu — Product Requirements Document (PRD)

## 1. Overview & Vision
**Tudu** is a calm, institutional personal productivity and finance Android mobile application (390×844 viewport) designed to unify daily task execution, structured focus sessions, and mindful spending under a single, distraction-free interface.

- **Core Philosophy:** Calm, institutional clarity. Zero neon accents, zero cluttered grids, and zero manipulative gamification.
- **Target Platform:** Android Mobile (390×844px primary viewport).
- **Visual Language:** Matte 2D content cards (`20px` corner radius, ultra-faint hairline borders), tabular numerals for all time/currency data, and a unified bottom-anchored concentric **Liquid Glass** navigation dock.
- **Themes:**
  - **Dark Charcoal** (Primary): Deep charcoal canvas (`#121316`), elevated matte cards (`#1F1F23`), crisp off-white typography.
  - **Light Porcelain** (Secondary): Soft cool-white canvas (`#F9F9FF`), pure white matte cards (`#FFFFFF`), dark ink typography.

---

## 2. Information Architecture & Navigation
Tudu is organized around a persistent **3-Tab Bottom-Anchored Concentric Liquid Glass Dock** with an active translucent inner glass lens:
1. **Tasks** — Daily task management, time estimation, and pinning.
2. **Focus** — Structured time-blocking, round-robin execution, and break management.
3. **Spend** — Chronological expense ledger, daily rollover budgeting, and spending analytics.

A consistent **Top Utility Bar** anchors each screen with contextual controls on the left and a circular frosted **Settings** icon button on the right.

---

## 3. Core Modules & Features

### 3.1 Tab 1: Tasks (`Tudu — Tasks`)
- **Purpose:** Capture, estimate, and prioritize daily tasks without visual overwhelm.
- **Key Components:**
  - **Matte 2D Task Cards:** Clean task rows with subtle non-neon status/estimate badges.
  - **Archive Summary Pill:** Quiet footer pill summarizing completed work (e.g., `Yesterday · 6 archived · Est 3h 10m vs Act 3h 52m`).
  - **Unified Bottom Dock:** Includes an inline `+ Add task...` composer nested directly above the 3-tab navigation capsule, plus a persistent active-block mini-bar when a focus session is running.

### 3.2 Tab 2: Focus (`Tudu — Focus`)
- **Purpose:** Execute deep work in structured, interleaved blocks with automatic or custom breaks.
- **Key Components:**
  - **Top Utility Bar:** `Focus` title with session window subtitle (`12:00 - 18:00 (6h)`), frosted `Round-Robin` mode pill, and Settings button.
  - **Active Session Hero Card:** Displays `Block 2 of 6`, large tabular countdown (`24:16`), active task title (`COMP 2804 Assignment`), slim linear progress bar, and two monochrome pill buttons (`Pause` and `Done Early`).
  - **Interleaved Segmented Timeline:** 48px tabular time gutter (`12:00`–`13:40`) with a vertical hairline rail and active dot, paired with proportional 30m work block cards and slim break connector pills (`10m Break · Auto`, `15m Break · Custom`).
  - **Task Pull:** Quiet footer pill (`+ Pull from Tasks (3 pinned)`) to queue pinned tasks.

#### 3.2.1 Block-End Decision Sheet (`Tudu — Block-End Decision Sheet`)
- **Purpose:** Frictionless transition when a focus block timer completes.
- **Container:** Bottom-anchored frosted Liquid Glass sheet (`28px` rounded top corners, specular top rim, grab handle) over a softly dimmed Focus screen.
- **3-Row Layout:**
  1. **Header Context:** `Block Complete` eyebrow, task title, low-key tabular overtime pill (`+02:14`), and `Up next: 10m Break -> Study Stats (30m) · 45m breaks left`.
  2. **Compact Dropdown Action Row:** Two equal-width glass pills—`Extend v` (popover with `+5 min`, `+10 min`, `+15 min`, `Keep Going (Stopwatch)`, and `Shift day | Trim next` toggle) and `Adjust v` (skip break, resize next block, end session early).
  3. **Primary Hero CTA:** Full-width monochrome off-white capsule button (`Complete & Take 10m Break`).

### 3.3 Tab 3: Spend (`Tudu — Spend`)
- **Top Utility Bar:** Segmented switcher (`Ledger | Stats`), `3 Pending` mini-pill with desaturated indicator dot (opens review sheet), and Settings button. (Stats mode adds a `Dec 2026 v` month selector.)

#### 3.3.1 Ledger Mode (`Tudu — Spend (Ledger)`)
- **Rollover Balance Hero Card:** Displays `Safe to spend today` (`$42.50 CAD`), `Day | Week | Month` micro-pill switcher, low-saturation sage-teal horizontal pace bar with vertical pace notch, and `+$14.20 rolled in from yesterday`.
- **Chronological Ledger Feed:** Minimalist date header (`Today · $18.40 CAD`) with spacious matte rows (category icon, merchant, account/category subtitle, right-aligned tabular amount) and muted excluded/refund rows.
- **Excluded Purchases Drawer:** Collapsed footer pill (`Excluded Large Purchases · $1,240.00 CAD (2)`).
- **Unified Bottom Dock:** `+ Log CAD expense...` composer nested above the 3-tab nav capsule.

#### 3.3.2 Stats Mode (`Tudu — Spend (Stats)`)
- **Strict Constraint:** Zero pie charts or donut charts. Colorblind-safe, muted palette (desaturated sage-teal for under-pace, muted terracotta-coral for over-pace, soft slate-blue for banked savings).
- **Data Cards:**
  1. **Rollover & Banked Savings Hero:** `+$38.20 Under Budget`, `Banked YTD: $412.00` pill, and horizontal bullet bar with expected-pace notch and diagonal hatching for over-budget states.
  2. **Daily Spend Pace:** Fixed readout strip (`Dec 14 · $94.20 spent · $12.80 under pace`) above a cumulative line chart vs. dashed ideal-pace diagonal and prior-month ghost curve.
  3. **Category Breakdown:** Slim 10px 100% horizontal segmented bar + top 5 sorted horizontal bars (Groceries, Dining & Coffee, Transit & Auto, Shopping, Subscriptions).
  4. **Top Merchants:** Ranked list of 4 merchants with visit counts and subtle proportional bars.
  5. **6-Month Comparison:** 6 rounded vertical columns (Jul–Dec) against a horizontal dashed Budget line + `Show Excluded` toggle pill.

---

## 4. Design System & Technical Constraints
- **Typography:** `Inter` with strict `tabular-nums` on all timers, dates, and currency figures.
- **Elevation & Surfaces:** Strictly flat matte 2D cards; depth is achieved through subtle surface tonal shifts and `1px` low-opacity hairline borders rather than drop shadows.
- **Bottom Dock Geometry:** All nested capsules (active timer bar, quick-add composer, 3-tab nav) must be strictly constrained within the 390px viewport width with `box-sizing: border-box` and zero horizontal overflow.
