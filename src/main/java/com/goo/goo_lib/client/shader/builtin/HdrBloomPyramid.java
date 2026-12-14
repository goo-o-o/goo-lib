package com.goo.goo_lib.client.shader.builtin;

import com.goo.goo_lib.common.GooLib;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * 16-bit half-float ({@code GL_RGBA16F}) 6-level mip pyramid for smooth, artifact-free HDR bloom
 * using {@code GL_LINEAR} filtering, 13-tap Jimenez downsampling, and additive 3x3 tent upsampling.
 */
@OnlyIn(Dist.CLIENT)
public final class HdrBloomPyramid {

    private static final int MIP_COUNT = 6;

    private static final String VERTEX_SRC = """
            #version 150
            out vec2 texCoord;
            void main() {
                float x = float((gl_VertexID & 1) << 2) - 1.0;
                float y = float((gl_VertexID & 2) << 1) - 1.0;
                texCoord = vec2(x, y) * 0.5 + 0.5;
                gl_Position = vec4(x, y, 0.0, 1.0);
            }
            """;

    private static final String DOWNSAMPLE_FRAG_SRC = """
            #version 150
            uniform sampler2D uSource;
            uniform vec2 uTexelSize;
            uniform int uPrefilter;
            in vec2 texCoord;
            out vec4 fragColor;

            vec3 sampleTap(vec2 uv) {
                vec4 c = texture(uSource, uv);
                if (uPrefilter != 0) {
                    float e = c.a * 1.6 + c.a * c.a * 3.2;
                    return c.rgb * e;
                }
                return c.rgb;
            }

            void main() {
                vec3 A = sampleTap(texCoord + vec2(-2.0,  2.0) * uTexelSize);
                vec3 B = sampleTap(texCoord + vec2( 0.0,  2.0) * uTexelSize);
                vec3 C = sampleTap(texCoord + vec2( 2.0,  2.0) * uTexelSize);
                vec3 D = sampleTap(texCoord + vec2(-2.0,  0.0) * uTexelSize);
                vec3 E = sampleTap(texCoord);
                vec3 F = sampleTap(texCoord + vec2( 2.0,  0.0) * uTexelSize);
                vec3 G = sampleTap(texCoord + vec2(-2.0, -2.0) * uTexelSize);
                vec3 H = sampleTap(texCoord + vec2( 0.0, -2.0) * uTexelSize);
                vec3 I = sampleTap(texCoord + vec2( 2.0, -2.0) * uTexelSize);

                vec3 J = sampleTap(texCoord + vec2(-1.0,  1.0) * uTexelSize);
                vec3 K = sampleTap(texCoord + vec2( 1.0,  1.0) * uTexelSize);
                vec3 L = sampleTap(texCoord + vec2(-1.0, -1.0) * uTexelSize);
                vec3 M = sampleTap(texCoord + vec2( 1.0, -1.0) * uTexelSize);

                vec3 avg = (A + B + D + E) * 0.03125
                         + (B + C + E + F) * 0.03125
                         + (D + E + G + H) * 0.03125
                         + (E + F + H + I) * 0.03125
                         + (J + K + L + M) * 0.125;

                fragColor = vec4(avg, 1.0);
            }
            """;

    private static final String UPSAMPLE_FRAG_SRC = """
            #version 150
            uniform sampler2D uSource;
            uniform vec2 uTexelSize;
            uniform float uScatter;
            in vec2 texCoord;
            out vec4 fragColor;

            void main() {
                vec3 s = vec3(0.0);
                s += texture(uSource, texCoord + vec2(-uTexelSize.x,  uTexelSize.y)).rgb * 1.0;
                s += texture(uSource, texCoord + vec2( 0.0,           uTexelSize.y)).rgb * 2.0;
                s += texture(uSource, texCoord + vec2( uTexelSize.x,  uTexelSize.y)).rgb * 1.0;
                s += texture(uSource, texCoord + vec2(-uTexelSize.x,  0.0)).rgb          * 2.0;
                s += texture(uSource, texCoord).rgb                                      * 4.0;
                s += texture(uSource, texCoord + vec2( uTexelSize.x,  0.0)).rgb          * 2.0;
                s += texture(uSource, texCoord + vec2(-uTexelSize.x, -uTexelSize.y)).rgb * 1.0;
                s += texture(uSource, texCoord + vec2( 0.0,          -uTexelSize.y)).rgb * 2.0;
                s += texture(uSource, texCoord + vec2( uTexelSize.x, -uTexelSize.y)).rgb * 1.0;
                s *= (1.0 / 16.0);

                fragColor = vec4(s * uScatter, 1.0);
            }
            """;

    private static final String COMPOSITE_FRAG_SRC = """
            #version 150
            uniform sampler2D uBloom;
            uniform vec2 uTexelSize;
            uniform float uIntensity;
            in vec2 texCoord;
            out vec4 fragColor;

            void main() {
                vec3 s = vec3(0.0);
                s += texture(uBloom, texCoord + vec2(-uTexelSize.x,  uTexelSize.y)).rgb * 1.0;
                s += texture(uBloom, texCoord + vec2( 0.0,           uTexelSize.y)).rgb * 2.0;
                s += texture(uBloom, texCoord + vec2( uTexelSize.x,  uTexelSize.y)).rgb * 1.0;
                s += texture(uBloom, texCoord + vec2(-uTexelSize.x,  0.0)).rgb          * 2.0;
                s += texture(uBloom, texCoord).rgb                                      * 4.0;
                s += texture(uBloom, texCoord + vec2( uTexelSize.x,  0.0)).rgb          * 2.0;
                s += texture(uBloom, texCoord + vec2(-uTexelSize.x, -uTexelSize.y)).rgb * 1.0;
                s += texture(uBloom, texCoord + vec2( 0.0,          -uTexelSize.y)).rgb * 2.0;
                s += texture(uBloom, texCoord + vec2( uTexelSize.x, -uTexelSize.y)).rgb * 1.0;
                vec3 bloom = (s * (1.0 / 16.0)) * uIntensity;

                float peak = max(bloom.r, max(bloom.g, bloom.b));
                float overbright = max(0.0, peak - 0.85);
                vec3 hotCore = vec3(overbright * 0.42);
                vec3 combined = bloom + hotCore;
                vec3 rolled = combined / (1.0 + 0.18 * combined);

                fragColor = vec4(rolled, 1.0);
            }
            """;

    private final int[] fbos = new int[MIP_COUNT];
    private final int[] textures = new int[MIP_COUNT];
    private final int[] widths = new int[MIP_COUNT];
    private final int[] heights = new int[MIP_COUNT];

    private int allocatedWidth = -1;
    private int allocatedHeight = -1;

    private int vao = 0;
    private int downsampleProg = 0;
    private int upsampleProg = 0;
    private int compositeProg = 0;

    private int dsSourceLoc = -1;
    private int dsTexelLoc = -1;
    private int dsPrefilterLoc = -1;

    private int usSourceLoc = -1;
    private int usTexelLoc = -1;
    private int usScatterLoc = -1;

    private int cpBloomLoc = -1;
    private int cpTexelLoc = -1;
    private int cpIntensityLoc = -1;

    private boolean initialized = false;
    private boolean hasValidOutput = false;

    /**
     * Runs the 16-bit HDR downsample and additive upsample pyramid on {@code inputTarget}.
     *
     * @param inputTarget full-resolution input {@link RenderTarget}
     * @param spread      upsample kernel spread multiplier
     */
    public void process(RenderTarget inputTarget, float spread) {
        this.hasValidOutput = false;
        if (inputTarget == null || inputTarget.width <= 0 || inputTarget.height <= 0) {
            return;
        }

        ensurePrograms();
        ensureSize(inputTarget.width, inputTarget.height);

        int prevFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int prevProg = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevTex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();

        GlStateManager._glBindVertexArray(this.vao);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);

        // Ensure input target uses linear filtering for the prefilter downsample
        inputTarget.setFilterMode(GL11.GL_LINEAR);

        // 1. Downsample chain (input -> mip[0] -> ... -> mip[5])
        GlStateManager._glUseProgram(this.downsampleProg);
        GL20.glUniform1i(this.dsSourceLoc, 0);

        int srcTex = inputTarget.getColorTextureId();
        int srcW = inputTarget.width;
        int srcH = inputTarget.height;

        for (int i = 0; i < MIP_COUNT; i++) {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.fbos[i]);
            GlStateManager._viewport(0, 0, this.widths[i], this.heights[i]);
            GlStateManager._bindTexture(srcTex);

            GL20.glUniform2f(this.dsTexelLoc, 1.0F / srcW, 1.0F / srcH);
            GL20.glUniform1i(this.dsPrefilterLoc, i == 0 ? 1 : 0);

            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

            srcTex = this.textures[i];
            srcW = this.widths[i];
            srcH = this.heights[i];
        }

        // 2. Additive 3x3 tent upsample chain (mip[5] -> mip[4] -> ... -> mip[0])
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        GlStateManager._glUseProgram(this.upsampleProg);
        GL20.glUniform1i(this.usSourceLoc, 0);
        GL20.glUniform1f(this.usScatterLoc, 0.85F);

        for (int i = MIP_COUNT - 1; i > 0; i--) {
            int dst = i - 1;
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.fbos[dst]);
            GlStateManager._viewport(0, 0, this.widths[dst], this.heights[dst]);
            GlStateManager._bindTexture(this.textures[i]);

            GL20.glUniform2f(this.usTexelLoc, spread / this.widths[i], spread / this.heights[i]);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        }

        this.hasValidOutput = true;

        // Restore GL state
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();

        GlStateManager._glBindVertexArray(prevVao);
        GlStateManager._glUseProgram(prevProg);
        GlStateManager._bindTexture(prevTex0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
    }

    /**
     * Additively composites {@code mip[0]} onto {@code destination} with a soft 3x3 tent filter.
     *
     * @param destination target framebuffer to add bloom onto
     * @param intensity   global composite multiplier
     */
    public void composite(RenderTarget destination, float intensity) {
        if (!this.hasValidOutput || destination == null) return;

        int prevProg = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevTex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        destination.bindWrite(true);

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);

        GlStateManager._glBindVertexArray(this.vao);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        GlStateManager._bindTexture(this.textures[0]);

        GlStateManager._glUseProgram(this.compositeProg);
        GL20.glUniform1i(this.cpBloomLoc, 0);
        GL20.glUniform2f(this.cpTexelLoc, 0.5F / this.widths[0], 0.5F / this.heights[0]);
        GL20.glUniform1f(this.cpIntensityLoc, intensity);

        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();

        GlStateManager._glBindVertexArray(prevVao);
        GlStateManager._glUseProgram(prevProg);
        GlStateManager._bindTexture(prevTex0);
    }

    private void ensureSize(int width, int height) {
        if (this.allocatedWidth == width && this.allocatedHeight == height) {
            return;
        }
        destroyMips();
        this.allocatedWidth = width;
        this.allocatedHeight = height;

        int w = width;
        int h = height;
        for (int i = 0; i < MIP_COUNT; i++) {
            w = Math.max(1, w >> 1);
            h = Math.max(1, h >> 1);
            this.widths[i] = w;
            this.heights[i] = h;

            int tex = GlStateManager._genTexture();
            GlStateManager._bindTexture(tex);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, w, h, 0, GL11.GL_RGBA, GL30.GL_HALF_FLOAT, (ByteBuffer) null);

            int fbo = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex, 0);

            this.textures[i] = tex;
            this.fbos[i] = fbo;
        }
        GlStateManager._bindTexture(0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
    }

    private void ensurePrograms() {
        if (this.initialized) return;
        this.initialized = true;

        this.vao = GL30.glGenVertexArrays();
        this.downsampleProg = linkProgram(VERTEX_SRC, DOWNSAMPLE_FRAG_SRC);
        this.upsampleProg = linkProgram(VERTEX_SRC, UPSAMPLE_FRAG_SRC);
        this.compositeProg = linkProgram(VERTEX_SRC, COMPOSITE_FRAG_SRC);

        this.dsSourceLoc = GL20.glGetUniformLocation(this.downsampleProg, "uSource");
        this.dsTexelLoc = GL20.glGetUniformLocation(this.downsampleProg, "uTexelSize");
        this.dsPrefilterLoc = GL20.glGetUniformLocation(this.downsampleProg, "uPrefilter");

        this.usSourceLoc = GL20.glGetUniformLocation(this.upsampleProg, "uSource");
        this.usTexelLoc = GL20.glGetUniformLocation(this.upsampleProg, "uTexelSize");
        this.usScatterLoc = GL20.glGetUniformLocation(this.upsampleProg, "uScatter");

        this.cpBloomLoc = GL20.glGetUniformLocation(this.compositeProg, "uBloom");
        this.cpTexelLoc = GL20.glGetUniformLocation(this.compositeProg, "uTexelSize");
        this.cpIntensityLoc = GL20.glGetUniformLocation(this.compositeProg, "uIntensity");
    }

    private static int linkProgram(String vertSrc, String fragSrc) {
        int vs = compileShader(GL20.GL_VERTEX_SHADER, vertSrc);
        int fs = compileShader(GL20.GL_FRAGMENT_SHADER, fragSrc);
        int prog = GlStateManager.glCreateProgram();
        GlStateManager.glAttachShader(prog, vs);
        GlStateManager.glAttachShader(prog, fs);
        GlStateManager.glLinkProgram(prog);
        if (GlStateManager.glGetProgrami(prog, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            GooLib.LOGGER.error("Failed to link HDR bloom shader program: {}", GlStateManager.glGetProgramInfoLog(prog, 1024));
        }
        GlStateManager.glDeleteShader(vs);
        GlStateManager.glDeleteShader(fs);
        return prog;
    }

    private static int compileShader(int type, String src) {
        int shader = GlStateManager.glCreateShader(type);
        GlStateManager.glShaderSource(shader, List.of(src));
        GlStateManager.glCompileShader(shader);
        if (GlStateManager.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            GooLib.LOGGER.error("Failed to compile HDR bloom shader: {}", GlStateManager.glGetShaderInfoLog(shader, 1024));
        }
        return shader;
    }

    private void destroyMips() {
        for (int i = 0; i < MIP_COUNT; i++) {
            if (this.fbos[i] != 0) {
                GlStateManager._glDeleteFramebuffers(this.fbos[i]);
                this.fbos[i] = 0;
            }
            if (this.textures[i] != 0) {
                GlStateManager._deleteTexture(this.textures[i]);
                this.textures[i] = 0;
            }
        }
        this.allocatedWidth = -1;
        this.allocatedHeight = -1;
    }

    /** Releases all GPU framebuffers, textures, shader programs, and VAO owned by this pyramid. */
    public void close() {
        destroyMips();
        if (this.downsampleProg != 0) {
            GlStateManager.glDeleteProgram(this.downsampleProg);
            this.downsampleProg = 0;
        }
        if (this.upsampleProg != 0) {
            GlStateManager.glDeleteProgram(this.upsampleProg);
            this.upsampleProg = 0;
        }
        if (this.compositeProg != 0) {
            GlStateManager.glDeleteProgram(this.compositeProg);
            this.compositeProg = 0;
        }
        if (this.vao != 0) {
            GL30.glDeleteVertexArrays(this.vao);
            this.vao = 0;
        }
        this.initialized = false;
        this.hasValidOutput = false;
    }
}
