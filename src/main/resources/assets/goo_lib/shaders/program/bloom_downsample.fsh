// bloom_downsample.fsh
#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform vec2 OutSize;
uniform float Spread;
uniform float DecodeIntensity;

in vec2 texCoord;
out vec4 fragColor;

vec4 sampleTap(vec2 uv) {
    vec4 c = texture(DiffuseSampler, uv);
    if (DecodeIntensity > 0.5) {
        // c.a holds normalized per-element bloom intensity in [0.0 .. 1.0]
        float normIntensity = c.a;
        float initialGain = clamp(normIntensity * 2.5, 0.0, 1.0);
        return vec4(c.rgb * initialGain, normIntensity);
    }
    return c;
}

void main() {
    vec2 texel = (1.0 / InSize) * clamp(Spread, 0.5, 1.5);

    // Symmetric 13-tap Jimenez downsample pattern
    vec4 A = sampleTap(texCoord + vec2(-2.0,  2.0) * texel);
    vec4 B = sampleTap(texCoord + vec2( 0.0,  2.0) * texel);
    vec4 C = sampleTap(texCoord + vec2( 2.0,  2.0) * texel);
    vec4 D = sampleTap(texCoord + vec2(-2.0,  0.0) * texel);
    vec4 E = sampleTap(texCoord);
    vec4 F = sampleTap(texCoord + vec2( 2.0,  0.0) * texel);
    vec4 G = sampleTap(texCoord + vec2(-2.0, -2.0) * texel);
    vec4 H = sampleTap(texCoord + vec2( 0.0, -2.0) * texel);
    vec4 I = sampleTap(texCoord + vec2( 2.0, -2.0) * texel);

    vec4 J = sampleTap(texCoord + vec2(-1.0,  1.0) * texel);
    vec4 K = sampleTap(texCoord + vec2( 1.0,  1.0) * texel);
    vec4 L = sampleTap(texCoord + vec2(-1.0, -1.0) * texel);
    vec4 M = sampleTap(texCoord + vec2( 1.0, -1.0) * texel);

    vec4 avg = (A + B + D + E) * 0.03125
             + (B + C + E + F) * 0.03125
             + (D + E + G + H) * 0.03125
             + (E + F + H + I) * 0.03125
             + (J + K + L + M) * 0.125;

    fragColor = avg;
}
