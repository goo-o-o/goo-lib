#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float GameTime;
uniform int UseTexture;
uniform float Intensity;
uniform float Speed;

in vec4 vertexColor;
in vec2 texCoord;
in vec2 screenPos;
in float bandDisplacement;

out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    float effSpeed = max(0.1, Speed);
    float effIntensity = max(0.0, Intensity);

    // Multi-octave time stepping for varied glitch rates
    float timeSlow = floor(GameTime * 24000.0 * 5.0 * effSpeed);
    float timeFast = floor(GameTime * 24000.0 * 13.0 * effSpeed);

    // --- 1. Dynamic Box Cutouts (Random Sizes & Placements) ---
    vec2 grid = floor(screenPos * vec2(17.0, 31.0));
    float boxNoise = hash(grid + vec2(timeSlow, timeFast));

    if (boxNoise > 0.88) {
        discard;
    }

    // --- 2. Bidirectional Duplicates / Ghosting ---
    vec2 ghostOffset = vec2(0.0);
    float ghostTrigger = hash(vec2(timeSlow, 7.3));

    if (ghostTrigger > 0.72) {
        float dirX = (hash(vec2(timeFast, 1.1)) - 0.5) * 2.0;
        float dirY = (hash(vec2(timeSlow, 4.4)) - 0.5) * 0.4;
        ghostOffset = vec2(dirX * 0.035, dirY * 0.01) * effIntensity;
    }

    vec2 mainUV = texCoord + ghostOffset;

    // --- 3. Bidirectional Chromatic Aberration ---
    float abDir = sign(hash(vec2(timeFast, 9.2)) - 0.5);
    float abIntensity = (0.0012 + abs(bandDisplacement) * 0.0003) * (1.0 + hash(vec2(timeSlow)) * 2.5) * effIntensity;
    vec2 abOffset = vec2(abIntensity * abDir, 0.0);

    vec3 chromaticColor;
    float finalAlpha;

    if (UseTexture != 0) {
        vec4 tapR = texture(Sampler0, mainUV + abOffset);
        vec4 tapG = texture(Sampler0, mainUV);
        vec4 tapB = texture(Sampler0, mainUV - abOffset);

        if (tapG.a < 0.01 && tapR.a < 0.01 && tapB.a < 0.01) {
            discard;
        }

        // Multiply each channel's RGB by its own alpha so font glyph transparent pixels (where rgb=1, a=0)
        // stay 0 while colored GUI textures preserve their RGB colors with chromatic separation.
        vec3 texRGB = vec3(
            tapR.r * tapR.a,
            tapG.g * tapG.a,
            tapB.b * tapB.a
        );
        chromaticColor = texRGB * vertexColor.rgb;
        finalAlpha = max(tapG.a, max(tapR.a, tapB.a)) * vertexColor.a;
    } else {
        // Untextured quad (e.g. fillGuiQuad): procedural scanline & RGB channel split along quad UVs
        float edgeR = step(0.0, mainUV.x + abOffset.x * 18.0) * step(mainUV.x + abOffset.x * 18.0, 1.0);
        float edgeG = step(0.0, mainUV.x) * step(mainUV.x, 1.0);
        float edgeB = step(0.0, mainUV.x - abOffset.x * 18.0) * step(mainUV.x - abOffset.x * 18.0, 1.0);
        float scanline = 0.75 + 0.25 * sin(screenPos.y * 180.0 + timeFast);
        chromaticColor = vec3(edgeR, edgeG, edgeB) * vertexColor.rgb * scanline;
        finalAlpha = max(edgeG, max(edgeR, edgeB)) * vertexColor.a;
    }

    // Occasional bright signal flash/inversion
    float flashNoise = hash(vec2(timeFast, floor(screenPos.y * 40.0)));
    if (flashNoise > 0.96) {
        chromaticColor += vec3(0.45);
    }

    fragColor = vec4(chromaticColor * effIntensity, clamp(finalAlpha, 0.0, 1.0)) * ColorModulator;
}