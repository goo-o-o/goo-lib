// bloom_upsample.fsh
#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D PreviousSampler;
uniform vec2 InSize;
uniform vec2 OutSize;
uniform float Spread;
uniform float Intensity;
uniform float FinalPass;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 texel = (1.0 / InSize) * clamp(Spread, 0.5, 1.5);

    // 3x3 bilinear tent filter for smooth, artifact-free upsampling
    vec4 s = vec4(0.0);
    s += texture(DiffuseSampler, texCoord + vec2(-texel.x,  texel.y)) * 1.0;
    s += texture(DiffuseSampler, texCoord + vec2( 0.0,      texel.y)) * 2.0;
    s += texture(DiffuseSampler, texCoord + vec2( texel.x,  texel.y)) * 1.0;
    s += texture(DiffuseSampler, texCoord + vec2(-texel.x,  0.0))     * 2.0;
    s += texture(DiffuseSampler, texCoord + vec2( 0.0,      0.0))     * 4.0;
    s += texture(DiffuseSampler, texCoord + vec2( texel.x,  0.0))     * 2.0;
    s += texture(DiffuseSampler, texCoord + vec2(-texel.x, -texel.y)) * 1.0;
    s += texture(DiffuseSampler, texCoord + vec2( 0.0,     -texel.y)) * 2.0;
    s += texture(DiffuseSampler, texCoord + vec2( texel.x, -texel.y)) * 1.0;
    s *= (1.0 / 16.0);

    if (FinalPass > 0.5) {
        // Output from smooth tent-upsampled s without raw unblurred input bleed
        float t = s.a;
        float hdrGain = (1.2 + t * 2.2 + t * t * 3.5) * Intensity;

        vec3 bloomRgb = s.rgb * hdrGain;
        float peakChannel = max(s.r, max(s.g, s.b));
        float overbright = max(0.0, hdrGain - 2.0);
        vec3 whiteHotCore = vec3(peakChannel) * (overbright * 0.45);

        fragColor = vec4(bloomRgb + whiteHotCore, clamp(t * hdrGain, 0.0, 1.0));
    } else {
        vec4 finer = texture(PreviousSampler, texCoord);
        float normIntensity = clamp(max(s.a, finer.a) * 0.65 + (s.a + finer.a) * 0.175, 0.0, 1.0);
        vec3 combinedRgb = clamp(s.rgb * 0.72 + finer.rgb * 0.48, 0.0, 1.0);
        fragColor = vec4(combinedRgb, normIntensity);
    }
}
