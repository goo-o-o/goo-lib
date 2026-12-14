#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D FrozenSampler;
uniform sampler2D DepthSampler;
uniform sampler2D FrozenDepthSampler;

uniform vec2 InSize;
uniform float Progress;
uniform float Phase;
uniform float StyleId;
uniform float UseFrozen;
uniform vec2 FocalPoint;
uniform float Threshold;
uniform float EdgeStrength;
uniform float StarScale;
uniform float SpeedLinesIntensity;
uniform float RadialZoom;
uniform vec3 DarkColor;
uniform vec3 LightColor;
uniform float TimeSeed;

in vec2 texCoord;
out vec4 fragColor;

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float hash21(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 4; i++) {
        v += amp * vnoise(p);
        p *= 2.03;
        amp *= 0.5;
    }
    return v;
}

vec4 sampleScene(vec2 uv) {
    vec2 clamped = clamp(uv, vec2(0.001), vec2(0.999));
    if (UseFrozen > 0.5) {
        return texture(FrozenSampler, clamped);
    }
    return texture(DiffuseSampler, clamped);
}

float sampleDepth(vec2 uv) {
    vec2 clamped = clamp(uv, vec2(0.001), vec2(0.999));
    if (UseFrozen > 0.5) {
        return texture(FrozenDepthSampler, clamped).r;
    }
    return texture(DepthSampler, clamped).r;
}

float linearDepth(float d) {
    float nearZ = 0.05;
    float farZ = 128.0;
    float zNdc = d * 2.0 - 1.0;
    float eyeZ = (2.0 * nearZ * farZ) / max(farZ + nearZ - zNdc * (farZ - nearZ), 0.001);
    return clamp(eyeZ / farZ, 0.0, 1.0);
}

float luminance(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

float sampleLuma(vec2 uv) {
    return luminance(sampleScene(uv).rgb);
}

float sobelLumaEdge(vec2 uv, vec2 px) {
    float tl = sampleLuma(uv + vec2(-px.x,  px.y));
    float tc = sampleLuma(uv + vec2( 0.0,   px.y));
    float tr = sampleLuma(uv + vec2( px.x,  px.y));
    float ml = sampleLuma(uv + vec2(-px.x,  0.0));
    float mr = sampleLuma(uv + vec2( px.x,  0.0));
    float bl = sampleLuma(uv + vec2(-px.x, -px.y));
    float bc = sampleLuma(uv + vec2( 0.0,  -px.y));
    float br = sampleLuma(uv + vec2( px.x, -px.y));
    float gx = -tl - 2.0 * ml - bl + tr + 2.0 * mr + br;
    float gy = -tl - 2.0 * tc - tr + bl + 2.0 * bc + br;
    return step(0.28, sqrt(gx * gx + gy * gy) * EdgeStrength);
}

float depthSilhouetteEdge(vec2 uv, vec2 px) {
    float dc = linearDepth(sampleDepth(uv));
    float d1 = linearDepth(sampleDepth(uv + vec2(px.x, 0.0)));
    float d2 = linearDepth(sampleDepth(uv - vec2(px.x, 0.0)));
    float d3 = linearDepth(sampleDepth(uv + vec2(0.0, px.y)));
    float d4 = linearDepth(sampleDepth(uv - vec2(0.0, px.y)));
    float maxDiff = max(max(abs(dc - d1), abs(dc - d2)), max(abs(dc - d3), abs(dc - d4)));
    return step(0.018, maxDiff);
}

// Sharp 4-point sakuga cross-flare (+ beams spanning screen edges + spiky center burst)
float crossFlareMask(vec2 p, float beamThickness, float coreSize) {
    float hBeam = step(abs(p.y), beamThickness * (0.35 + 0.65 * exp(-abs(p.x) * 1.4)));
    float vBeam = step(abs(p.x), beamThickness * (0.35 + 0.65 * exp(-abs(p.y) * 1.4)));
    vec2 ap = abs(p) / max(coreSize, 0.01);
    float astroid = pow(max(ap.x, 0.0001), 0.5) + pow(max(ap.y, 0.0001), 0.5);
    float star = step(astroid, 0.9);
    return max(max(hBeam, vBeam), star);
}

// Procedural angular debris shards
float debrisMask(vec2 p, float angle, float pDist, float seed) {
    float cellA = floor(angle * 14.0);
    float cellR = floor(pDist * 10.0);
    float rnd = hash21(vec2(cellA + seed * 7.0, cellR));
    if (rnd < 0.78) return 0.0;
    float localA = fract(angle * 14.0) - 0.5;
    float localR = fract(pDist * 10.0) - 0.5;
    float shard = abs(localA * 1.6) + abs(localR * 0.9);
    float size = 0.14 + 0.18 * hash11(rnd * 31.7);
    return step(shard, size) * step(0.14, pDist) * step(pDist, 0.85);
}

// Sharp radial anime speed lines
float radialSpeedLines(float angle, float pDist, float innerR, float seed, float intensity, bool inward) {
    if (intensity <= 0.001) return 0.0;
    float dirPhase = inward ? -seed * 4.2 : seed * 4.2;
    float rayA = sin(angle * 48.0 + dirPhase);
    float rayB = sin(angle * 97.0 - dirPhase * 1.3 + 1.1);
    float rayC = hash11(floor(angle * 42.0) + floor(seed) * 19.0);
    float spikes = step(0.58 - 0.18 * clamp(intensity, 0.0, 2.0), rayA * 0.45 + rayB * 0.35 + rayC * 0.4);
    float jaggedInner = innerR + 0.07 * sin(angle * 19.0 + seed * 2.5) + 0.04 * rayC;
    return spikes * step(jaggedInner, pDist);
}

void main() {
    vec2 size = max(InSize, vec2(1.0));
    float aspect = size.x / size.y;
    vec2 px = 2.0 / size;

    vec2 delta = texCoord - FocalPoint;
    float dist = length(delta);
    vec2 dir = delta / max(dist, 0.0001);

    float burstDecay = (1.0 - Progress) * (1.0 - Progress * 0.35);
    float zoomAmt = RadialZoom * burstDecay;
    vec2 baseUv = texCoord - delta * zoomAmt;

    vec2 chromaOffset = dir * (RadialZoom * 0.35 * burstDecay * smoothstep(0.04, 0.55, dist));
    float rCh = sampleScene(baseUv + chromaOffset).r;
    float gCh = sampleScene(baseUv).g;
    float bCh = sampleScene(baseUv - chromaOffset).b;
    vec3 zoomedColor = vec3(rCh, gCh, bCh);
    float baseLuma = luminance(zoomedColor);

    float dLin = linearDepth(sampleDepth(baseUv));
    float fgMask = 1.0 - step(0.18, dLin); // 1.0 = foreground entity/near block
    float dEdge = depthSilhouetteEdge(baseUv, px);
    float lEdge = sobelLumaEdge(baseUv, px * 0.75);

    vec2 p = vec2(delta.x * aspect, delta.y);
    float pDist = length(p);
    float angle = (pDist > 0.0001) ? atan(p.y, p.x) : 0.0;

    float bw = 0.0;

    if (StyleId < 0.5) {
        // ── Style 0: CLASSIC_CLASH (radially smeared silhouettes, jagged burst, shards) ──
        float smearSum = 0.0;
        float smearFg = 0.0;
        float rayJitter = hash11(floor(angle * 64.0) + floor(TimeSeed) * 11.0);
        float smearLen = 0.055 * (0.4 + 0.8 * rayJitter) * smoothstep(0.06, 0.55, pDist);
        for (int i = 0; i < 8; i++) {
            float t = float(i) / 7.0;
            vec2 tapUv = baseUv - dir * (t * smearLen);
            smearSum += sampleLuma(tapUv);
            smearFg = max(smearFg, 1.0 - step(0.18, linearDepth(sampleDepth(tapUv))));
        }
        float smearedLuma = smearSum / 8.0;
        bw = step(Threshold, smearedLuma);
        // Foreground silhouettes pop sharply with smeared streaks
        bw = mix(bw, step(Threshold - 0.08, smearedLuma), smearFg);
        bw = mix(bw, 1.0 - bw, max(dEdge, lEdge * 0.7));

        // High-frequency radial clash streaks
        float clashLines = radialSpeedLines(angle, pDist, 0.12, TimeSeed, SpeedLinesIntensity, false);
        bw = mix(bw, 1.0 - bw, clashLines * 0.9);

        // Shattered angular debris shards
        float shards = debrisMask(p, angle, pDist, TimeSeed);
        bw = mix(bw, 1.0 - bw, shards);

        // Jagged contact starburst at FocalPoint
        if (StarScale > 0.001) {
            float spikeNoise = 0.75 + 0.45 * sin(angle * 16.0 + TimeSeed * 5.0) * cos(angle * 9.0);
            float burstR = StarScale * 0.42 * spikeNoise * (1.15 - 0.4 * Progress);
            float starburst = 1.0 - step(burstR, pDist);
            float burstRim = step(burstR, pDist) * (1.0 - step(burstR + 0.035, pDist));
            bw = mix(bw, 0.0, burstRim);
            bw = mix(bw, 1.0, starburst);
        }
        if (Phase > 0.5) bw = 1.0 - bw;

    } else if (StyleId < 1.5) {
        // ── Style 1: INK_SPLASH (explosive black ink burst, white fg silhouettes, katana slash) ──
        float inkNoise = fbm(vec2(angle * 3.5, pDist * 4.0) + TimeSeed * 0.37);
        float spikyRays = pow(abs(sin(angle * 11.0 + inkNoise * 4.0)), 3.0);
        float blastRadius = mix(0.28, 0.62, Progress) + 0.24 * inkNoise + 0.22 * spikyRays;

        // Pure white outer background with ink splatter droplets
        float inkBlob = 1.0 - step(blastRadius, pDist);
        float droplets = step(0.76, fbm(p * 14.0 + TimeSeed * 0.7)) * step(blastRadius - 0.05, pDist) * (1.0 - step(blastRadius + 0.30, pDist));
        float inkMask = max(inkBlob, droplets);

        // Start with pure white outside, pure black ink inside
        bw = 1.0 - inkMask;

        // Foreground entities/blocks render as stark white silhouettes with bold black ink outlines
        bw = mix(bw, 1.0, fgMask);
        bw = mix(bw, 0.0, dEdge);

        // Bold radial ink speed strokes
        float brushLines = radialSpeedLines(angle, pDist, 0.22, TimeSeed, SpeedLinesIntensity, false);
        bw = mix(bw, 0.0, brushLines * (1.0 - fgMask) * 0.85);

        // Diagonal katana slash cut (~28 deg) across FocalPoint
        float ca = cos(0.49);
        float sa = sin(0.49);
        vec2 rotP = vec2(p.x * ca - p.y * sa, p.x * sa + p.y * ca);
        float slashWidth = 0.028 * (1.2 - 0.5 * Progress) * exp(-abs(rotP.x) * 1.1);
        float slashCore = step(abs(rotP.y), slashWidth);
        float slashBorder = step(abs(rotP.y), slashWidth + 0.015) * (1.0 - slashCore);
        bw = mix(bw, 0.0, slashBorder);
        bw = mix(bw, 1.0, slashCore);

        if (Phase > 1.5) {
            bw = 1.0 - clamp(dEdge * 0.6 + slashBorder * 0.4, 0.0, 1.0);
        } else if (Phase > 0.5) {
            bw = 1.0 - bw;
        }

    } else if (StyleId < 2.5) {
        // ── Style 2: POWER_SHOCKWAVE (expanding jagged ink ring, full-screen cross-flares, rim light) ──
        float ringR = mix(0.16, 0.78, Progress);
        float ringJagged = 0.055 * sin(angle * 23.0 + TimeSeed * 3.1) + 0.045 * fbm(vec2(angle * 6.0, TimeSeed));
        float rOuter = ringR + 0.09 + ringJagged;
        float rInner = ringR - 0.03 + ringJagged * 0.5;
        float inRing = step(rInner, pDist) * (1.0 - step(rOuter, pDist));
        float insideBlast = 1.0 - step(rInner, pDist);

        // Inside blast: stark white sky, black foreground silhouettes with glowing white rim
        // Outside blast: dark high-contrast scene
        float outerScene = step(Threshold + 0.08, baseLuma) * 0.25;
        bw = mix(outerScene, 1.0, insideBlast);
        bw = mix(bw, 0.0, fgMask * insideBlast);
        bw = mix(bw, 1.0, dEdge); // Glowing white rim light on silhouette
        bw = mix(bw, 0.0, inRing); // Thick black ink shockwave ring

        // Radial speed streaks tearing off the ring
        float streaks = radialSpeedLines(angle, pDist, ringR * 0.65, TimeSeed, SpeedLinesIntensity, false);
        bw = mix(bw, 1.0 - bw, streaks * 0.9);

        // Flying dust/pebble debris
        bw = mix(bw, 1.0 - bw, debrisMask(p, angle, pDist, TimeSeed + 3.0));

        // Massive full-screen edge-to-edge cross-flares (+)
        if (StarScale > 0.001) {
            float flare = crossFlareMask(p, StarScale * 0.085, StarScale * 0.65);
            float flareHalo = crossFlareMask(p, StarScale * 0.14, StarScale * 0.82) * (1.0 - flare);
            bw = mix(bw, 0.0, flareHalo);
            bw = mix(bw, 1.0, flare);
        }

        if (Phase > 0.5) bw = 1.0 - bw;

    } else if (StyleId < 3.5) {
        // ── Style 3: ACTION_BEAT (3-beat sequence: inward focus -> inverted shockwave -> horizontal streaks) ──
        if (Progress < 0.25) {
            // Beat 1: Dark background + white focus lines snapping INWARD + white silhouette rim
            float inwardLines = radialSpeedLines(angle, pDist, 0.14, TimeSeed, max(SpeedLinesIntensity, 1.0), true);
            bw = max(inwardLines, dEdge);
        } else if (Progress < 0.62) {
            // Beat 2: Heavy inverted flash + expanding shockwave ring + cross-flare + debris
            float beatP = (Progress - 0.25) / 0.37;
            float ringR = mix(0.18, 0.72, beatP);
            float inRing = step(ringR - 0.04, pDist) * (1.0 - step(ringR + 0.07, pDist));
            bw = 1.0 - step(Threshold, baseLuma);
            bw = mix(bw, 0.0, dEdge);
            bw = mix(bw, 1.0, inRing);
            bw = mix(bw, 1.0 - bw, debrisMask(p, angle, pDist, TimeSeed));
            if (StarScale > 0.001) {
                float flare = crossFlareMask(p, StarScale * 0.07, StarScale * 0.55);
                bw = mix(bw, 1.0, flare);
            }
        } else {
            // Beat 3: Stark B&W + fast horizontal sakuga speed streaks
            bw = step(Threshold, baseLuma);
            bw = mix(bw, 1.0 - bw, max(dEdge, lEdge * 0.8));
            float hBand = hash11(floor(texCoord.y * 95.0) + floor(TimeSeed * 2.0) * 17.0);
            float hStreak = step(0.68, hBand) * step(0.2, abs(delta.x) + 0.15 * sin(texCoord.y * 40.0));
            bw = mix(bw, 1.0 - bw, hStreak * clamp(SpeedLinesIntensity, 0.0, 1.0));
        }

    } else {
        // ── Styles 4 & 5: CLASSIC_BW / INVERTED ──
        bw = step(Threshold, baseLuma);
        bw = mix(bw, 1.0 - bw, max(dEdge, lEdge * 0.85));
        float lines = radialSpeedLines(angle, pDist, 0.18, TimeSeed, SpeedLinesIntensity, false);
        bw = mix(bw, 1.0 - bw, lines * 0.85);
        if (StarScale > 0.001) {
            float flare = crossFlareMask(p, StarScale * 0.055, StarScale * 0.55);
            bw = mix(bw, 1.0, flare);
        }
        if (Phase > 0.5) bw = 1.0 - bw;
    }

    vec3 finalColor = mix(DarkColor, LightColor, clamp(bw, 0.0, 1.0));

    if (RadialZoom > 0.0001) {
        vec3 chromaFringe = vec3(rCh - gCh, 0.0, bCh - gCh);
        finalColor = clamp(finalColor + chromaFringe * (0.35 + dEdge * 0.35) * burstDecay, 0.0, 1.0);
    }

    fragColor = vec4(finalColor, 1.0);
}
