#version 150

#define MOLTEN_WORLD_SCALE  2.0
#define MOLTEN_TEX_SCALE    5.5
#define TIME_SPEED          500.0
#define CORE_THRESHOLD      0.55

#define COLOR_MOLTEN_CORE   vec4(1.3, 0.95, 0.0, 0.75)
#define COLOR_LIQUID_LAVA   vec4(1.0, 0.25, 0.0, 0.5)
#define COLOR_COOLED_CRUST  vec4(0.12, 0.05, 0.05, 0.0)

#define PI 3.14159265359
#define TWO_PI 6.28318530718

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

vec3 hueShift(vec3 color, float angle) {
    vec3 k = vec3(0.57735, 0.57735, 0.57735);
    float cosAngle = cos(angle);
    return color * cosAngle + cross(k, color) * sin(angle) + k * dot(k, color) * (1.0 - cosAngle);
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
        vec4 texSample = texture(Sampler0, texCoord0);
        if (texSample.a < 0.01) {
            discard;
        }
        maskAlpha = texSample.a;
    }

    float effScale = (Scale > 0.0) ? Scale : 1.0;
    float effIntensity = max(0.0, Intensity);
    int activeSpace = (SpaceMode >= 0) ? SpaceMode : ((UseTexture != 0) ? 0 : 1);
    vec2 magmaUV;

    if (activeSpace == 0 && UseTexture != 0) {
        vec2 currentTexSize = vec2(textureSize(Sampler0, 0));
        vec2 pixelatedUV = floor(texCoord0 * currentTexSize) / currentTexSize;
        magmaUV = pixelatedUV * currentTexSize * (1.0 / MOLTEN_TEX_SCALE) * effScale;
    } else if (activeSpace == 2) {
        magmaUV = gl_FragCoord.xy * 0.02 * effScale;
    } else if (activeSpace == 3) {
        magmaUV = resolveWorldPlane(localPos) * MOLTEN_WORLD_SCALE * effScale;
    } else {
        magmaUV = resolveWorldPlane(localPos + CameraPos) * MOLTEN_WORLD_SCALE * effScale;
    }

    float loopTime = mod(GameTime * TIME_SPEED * max(0.0, Speed), TWO_PI);
    vec2 loopMovement = vec2(cos(loopTime), sin(loopTime)) * 2.0;
    vec2 coord = magmaUV + loopMovement;

    float waveFactor = 0.0;
    waveFactor += sin(coord.x * 1.0 + loopTime) * cos(coord.y * 1.0 - loopTime);
    waveFactor += sin(coord.x * 2.0 - loopTime) * cos(coord.y * 2.0 + loopTime) * 0.5;
    waveFactor += sin(coord.x * 4.0 + loopTime * 2.0) * 0.25;
    float magmaHeat = clamp((waveFactor + 1.0) * 0.5, 0.0, 1.0);

    vec4 magmaRGBA;
    if (magmaHeat > CORE_THRESHOLD) {
        magmaRGBA = mix(COLOR_LIQUID_LAVA, COLOR_MOLTEN_CORE, smoothstep(CORE_THRESHOLD, 0.85, magmaHeat));
    } else {
        magmaRGBA = mix(COLOR_COOLED_CRUST, COLOR_LIQUID_LAVA, smoothstep(0.1, CORE_THRESHOLD, magmaHeat));
    }

    vec3 finalRGB = magmaRGBA.rgb * effIntensity;
    float hueRotationAngle = vertexColor.r * TWO_PI;
    finalRGB = hueShift(finalRGB, hueRotationAngle);
    finalRGB *= vertexColor.rgb;

    float baseAlpha = clamp(maskAlpha * magmaRGBA.a * ColorModulator.a * effIntensity, 0.0, 1.0);
    vec4 finalColor = vec4(finalRGB, baseAlpha);
    finalColor.rgb *= ColorModulator.rgb;

    fragColor = finalColor * vertexColor.a;
}