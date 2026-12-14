package com.goo.goo_lib.client.shader.api;

import com.goo.goo_lib.client.registry.GLRenderTypes;
import com.goo.goo_lib.client.shader.builtin.Shaders;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.common.GooLib;
import com.mojang.blaze3d.shaders.AbstractUniform;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.With;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static net.minecraft.client.renderer.RenderStateShard.*;

/**
 * Immutable, composable descriptor for applying a {@link CoreShader}, a {@link PostShader},
 * or both chained together ({@code Core -> Post}) to any renderable geometry.
 */
@OnlyIn(Dist.CLIENT)
@Getter
@With
@EqualsAndHashCode(exclude = {"uniformCallback", "postUniformCallback"})
@AllArgsConstructor
public class ShaderEffect {

    /**
     * Controls whether shaded geometry replaces or overlays the original geometry.
     */
    public enum RenderMode {
        /** Replaces the original geometry pass with the shaded pass. */
        REPLACE,
        /** Renders the original geometry normally and draws the shaded pass on top. */
        OVERLAY
    }

    private record RenderTypeCacheKey(
            ShaderEffect effect,
            @Nullable ResourceLocation texture,
            @Nullable RenderStateShard.EmptyTextureStateShard texShard,
            RenderStateShard.CullStateShard cull,
            RenderSpace space,
            VertexFormat format
    ) {}

    private static final Map<RenderTypeCacheKey, RenderType> RENDER_TYPE_CACHE = new ConcurrentHashMap<>();

    /**
     * Clears the cached {@link RenderType} instances (called on resource reload).
     */
    public static void clearCache() {
        RENDER_TYPE_CACHE.clear();
    }

    private final String name;
    @Nullable
    private final CoreShader coreShader;
    @Nullable
    private final PostShader postShader;
    @Nullable
    private final ResourceLocation explicitTexture;
    @Nullable
    private final RenderSpace explicitSpace;

    private final CoordinateSpace space;
    private final float scale;
    private final float intensity;
    private final float speed;
    private final Map<ShaderParam<?>, Object> params;
    private final RenderMode mode;
    private final ShaderFilter filter;

    private final RenderStateShard.TransparencyStateShard transparency;
    private final RenderStateShard.DepthTestStateShard depthTest;
    @Nullable
    private final Boolean cullOverride;
    private final boolean polygonOffset;
    private final float inflation;

    private final float red;
    private final float green;
    private final float blue;
    private final float alpha;

    @Nullable
    private final Object cacheKey;
    @Nullable
    private final Consumer<ShaderInstance> uniformCallback;
    @Nullable
    private final Consumer<PostPass> postUniformCallback;

    // ── Factories ──────────────────────────────────────────────────────────

    /**
     * Creates a core-shader-only {@link ShaderEffect}.
     *
     * @param coreShader the {@link CoreShader} to render geometry with
     * @return a new {@link ShaderEffect}
     */
    public static ShaderEffect core(CoreShader coreShader) {
        return new ShaderEffect(
                coreShader.getLocation().getPath(),
                coreShader, null, null, null,
                CoordinateSpace.DEFAULT, 1.0F, 1.0F, 1.0F, Map.of(),
                RenderMode.REPLACE, ShaderFilter.ALL,
                TRANSLUCENT_TRANSPARENCY, LEQUAL_DEPTH_TEST, null, false, 0.0F,
                1.0F, 1.0F, 1.0F, 1.0F,
                null, null, null
        );
    }

    /**
     * Creates a post-shader {@link ShaderEffect} using {@link Shaders#PASSTHROUGH} as the geometry shader.
     *
     * @param postShader the {@link PostShader} to route geometry into
     * @return a new {@link ShaderEffect}
     */
    public static ShaderEffect post(PostShader postShader) {
        return new ShaderEffect(
                postShader.getId().getPath(),
                null, postShader, null, null,
                CoordinateSpace.DEFAULT, 1.0F, 1.0F, 1.0F, Map.of(),
                RenderMode.REPLACE, ShaderFilter.ALL,
                TRANSLUCENT_TRANSPARENCY, LEQUAL_DEPTH_TEST, null, false, 0.0F,
                1.0F, 1.0F, 1.0F, 1.0F,
                null, null, null
        );
    }

    // ── Fluent Configuration ───────────────────────────────────────────────

    /**
     * Chains a {@link PostShader} after this effect's {@link CoreShader} ({@code Core -> Post}).
     *
     * @param postShader the post-processing shader to receive the core shader's output, or {@code null} to detach
     * @return a copy of this effect with {@code postShader} attached
     */
    public ShaderEffect chain(@Nullable PostShader postShader) {
        return this.withPostShader(postShader);
    }

    /**
     * Overrides the {@link CoreShader} used for geometry rendering.
     *
     * @param coreShader the core shader, or {@code null} to fall back to {@link Shaders#PASSTHROUGH}
     * @return a copy of this effect with {@code coreShader} set
     */
    public ShaderEffect coreShader(@Nullable CoreShader coreShader) {
        return this.withCoreShader(coreShader);
    }

    /**
     * Sets a typed {@link ShaderParam} value on this effect.
     *
     * @param param parameter key
     * @param value parameter value
     * @param <T>   value type
     * @return a copy of this effect with the parameter updated
     */
    public <T> ShaderEffect param(ShaderParam<T> param, T value) {
        Map<ShaderParam<?>, Object> next = new HashMap<>(this.params);
        next.put(param, value);
        return this.withParams(Map.copyOf(next));
    }

    /**
     * Reads a typed {@link ShaderParam} value, returning {@link ShaderParam#defaultValue()} if unset.
     *
     * @param param parameter key
     * @param <T>   value type
     * @return the configured or default value
     */
    @SuppressWarnings("unchecked")
    public <T> T getParam(ShaderParam<T> param) {
        Object val = this.params.get(param);
        return val != null ? (T) val : param.defaultValue();
    }

    /**
     * Returns whether {@code param} has been explicitly set on this effect.
     *
     * @param param parameter key
     * @return {@code true} if explicitly set
     */
    public boolean hasParam(ShaderParam<?> param) {
        return this.params.containsKey(param);
    }

    /**
     * Explicitly binds a texture location instead of inheriting from the source {@link RenderType}.
     *
     * @param textureLocation texture resource location, or {@code null} to inherit
     * @return a copy of this effect with the texture set
     */
    public ShaderEffect texture(@Nullable ResourceLocation textureLocation) {
        return this.withExplicitTexture(textureLocation);
    }

    /**
     * Pins this effect to a specific {@link RenderSpace}, overriding contextual detection.
     *
     * @param renderSpace explicit render space, or {@code null} for automatic detection
     * @return a copy of this effect with {@code renderSpace} set
     */
    public ShaderEffect renderSpace(@Nullable RenderSpace renderSpace) {
        return this.withExplicitSpace(renderSpace);
    }

    /** Sets the procedural shader {@link CoordinateSpace}. */
    public ShaderEffect space(CoordinateSpace newSpace) {
        return this.withSpace(newSpace);
    }

    /** Configures procedural pattern sampling in world space. */
    public ShaderEffect worldSpace() {
        return this.withSpace(CoordinateSpace.WORLD);
    }

    /** Configures procedural pattern sampling in screen space. */
    public ShaderEffect screenSpace() {
        return this.withSpace(CoordinateSpace.SCREEN);
    }

    /** Configures procedural pattern sampling in quad UV space. */
    public ShaderEffect uvSpace() {
        return this.withSpace(CoordinateSpace.UV);
    }

    /** Configures procedural pattern sampling in local vertex space. */
    public ShaderEffect localSpace() {
        return this.withSpace(CoordinateSpace.LOCAL);
    }

    /** Sets the procedural pattern scale uniform ({@code Scale}). */
    public ShaderEffect scale(float newScale) {
        return this.withScale(newScale);
    }

    /** Sets the shader intensity uniform ({@code Intensity}). */
    public ShaderEffect intensity(float newIntensity) {
        return this.withIntensity(newIntensity);
    }

    /** Sets the animation speed uniform ({@code Speed}). */
    public ShaderEffect speed(float newSpeed) {
        return this.withSpeed(newSpeed);
    }

    /** Sets the {@link RenderMode} ({@code REPLACE} or {@code OVERLAY}). */
    public ShaderEffect mode(RenderMode newMode) {
        return this.withMode(newMode);
    }

    /** Sets {@link RenderMode#REPLACE}. */
    public ShaderEffect replace() {
        return this.withMode(RenderMode.REPLACE);
    }

    /** Sets {@link RenderMode#OVERLAY} and enables polygon offset to avoid z-fighting. */
    public ShaderEffect overlay() {
        return this.withMode(RenderMode.OVERLAY).withPolygonOffset(true);
    }

    /** Extrudes vertices along their normals by {@code amount} (useful for outlines/auras). */
    public ShaderEffect inflate(float amount) {
        return this.withInflation(amount);
    }

    /** Enables or disables {@code POLYGON_OFFSET_LAYERING}. */
    public ShaderEffect polygonOffset(boolean enabled) {
        return this.withPolygonOffset(enabled);
    }

    /** Composes an additional {@link ShaderFilter} onto this effect via logical AND. */
    public ShaderEffect filter(ShaderFilter additionalFilter) {
        return this.filter == ShaderFilter.ALL
                ? this.withFilter(additionalFilter)
                : this.withFilter(this.filter.andFilter(additionalFilter));
    }

    /** Filters quads by bound texture or atlas sprite location. */
    public ShaderEffect filterTexture(ResourceLocation... textures) {
        return this.filter(ShaderFilter.byTexture(textures));
    }

    /** Filters quads by texture/sprite predicate. */
    public ShaderEffect filterTexture(Predicate<ResourceLocation> texturePredicate) {
        return this.filter(ShaderFilter.byTexture(texturePredicate));
    }

    /** Filters quads by atlas sprite location. */
    public ShaderEffect filterSprite(ResourceLocation... sprites) {
        return this.filter(ShaderFilter.bySprite(sprites));
    }

    /** Filters quads by facing {@link Direction}. */
    public ShaderEffect filterDirection(Direction... directions) {
        return this.filter(ShaderFilter.byDirection(directions));
    }

    /** Filters {@link net.minecraft.client.renderer.block.model.BakedQuad}s by tint index. */
    public ShaderEffect filterTintIndex(int tintIndex) {
        return this.filter(ShaderFilter.byTintIndex(tintIndex));
    }

    /** Filters quads by active {@link ModelPart} name (including ancestor parts). */
    public ShaderEffect filterModelPart(String... names) {
        return this.filter(ShaderFilter.byModelPart(names));
    }

    /** Filters quads by active {@link ModelPart} hierarchy path (e.g. {@code "body/right_arm"}). */
    public ShaderEffect filterModelPartPath(String... paths) {
        return this.filter(ShaderFilter.byModelPartPath(paths));
    }

    /** Filters quads by {@link ModelPart} predicate. */
    public ShaderEffect filterModelPart(Predicate<ModelPart> predicate) {
        return this.filter(ShaderFilter.byModelPart(predicate));
    }

    /** Sets a custom {@link RenderStateShard.TransparencyStateShard}. */
    public ShaderEffect transparency(RenderStateShard.TransparencyStateShard shard) {
        return this.withTransparency(shard);
    }

    /** Uses additive blending. */
    public ShaderEffect additive() {
        return this.withTransparency(ADDITIVE_TRANSPARENCY);
    }

    /** Uses standard translucent alpha blending. */
    public ShaderEffect translucent() {
        return this.withTransparency(TRANSLUCENT_TRANSPARENCY);
    }

    /** Disables blending. */
    public ShaderEffect opaque() {
        return this.withTransparency(NO_TRANSPARENCY);
    }

    /** Sets a custom {@link RenderStateShard.DepthTestStateShard}. */
    public ShaderEffect depthTest(RenderStateShard.DepthTestStateShard shard) {
        return this.withDepthTest(shard);
    }

    /** Explicitly enables or disables backface culling. */
    public ShaderEffect cull(boolean enabled) {
        return this.withCullOverride(enabled);
    }

    /** Sets the RGBA vertex color multiplier applied to emitted quads. */
    public ShaderEffect color(float r, float g, float b, float a) {
        return this.withRed(r).withGreen(g).withBlue(b).withAlpha(a);
    }

    /** Sets the alpha multiplier applied to emitted quads. */
    public ShaderEffect alpha(float a) {
        return this.withAlpha(a);
    }

    /** Supplies an explicit cache key so effects with uniform lambdas can reuse cached {@link RenderType}s. */
    public ShaderEffect cacheKey(@Nullable Object key) {
        return this.withCacheKey(key);
    }

    /** Appends a custom core-shader uniform callback run at bind time. */
    public ShaderEffect uniforms(Consumer<ShaderInstance> callback) {
        return this.uniformCallback == null
                ? this.withUniformCallback(callback)
                : this.withUniformCallback(this.uniformCallback.andThen(callback));
    }

    /** Convenience helper to set a float/vector uniform on the core shader. */
    public ShaderEffect uniform(String uniformName, float... values) {
        return uniforms(shader -> applyFloatUniform(shader.safeGetUniform(uniformName), values));
    }

    /** Appends a custom post-pass uniform callback run before {@link PostShader} processing. */
    public ShaderEffect postUniforms(Consumer<PostPass> callback) {
        return this.postUniformCallback == null
                ? this.withPostUniformCallback(callback)
                : this.withPostUniformCallback(this.postUniformCallback.andThen(callback));
    }

    /** Convenience helper to set a float/vector uniform on each {@link PostPass}. */
    public ShaderEffect postUniform(String uniformName, float... values) {
        return postUniforms(pass -> applyFloatUniform(pass.getEffect().safeGetUniform(uniformName), values));
    }

    private static void applyFloatUniform(AbstractUniform uniform, float... values) {
        switch (values.length) {
            case 1 -> uniform.set(values[0]);
            case 2 -> uniform.set(values[0], values[1]);
            case 3 -> uniform.set(values[0], values[1], values[2]);
            case 4 -> uniform.set(values[0], values[1], values[2], values[3]);
            default -> {
                if (values.length > 0) uniform.set(values);
            }
        }
    }

    // ── Direct RenderType & Buffer Access ──────────────────────────────────

    /**
     * Returns the {@link MultiBufferSource.BufferSource} that should batch geometry for this effect in {@code space}.
     *
     * @param space the active render space
     * @return the target buffer source
     */
    public MultiBufferSource.BufferSource getTargetBufferSource(RenderSpace space) {
        RenderSpace resolved = this.explicitSpace != null ? this.explicitSpace : space;
        return this.postShader != null
                ? this.postShader.getBufferSource(resolved)
                : ShaderManager.SHARED_SHADER_BUFFER;
    }

    /** Resolves a {@link RenderType} for {@link RenderSpace#WORLD} using this effect's explicit texture. */
    public RenderType toRenderType() {
        return resolveRenderType(null, this.explicitTexture, RenderSpace.WORLD);
    }

    /** Resolves a {@link RenderType} for {@link RenderSpace#WORLD} with an explicit texture override. */
    public RenderType toRenderType(@Nullable ResourceLocation texture) {
        return resolveRenderType(null, texture != null ? texture : this.explicitTexture, RenderSpace.WORLD);
    }

    /** Acquires a {@link VertexConsumer} from {@code bufferSource} for this effect. */
    public VertexConsumer getBuffer(MultiBufferSource bufferSource) {
        return bufferSource.getBuffer(toRenderType());
    }

    /** Acquires a {@link VertexConsumer} from this effect's own target buffer source. */
    public VertexConsumer getBuffer() {
        return getTargetBufferSource(RenderSpace.WORLD).getBuffer(toRenderType());
    }

    // ── Cached RenderType Resolution ───────────────────────────────────────

    /**
     * Resolves (and caches when safe) a {@link RenderType} configured for this effect.
     *
     * @param baseType        optional base {@link RenderType} to inherit texture/cull state from
     * @param overrideTexture optional explicit texture override
     * @param defaultSpace    fallback {@link RenderSpace} if {@link #explicitSpace} is {@code null}
     * @return the resolved {@link RenderType}
     */
    public RenderType resolveRenderType(@Nullable RenderType baseType, @Nullable ResourceLocation overrideTexture, RenderSpace defaultSpace) {
        ResourceLocation resolvedTexture = overrideTexture != null
                ? overrideTexture
                : (this.explicitTexture != null ? this.explicitTexture : GLRenderTypes.extractTexture(baseType));
        RenderStateShard.EmptyTextureStateShard baseTexShard = resolvedTexture == null ? GLRenderTypes.extractTextureShard(baseType) : null;

        CoreShader effectiveCore = this.coreShader != null ? this.coreShader : Shaders.PASSTHROUGH;
        VertexFormat format = effectiveCore.getFormat() != null ? effectiveCore.getFormat() : DefaultVertexFormat.POSITION_TEX_COLOR;

        RenderSpace activeSpace = this.explicitSpace != null ? this.explicitSpace : defaultSpace;
        RenderStateShard.CullStateShard cullShard = this.cullOverride != null
                ? (this.cullOverride ? CULL : NO_CULL)
                : GLRenderTypes.extractCull(baseType, CULL);

        boolean canCache = (this.uniformCallback == null && this.postUniformCallback == null) || this.cacheKey != null;
        if (canCache) {
            RenderTypeCacheKey key = new RenderTypeCacheKey(this, resolvedTexture, baseTexShard, cullShard, activeSpace, format);
            return RENDER_TYPE_CACHE.computeIfAbsent(key, k -> buildRenderType(effectiveCore, resolvedTexture, baseTexShard, cullShard, activeSpace, format));
        }
        return buildRenderType(effectiveCore, resolvedTexture, baseTexShard, cullShard, activeSpace, format);
    }

    private RenderType buildRenderType(
            CoreShader effectiveCore,
            @Nullable ResourceLocation resolvedTexture,
            @Nullable RenderStateShard.EmptyTextureStateShard baseTexShard,
            RenderStateShard.CullStateShard cullShard,
            RenderSpace activeSpace,
            VertexFormat format
    ) {
        boolean hasTexture = resolvedTexture != null || baseTexShard != null;

        RenderStateShard.OutputStateShard outputShard = this.postShader != null
                ? ShaderManager.createOutputShard(this.postShader, activeSpace, this)
                : MAIN_TARGET;

        RenderStateShard.ShaderStateShard shaderShard = new RenderStateShard.ShaderStateShard(() -> {
            ShaderInstance instance = effectiveCore.getInstance();
            if (instance != null) {
                applyStandardUniforms(instance, hasTexture);
                if (this.postShader != null) {
                    this.postShader.configureGeometryShader(instance, this);
                } else {
                    instance.safeGetUniform("EncodeHDR").set(0);
                }
                if (this.uniformCallback != null) {
                    this.uniformCallback.accept(instance);
                }
            }
            return instance;
        });

        RenderType.CompositeState.CompositeStateBuilder stateBuilder = RenderType.CompositeState.builder()
                .setShaderState(shaderShard)
                .setTransparencyState(this.transparency)
                .setDepthTestState(this.depthTest)
                .setCullState(cullShard)
                .setOutputState(outputShard);

        if (this.polygonOffset) {
            stateBuilder.setLayeringState(POLYGON_OFFSET_LAYERING);
        }
        if (resolvedTexture != null) {
            stateBuilder.setTextureState(new RenderStateShard.TextureStateShard(resolvedTexture, false, false));
        } else if (baseTexShard != null) {
            stateBuilder.setTextureState(baseTexShard);
        } else {
            stateBuilder.setTextureState(new RenderStateShard.TextureStateShard(TextureManager.INTENTIONAL_MISSING_TEXTURE, false, false));
        }

        String typeName = GooLib.MOD_ID + ":shader_" + this.name
                + "_" + activeSpace.name().toLowerCase()
                + "_" + this.space.name().toLowerCase()
                + "_i" + Float.floatToIntBits(this.intensity)
                + "_" + (resolvedTexture != null ? Objects.hashCode(resolvedTexture) : (hasTexture ? "inherited" : "untextured"));

        return RenderType.create(
                typeName, format, VertexFormat.Mode.QUADS, 1536, false, true,
                stateBuilder.createCompositeState(false)
        );
    }

    /**
     * Populates the standard universal uniforms ({@code UseTexture}, {@code SpaceMode}, {@code Scale},
     * {@code Intensity}, {@code Speed}, {@code CameraPos}) on {@code shader}.
     *
     * @param shader     the bound {@link ShaderInstance}
     * @param hasTexture whether a texture is bound for this draw call
     */
    public void applyStandardUniforms(ShaderInstance shader, boolean hasTexture) {
        shader.safeGetUniform("UseTexture").set(hasTexture ? 1 : 0);
        shader.safeGetUniform("SpaceMode").set(this.space.getUniformId());
        shader.safeGetUniform("Scale").set(this.scale);
        shader.safeGetUniform("Intensity").set(this.intensity);
        shader.safeGetUniform("Speed").set(this.speed);

        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gameRenderer != null) {
            Camera cam = mc.gameRenderer.getMainCamera();
            if (cam != null) {
                Vec3 camPos = cam.getPosition();
                shader.safeGetUniform("CameraPos").set((float) camPos.x, (float) camPos.y, (float) camPos.z);
            }
        }
    }
}
