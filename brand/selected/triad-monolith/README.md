# Concept C: Triad Monolith (Selected Official Emblem)

**Status:** Selected and wired live into `mobile/androidApp/src/main/res/` and `AndroidManifest.xml`.

## Concept & Symbolism
**Triad Monolith** avoids generic lettermarks and depicts Tudu's three functional pillars (**Tasks**, **Focus**, **Spend**) as three calibrated geometric planes sliced cleanly out of a single monolithic block along parallel `45 deg` channels:
- **Top-Left Keystone (`#849EC4` dark / `#1F4D8F` light):** Institutional Slate Focus anchor representing intentional focus and priority framing.
- **Ascending Diagonal Ribbon (`#F4F5F7` dark / `#1B1B1F` light):** Forward, upward momentum across daily execution and rollover progress.
- **Bottom-Right Anchor (`#F4F5F7` dark / `#1B1B1F` light):** Structural ground and balanced financial foundation.

## Exact Mathematical Construction (512 x 512 Master Canvas)
- **Outer Container:** Exact port of `G2SquircleGeometry` (`smoothing = 0.60`), `R = 114px` outer tile with `28px` concentric inset inner matte plate (`456 x 456`, `R = 86px`, hairline rim, zero drop shadows).
- **Emblem Bounding Box:** `228 x 228px` centered at `(256, 256)` (`x, y in [142, 370]`).
- **45-Degree Channel Equations (`x + y = c`):**
  - Center axis: `x + y = 512`
  - Ascending ribbon band: `x + y in [468, 556]` (`62.23px` perpendicular width)
  - Parallel negative-space channels: `21.21px` perpendicular width (`delta(x + y) = 30px`)
  - Top-left keystone: `x + y <= 438`
  - Bottom-right anchor: `x + y >= 586`
- **Corner Filleting:** Uniform `22px` circular tangent fillets on all interior and exterior vertices for tactile consistency with Tudu's pill and squircle surfaces.
- **Android 17 Adaptive Icon Safe Zone:** Maximum radial distance from `(256, 256)` after corner filleting is `148.2px`, safely inside the `156.44px` (`66dp` / `108dp`) adaptive safe circle with zero clipping across Squircle, Circle, Rounded Square, and Teardrop OEM masks.
