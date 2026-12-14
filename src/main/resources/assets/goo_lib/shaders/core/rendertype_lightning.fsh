#version 150

uniform vec4 ColorModulator;
uniform float GameTime;
uniform float Intensity;
uniform float Speed;
uniform int EncodeHDR;
uniform vec4 CoreColor;
uniform float EdgeSharpness;
uniform float CoreRatio;

in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    // texCoord0.x = normalized progress along bolt [0..1]
    // texCoord0.y = cross-ribbon coordinate [0..1] (0.5 = center spine)
    float dist = abs(texCoord0.y * 2.0 - 1.0);
    if (dist >= 1.0) {
        discard;
    }

    // Subtle high-frequency plasma shimmer along the arc length
    float time = GameTime * 1200.0 * max(0.0, Speed);
    float shimmer = 0.88 + 0.12 * sin(texCoord0.x * 28.0 - time * 2.4) * cos(texCoord0.x * 13.0 + time * 1.7);

    float sharpness = max(0.5, EdgeSharpness);
    float haloAlpha = pow(max(0.0, 1.0 - dist), sharpness);

    float ratio = clamp(CoreRatio, 0.0, 1.0);
    float coreMask;
    if (ratio <= 0.001) {
        coreMask = 0.0;
    } else if (ratio >= 0.999) {
        coreMask = 1.0;
    } else {
        coreMask = smoothstep(ratio, max(0.0, ratio * 2.0 - 1.0), dist);
    }

    vec3 outerRgb = vertexColor.rgb * ColorModulator.rgb;
    vec3 coreRgb = CoreColor.rgb * ColorModulator.rgb;
    vec3 finalRgb = mix(outerRgb, coreRgb, coreMask) * shimmer;

    float baseAlpha = haloAlpha * vertexColor.a * ColorModulator.a;
    if (baseAlpha < 0.004) {
        discard;
    }

    if (EncodeHDR != 0) {
        float lum = length(finalRgb);
        if (lum < 0.005) {
            discard;
        }
        float normIntensity = clamp(Intensity, 0.0, 1.0);
        float encodedAlpha = clamp(baseAlpha * normIntensity, 0.004, 1.0);
        vec3 hdrRgb = mix(finalRgb, (finalRgb / lum) * min(1.4, lum * 2.5), normIntensity * 0.65);
        fragColor = vec4(clamp(hdrRgb, 0.0, 1.0), encodedAlpha);
    } else {
        float effIntensity = max(0.0, Intensity);
        fragColor = vec4(finalRgb * effIntensity * (1.0 + coreMask * 0.6), clamp(baseAlpha, 0.0, 1.0));
    }
}
