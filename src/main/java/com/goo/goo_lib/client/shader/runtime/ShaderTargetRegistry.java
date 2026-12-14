package com.goo.goo_lib.client.shader.runtime;

import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.api.ShaderFilter;
import com.goo.goo_lib.mixin.TextureSheetParticleAccessor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Declarative registry binding {@link ShaderEffect}s to Blocks, BlockEntities, Entities,
 * Items, Particles, GUI Screens, and GUI Widgets.
 */
@OnlyIn(Dist.CLIENT)
public final class ShaderTargetRegistry {

    /**
     * Predicate-gated dynamic {@link ShaderEffect} provider for conditional target rules.
     *
     * @param predicate condition tested against the target instance
     * @param provider  factory returning a {@link ShaderEffect} (or {@code null} to skip) when {@code predicate} passes
     * @param <T>       target type
     */
    public record ConditionalRule<T>(Predicate<T> predicate, Function<T, @Nullable ShaderEffect> provider) {}

    private static final Map<Block, List<ShaderEffect>> BLOCK_EFFECTS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final List<ConditionalRule<BlockState>> BLOCK_RULES = new CopyOnWriteArrayList<>();

    private static final Map<BlockEntityType<?>, List<ShaderEffect>> BLOCK_ENTITY_EFFECTS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final List<ConditionalRule<BlockEntity>> BLOCK_ENTITY_RULES = new CopyOnWriteArrayList<>();

    private static final Map<EntityType<?>, List<ShaderEffect>> ENTITY_TYPE_EFFECTS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final List<ConditionalRule<Entity>> ENTITY_RULES = new CopyOnWriteArrayList<>();

    private static final Map<Item, List<ShaderEffect>> ITEM_EFFECTS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final List<ConditionalRule<ItemStack>> ITEM_RULES = new CopyOnWriteArrayList<>();

    private static final List<ConditionalRule<Particle>> PARTICLE_RULES = new CopyOnWriteArrayList<>();
    private static final Map<ResourceLocation, List<ShaderEffect>> PARTICLE_SPRITE_EFFECTS = new ConcurrentHashMap<>();

    private static final List<ConditionalRule<Screen>> SCREEN_RULES = new CopyOnWriteArrayList<>();
    private static final List<ConditionalRule<AbstractWidget>> WIDGET_RULES = new CopyOnWriteArrayList<>();

    private ShaderTargetRegistry() {}

    // ── Blocks ─────────────────────────────────────────────────────────────

    /** Returns {@code true} if any block shader rules are registered. */
    public static boolean hasAnyBlockRegistrations() {
        return !BLOCK_EFFECTS.isEmpty() || !BLOCK_RULES.isEmpty();
    }

    /** Registers a {@link ShaderEffect} for all states of {@code block}. */
    public static void registerBlock(Block block, ShaderEffect effect) {
        BLOCK_EFFECTS.computeIfAbsent(block, k -> new CopyOnWriteArrayList<>()).add(effect);
        WorldBlockShaderCache.invalidateAll();
    }

    /** Registers a {@link ShaderEffect} for a {@link Holder} of {@link Block}. */
    public static void registerBlock(Holder<Block> blockHolder, ShaderEffect effect) {
        BLOCK_RULES.add(new ConditionalRule<>(state -> blockHolder.isBound() && state.is(blockHolder.value()), state -> effect));
        WorldBlockShaderCache.invalidateAll();
    }

    /** Registers a {@link ShaderEffect} for any {@link BlockState} matching {@code predicate}. */
    public static void registerBlock(Predicate<BlockState> predicate, ShaderEffect effect) {
        BLOCK_RULES.add(new ConditionalRule<>(predicate, state -> effect));
        WorldBlockShaderCache.invalidateAll();
    }

    /** Registers a dynamic {@link ShaderEffect} provider for {@link BlockState}s matching {@code predicate}. */
    public static void registerBlock(Predicate<BlockState> predicate, Function<BlockState, @Nullable ShaderEffect> effectProvider) {
        BLOCK_RULES.add(new ConditionalRule<>(predicate, effectProvider));
        WorldBlockShaderCache.invalidateAll();
    }

    /** Returns {@code true} if {@code state} matches at least one block shader rule. */
    public static boolean hasBlockEffects(BlockState state) {
        if (state.isAir()) return false;
        List<ShaderEffect> direct = BLOCK_EFFECTS.get(state.getBlock());
        if (direct != null && !direct.isEmpty()) return true;
        for (ConditionalRule<BlockState> rule : BLOCK_RULES) {
            if (rule.predicate().test(state)) return true;
        }
        return false;
    }

    /** Resolves all {@link ShaderEffect}s applicable to {@code state}. */
    public static List<ShaderEffect> getBlockEffects(BlockState state) {
        return state.isAir() ? List.of() : resolveEffects(state, BLOCK_EFFECTS.get(state.getBlock()), BLOCK_RULES);
    }

    // ── BlockEntities ──────────────────────────────────────────────────────

    /** Returns {@code true} if any {@link BlockEntity} shader rules are registered. */
    public static boolean hasAnyBlockEntityRegistrations() {
        return !BLOCK_ENTITY_EFFECTS.isEmpty() || !BLOCK_ENTITY_RULES.isEmpty();
    }

    /** Registers a {@link ShaderEffect} for all instances of {@code type}. */
    public static void registerBlockEntity(BlockEntityType<?> type, ShaderEffect effect) {
        BLOCK_ENTITY_EFFECTS.computeIfAbsent(type, k -> new CopyOnWriteArrayList<>()).add(effect);
    }

    /** Registers a {@link ShaderEffect} for all {@link BlockEntity} instances of {@code beClass}. */
    public static <T extends BlockEntity> void registerBlockEntity(Class<T> beClass, ShaderEffect effect) {
        BLOCK_ENTITY_RULES.add(new ConditionalRule<>(beClass::isInstance, be -> effect));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for {@link BlockEntity} instances of {@code beClass}. */
    public static <T extends BlockEntity> void registerBlockEntity(Class<T> beClass, Function<T, @Nullable ShaderEffect> provider) {
        BLOCK_ENTITY_RULES.add(new ConditionalRule<>(beClass::isInstance, be -> provider.apply(beClass.cast(be))));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for {@link BlockEntity} instances matching {@code predicate}. */
    public static void registerBlockEntity(Predicate<BlockEntity> predicate, Function<BlockEntity, @Nullable ShaderEffect> provider) {
        BLOCK_ENTITY_RULES.add(new ConditionalRule<>(predicate, provider));
    }

    /** Resolves all {@link ShaderEffect}s applicable to {@code be}. */
    public static List<ShaderEffect> getBlockEntityEffects(BlockEntity be) {
        return resolveEffects(be, BLOCK_ENTITY_EFFECTS.get(be.getType()), BLOCK_ENTITY_RULES);
    }

    // ── Entities ───────────────────────────────────────────────────────────

    /** Returns {@code true} if any entity shader rules are registered. */
    public static boolean hasAnyEntityRegistrations() {
        return !ENTITY_TYPE_EFFECTS.isEmpty() || !ENTITY_RULES.isEmpty();
    }

    /** Registers a {@link ShaderEffect} for all entities of {@code entityType}. */
    public static void registerEntity(EntityType<?> entityType, ShaderEffect effect) {
        ENTITY_TYPE_EFFECTS.computeIfAbsent(entityType, k -> new CopyOnWriteArrayList<>()).add(effect);
    }

    /** Registers a {@link ShaderEffect} for a {@link Holder} of {@link EntityType}. */
    public static void registerEntity(Holder<EntityType<?>> entityTypeHolder, ShaderEffect effect) {
        ENTITY_RULES.add(new ConditionalRule<>(entity -> entityTypeHolder.isBound() && entity.getType() == entityTypeHolder.value(), entity -> effect));
    }

    /** Registers a {@link ShaderEffect} for all entities assignable to {@code entityClass}. */
    public static <T extends Entity> void registerEntity(Class<T> entityClass, ShaderEffect effect) {
        ENTITY_RULES.add(new ConditionalRule<>(entityClass::isInstance, entity -> effect));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for entities assignable to {@code entityClass}. */
    public static <T extends Entity> void registerEntity(Class<T> entityClass, Function<T, @Nullable ShaderEffect> effectProvider) {
        ENTITY_RULES.add(new ConditionalRule<>(entityClass::isInstance, entity -> effectProvider.apply(entityClass.cast(entity))));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for entities matching {@code predicate}. */
    public static void registerEntity(Predicate<Entity> predicate, Function<Entity, @Nullable ShaderEffect> effectProvider) {
        ENTITY_RULES.add(new ConditionalRule<>(predicate, effectProvider));
    }

    /** Resolves all {@link ShaderEffect}s applicable to {@code entity}. */
    public static List<ShaderEffect> getEntityEffects(Entity entity) {
        return resolveEffects(entity, ENTITY_TYPE_EFFECTS.get(entity.getType()), ENTITY_RULES);
    }

    // ── Items ──────────────────────────────────────────────────────────────

    /** Returns {@code true} if any item shader rules are registered. */
    public static boolean hasAnyItemRegistrations() {
        return !ITEM_EFFECTS.isEmpty() || !ITEM_RULES.isEmpty();
    }

    /** Registers a {@link ShaderEffect} for {@code item} (in both GUI and world). */
    public static void registerItem(ItemLike item, ShaderEffect effect) {
        ITEM_EFFECTS.computeIfAbsent(item.asItem(), k -> new CopyOnWriteArrayList<>()).add(effect);
    }

    /** Registers a {@link ShaderEffect} for any {@link ItemStack} matching {@code predicate}. */
    public static void registerItem(Predicate<ItemStack> predicate, ShaderEffect effect) {
        ITEM_RULES.add(new ConditionalRule<>(predicate, stack -> effect));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for {@link ItemStack}s matching {@code predicate}. */
    public static void registerItem(Predicate<ItemStack> predicate, Function<ItemStack, @Nullable ShaderEffect> effectProvider) {
        ITEM_RULES.add(new ConditionalRule<>(predicate, effectProvider));
    }

    /** Resolves all {@link ShaderEffect}s applicable to {@code stack}. */
    public static List<ShaderEffect> getItemEffects(ItemStack stack) {
        return stack.isEmpty() ? List.of() : resolveEffects(stack, ITEM_EFFECTS.get(stack.getItem()), ITEM_RULES);
    }

    // ── Particles ──────────────────────────────────────────────────────────

    /** Returns {@code true} if any particle shader rules are registered. */
    public static boolean hasAnyParticleRegistrations() {
        return !PARTICLE_RULES.isEmpty() || !PARTICLE_SPRITE_EFFECTS.isEmpty();
    }

    /** Registers a {@link ShaderEffect} for all particles assignable to {@code particleClass}. */
    public static <T extends Particle> void registerParticle(Class<T> particleClass, ShaderEffect effect) {
        PARTICLE_RULES.add(new ConditionalRule<>(particleClass::isInstance, p -> effect));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for particles assignable to {@code particleClass}. */
    public static <T extends Particle> void registerParticle(Class<T> particleClass, Function<T, @Nullable ShaderEffect> effectProvider) {
        PARTICLE_RULES.add(new ConditionalRule<>(particleClass::isInstance, p -> effectProvider.apply(particleClass.cast(p))));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for particles matching {@code predicate}. */
    public static void registerParticle(Predicate<Particle> predicate, Function<Particle, @Nullable ShaderEffect> effectProvider) {
        PARTICLE_RULES.add(new ConditionalRule<>(predicate, effectProvider));
    }

    /** Registers a {@link ShaderEffect} for {@link TextureSheetParticle}s using {@code spriteLocation}. */
    public static void registerParticleSprite(ResourceLocation spriteLocation, ShaderEffect effect) {
        PARTICLE_SPRITE_EFFECTS.computeIfAbsent(ShaderFilter.normalizeSpriteId(spriteLocation), k -> new CopyOnWriteArrayList<>()).add(effect);
    }

    /** Registers a {@link ShaderEffect} for a {@link ParticleType} by its registry sprite ID. */
    public static void registerParticleType(ParticleType<?> particleType, ShaderEffect effect) {
        ResourceLocation key = BuiltInRegistries.PARTICLE_TYPE.getKey(particleType);
        if (key != null) {
            registerParticleSprite(key, effect);
        }
    }

    /** Resolves all {@link ShaderEffect}s applicable to {@code particle}. */
    public static List<ShaderEffect> getParticleEffects(Particle particle) {
        List<ShaderEffect> direct = null;
        if (!PARTICLE_SPRITE_EFFECTS.isEmpty() && particle instanceof TextureSheetParticle sheetParticle) {
            TextureAtlasSprite sprite = ((TextureSheetParticleAccessor) sheetParticle).getSprite();
            if (sprite != null) {
                direct = PARTICLE_SPRITE_EFFECTS.get(ShaderFilter.normalizeSpriteId(sprite.contents().name()));
            }
        }
        return resolveEffects(particle, direct, PARTICLE_RULES);
    }

    // ── Screens & Widgets ──────────────────────────────────────────────────

    /** Returns {@code true} if any {@link Screen} shader rules are registered. */
    public static boolean hasAnyScreenRegistrations() {
        return !SCREEN_RULES.isEmpty();
    }

    /** Registers a {@link ShaderEffect} for all {@link Screen} instances assignable to {@code screenClass}. */
    public static <T extends Screen> void registerScreen(Class<T> screenClass, ShaderEffect effect) {
        SCREEN_RULES.add(new ConditionalRule<>(screenClass::isInstance, s -> effect));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for {@link Screen} instances assignable to {@code screenClass}. */
    public static <T extends Screen> void registerScreen(Class<T> screenClass, Function<T, @Nullable ShaderEffect> provider) {
        SCREEN_RULES.add(new ConditionalRule<>(screenClass::isInstance, s -> provider.apply(screenClass.cast(s))));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for {@link Screen}s matching {@code predicate}. */
    public static void registerScreen(Predicate<Screen> predicate, Function<Screen, @Nullable ShaderEffect> provider) {
        SCREEN_RULES.add(new ConditionalRule<>(predicate, provider));
    }

    /** Resolves all {@link ShaderEffect}s applicable to {@code screen}. */
    public static List<ShaderEffect> getScreenEffects(Screen screen) {
        return resolveEffects(screen, null, SCREEN_RULES);
    }

    /** Returns {@code true} if any {@link AbstractWidget} shader rules are registered. */
    public static boolean hasAnyWidgetRegistrations() {
        return !WIDGET_RULES.isEmpty();
    }

    /** Registers a {@link ShaderEffect} for all widgets assignable to {@code widgetClass}. */
    public static <T extends AbstractWidget> void registerWidget(Class<T> widgetClass, ShaderEffect effect) {
        WIDGET_RULES.add(new ConditionalRule<>(widgetClass::isInstance, w -> effect));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for widgets assignable to {@code widgetClass}. */
    public static <T extends AbstractWidget> void registerWidget(Class<T> widgetClass, Function<T, @Nullable ShaderEffect> provider) {
        WIDGET_RULES.add(new ConditionalRule<>(widgetClass::isInstance, w -> provider.apply(widgetClass.cast(w))));
    }

    /** Registers a dynamic {@link ShaderEffect} provider for widgets matching {@code predicate}. */
    public static void registerWidget(Predicate<AbstractWidget> predicate, Function<AbstractWidget, @Nullable ShaderEffect> provider) {
        WIDGET_RULES.add(new ConditionalRule<>(predicate, provider));
    }

    /** Resolves all {@link ShaderEffect}s applicable to {@code widget}. */
    public static List<ShaderEffect> getWidgetEffects(AbstractWidget widget) {
        return resolveEffects(widget, null, WIDGET_RULES);
    }

    // ── Resolution & Cleanup ───────────────────────────────────────────────

    private static <T> List<ShaderEffect> resolveEffects(T target, @Nullable List<ShaderEffect> direct, List<ConditionalRule<T>> rules) {
        if (rules.isEmpty()) return direct != null ? direct : List.of();
        List<ShaderEffect> result = (direct != null && !direct.isEmpty()) ? new ArrayList<>(direct) : null;
        for (ConditionalRule<T> rule : rules) {
            if (rule.predicate().test(target)) {
                ShaderEffect effect = rule.provider().apply(target);
                if (effect != null) {
                    if (result == null) result = new ArrayList<>(2);
                    result.add(effect);
                }
            }
        }
        return result != null ? result : List.of();
    }

    /** Clears all declarative target registrations and cached world block geometry. */
    public static void clearRegistrations() {
        BLOCK_EFFECTS.clear();
        BLOCK_RULES.clear();
        BLOCK_ENTITY_EFFECTS.clear();
        BLOCK_ENTITY_RULES.clear();
        ENTITY_TYPE_EFFECTS.clear();
        ENTITY_RULES.clear();
        ITEM_EFFECTS.clear();
        ITEM_RULES.clear();
        PARTICLE_RULES.clear();
        PARTICLE_SPRITE_EFFECTS.clear();
        SCREEN_RULES.clear();
        WIDGET_RULES.clear();
        WorldBlockShaderCache.clearWorldBlocks();
    }
}
