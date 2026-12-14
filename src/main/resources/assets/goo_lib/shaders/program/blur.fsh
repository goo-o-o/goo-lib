#version 150

uniform sampler2D DiffuseSampler;

in vec2 texCoord;
in vec2 oneTexel;

uniform vec2 InSize;
uniform vec2 BlurDir;
uniform float Radius;

out vec4 fragColor;

void main() {
    float rad = max(1.0, Radius);
    vec2 stepVec = oneTexel * BlurDir;

    // Center tap
    vec4 center = texture(DiffuseSampler, texCoord);
    vec3 blurredColor = center.rgb * center.a;
    float alphaWeightSum = center.a;
    float blendedAlpha = center.a;
    float totalWeight = 1.0;

    // Bilinear-offset sampling halves texture fetches while keeping smooth Gaussian falloff
    for (float r = 1.0; r <= rad; r += 2.0) {
        float w1 = max(0.0, 1.0 - r / (rad + 1.0));
        float w2 = max(0.0, 1.0 - (r + 1.0) / (rad + 1.0));
        float pairWeight = w1 + w2;
        if (pairWeight <= 0.0) continue;

        float offset = r + (w2 / pairWeight);
        vec2 delta = stepVec * offset;

        vec4 sPos = texture(DiffuseSampler, texCoord + delta);
        vec4 sNeg = texture(DiffuseSampler, texCoord - delta);

        // Weight RGB by sample alpha so empty (0,0,0,0) background pixels never cause a black halo
        float aPos = sPos.a * pairWeight;
        float aNeg = sNeg.a * pairWeight;

        blurredColor += sPos.rgb * aPos + sNeg.rgb * aNeg;
        alphaWeightSum += aPos + aNeg;
        blendedAlpha += aPos + aNeg;
        totalWeight += 2.0 * pairWeight;
    }

    vec3 outRgb = alphaWeightSum > 1e-5 ? (blurredColor / alphaWeightSum) : vec3(0.0);
    float outAlpha = clamp(blendedAlpha / totalWeight, 0.0, 1.0);
    fragColor = vec4(outRgb, outAlpha);
}
