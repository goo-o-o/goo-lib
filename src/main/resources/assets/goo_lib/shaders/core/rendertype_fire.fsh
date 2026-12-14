#version 150

#define DISTORTION_STRENGTH 0.1
#define NORMAL_STRENGTH     40.0
#define TIMESCALE           (GameTime * 500.0 * max(0.0, Speed))
#define FIRE_SCALE          0.005

#define MOVEMENT_DISTORTION vec2(0.01, 0.3)
#define MOVEMENT_FIRE       vec2(0.01, -0.5)

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float GameTime;
uniform int UseTexture;
uniform int SpaceMode;
uniform float Scale;
uniform float Intensity;
uniform float Speed;
uniform vec3 CameraPos;

in vec4 vertexColor;
in vec2 texCoord0;
in vec3 localPos;

out vec4 fragColor;

vec2 hash(vec2 p) {
    p = vec2(dot(p, vec2(127.1, 311.7)),
            dot(p, vec2(269.5, 183.3)));
    return -1.0 + 2.0 * fract(sin(p) * 43758.5453123);
}

float noise(in vec2 p) {
    const float K1 = 0.366025404;
    const float K2 = 0.211324865;

    vec2 i = floor(p + (p.x + p.y) * K1);
    vec2 a = p - i + (i.x + i.y) * K2;
    vec2 o = step(a.yx, a.xy);
    vec2 b = a - o + K2;
    vec2 c = a - 1.0 + 2.0 * K2;

    vec3 h = max(0.5 - vec3(dot(a, a), dot(b, b), dot(c, c)), 0.0);
    vec3 n = h * h * h * h * vec3(dot(a, hash(i + 0.0)), dot(b, hash(i + o)), dot(c, hash(i + 1.0)));

    return dot(n, vec3(70.0));
}

float fbm(in vec2 p) {
    float f = 0.0;
    mat2 m = mat2(1.6, 1.2, -1.2, 1.6);
    f  = 0.5000 * noise(p); p = m * p;
    f += 0.2500 * noise(p); p = m * p;
    f += 0.1250 * noise(p); p = m * p;
    f += 0.0625 * noise(p); p = m * p;
    return 0.5 + 0.5 * f;
}

vec3 bumpMap(vec2 uv, vec2 stepSize) {
    float p = fbm(uv);
    float h1 = fbm(uv + stepSize * vec2(1.0, 0.0));
    float v1 = fbm(uv + stepSize * vec2(0.0, 1.0));
    vec2 xy = (p - vec2(h1, v1)) * NORMAL_STRENGTH;
    return vec3(xy + 0.5, 1.0);
}

vec2 resolveWorldPlane(vec3 pos3D) {
    vec3 dx = dFdx(pos3D);
    vec3 dy = dFdy(pos3D);
    vec3 n = abs(cross(dx, dy));
    float len = length(n);
    if (len < 1e-6) {
        return pos3D.xy;
    }
    n /= len;
    if (n.y > n.x && n.y > n.z) {
        return pos3D.xz;
    } else if (n.x > n.z) {
        return pos3D.zy;
    }
    return pos3D.xy;
}

void main() {
    float maskAlpha = 1.0;
    if (UseTexture != 0) {
        vec4 defaultColor = texture(Sampler0, texCoord0);
        if (defaultColor.a < 0.1) {
            discard;
        }
        maskAlpha = defaultColor.a;
    }

    float effScale = (Scale > 0.0) ? Scale : 1.0;
    int activeSpace = (SpaceMode >= 0) ? SpaceMode : ((UseTexture != 0) ? 0 : 2);
    vec2 finalUV;

    if (activeSpace == 0 && UseTexture != 0) {
        // UV space with texture-grid snapping
        vec2 currentTexSize = vec2(textureSize(Sampler0, 0));
        vec2 pixelatedUV = (floor(texCoord0 * currentTexSize) / currentTexSize) * effScale;
        vec3 normal = bumpMap(pixelatedUV * vec2(1.0, 0.3) + MOVEMENT_DISTORTION * TIMESCALE, 1.0 / currentTexSize);
        vec2 displacement = clamp((normal.xy - 0.5) * DISTORTION_STRENGTH, -1.0, 1.0);
        finalUV = floor((pixelatedUV + displacement) * currentTexSize) / currentTexSize;
    } else if (activeSpace == 1 || activeSpace == 3) {
        // World space (1) or Local space (3)
        vec3 pos3D = (activeSpace == 1) ? (localPos + CameraPos) : localPos;
        vec2 worldUV = resolveWorldPlane(pos3D) * 0.5 * effScale;
        vec3 normal = bumpMap(worldUV * vec2(1.0, 0.3) + MOVEMENT_DISTORTION * TIMESCALE, vec2(0.005));
        vec2 displacement = clamp((normal.xy - 0.5) * DISTORTION_STRENGTH, -1.0, 1.0);
        finalUV = worldUV + displacement;
    } else {
        // Screen space (2)
        vec2 fireUV = gl_FragCoord.xy * FIRE_SCALE * effScale;
        vec3 normal = bumpMap(fireUV * vec2(1.0, 0.3) + MOVEMENT_DISTORTION * TIMESCALE, vec2(0.005));
        vec2 displacement = clamp((normal.xy - 0.5) * DISTORTION_STRENGTH, -1.0, 1.0);
        finalUV = fireUV + displacement;
    }

    vec2 uvT = (finalUV * vec2(1.0, 0.5)) + MOVEMENT_FIRE * TIMESCALE;
    float n = pow(fbm(8.0 * uvT), 1.0);
    float finalNoise = n;

    float effIntensity = max(0.0, Intensity);
    vec3 fireColor = finalNoise * vec3(2.0 * n, 2.0 * n * n * n, n * n * n * n) * effIntensity;
    vec4 baseFire = vec4(fireColor, clamp(finalNoise * maskAlpha * effIntensity, 0.0, 1.0));

    fragColor = (baseFire * vec4(vertexColor.rgb, 1.0)) * vertexColor.a * ColorModulator;
}