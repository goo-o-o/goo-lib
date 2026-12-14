#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform int UseTexture;
uniform float Intensity;
uniform int EncodeHDR;

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 localPos;

out vec4 fragColor;

void main() {
    vec4 texColor = (UseTexture != 0) ? texture(Sampler0, texCoord0) : vec4(1.0);
    if (texColor.a < 0.01) {
        discard;
    }
    vec4 baseColor = texColor * vertexColor * ColorModulator;

    if (EncodeHDR != 0) {
        float lum = length(baseColor.rgb);
        if (lum < 0.005) {
            discard;
        }
        // Normalize per-element bloom intensity to [0.0 .. 1.0]:
        // 0.0 = off, ~0.15 = subtle glow, ~0.35 = strong glow, 1.0 = ultra-blinding supernova bloom
        float normIntensity = clamp(Intensity, 0.0, 1.0);
        float encodedAlpha = clamp(baseColor.a * normIntensity, 0.004, 1.0);
        vec3 hdrRgb = mix(baseColor.rgb, (baseColor.rgb / lum) * min(1.4, lum * 2.5), normIntensity * 0.65);
        fragColor = vec4(clamp(hdrRgb, 0.0, 1.0), encodedAlpha);
    } else {
        float effIntensity = max(0.0, Intensity);
        fragColor = vec4(baseColor.rgb * effIntensity, baseColor.a);
    }
}
