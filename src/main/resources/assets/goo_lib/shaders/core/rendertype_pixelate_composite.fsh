#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform float PixelSize;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 color = texture(DiffuseSampler, texCoord);
    if (color.a < 0.05) discard;

    vec2 texSize = vec2(textureSize(DepthSampler, 0));
    float pixelSize = max(1.0, PixelSize);
    vec2 cellOrigin = floor(texCoord * texSize / pixelSize) * pixelSize / texSize;
    vec2 cellStep = pixelSize / texSize;

    float minDepth = texture(DepthSampler, texCoord).r;
    for (int ix = 0; ix < 3; ix++) {
        float fx = (float(ix) + 0.5) / 3.0;
        for (int iy = 0; iy < 3; iy++) {
            float fy = (float(iy) + 0.5) / 3.0;
            float d = texture(DepthSampler, cellOrigin + vec2(fx, fy) * cellStep).r;
            minDepth = min(minDepth, d);
        }
    }

    fragColor = color;
    gl_FragDepth = minDepth;
}
