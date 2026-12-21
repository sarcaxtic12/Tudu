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
    float r = min(radius, min(halfSize.x, halfSize.y));
    float2 q = abs(p) - (halfSize - float2(r));
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float2 sdfNormal(float2 p, float2 halfSize, float radius) {
    float eps = 1.0;
    float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, radius)
             - sdRoundedBox(p - float2(eps, 0.0), halfSize, radius);
    float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, radius)
             - sdRoundedBox(p - float2(0.0, eps), halfSize, radius);
    float2 grad = float2(dx, dy);
    float len = length(grad);
    return (len > 0.0001) ? (grad / len) : float2(0.0, -1.0);
}

float evaluateRimProfile(float u, int profile) {
    if (profile == 0) {
        return 1.0 - sqrt(max(0.0, 1.0 - u * u));
    } else if (profile == 2) {
        return (1.0 - sqrt(max(0.0, 1.0 - u * u))) - 0.35 * sin(3.14159265 * u);
    } else {
        return 0.30 * u + 0.70 * u * u;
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

    float2 refractOffset = -normal * (profileHeight * bevel * 0.42);
    float2 sampleCoord = clamp(fragCoord + refractOffset, float2(0.0), maxCoord);

    half4 baseColor;
    if (dispersionStrength <= 0.001) {
        baseColor = backdrop.eval(sampleCoord);
    } else {
        float2 dispOffset = normal * (dispersionStrength * u * bevel * 0.14);
        half4 rSample = backdrop.eval(clamp(sampleCoord + dispOffset, float2(0.0), maxCoord));
        half4 gSample = backdrop.eval(sampleCoord);
        half4 bSample = backdrop.eval(clamp(sampleCoord - dispOffset, float2(0.0), maxCoord));
        baseColor = half4(rSample.r, gSample.g, bSample.b, gSample.a);
    }

    float grazing = u * u * u;
    float fresnel = 0.04 + 0.96 * grazing;

    float2 keyLightDir = normalize(float2(-0.55, -0.83));
    float2 bounceLightDir = normalize(float2(0.55, 0.83));
    float keyDot = max(0.0, dot(normal, keyLightDir));
    float keyLobe = keyDot * keyDot * keyDot;
    float bounceDot = max(0.0, dot(normal, bounceLightDir));
    float bounceDot2 = bounceDot * bounceDot;
    float bounceLobe = bounceDot2 * bounceDot2 * 0.42;

    float rimEnvelope = smoothstep(0.0, 1.0, u);
    float specWeight = mix(0.24, 0.34, isDark) * rimEnvelope * (0.30 * fresnel + 0.70 * (keyLobe + bounceLobe));

    float alpha = float(baseColor.a);
    float3 rgb = float3(baseColor.rgb) + float3(specWeight * alpha);
    return half4(half3(clamp(rgb, 0.0, alpha)), baseColor.a);
}
"""
}
