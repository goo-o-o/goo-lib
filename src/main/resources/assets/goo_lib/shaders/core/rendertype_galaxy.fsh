#version 150

#define ITERATIONS    14
#define FORMUPARAM    0.53
#define VOLSTEPS      16
#define STEPSIZE      0.1

#define ZOOM          0.400
#define TILE          0.850
#define SPEED         0.020

#define BRIGHTNESS    0.0015
#define DARKMATTER    0.300
#define DISTFADING    0.730
#define SATURATION    0.850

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
        vec4 texSample = texture(Sampler0, texCoord0);
        if (texSample.a < 0.01) {
            discard;
        }
        maskAlpha = texSample.a;
    }

    float effScale = (Scale > 0.0) ? Scale : 1.0;
    float effIntensity = max(0.0, Intensity);
    int activeSpace = (SpaceMode >= 0) ? SpaceMode : 2;
    vec2 uv;

    if (activeSpace == 0) {
        uv = (texCoord0 - 0.5) * effScale;
    } else if (activeSpace == 1) {
        uv = resolveWorldPlane(localPos + CameraPos) * 0.25 * effScale;
    } else if (activeSpace == 3) {
        uv = resolveWorldPlane(localPos) * 0.25 * effScale;
    } else {
        float screenWidth = 1.0 / max(1e-5, length(dFdx(gl_FragCoord.xy)));
        float screenHeight = 1.0 / max(1e-5, length(dFdy(gl_FragCoord.xy)));
        vec2 resolution = vec2(screenWidth, screenHeight);
        uv = (gl_FragCoord.xy / resolution.xy - 0.5) * effScale;
        uv.y *= resolution.y / resolution.x;
    }

    vec3 dir = vec3(uv * ZOOM, 1.0);
    float time = (GameTime * 100.0) * SPEED * max(0.0, Speed) + 0.25;

    vec3 from = vec3(1.0, 0.5, 0.5);
    from += vec3(time * 2.0, time, -2.0);

    float s = 0.1;
    float fade = 1.0;
    vec3 v = vec3(0.0);

    for (int r = 0; r < VOLSTEPS; r++) {
        vec3 p = from + s * dir * 0.5;
        p = abs(vec3(TILE) - mod(p, vec3(TILE * 2.0)));

        float pa = 0.0;
        float a = 0.0;

        for (int i = 0; i < ITERATIONS; i++) {
            p = abs(p) / dot(p, p) - FORMUPARAM;
            a += abs(length(p) - pa);
            pa = length(p);
        }

        float dm = max(0.0, DARKMATTER - a * a * 0.001);
        a *= a * a;

        if (r > 6) {
            fade *= 1.0 - dm;
        }

        v += fade;
        v += vec3(s, s * s, s * s * s * s) * a * BRIGHTNESS * fade;
        fade *= DISTFADING;
        s += STEPSIZE;
    }

    v = mix(vec3(length(v)), v, SATURATION);
    vec3 cosmicRGB = v * 0.01 * effIntensity;

    vec4 finalColor = vec4(cosmicRGB, maskAlpha * ColorModulator.a) * vec4(vertexColor.rgb, 1.0);
    finalColor.rgb *= ColorModulator.rgb;

    fragColor = finalColor * vertexColor.a;
}