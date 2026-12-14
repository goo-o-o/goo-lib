package com.goo.goo_lib.client.shader.api;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Composable filter for selectively applying a {@link ShaderEffect} to specific textures,
 * atlas sprites, block/model quad directions, tint indices, UV regions, or {@link ModelPart}s.
 */
@OnlyIn(Dist.CLIENT)
@FunctionalInterface
public interface ShaderFilter extends Predicate<ShaderFilter.QuadContext> {

    /** Filter that matches every quad unconditionally. */
    ShaderFilter ALL = ctx -> true;

    /**
     * Context for a single quad being evaluated by a {@link ShaderFilter}.
     *
     * @param renderType     original {@link RenderType} of the geometry, if known
     * @param boundTexture   directly bound texture location (e.g. entity or GUI texture), if any
     * @param bakedQuad      source {@link BakedQuad} when rendering baked block/item models, if any
     * @param explicitSprite explicit {@link TextureAtlasSprite} (e.g. for particles), if any
     * @param minU           minimum U coordinate of the quad
     * @param maxU           maximum U coordinate of the quad
     * @param minV           minimum V coordinate of the quad
     * @param maxV           maximum V coordinate of the quad
     * @param normalDirection approximate or baked facing {@link Direction} of the quad
     * @param modelPart      active {@link ModelPart} on the render stack, if any
     * @param modelPartName  child name of {@code modelPart} in its parent model, if known
     * @param modelPartPath  full hierarchical path of active {@link ModelPart} names from root to leaf
     */
    record QuadContext(
            @Nullable RenderType renderType,
            @Nullable ResourceLocation boundTexture,
            @Nullable BakedQuad bakedQuad,
            @Nullable TextureAtlasSprite explicitSprite,
            float minU,
            float maxU,
            float minV,
            float maxV,
            @Nullable Direction normalDirection,
            @Nullable ModelPart modelPart,
            @Nullable String modelPartName,
            List<String> modelPartPath
    ) {
        /**
         * Resolves the most accurate {@link Direction} for this quad, preferring {@link BakedQuad#getDirection()}.
         *
         * @return the resolved facing direction, or {@code null} if unavailable
         */
        @Nullable
        public Direction resolveDirection() {
            if (bakedQuad != null && bakedQuad.getDirection() != null) {
                return bakedQuad.getDirection();
            }
            return normalDirection;
        }
    }

    /**
     * Returns the match-all filter.
     *
     * @return {@link #ALL}
     */
    static ShaderFilter all() {
        return ALL;
    }

    /**
     * Matches either a directly bound texture (e.g. entity/GUI texture) OR an atlas sprite
     * (e.g. a specific block, item, or particle texture on an atlas).
     *
     * @param locations texture or sprite locations (both full paths and short sprite IDs are accepted)
     * @return a texture/sprite-matching filter
     */
    static ShaderFilter byTexture(ResourceLocation... locations) {
        Set<ResourceLocation> normalized = new HashSet<>();
        for (ResourceLocation loc : locations) {
            if (loc != null) {
                normalized.add(loc);
                normalized.add(normalizeSpriteId(loc));
                normalized.add(toFullTexturePath(loc));
            }
        }
        return ctx -> {
            if (ctx.boundTexture() != null && matchesNormalized(ctx.boundTexture(), normalized)) {
                return true;
            }
            return matchesSpriteInContext(ctx, normalized);
        };
    }

    /**
     * Matches textures or atlas sprites satisfying the given predicate.
     *
     * @param texturePredicate predicate tested against bound textures and sprite names
     * @return a predicate-backed texture filter
     */
    static ShaderFilter byTexture(Predicate<ResourceLocation> texturePredicate) {
        return ctx -> {
            if (ctx.boundTexture() != null && texturePredicate.test(ctx.boundTexture())) {
                return true;
            }
            if (ctx.explicitSprite() != null && texturePredicate.test(ctx.explicitSprite().contents().name())) {
                return true;
            }
            if (ctx.bakedQuad() != null && ctx.bakedQuad().getSprite() != null) {
                ResourceLocation spriteName = ctx.bakedQuad().getSprite().contents().name();
                return texturePredicate.test(spriteName) || texturePredicate.test(toFullTexturePath(spriteName));
            }
            return false;
        };
    }

    /**
     * Alias for {@link #byTexture(ResourceLocation...)} for atlas sprite IDs.
     *
     * @param sprites sprite resource locations
     * @return a sprite-matching filter
     */
    static ShaderFilter bySprite(ResourceLocation... sprites) {
        return byTexture(sprites);
    }

    /**
     * Matches quads facing any of the specified {@link Direction}s.
     *
     * @param directions allowed quad facing directions
     * @return a direction-matching filter
     */
    static ShaderFilter byDirection(Direction... directions) {
        Set<Direction> dirSet = EnumSet.noneOf(Direction.class);
        dirSet.addAll(Arrays.asList(directions));
        return ctx -> {
            Direction dir = ctx.resolveDirection();
            return dir != null && dirSet.contains(dir);
        };
    }

    /**
     * Matches {@link BakedQuad}s with the specified tint index.
     *
     * @param tintIndex the required tint index
     * @return a tint-index filter
     */
    static ShaderFilter byTintIndex(int tintIndex) {
        return ctx -> ctx.bakedQuad() != null && ctx.bakedQuad().getTintIndex() == tintIndex;
    }

    /**
     * Matches quads whose UV center lies within the specified UV bounding box.
     *
     * @param u0 first U bound
     * @param v0 first V bound
     * @param u1 second U bound
     * @param v1 second V bound
     * @return a UV-region filter
     */
    static ShaderFilter byUvBounds(float u0, float v0, float u1, float v1) {
        float minU = Math.min(u0, u1);
        float maxU = Math.max(u0, u1);
        float minV = Math.min(v0, v1);
        float maxV = Math.max(v0, v1);
        return ctx -> {
            float centerU = (ctx.minU() + ctx.maxU()) * 0.5F;
            float centerV = (ctx.minV() + ctx.maxV()) * 0.5F;
            return centerU >= minU && centerU <= maxU && centerV >= minV && centerV <= maxV;
        };
    }

    /**
     * Matches quads rendered while any {@link ModelPart} whose name is in {@code names}
     * is active (either directly or as an ancestor in the current {@link ModelPart} hierarchy).
     *
     * @param names model part names (e.g. {@code "head"}, {@code "lid"}, {@code "right_arm"})
     * @return a model-part name filter
     */
    static ShaderFilter byModelPart(String... names) {
        Set<String> nameSet = Set.of(names);
        return ctx -> {
            if (ctx.modelPartName() != null && nameSet.contains(ctx.modelPartName())) {
                return true;
            }
            for (String segment : ctx.modelPartPath()) {
                if (nameSet.contains(segment)) {
                    return true;
                }
            }
            return false;
        };
    }

    /**
     * Matches quads rendered while the joined {@link ModelPart} hierarchy path
     * (e.g. {@code "body/right_arm"}) matches or ends with any of {@code paths}.
     *
     * @param paths slash-separated model part paths
     * @return a model-part path filter
     */
    static ShaderFilter byModelPartPath(String... paths) {
        Set<String> pathSet = Set.of(paths);
        return ctx -> {
            if (ctx.modelPartPath().isEmpty()) {
                return false;
            }
            String joined = String.join("/", ctx.modelPartPath());
            if (pathSet.contains(joined)) {
                return true;
            }
            for (String target : pathSet) {
                if (joined.endsWith("/" + target)) {
                    return true;
                }
            }
            return false;
        };
    }

    /**
     * Matches quads rendered while an active {@link ModelPart} satisfies {@code predicate}.
     *
     * @param predicate predicate tested against the current {@link ModelPart}
     * @return a predicate-backed model-part filter
     */
    static ShaderFilter byModelPart(Predicate<ModelPart> predicate) {
        return ctx -> ctx.modelPart() != null && predicate.test(ctx.modelPart());
    }

    /**
     * Returns a composite filter that passes only when both {@code this} and {@code other} pass.
     *
     * @param other the second filter
     * @return logical-AND composite filter
     */
    default ShaderFilter andFilter(ShaderFilter other) {
        return ctx -> this.test(ctx) && other.test(ctx);
    }

    /**
     * Returns a composite filter that passes when either {@code this} or {@code other} passes.
     *
     * @param other the second filter
     * @return logical-OR composite filter
     */
    default ShaderFilter orFilter(ShaderFilter other) {
        return ctx -> this.test(ctx) || other.test(ctx);
    }

    /**
     * Returns the logical negation of this filter.
     *
     * @return negated filter
     */
    default ShaderFilter negateFilter() {
        return ctx -> !this.test(ctx);
    }

    private static boolean matchesNormalized(ResourceLocation candidate, Set<ResourceLocation> targetSet) {
        if (targetSet.contains(candidate)) return true;
        return targetSet.contains(normalizeSpriteId(candidate));
    }

    private static boolean matchesSpriteInContext(QuadContext ctx, Set<ResourceLocation> targetSet) {
        if (ctx.explicitSprite() != null && matchesNormalized(ctx.explicitSprite().contents().name(), targetSet)) {
            return true;
        }
        if (ctx.bakedQuad() != null && ctx.bakedQuad().getSprite() != null
                && matchesNormalized(ctx.bakedQuad().getSprite().contents().name(), targetSet)) {
            return true;
        }

        ResourceLocation atlasLoc = ctx.boundTexture() != null ? ctx.boundTexture() : InventoryMenu.BLOCK_ATLAS;
        TextureAtlas atlas = resolveAtlas(atlasLoc);
        if (atlas == null && !InventoryMenu.BLOCK_ATLAS.equals(atlasLoc)) {
            atlas = resolveAtlas(InventoryMenu.BLOCK_ATLAS);
        }
        if (atlas != null) {
            float centerU = (ctx.minU() + ctx.maxU()) * 0.5F;
            float centerV = (ctx.minV() + ctx.maxV()) * 0.5F;
            float eps = 1.0E-5F;
            for (ResourceLocation loc : targetSet) {
                TextureAtlasSprite sprite = atlas.getSprite(loc);
                if (sprite != null && !MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name())) {
                    if (centerU >= sprite.getU0() - eps && centerU <= sprite.getU1() + eps
                            && centerV >= sprite.getV0() - eps && centerV <= sprite.getV1() + eps) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Nullable
    private static TextureAtlas resolveAtlas(ResourceLocation atlasLocation) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null) return null;
        AbstractTexture tex = mc.getTextureManager().getTexture(atlasLocation, null);
        return tex instanceof TextureAtlas atlas ? atlas : null;
    }

    /**
     * Normalizes a full texture path (e.g. {@code minecraft:textures/block/stone.png})
     * into a short atlas sprite ID (e.g. {@code minecraft:block/stone}).
     *
     * @param loc the input resource location
     * @return the normalized sprite ID
     */
    static ResourceLocation normalizeSpriteId(ResourceLocation loc) {
        String path = loc.getPath();
        if (path.startsWith("textures/")) {
            path = path.substring("textures/".length());
        }
        if (path.endsWith(".png")) {
            path = path.substring(0, path.length() - 4);
        }
        return ResourceLocation.fromNamespaceAndPath(loc.getNamespace(), path);
    }

    /**
     * Converts a short atlas sprite ID (e.g. {@code minecraft:block/stone})
     * into a full texture path (e.g. {@code minecraft:textures/block/stone.png}).
     *
     * @param loc the input resource location
     * @return the full texture path
     */
    static ResourceLocation toFullTexturePath(ResourceLocation loc) {
        String path = loc.getPath();
        if (!path.startsWith("textures/")) {
            path = "textures/" + path;
        }
        if (!path.endsWith(".png")) {
            path = path + ".png";
        }
        return ResourceLocation.fromNamespaceAndPath(loc.getNamespace(), path);
    }
}
