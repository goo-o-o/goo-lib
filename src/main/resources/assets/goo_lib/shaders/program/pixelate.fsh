#version 150

uniform sampler2D DiffuseSampler;
uniform float PixelSize;
uniform vec2 OutSize;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 screenSize = OutSize;
    float pixelSize = max(1.0, PixelSize);
    vec2 cellOrigin = floor(texCoord * screenSize / pixelSize) * pixelSize / screenSize;
    vec2 cellStep = pixelSize / screenSize;

    // Fixed 3x3 grid across the pixel cell (9 fetches instead of PixelSize^2)
    vec4 best = vec4(0.0);
    for (int ix = 0; ix < 3; ix++) {
        float fx = (float(ix) + 0.5) / 3.0;
        for (int iy = 0; iy < 3; iy++) {
            float fy = (float(iy) + 0.5) / 3.0;
            vec4 s = texture(DiffuseSampler, cellOrigin + vec2(fx, fy) * cellStep);
            if (s.a > best.a) best = s;
        }
    }

    if (best.a > 0.05) {
        fragColor = vec4(best.rgb, 1.0);
    } else {
        discard;
    }
}
