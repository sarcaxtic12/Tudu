---
name: Tudu
colors:
  surface: '#121316'
  surface-dim: '#121316'
  surface-bright: '#38393c'
  surface-container-lowest: '#0d0e11'
  surface-container-low: '#1b1b1f'
  surface-container: '#1f1f23'
  surface-container-high: '#292a2d'
  surface-container-highest: '#343538'
  on-surface: '#e3e2e6'
  on-surface-variant: '#c4c7c9'
  inverse-surface: '#e3e2e6'
  inverse-on-surface: '#303034'
  outline: '#8e9193'
  outline-variant: '#444749'
  surface-tint: '#c5c6c8'
  primary: '#ffffff'
  on-primary: '#2e3132'
  primary-container: '#e1e2e4'
  on-primary-container: '#626566'
  inverse-primary: '#5c5f60'
  secondary: '#c0c7d5'
  on-secondary: '#2a313b'
  secondary-container: '#424955'
  on-secondary-container: '#b2b9c6'
  tertiary: '#ffffff'
  on-tertiary: '#442b00'
  tertiary-container: '#ffddb1'
  on-tertiary-container: '#855d19'
  error: '#ffb4ab'
  on-error: '#690005'
  error-container: '#93000a'
  on-error-container: '#ffdad6'
  primary-fixed: '#e1e2e4'
  primary-fixed-dim: '#c5c6c8'
  on-primary-fixed: '#191c1e'
  on-primary-fixed-variant: '#444749'
  secondary-fixed: '#dce3f1'
  secondary-fixed-dim: '#c0c7d5'
  on-secondary-fixed: '#151c26'
  on-secondary-fixed-variant: '#404752'
  tertiary-fixed: '#ffddb1'
  tertiary-fixed-dim: '#f2be71'
  on-tertiary-fixed: '#291800'
  on-tertiary-fixed-variant: '#614000'
  background: '#121316'
  on-background: '#e3e2e6'
  surface-variant: '#343538'
typography:
  display-lg:
    fontFamily: Inter
    fontSize: 32px
    fontWeight: '600'
    lineHeight: 38px
    letterSpacing: -0.02em
  headline-lg:
    fontFamily: Inter
    fontSize: 24px
    fontWeight: '600'
    lineHeight: 30px
    letterSpacing: -0.015em
  headline-md:
    fontFamily: Inter
    fontSize: 20px
    fontWeight: '600'
    lineHeight: 26px
    letterSpacing: -0.01em
  headline-sm:
    fontFamily: Inter
    fontSize: 18px
    fontWeight: '500'
    lineHeight: 24px
    letterSpacing: -0.01em
  title-lg:
    fontFamily: Inter
    fontSize: 16px
    fontWeight: '600'
    lineHeight: 22px
  title-md:
    fontFamily: Inter
    fontSize: 15px
    fontWeight: '500'
    lineHeight: 20px
  body-lg:
    fontFamily: Inter
    fontSize: 16px
    fontWeight: '400'
    lineHeight: 24px
  body-md:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '400'
    lineHeight: 20px
  body-sm:
    fontFamily: Inter
    fontSize: 13px
    fontWeight: '400'
    lineHeight: 18px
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
    letterSpacing: 0.02em
  label-sm:
    fontFamily: Inter
    fontSize: 11px
    fontWeight: '500'
    lineHeight: 14px
    letterSpacing: 0.03em
rounded:
  sm: 0.25rem
  DEFAULT: 0.5rem
  md: 0.75rem
  lg: 1rem
  xl: 1.5rem
  full: 9999px
spacing:
  gutter: 0.75rem
  margin: 1rem
  space-xs: 0.25rem
  space-sm: 0.5rem
  space-md: 1rem
  space-lg: 1.5rem
  space-xl: 2rem
---

## Brand & Style

This design system supports a calm, institutional personal productivity and finance mobile application. It is built for users who value clarity, discretion, and precision when managing daily tasks and personal finances. The interface evokes quiet confidence and focus—eliminating visual noise, gamified distractions, and aggressive color accents.

The aesthetic blends **Minimalism** with selective **Glassmorphism (Liquid Glass)**:
- **Matte Foundation:** Deep charcoal and graphite surfaces establish a grounded, low-glare reading environment.
- **Monochrome Restraint:** Hierarchy is driven by typography, spacing, and subtle tonal shifts rather than saturated hues.
- **Selective Liquid Glass:** Translucent frosted glass with a soft specular top-edge rim is reserved strictly for floating navigation controls, floating trays, and modal sheets, creating clear spatial separation above the matte content canvas.

## Colors

The palette is strictly dark-mode, built around matte charcoal surfaces and crisp, high-legibility neutrals. Neon colors, glowing borders, electric purples, and bright cyans are strictly prohibited.

- **Canvas & Surfaces:**
  - **Primary Canvas:** `#0E0F12` (Deep matte charcoal/graphite)
  - **Card Surface:** `#181A1F` (Quiet matte surface)
  - **Card Border:** `rgba(255, 255, 255, 0.06)` (Ultra-faint neutral hairline)
- **Typography & Monochrome Actions:**
  - **Primary Ink / Action:** `#F2F3F5` (Crisp off-white for primary text and monochrome primary buttons)
  - **Secondary Ink:** `#8E95A2` (Cool silver for metadata, labels, and secondary values)
- **Desaturated Micro-Indicators:**
  - **High Priority / Warning:** `#D4A359` (Muted amber)
  - **Overdue / Negative:** `#C97A7E` (Muted rose)

## Typography

The design system uses **Inter** across all roles for its institutional clarity, neutral geometry, and crisp legibility on dark surfaces.

- **Tabular Numerals:** All financial figures, balances, percentages, and due dates must enable `font-variant-numeric: tabular-nums` so columns of numbers align vertically without jitter.
- **Contrast & Pairing:** Headlines and primary values use `#F2F3F5` with tight negative tracking; supporting labels and timestamps use `#8E95A2` to establish clear hierarchy without heavy font weights.

## Layout & Spacing

The layout uses a **fluid grid** tailored for mobile-first productivity and financial workflows:
- **Mobile (< 640px):** 4-column fluid grid with `0.75rem` (12px) gutters and `1rem` (16px) outer margins. Cards span all 4 columns for focused reading, or 2 columns for compact summary metrics.
- **Tablet (640px – 1024px):** Expands to an 8-column fluid grid with `1.5rem` (24px) outer margins, allowing side-by-side task and ledger views.
- **Desktop (> 1024px):** 12-column fluid grid capped at a comfortable reading width, keeping financial tables and task lists scannable.

## Elevation & Depth

Visual hierarchy is split into two distinct planes:

1. **Matte Content Plane (Low-Contrast Outlines):**
   - The base canvas (`#0E0F12`) and matte cards (`#181A1F`) sit flat without drop shadows or glowing borders.
   - Separation is achieved solely through tonal contrast and ultra-faint neutral borders (`rgba(255, 255, 255, 0.06)`).

2. **Floating Liquid Glass Plane (Glassmorphism):**
   - Reserved strictly for floating navigation controls, floating trays, and modal sheets.
   - Surfaces use translucent frosted glass (`backdrop-filter: blur(20px)`), a soft specular white top-edge rim (`rgba(255, 255, 255, 0.14)`), and subtle inner depth to float cleanly above scrolled content.

## Shapes

The shape language is **Rounded**, balancing institutional structure with tactile approachability:
- **Primary Cards & Containers:** Use `20px` (`1.25rem`) soft corners to frame quiet matte surfaces.
- **Buttons & Inputs:** Use `0.5rem` (8px) to `0.75rem` (12px) corners, or full pill shapes for compact action chips and floating navigation controls.
- **Modal Sheets:** Use `1.5rem` (24px) top corners when anchored to the bottom of the viewport.

## Components

- **Buttons:** Monochrome primary buttons use crisp frosted off-white (`#F2F3F5`) with dark charcoal text (`#0E0F12`), or a muted silver-blue tint for secondary emphasis. Ghost buttons use `#8E95A2` text with subtle hover/press states.
- **Cards:** Quiet matte `#181A1F` background, `20px` soft corners, `1px` border in `rgba(255, 255, 255, 0.06)`, and `1rem` (`space-md`) internal padding.
- **Lists:** Clean, hairline-divided rows for tasks and transactions. Financial amounts are right-aligned using tabular numerals (`tabular-nums`).
- **Chips & Micro-Indicators:** Compact pill badges with desaturated status dots or text: muted amber (`#D4A359`) for high priority and muted rose (`#C97A7E`) for overdue items.
- **Checkboxes & Radio Buttons:** Crisp `1.5px` neutral borders (`rgba(255, 255, 255, 0.24)`) that fill with `#F2F3F5` and a dark `#0E0F12` checkmark when selected.
- **Input Fields:** Matte `#181A1F` or `#0E0F12` recessed fields with `rgba(255, 255, 255, 0.08)` borders, transitioning to `#F2F3F5` on focus without outer glow.
- **Floating Navigation & Modal Sheets:** Styled exclusively with Liquid Glass—frosted backdrop blur, translucent dark tint, and a soft specular white top-edge rim.