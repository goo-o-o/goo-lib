package com.goo.goo_lib.client.shader.runtime;

import com.goo.goo_lib.client.registry.GLRenderTypes;
import com.goo.goo_lib.client.shader.api.CoreShader;
import com.goo.goo_lib.client.shader.api.PostInstance;
import com.goo.goo_lib.client.shader.api.PostShader;
import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.common.GooLib;
import com.google.gson.JsonSyntaxException;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FastColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Central lifecycle & dispatch manager for all {@link CoreShader}s and {@link PostShader}s.
 * Contains zero shader-specific conditionals; each shader owns its own behavior.
 */
@OnlyIn(Dist.CLIENT)
public final class ShaderManager {

    /** Default shared immediate buffer source for custom shader passes without a dedicated buffer. */
    public static final MultiBufferSource.BufferSource SHARED_SHADER_BUFFER =
            MultiBufferSource.immediate(new ByteBufferBuilder(1024 * 512));
    /** Secondary text overlay buffer flushed during {@link RenderSpace#WORLD} stages. */
    public static final MultiBufferSource.BufferSource WORLD_TEXT_EFFECT_BUFFER =
            MultiBufferSource.immediate(new ByteBufferBuilder(1024 * 64));
    /** Secondary text overlay buffer flushed during {@link RenderSpace#GUI} post-processing. */
    public static final MultiBufferSource.BufferSource GUI_TEXT_EFFECT_BUFFER =
            MultiBufferSource.immediate(new ByteBufferBuilder(1024 * 64));

    private record InstanceKey(ResourceLocation postId, RenderSpace space) {}

    private static final List<CoreShader> CORE_SHADERS = new ArrayList<>();
    private static final Map<ResourceLocation, PostShader> POST_SHADERS = new LinkedHashMap<>();
    private static final Map<InstanceKey, PostInstance> INSTANCES = new LinkedHashMap<>();
    private static final List<ShaderVertexConsumer> TRACKED_CONSUMERS = new ArrayList<>();
    private static final Map<DeferredKey, DeferredLayer> DEFERRED_LAYERS = new LinkedHashMap<>();

    private ShaderManager() {}

    // ── Registration ───────────────────────────────────────────────────────

    /** Registers a {@link CoreShader} to be compiled during {@link RegisterShadersEvent}. */
    public static void registerCore(CoreShader coreShader) {
        if (!CORE_SHADERS.contains(coreShader)) {
            CORE_SHADERS.add(coreShader);
        }
    }

    /** Registers a {@link PostShader} for automatic {@link PostInstance} lifecycle management. */
    public static void registerPost(PostShader postShader) {
        POST_SHADERS.put(postShader.getId(), postShader);
    }

    /** Looks up a registered {@link PostShader} by its unique {@link ResourceLocation} ID. */
    @Nullable
    public static PostShader getPostShader(ResourceLocation id) {
        return POST_SHADERS.get(id);
    }

    /** Compiles all registered {@link CoreShader}s on {@link RegisterShadersEvent}. */
    public static void onRegisterMinecraftShaders(RegisterShadersEvent event) {
        try {
            for (CoreShader coreShader : CORE_SHADERS) {
                coreShader.register(event);
            }
            GooLib.LOGGER.info("Registered {} core shaders.", CORE_SHADERS.size());
        } catch (IOException e) {
            GooLib.LOGGER.error("Failed to register core shaders", e);
        }
    }

    // ── PostInstance Lifecycle ─────────────────────────────────────────────

    /** Rebuilds all {@link PostInstance} chains and clears cached {@link RenderType}s on resource reload. */
    public static void onResourceReload(ResourceManager resourceManager) {
        clear();
        GLRenderTypes.clearCaches();
        ShaderEffect.clearCache();
        Minecraft mc = Minecraft.getInstance();
        for (PostShader postShader : POST_SHADERS.values()) {
            for (RenderSpace space : postShader.supportedSpaces()) {
                loadInstance(mc, resourceManager, postShader, space);
            }
        }
    }

    /** Returns (or lazily loads) the {@link PostInstance} for {@code (postShader, space)}. */
    @Nullable
    public static PostInstance getOrCreateInstance(PostShader postShader, RenderSpace space) {
        if (!POST_SHADERS.containsKey(postShader.getId())) {
            registerPost(postShader);
        }
        InstanceKey key = new InstanceKey(postShader.getId(), space);
        PostInstance instance = INSTANCES.get(key);
        if (instance == null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getResourceManager() != null && mc.getMainRenderTarget() != null) {
                instance = loadInstance(mc, mc.getResourceManager(), postShader, space);
            }
        }
        return instance;
    }

    private static PostInstance loadInstance(
            Minecraft mc, ResourceManager resourceManager, PostShader postShader, RenderSpace space
    ) {
        PostChain postChain = null;
        RenderTarget outputTarget = null;
        try {
            postChain = new PostChain(mc.getTextureManager(), resourceManager, mc.getMainRenderTarget(), postShader.getPostChainLocation());
            postChain.resize(mc.getWindow().getWidth(), mc.getWindow().getHeight());
            outputTarget = postChain.getTempTarget("final");
        } catch (IOException | JsonSyntaxException e) {
            GooLib.LOGGER.warn("Failed to load post shader: {}", postShader.getPostChainLocation(), e);
        }
        PostInstance instance = new PostInstance(postShader, space, postChain, outputTarget, postShader.needsDepthSnapshot(space));
        INSTANCES.put(new InstanceKey(postShader.getId(), space), instance);
        return instance;
    }

    /** Closes all loaded {@link PostInstance}s and clears deferred vertex pools. */
    public static void clear() {
        INSTANCES.values().forEach(PostInstance::close);
        INSTANCES.clear();
        DEFERRED_LAYERS.clear();
        TRACKED_CONSUMERS.clear();
    }

    /** Resizes all loaded {@link PostInstance}s to match new framebuffer dimensions. */
    public static void resize(int width, int height) {
        INSTANCES.values().forEach(inst -> inst.resize(width, height));
    }

    // ── OutputStateShard Creation ──────────────────────────────────────────

    /** Creates a {@link RenderStateShard.OutputStateShard} that binds {@code postShader}'s input FBO and configures its passes. */
    public static RenderStateShard.OutputStateShard createOutputShard(
            PostShader postShader, RenderSpace space, ShaderEffect effect
    ) {
        String shardName = postShader.getId().getPath() + space.suffix() + "_" + postShader.getInputTargetName();
        return new RenderStateShard.OutputStateShard(
                shardName,
                () -> {
                    PostInstance instance = getOrCreateInstance(postShader, space);
                    if (instance == null) return;
                    instance.enabled = true;
                    if (instance.postChain != null) {
                        postShader.configurePostPasses(instance.postChain.passes, effect);
                        if (effect.getPostUniformCallback() != null) {
                            instance.postChain.passes.forEach(effect.getPostUniformCallback());
                        }
                    }
                    RenderTarget target = instance.getTarget(postShader.getInputTargetName());
                    if (target != null) {
                        if (space == RenderSpace.WORLD && !instance.depthCopiedThisFrame) {
                            target.copyDepthFrom(Minecraft.getInstance().getMainRenderTarget());
                            instance.depthCopiedThisFrame = true;
                        }
                        target.bindWrite(false);
                    }
                },
                () -> Minecraft.getInstance().getMainRenderTarget().bindWrite(false)
        );
    }

    // ── Frame & Stage Dispatch ─────────────────────────────────────────────

    /** Resets per-frame depth flags and runs {@link PostShader#onFrameStart} for {@code WORLD} instances. */
    public static void onFrameStart(RenderTarget mainTarget) {
        for (PostInstance instance : INSTANCES.values()) {
            if (instance.space != RenderSpace.WORLD || instance.postChain == null) continue;
            instance.depthCopiedThisFrame = false;
            instance.shader.onFrameStart(mainTarget, instance);
        }
    }

    /** Dispatches {@code WORLD} and {@code SCREEN} post-processing stages on {@link RenderLevelStageEvent}. */
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        Minecraft mc = Minecraft.getInstance();
        RenderTarget mainTarget = mc.getMainRenderTarget();

        if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            WorldBlockShaderCache.renderWorldBlockShaders(event);
            flushAll();
            notifyLevelStage(event);
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            flushAll();
            notifyLevelStage(event);
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            WORLD_TEXT_EFFECT_BUFFER.endBatch();
            flushAll();
            notifyLevelStage(event);
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            WORLD_TEXT_EFFECT_BUFFER.endBatch();
            notifyLevelStage(event);
            flushAll();
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            WORLD_TEXT_EFFECT_BUFFER.endBatch();
            flushAll();
            notifyLevelStage(event);
        } else {
            notifyLevelStage(event);
        }

        float deltaTicks = mc.getTimer().getGameTimeDeltaTicks();

        // Process WORLD post shaders
        for (PostInstance instance : INSTANCES.values()) {
            if (instance.space != RenderSpace.WORLD || !instance.enabled || instance.postChain == null) continue;
            if (instance.shader.processStage() != stage) continue;

            instance.shader.onBeforeProcess(instance, mainTarget);
            instance.shader.process(instance, deltaTicks);
            instance.shader.onAfterProcess(instance, mainTarget);
            mainTarget.bindWrite(false);
        }

        // Blit WORLD post shaders
        for (PostInstance instance : INSTANCES.values()) {
            if (instance.space != RenderSpace.WORLD || !instance.enabled || instance.postChain == null) continue;
            if (instance.shader.blitStage() != stage) continue;

            instance.shader.blit(instance, mainTarget);
            instance.shader.onAfterBlit(instance);
            instance.enabled = false;
            instance.depthCopiedThisFrame = false;
        }

        // Process & Blit SCREEN post shaders at AFTER_LEVEL
        if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            for (PostInstance instance : INSTANCES.values()) {
                if (instance.space != RenderSpace.SCREEN || instance.postChain == null) continue;
                if (!instance.shader.isActive() || !instance.shader.isReady(mc)) continue;

                instance.shader.onBeforeScreenProcess(instance, event);
                instance.enabled = true;
                instance.shader.onBeforeProcess(instance, mainTarget);
                instance.shader.process(instance, deltaTicks);
                instance.shader.onAfterProcess(instance, mainTarget);
                mainTarget.bindWrite(false);

                instance.shader.blit(instance, mainTarget);
                instance.shader.onAfterBlit(instance);
                instance.enabled = false;
            }
        }
    }

    private static void notifyLevelStage(RenderLevelStageEvent event) {
        for (PostInstance instance : INSTANCES.values()) {
            if (instance.space == RenderSpace.WORLD) {
                instance.shader.onLevelStage(event, instance);
            }
        }
    }

    /** Resets {@code GUI} depth-copy flags at the start of HUD rendering. */
    public static void dispatchPreGui() {
        for (PostInstance instance : INSTANCES.values()) {
            if (instance.space == RenderSpace.GUI) {
                instance.depthCopiedThisFrame = false;
            }
        }
    }

    /** Flushes {@code GUI} text/shader buffers and processes/blits all active {@code GUI} {@link PostInstance}s. */
    public static void dispatchPostGui() {
        GUI_TEXT_EFFECT_BUFFER.endBatch();
        flushAll();
        Minecraft mc = Minecraft.getInstance();
        RenderTarget mainTarget = mc.getMainRenderTarget();
        float deltaTicks = mc.getTimer().getGameTimeDeltaTicks();

        for (PostInstance instance : INSTANCES.values()) {
            if (instance.space != RenderSpace.GUI || !instance.enabled || instance.postChain == null) continue;
            if (!instance.shader.isActive()) continue;

            instance.shader.onBeforeProcess(instance, mainTarget);
            instance.shader.process(instance, deltaTicks);
            instance.shader.onAfterProcess(instance, mainTarget);
            mainTarget.bindWrite(false);

            instance.shader.blit(instance, mainTarget);
            instance.shader.onAfterBlit(instance);
            instance.enabled = false;
            instance.depthCopiedThisFrame = false;
        }
    }

    /** Immediately processes and blits a single {@link PostShader} in {@code space} (used by scoped GUI rendering). */
    public static void processAndBlitImmediate(PostShader postShader, RenderSpace space) {
        PostInstance instance = getOrCreateInstance(postShader, space);
        if (instance == null || !instance.enabled || instance.postChain == null) return;

        Minecraft mc = Minecraft.getInstance();
        RenderTarget destination = RenderContext.getRestoreTarget(space);
        postShader.onBeforeProcess(instance, destination);
        postShader.process(instance, mc.getTimer().getGameTimeDeltaTicks());
        postShader.onAfterProcess(instance, destination);
        destination.bindWrite(false);

        postShader.blit(instance, destination);
        postShader.onAfterBlit(instance);
        destination.bindWrite(false);
        instance.enabled = false;
        instance.depthCopiedThisFrame = false;
    }

    /**
     * Flushes any shader geometry emitted during first-person hand/item rendering and immediately
     * processes and blits any {@link RenderSpace#WORLD} {@link PostInstance}s enabled in 3D hand space.
     */
    public static void flushAndProcessFirstPerson() {
        flushAll();
        Minecraft mc = Minecraft.getInstance();
        RenderTarget mainTarget = mc.getMainRenderTarget();
        float deltaTicks = mc.getTimer().getGameTimeDeltaTicks();

        for (PostInstance instance : INSTANCES.values()) {
            if (instance.space != RenderSpace.WORLD || !instance.enabled || instance.postChain == null) continue;

            instance.shader.onBeforeProcess(instance, mainTarget);
            instance.shader.process(instance, deltaTicks);
            instance.shader.onAfterProcess(instance, mainTarget);
            mainTarget.bindWrite(false);

            instance.shader.blit(instance, mainTarget);
            instance.shader.onAfterBlit(instance);
            instance.enabled = false;
            instance.depthCopiedThisFrame = false;
        }
    }

    // ── Consumer Tracking & Deferred Buffer Flushing ───────────────────────

    /** Tracks an active {@link ShaderVertexConsumer} so its trailing quad can be flushed before batch end. */
    public static void trackConsumer(ShaderVertexConsumer consumer) {
        TRACKED_CONSUMERS.add(consumer);
    }

    /** Flushes any trailing buffered quads on tracked {@link ShaderVertexConsumer}s. */
    public static void flushPendingOnly() {
        if (!TRACKED_CONSUMERS.isEmpty()) {
            for (int i = 0; i < TRACKED_CONSUMERS.size(); i++) {
                TRACKED_CONSUMERS.get(i).flushPending();
            }
            TRACKED_CONSUMERS.clear();
        }
    }

    /** Flushes tracked consumers, deferred vertex layers, and all shader buffer sources. */
    public static void flushAll() {
        if (TRACKED_CONSUMERS.isEmpty() && DEFERRED_LAYERS.isEmpty() && INSTANCES.isEmpty()) {
            return;
        }
        flushPendingOnly();
        if (!DEFERRED_LAYERS.isEmpty()) {
            for (DeferredLayer layer : DEFERRED_LAYERS.values()) {
                layer.flush();
            }
        }
        SHARED_SHADER_BUFFER.endBatch();
        for (PostShader postShader : POST_SHADERS.values()) {
            MultiBufferSource.BufferSource buf = postShader.getBufferSource(RenderSpace.WORLD);
            if (buf != SHARED_SHADER_BUFFER) {
                buf.endBatch();
            }
            MultiBufferSource.BufferSource guiBuf = postShader.getBufferSource(RenderSpace.GUI);
            if (guiBuf != SHARED_SHADER_BUFFER && guiBuf != buf) {
                guiBuf.endBatch();
            }
        }
    }

    /** Returns {@code true} if any deferred particle/trail vertices are queued for flushing. */
    public static boolean hasPendingDeferredEffects() {
        if (DEFERRED_LAYERS.isEmpty()) return false;
        for (DeferredLayer layer : DEFERRED_LAYERS.values()) {
            if (layer.vertexCount > 0) return true;
        }
        return false;
    }

    /** Returns a deferred {@link VertexConsumer} for {@code effect} in {@link RenderSpace#WORLD}. */
    public static VertexConsumer deferWorldEffectBuffer(ShaderEffect effect) {
        RenderType renderType = effect.toRenderType();
        MultiBufferSource.BufferSource targetSource = effect.getTargetBufferSource(RenderSpace.WORLD);
        return deferBuffer(renderType, targetSource);
    }

    /** Returns a deferred {@link VertexConsumer} that records vertices and replays them into {@code targetSource} on {@link #flushAll()}. */
    public static VertexConsumer deferBuffer(RenderType renderType, MultiBufferSource.BufferSource targetSource) {
        DeferredLayer layer = DEFERRED_LAYERS.computeIfAbsent(
                new DeferredKey(renderType, targetSource),
                k -> new DeferredLayer(k.renderType(), k.targetSource())
        );
        return new DeferredVertexRecorder(layer);
    }

    private record DeferredKey(RenderType renderType, MultiBufferSource.BufferSource targetSource) {}

    private static final class DeferredLayer {
        final RenderType renderType;
        final MultiBufferSource.BufferSource targetSource;
        float[] xs = new float[256], ys = new float[256], zs = new float[256];
        float[] us = new float[256], vs = new float[256];
        int[] colors = new int[256];
        int[] u1s = new int[256], v1s = new int[256];
        int[] u2s = new int[256], v2s = new int[256];
        float[] nxs = new float[256], nys = new float[256], nzs = new float[256];
        int vertexCount;

        DeferredLayer(RenderType renderType, MultiBufferSource.BufferSource targetSource) {
            this.renderType = renderType;
            this.targetSource = targetSource;
        }

        void add(float x, float y, float z, float u, float v, int argb, int u1, int v1, int u2, int v2, float nx, float ny, float nz) {
            if (this.vertexCount == this.xs.length) {
                int cap = this.xs.length * 2;
                this.xs = Arrays.copyOf(this.xs, cap);
                this.ys = Arrays.copyOf(this.ys, cap);
                this.zs = Arrays.copyOf(this.zs, cap);
                this.us = Arrays.copyOf(this.us, cap);
                this.vs = Arrays.copyOf(this.vs, cap);
                this.colors = Arrays.copyOf(this.colors, cap);
                this.u1s = Arrays.copyOf(this.u1s, cap);
                this.v1s = Arrays.copyOf(this.v1s, cap);
                this.u2s = Arrays.copyOf(this.u2s, cap);
                this.v2s = Arrays.copyOf(this.v2s, cap);
                this.nxs = Arrays.copyOf(this.nxs, cap);
                this.nys = Arrays.copyOf(this.nys, cap);
                this.nzs = Arrays.copyOf(this.nzs, cap);
            }
            int i = this.vertexCount++;
            this.xs[i] = x;
            this.ys[i] = y;
            this.zs[i] = z;
            this.us[i] = u;
            this.vs[i] = v;
            this.colors[i] = argb;
            this.u1s[i] = u1;
            this.v1s[i] = v1;
            this.u2s[i] = u2;
            this.v2s[i] = v2;
            this.nxs[i] = nx;
            this.nys[i] = ny;
            this.nzs[i] = nz;
        }

        void flush() {
            if (this.vertexCount <= 0) return;
            VertexConsumer dst = this.targetSource.getBuffer(this.renderType);
            for (int i = 0; i < this.vertexCount; i++) {
                dst.addVertex(xs[i], ys[i], zs[i])
                        .setColor(colors[i])
                        .setUv(us[i], vs[i])
                        .setUv1(u1s[i], v1s[i])
                        .setUv2(u2s[i], v2s[i])
                        .setNormal(nxs[i], nys[i], nzs[i]);
            }
            this.vertexCount = 0;
        }
    }

    private static final class DeferredVertexRecorder implements VertexConsumer {
        private final DeferredLayer layer;
        private float cx, cy, cz, cu, cv, cnx, cny = 1.0F, cnz;
        private int cColor = 0xFFFFFFFF;
        private int cu1, cv1, cu2 = 0xF0, cv2 = 0xF0;
        private boolean pending = false;

        DeferredVertexRecorder(DeferredLayer layer) {
            this.layer = layer;
        }

        private void commit() {
            if (this.pending) {
                this.layer.add(cx, cy, cz, cu, cv, cColor, cu1, cv1, cu2, cv2, cnx, cny, cnz);
                this.pending = false;
            }
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            commit();
            this.cx = x;
            this.cy = y;
            this.cz = z;
            this.cColor = 0xFFFFFFFF;
            this.cu = 0.0F;
            this.cv = 0.0F;
            this.cu1 = 0;
            this.cv1 = 0;
            this.cu2 = 0xF0;
            this.cv2 = 0xF0;
            this.cnx = 0.0F;
            this.cny = 1.0F;
            this.cnz = 0.0F;
            this.pending = true;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            this.cColor = FastColor.ARGB32.color(a, r, g, b);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.cu = u;
            this.cv = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            this.cu1 = u;
            this.cv1 = v;
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            this.cu2 = u;
            this.cv2 = v;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            this.cnx = x;
            this.cny = y;
            this.cnz = z;
            commit();
            return this;
        }

        @Override
        public VertexConsumer setNormal(PoseStack.Pose pose, float x, float y, float z) {
            return setNormal(x, y, z);
        }
    }
}
