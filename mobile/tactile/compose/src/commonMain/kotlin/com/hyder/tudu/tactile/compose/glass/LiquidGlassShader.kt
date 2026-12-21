package com.hyder.tudu.tactile.compose.glass

/**
 * AGSL/SkSL refractive liquid glass runtime shader applied AFTER backdrop Gaussian blur.
 *
 * Rim profiles (`rimProfile`):
 * - `0` = TORIC (`1 - sqrt(1 - u^2)`)
 * - `1` = SMOOTH (`0.30*u + 0.70*u^2`)
 * - `2` = DROPLET (`(1 - sqrt(1 - u^2)) - 0.35*sin(pi*u)`)
 *
 * Chromatic dispersion is strictly motion-gated: when `dispersionStrength <= 0.001`,
 * the shader collapses to a single `backdrop.eval` texture sample.
 */
object LiquidGlassShader {
    const val AGSL_SOURCE: String = """
uniform shader backdrop;
uniform float2 size;
uniform float2 margin;
uniform float cornerRadius;
uniform float bevelWidth;
uniform int rimProfile;
uniform float dispersionStrength;
uniform float isDark;

float sdRoundedBox(float2 p, float2 halfSize, float radius) {
    float minHalf = min(halfSize.x, halfSize.y);
    float r = min(radius, minHalf);
    float2 q = abs(p) - (halfSize - float2(r));
    // For full pills/circles (r ~= minHalf), keep exact circular SDF; for rounded rectangles,
    // use a slight G2-like superellipse blend (p = 2.4) so shader bevels hug ContinuousSquircleShape.
    if (r >= minHalf - 0.5 || q.x <= 0.0 || q.y <= 0.0) {
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }
    float2 nq = q / max(r, 0.001);
    float pExp = 2.35;
    float dSuper = pow(pow(nq.x, pExp) + pow(nq.y, pExp), 1.0 / pExp) * r;
    return dSuper - r;
}

float2 sdfNormal(float2 p, float2 halfSize, float radius) {
    float eps = 0.75;
    float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, radius)
             - sdRoundedBox(p - float2(eps, 0.0), halfSize, radius);
    float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, radius)
             - sdRoundedBox(p - float2(0.0, eps), halfSize, radius);
    float2 grad = float2(dx, dy);
    float len = length(grad);
    return (len > 0.0001) ? (grad / len) : float2(0.0, -1.0);
}

float evaluateRimProfile(float u, int profile) {
    float s = smoothstep(0.0, 1.0, u);
    if (profile == 0) {
        return (1.0 - sqrt(max(0.0, 1.0 - s * s))) * s;
    } else if (profile == 2) {
        return ((1.0 - sqrt(max(0.0, 1.0 - s * s))) - 0.28 * sin(3.14159265 * s)) * s;
    } else {
        return s * s * (0.35 + 0.65 * s);
    }
}

half4 main(float2 fragCoord) {
    float2 halfSize = max(0.5 * size, float2(1.0));
    float2 localPos = fragCoord - margin;
    float2 p = localPos - halfSize;

    float sd = sdRoundedBox(p, halfSize, cornerRadius);
    float distIn = -sd;
    float bevel = max(bevelWidth, 0.001);

    float2 maxCoord = size + 2.0 * margin;
    if (distIn <= 0.0 || distIn >= bevel) {
        return backdrop.eval(clamp(fragCoord, float2(0.0), maxCoord));
    }

    float u = clamp(1.0 - (distIn / bevel), 0.0, 1.0);
    float2 normal = sdfNormal(p, halfSize, cornerRadius);
    float profileHeight = evaluateRimProfile(u, rimProfile);

    float2 refractOffset = -normal * (profileHeight * bevel * 0.34);
    float2 sampleCoord = clamp(fragCoord + refractOffset, float2(0.0), maxCoord);

    half4 baseColor;
    if (dispersionStrength <= 0.001) {
        baseColor = backdrop.eval(sampleCoord);
    } else {
        float2 dispOffset = normal * (dispersionStrength * u * u * bevel * 0.12);
        half4 rSample = backdrop.eval(clamp(sampleCoord + dispOffset, float2(0.0), maxCoord));
        half4 gSample = backdrop.eval(sampleCoord);
        half4 bSample = backdrop.eval(clamp(sampleCoord - dispOffset, float2(0.0), maxCoord));
        baseColor = half4(rSample.r, gSample.g, bSample.b, gSample.a);
    }

    // Tight optical grazing halo concentrated near the outer rim (eliminates muddy wide white smudges)
    float u2 = u * u;
    float grazing = u2 * u2;
    float fresnel = 0.03 + 0.97 * grazing;

    float2 keyLightDir = normalize(float2(-0.55, -0.83));
    float2 bounceLightDir = normalize(float2(0.55, 0.83));
    float keyDot = max(0.0, dot(normal, keyLightDir));
    float keyDot2 = keyDot * keyDot;
    float keyLobe = keyDot2 * keyDot2;
    float bounceDot = max(0.0, dot(normal, bounceLightDir));
    float bounceDot2 = bounceDot * bounceDot;
    float bounceLobe = bounceDot2 * bounceDot2 * 0.36;

    float rimEnvelope = smoothstep(0.18, 1.0, u);
    float edgeCrisp = smoothstep(0.76, 1.0, u) * 0.28;
    float specWeight = mix(0.12, 0.17, isDark) * rimEnvelope * (0.28 * fresnel + 0.72 * (keyLobe + bounceLobe) + edgeCrisp);

    float alpha = float(baseColor.a);
    float3 rgb = float3(baseColor.rgb) + float3(specWeight * alpha);
    return half4(half3(clamp(rgb, 0.0, alpha)), baseColor.a);
}
"""
}
