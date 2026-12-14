---
name: Light Porcelain
colors:
  surface: '#f9f9ff'
  surface-dim: '#d3daea'
  surface-bright: '#f9f9ff'
  surface-container-lowest: '#ffffff'
  surface-container-low: '#f0f3ff'
  surface-container: '#e7eefe'
  surface-container-high: '#e2e8f8'
  surface-container-highest: '#dce2f3'
  on-surface: '#151c27'
  on-surface-variant: '#46464a'
  inverse-surface: '#2a313d'
  inverse-on-surface: '#ebf1ff'
  outline: '#76777b'
  outline-variant: '#c7c6cb'
  surface-tint: '#5e5e62'
  primary: '#000000'
  on-primary: '#ffffff'
  primary-container: '#1b1b1f'
  on-primary-container: '#848387'
  inverse-primary: '#c7c6ca'
  secondary: '#3a665e'
  on-secondary: '#ffffff'
  secondary-container: '#bcece1'
  on-secondary-container: '#406c64'
  tertiary: '#000000'
  on-tertiary: '#ffffff'
  tertiary-container: '#001d34'
  on-tertiary-container: '#6d86a2'
  error: '#ba1a1a'
  on-error: '#ffffff'
  error-container: '#ffdad6'
  on-error-container: '#93000a'
  primary-fixed: '#e3e2e6'
  primary-fixed-dim: '#c7c6ca'
  on-primary-fixed: '#1b1b1f'
  on-primary-fixed-variant: '#46464a'
  secondary-fixed: '#bcece1'
  secondary-fixed-dim: '#a1d0c6'
  on-secondary-fixed: '#00201b'
  on-secondary-fixed-variant: '#214e47'
  tertiary-fixed: '#d0e4ff'
  tertiary-fixed-dim: '#afc9e8'
  on-tertiary-fixed: '#001d34'
  on-tertiary-fixed-variant: '#304962'
  background: '#f9f9ff'
  on-background: '#151c27'
  surface-variant: '#dce2f3'
typography:
  display-lg:
    fontFamily: Inter
    fontSize: 40px
    fontWeight: '600'
    lineHeight: 48px
    letterSpacing: -0.025em
  display-lg-mobile:
    fontFamily: Inter
    fontSize: 32px
    fontWeight: '600'
    lineHeight: 38px
    letterSpacing: -0.02em
  headline-lg:
    fontFamily: Inter
    fontSize: 28px
    fontWeight: '600'
    lineHeight: 34px
    letterSpacing: -0.02em
  headline-md:
    fontFamily: Inter
    fontSize: 22px
    fontWeight: '600'
    lineHeight: 28px
    letterSpacing: -0.015em
  headline-sm:
    fontFamily: Inter
    fontSize: 18px
    fontWeight: '600'
    lineHeight: 24px
    letterSpacing: -0.01em
  title-lg:
    fontFamily: Inter
    fontSize: 16px
    fontWeight: '600'
    lineHeight: 22px
    letterSpacing: -0.01em
  title-md:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '600'
    lineHeight: 20px
    letterSpacing: 0em
  body-lg:
    fontFamily: Inter
    fontSize: 16px
    fontWeight: '400'
    lineHeight: 24px
    letterSpacing: 0em
  body-md:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '400'
    lineHeight: 20px
    letterSpacing: 0em
  label-lg:
    fontFamily: Inter
    fontSize: 13px
    fontWeight: '500'
    lineHeight: 18px
    letterSpacing: 0.01em
  label-md:
    fontFamily: Inter
    fontSize: 12px
    fontWeight: '500'
    lineHeight: 16px
    letterSpacing: 0.01em
  label-sm:
    fontFamily: Inter
    fontSize: 11px
    fontWeight: '500'
    lineHeight: 14px
    letterSpacing: 0.02em
rounded:
  sm: 0.25rem
  DEFAULT: 0.5rem
  md: 0.75rem
  lg: 1rem
  xl: 1.5rem
  full: 9999px
spacing:
  gutter: 1rem
  margin: 1.5rem
  space-xs: 0.25rem
  space-sm: 0.5rem
  space-md: 1rem
  space-lg: 1.5rem
  space-xl: 2rem
---

## Brand & Style

This design system embodies a calm, institutional personal finance and productivity aesthetic. It pairs **Minimalism** and **Corporate / Modern** precision with restrained **Glassmorphism** reserved exclusively for navigation chrome.

- **Target Audience:** Individuals managing personal budgets, savings goals, and daily tasks who prefer a quiet, distraction-free, and trustworthy interface.
- **Emotional Response:** Clarity, composure, and financial control. High-legibility typography and matte surfaces eliminate visual noise, allowing numerical data and task states to stand out effortlessly.

## Colors

The palette is anchored by a cool-white canvas and crisp charcoal ink, paired with colorblind-safe, desaturated chart tones.

- **Surfaces & Ink:**
  - **Canvas:** `#F5F6F8` (Soft cool-white background)
  - **Card Surface:** `#FFFFFF` (Pure white matte 2D cards)
  - **Hairline Border:** `#E4E6EB` (Ultra-faint structural dividers and card outlines)
  - **Primary Ink:** `#141518` (Headlines, primary figures, active icons, primary buttons)
  - **Secondary Text:** `#6B7280` (Muted slate for labels, timestamps, and metadata)
  - **Navigation Chrome:** `rgba(255, 255, 255, 0.72)` with backdrop blur for translucent frosted Liquid Glass bars.
- **Data Visualization & Semantic Tones (Colorblind-Safe):**
  - **Under-Pace / On-Track:** `#5E8B82` (Desaturated sage-teal)
  - **Over-Pace / Alert:** `#C46D5E` (Muted terracotta-coral)
  - **Banked Savings:** `#647D99` (Soft slate-blue)
  - **Chart Tracks:** `#E4E6EB` (Neutral cool-gray background tracks)

## Typography

**Inter** is used exclusively across all roles to maintain institutional clarity and compact vertical density.

- **Tabular Numbers:** Apply `font-variant-numeric: tabular-nums` to all currency values, account balances, percentages, dates, and countdowns so columns of figures align cleanly.
- **Hierarchy:** Rely on weight (`600` vs `400`) and color contrast (`#141518` vs `#6B7280`) rather than oversized display scales.

## Layout & Spacing

This design system uses a **12-column fluid grid** with `1rem` (16px) gutters and `1.5rem` (24px) outer canvas margins.

- **Mobile (< 640px):** Collapses to a 4-column fluid grid with `1rem` (16px) outer margins and `0.75rem` (12px) gutters. Cards stack vertically with `space-md` (16px) gaps.
- **Tablet (640px – 1024px):** Expands to an 8-column grid with `1.5rem` (24px) margins. Summary cards pair in 2-column rows.
- **Desktop (> 1024px):** Full 12-column grid capped at a comfortable reading width (`1200px` max-width container centered on the `#F5F6F8` canvas), allowing 3-column dashboard overviews and split ledger/task views.

## Elevation & Depth

Hierarchy is achieved through **low-contrast outlines** for content and **glassmorphism** for navigation chrome:

- **Matte 2D Cards:** Content cards sit flat on the `#F5F6F8` canvas with a `#FFFFFF` fill and a `1px solid #E4E6EB` hairline border. Do not apply drop shadows to standard cards.
- **Liquid Glass Navigation Chrome:** Floating top bars, bottom tab bars, and sticky action headers use a translucent white surface (`rgba(255, 255, 255, 0.72)`) paired with `backdrop-filter: blur(20px) saturate(180%)` and a `1px solid rgba(228, 230, 235, 0.8)` hairline edge.

## Shapes

The shape language uses **8px to 20px** rounded corners to soften the institutional grid without feeling playful:

- **Small Controls (8px / `0.5rem`):** Inputs, checkboxes, small buttons, and compact tags.
- **Standard Cards & Containers (16px / `1rem`):** Dashboard widgets, task groups, and modal sheets.
- **Large Floating Chrome & Hero Cards (20px / `1.25rem`):** Floating Liquid Glass navigation pills and primary summary cards.

## Components

- **Buttons:**
  - *Primary:* `#141518` fill, `#FFFFFF` text, `8px` radius, `0.5rem 1rem` padding.
  - *Secondary:* `#FFFFFF` fill, `1px solid #E4E6EB` border, `#141518` text, `8px` radius.
  - *Ghost:* Transparent fill, `#6B7280` text, `#F5F6F8` hover state.
- **Chips:** `9999px` pill or `8px` rounded-square, `#F5F6F8` background with `1px solid #E4E6EB` border, `12px` medium Inter label. Status chips use 12% opacity tints of `#5E8B82` (under-pace) or `#C46D5E` (over-pace) with matching dark ink.
- **Lists & Ledger Rows:** Full-width rows separated by `1px solid #E4E6EB` hairline dividers. Left-aligned title and category metadata; right-aligned tabular-numeral amounts.
- **Checkboxes & Radio Buttons:** `18px`–`20px` crisp `1.5px` `#E4E6EB` border (hover `#6B7280`), transitioning to solid `#141518` fill with `#FFFFFF` checkmark when active.
- **Input Fields:** `#FFFFFF` fill, `1px solid #E4E6EB` border, `8px` radius, `14px` Inter text. Focus state shifts border to `#141518` without heavy outer glow rings.
- **Cards:** `#FFFFFF` matte fill, `1px solid #E4E6EB` hairline border, `16px`–`20px` radius, `1.25rem`–`1.5rem` internal padding.
- **Budget Pace Bars:** `6px`–`8px` height pill tracks in `#E4E6EB`, filled with `#5E8B82` (under-pace), `#C46D5E` (over-pace), or `#647D99` (banked savings).