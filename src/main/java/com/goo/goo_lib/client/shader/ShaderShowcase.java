package com.goo.goo_lib.client.shader;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * <b>TEMPORARY SHOWCASE CLASS</b> demonstrating every shader type, built-in shader,
 * target category, filter mode, composition pattern, and imperative helper in
 * {@code com.goo.goo_lib.client.shader}.
 * <p>
 * To test all declarative showcase registrations in-game, uncomment
 * {@code ShaderShowcase.registerAll();} inside {@link com.goo.goo_lib.client.GooLibClient}.
 */
@OnlyIn(Dist.CLIENT)
public final class ShaderShowcase {
//
//    /**
//     * Independent keyed {@link BlurShader} instance with a heavy 24px radius,
//     * coexisting alongside the default 15px {@link Shaders#BLUR} singleton.
//     */
//    public static final BlurShader HEAVY_BLUR = BlurShader.create(GooLib.loc("showcase_heavy_blur"), 24.0F);
//
//    private ShaderShowcase() {}
//
//    /**
//     * Registers all declarative showcase examples across blocks, block entities, entities,
//     * items, particles, screens, and widgets.
//     */
//    public static void registerAll() {
//        ShaderManager.registerPost(HEAVY_BLUR);
//
//        registerBlockShowcases();
//        registerBlockEntityShowcases();
//        registerEntityShowcases();
//        registerItemShowcases();
//        registerParticleShowcases();
//        registerGuiShowcases();
//    }
//
//    // ── 1. Blocks (Core Shaders, Post Shaders, Direction/Texture Filters) ──
//
//    private static void registerBlockShowcases() {
//        // Core-only: Fire shader on the top face of Magma Blocks
//        ShaderTargetRegistry.registerBlock(
//                Blocks.MAGMA_BLOCK,
//                Shaders.fire(1.2F, 0.15F)
//        );
//
//        // Core-only: Molten shader on Crying Obsidian
//        ShaderTargetRegistry.registerBlock(
//                Blocks.CRYING_OBSIDIAN,
//                Shaders.molten(1.0F, 0.8F).worldSpace().scale(2.0F)
//        );
//
//        // Core-only: Screen-space Galaxy shader on End Portal Frames
//        ShaderTargetRegistry.registerBlock(
//                Blocks.END_PORTAL_FRAME,
//                Shaders.galaxy(1.0F, 1.0F)
//        );
//
//        // Post-only: Bloom on Torches and Lava
//        ShaderTargetRegistry.registerBlock(Blocks.TORCH, Shaders.bloom(0.2F));
//        ShaderTargetRegistry.registerBlock(Blocks.LAVA, Shaders.bloom(0.35F, 1.5F));
//
//        // Post-only: Blur on Packed Ice
//        ShaderTargetRegistry.registerBlock(Blocks.PACKED_ICE, Shaders.blur(8.0F));
//    }
//
//    // ── 2. BlockEntities (ModelPart & Texture Filtering) ───────────────────
//
//    private static void registerBlockEntityShowcases() {
//        // Post-only Bloom filtered to only the "lid" ModelPart of Chests
//        ShaderTargetRegistry.registerBlockEntity(
//                BlockEntityType.CHEST,
//                Shaders.bloom(0.75F).filterModelPart("lid")
//        );
//
//        // Core-only Galaxy overlay on Beacons
//        ShaderTargetRegistry.registerBlockEntity(
//                BlockEntityType.BEACON,
//                Shaders.galaxy(0.85F, 1.2F).overlay().alpha(1F)
//        );
//    }
//
//    // ── 3. Entities (Multi-Effect Stacking, ModelPart, Texture, Chaining) ──
//
//    private static void registerEntityShowcases() {
//        // Texture-filtered Bloom on Spider & Enderman eyes
//        ShaderTargetRegistry.registerEntity(
//                EntityType.SPIDER,
//                Shaders.bloom(1.0F).filterTexture(ResourceLocation.withDefaultNamespace("textures/entity/spider_eyes.png"))
//        );
//        ShaderTargetRegistry.registerEntity(
//                EntityType.ENDERMAN,
//                Shaders.bloom(0.5F).filterTexture(ResourceLocation.withDefaultNamespace("textures/entity/enderman/enderman_eyes.png"))
//        );
//
//        // Core -> Post chaining with .overlay(): keeps the Blaze visible underneath additive fire + bloom
//        ShaderTargetRegistry.registerEntity(
//                EntityType.BLAZE,
//                Shaders.fire(1.0F, 1.6F).overlay().chain(Shaders.BLOOM).intensity(0.75F)
//        );
//
//        // Post-only Pixelate on Creepers
//        ShaderTargetRegistry.registerEntity(
//                EntityType.CREEPER,
//                Shaders.pixelate(8.0F)
//        );
//
//        // Post-only Blur (using the keyed HEAVY_BLUR instance) on Slimes
//        ShaderTargetRegistry.registerEntity(
//                EntityType.SLIME,
//                HEAVY_BLUR.effect()
//        );
//        ShaderTargetRegistry.registerEntity(
//                EntityType.HORSE,
//                HEAVY_BLUR.effect()
//        );
//
//        // Multi-effect single-pass fan-out on Zombies:
//        // 1) Green outline across the entire entity
//        // 2) Additive bloom restricted strictly to the "head" ModelPart
//        ShaderTargetRegistry.registerEntity(
//                EntityType.ZOMBIE,
//                Shaders.outline(0.2F, 1.0F, 0.3F, 0.9F)
//        );
//        ShaderTargetRegistry.registerEntity(
//                EntityType.ZOMBIE,
//                Shaders.bloom(0.85F).filterModelPart("head")
//        );
//    }
//
//    // ── 4. Items (Core, Text-Core, Post, & Core -> Post Chaining) ──────────
//
//    private static void registerItemShowcases() {
//        // Core-only: Inflated gold outline on Nether Stars
//        ShaderTargetRegistry.registerItem(
//                Items.NETHER_STAR,
//                Shaders.outline(1.0F, 0.85F, 0.2F, 1.0F)
//        );
//
//        // Core -> Post chaining (REPLACE mode): Galaxy core shader replaces item surface and feeds into Pixelate
//        ShaderTargetRegistry.registerItem(
//                Items.ENDER_EYE,
////                Shaders.galaxy(1.0F, 0.9F)
////                        .chain(Shaders.PIXELATE).param(PixelateShader.PIXEL_SIZE, 6.0F)
//                Shaders.pixelate(6)
//        );
//
//        // Core -> Post chaining (OVERLAY mode): Fire core shader + Bloom layered over the original Blaze Rod
//        ShaderTargetRegistry.registerItem(
//                Items.BLAZE_ROD,
//                Shaders.fire(1.1F, 1.4F).overlay().chain(Shaders.BLOOM).intensity(1F)
//        );
//
//        // Procedural text/stylized core shaders applied to items
//        ShaderTargetRegistry.registerItem(Items.SLIME_BALL, Shaders.acid().uvSpace());
//        ShaderTargetRegistry.registerItem(Items.FIRE_CHARGE, Shaders.flame().uvSpace());
//        ShaderTargetRegistry.registerItem(Items.REDSTONE, Shaders.glitch(1.0F, 1.5F).uvSpace());
//        ShaderTargetRegistry.registerItem(Items.ECHO_SHARD, Shaders.abyssal().overlay().uvSpace());
//        ShaderTargetRegistry.registerItem(Items.HEART_OF_THE_SEA, Shaders.smoothWave().uvSpace());
//    }
//
//    // ── 5. Particles (Deferred Safe Recording) ─────────────────────────────
//
//    private static void registerParticleShowcases() {
//        // Bloom on vanilla Flame particles
//        ShaderTargetRegistry.registerParticleType(ParticleTypes.FLAME, Shaders.bloom(0.85F));
//
//        // Molten shader on Soul Fire Flame particles by sprite ID
//        ShaderTargetRegistry.registerParticleSprite(
//                ResourceLocation.withDefaultNamespace("soul_fire_flame"),
//                Shaders.molten(1.0F, 1.2F).chain(Shaders.BLOOM).intensity(0.6F)
//        );
//    }
//
//    // ── 6. GUI Screens & Widgets ───────────────────────────────────────────
//
//    private static void registerGuiShowcases() {
//        // Bloom hovered or focused Buttons in any Screen
//        ShaderTargetRegistry.registerWidget(
//                Button.class,
//                button -> button.isHoveredOrFocused() ? Shaders.bloom(0.45F) : null
//        );
//
//        // Subtle blur on InventoryScreen background/contents
//        ShaderTargetRegistry.registerScreen(
//                InventoryScreen.class,
//                Shaders.blur(4.0F)
//        );
//    }
//
//    // ── 7. Screen-Space Shaders (Motion Blur & Impact Frame) ───────────────
//
//    /**
//     * Toggles the screen-space {@link Shaders#MOTION_BLUR} post effect.
//     *
//     * @param enabled {@code true} to enable camera motion blur
//     */
//    public static void toggleMotionBlur(boolean enabled) {
//        MotionBlurUtil.setEnabled(enabled);
//    }
//
//    /**
//     * Triggers a screen-space {@link Shaders#IMPACT_FRAME} centered on {@code worldOrigin}.
//     *
//     * @param worldOrigin optional world-space focal point, or {@code null} for screen center
//     */
//    public static void triggerImpactFrame(@Nullable Vec3 worldOrigin) {
//        ImpactFrameUtil.trigger(
//                ImpactFrameInstance.builder()
//                        .style(ImpactFrameStyle.CLASSIC_CLASH)
//                        .durationTicks(8)
//                        .sourcePos(worldOrigin)
//                        .freezeTicks(3)
//                        .build()
//        );
//    }
//
//    // ── 8. Imperative World, GUI & Text Helpers ────────────────────────────
//
//    /**
//     * Draws a textured world-space quad with a Core → Post shader effect.
//     *
//     * @param poseStack active pose stack
//     * @param texture   texture resource location
//     */
//    public static void renderShowcaseWorldQuad(PoseStack poseStack, ResourceLocation texture) {
//        ShaderEffect effect = Shaders.fire(1.0F, 1.2F).chain(Shaders.BLOOM).intensity(0.8F);
//        ShaderRenderers.drawQuad(
//                poseStack, effect, texture,
//                1.5F, 1.5F, 0.0F, 0.0F, 1.0F, 1.0F,
//                LightTexture.FULL_BRIGHT, 0xFFFFFFFF
//        );
//    }
//
//    /**
//     * Renders an arbitrary GUI block/lambda inside a scoped {@link Shaders#BLOOM} or {@link Shaders#BLUR} pass.
//     *
//     * @param guiGraphics active GUI graphics
//     * @param x           left X
//     * @param y           top Y
//     * @param content     callback rendering GUI elements
//     */
//    public static void renderShowcaseGuiRegion(GuiGraphics guiGraphics, int x, int y, Runnable content) {
//        ShaderRenderers.renderGuiWithEffect(guiGraphics, Shaders.bloom(0.75F), () -> {
//            ShaderRenderers.fillGuiQuad(guiGraphics, Shaders.galaxy(1.0F, 1.0F), x, y, x + 64, y + 64, 0.0F, 0xFFFFFFFF);
//            content.run();
//        });
//    }
//
//    /**
//     * Demonstrates rendering bloomed text in either {@link RenderSpace#WORLD} (with depth)
//     * or {@link RenderSpace#GUI} (no depth) using {@link ShaderRenderers#getTextBloomRenderType}.
//     *
//     * @param font         Minecraft font renderer
//     * @param text         text component to draw
//     * @param poseStack    active pose stack
//     * @param bufferSource buffer source
//     */
//    public static void renderShowcaseText(Font font, Component text, PoseStack poseStack, MultiBufferSource bufferSource) {
//        RenderType baseType = RenderType.textSeeThrough(ResourceLocation.withDefaultNamespace("textures/font/ascii.png"));
//        RenderType spaceAwareBloom = ShaderRenderers.getTextBloomRenderType(baseType, RenderContext.currentSpace());
//        font.drawInBatch(
//                text, 0.0F, 0.0F, 0xFFFFFFFF, false,
//                poseStack.last().pose(), bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT
//        );
//        // spaceAwareBloom can be passed directly to GlyphVertexConsumer / custom glyph renderers
//        assert spaceAwareBloom != null;
//    }
//
//    // ── 9. Extensibility Example (Custom CoreShader & PostShader) ──────────
//
//    /**
//     * Example custom {@link PostShader} showing how external mods can define self-contained
//     * post-processing pipelines and register them via {@link RegisterGLShadersEvent}.
//     */
//    public static class ShowcaseCustomBlurPostShader extends PostShader {
//        public ShowcaseCustomBlurPostShader(ResourceLocation id) {
//            super(id, GooLib.loc("shaders/post/blur.json"), "final");
//        }
//
//        @Override
//        public Set<RenderSpace> supportedSpaces() {
//            return EnumSet.of(RenderSpace.WORLD, RenderSpace.GUI);
//        }
//
//        @Override
//        public BlitMode blitMode(RenderSpace space) {
//            return BlitMode.TRANSLUCENT;
//        }
//    }
//
//    /**
//     * Example {@link RegisterGLShadersEvent} handler showing custom {@link CoreShader}
//     * and {@link PostShader} registration.
//     *
//     * @param event the NeoForge bus event
//     */
//    public static void onRegisterCustomShaders(RegisterGLShadersEvent event) {
//        CoreShader customCore = new CoreShader(GooLib.loc("rendertype_passthrough"), DefaultVertexFormat.POSITION_TEX_COLOR);
//        PostShader customPost = new ShowcaseCustomBlurPostShader(GooLib.loc("showcase_custom_blur"));
//
//        event.registerCore(customCore);
//        event.registerPost(customPost);
//    }
}
