package com.goo.goo_lib.common.physics.api;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

/**
 * Overridable per-body behavior hooks for redstone triggers, player punching (with knockback),
 * grabbing, and entity pushing.
 * <p>
 * Downstream mods can subclass {@link PhysicsBodyBehavior} and either:
 * <ul>
 *     <li>Pass an instance to {@link PhysicsBodyConfig.Builder#behavior(PhysicsBodyBehavior)} per body, or</li>
 *     <li>Replace the global default via {@link #setDefault(PhysicsBodyBehavior)}.</li>
 * </ul>
 */
public class PhysicsBodyBehavior {
    private static volatile PhysicsBodyBehavior defaultBehavior = new PhysicsBodyBehavior();

    /**
     * Returns the global default {@link PhysicsBodyBehavior} used when no per-body override is specified.
     */
    public static PhysicsBodyBehavior getDefault() {
        return defaultBehavior;
    }

    /**
     * Replaces the global default {@link PhysicsBodyBehavior} for newly created {@link PhysicsBodyConfig}s.
     */
    public static void setDefault(PhysicsBodyBehavior behavior) {
        defaultBehavior = Objects.requireNonNull(behavior);
    }

    /**
     * Returns whether {@code body} can activate a non-weighted pressure plate ({@code plateState}).
     * Default: stone/blackstone plates require {@code mass >= 5.0f}; wooden/other plates accept any dynamic body.
     */
    public boolean canPressPressurePlate(BlockState plateState, PhysicsBody body) {
        if (body.isRemoved() || body.getConfig().motionType() != MotionType.DYNAMIC) {
            return false;
        }
        if (plateState.is(Blocks.STONE_PRESSURE_PLATE) || plateState.is(Blocks.POLISHED_BLACKSTONE_PRESSURE_PLATE)) {
            return body.getConfig().mass() >= 5.0f;
        }
        return plateState.is(BlockTags.PRESSURE_PLATES) || true;
    }

    /**
     * Returns the effective weight (in kg) contributed by {@code body} to a {@code WeightedPressurePlateBlock}.
     * Default: {@code body.getConfig().mass()} for dynamic bodies, {@code 0} otherwise.
     */
    public float getWeightedPlateWeight(BlockState plateState, PhysicsBody body) {
        if (body.isRemoved() || body.getConfig().motionType() != MotionType.DYNAMIC) {
            return 0.0f;
        }
        return body.getConfig().mass();
    }

    /**
     * Returns whether {@code body} can trigger a {@code TripWireBlock} ({@code wireState}).
     * Default: any non-removed dynamic body.
     */
    public boolean canTriggerTripwire(BlockState wireState, PhysicsBody body) {
        return !body.isRemoved() && body.getConfig().motionType() == MotionType.DYNAMIC;
    }

    /**
     * Computes the impulse vector applied when {@code player} punches {@code body} at {@code hitPoint}.
     * Return {@link Vec3#ZERO} to cancel the punch impulse.
     * <p>
     * Default: combines a base punch strength (`7.0`), the player's {@link Attributes#ATTACK_KNOCKBACK},
     * any {@link Enchantments#KNOCKBACK} enchantment on the held item, and a sprint bonus, scaled by
     * {@code Math.min(mass, 40.0f)} so light objects fly and heavy objects budge realistically.
     */
    public Vec3 computePunchImpulse(Player player, PhysicsBody body, Vec3 hitPoint, Vec3 lookDirection) {
        if (body.isRemoved() || body.getConfig().motionType() != MotionType.DYNAMIC) {
            return Vec3.ZERO;
        }
        double dirLen = lookDirection.length();
        if (dirLen < 1e-6) {
            return Vec3.ZERO;
        }
        Vec3 dir = lookDirection.scale(1.0 / dirLen);

        double baseSpeed = 2.0;
        double attrKnockback = player.getAttributeValue(Attributes.ATTACK_KNOCKBACK);
        int enchantKnockback = 0;
        ItemStack held = player.getMainHandItem();
        if (!held.isEmpty()) {
            try {
                var holder = player.level().registryAccess()
                        .lookupOrThrow(Registries.ENCHANTMENT)
                        .getOrThrow(Enchantments.KNOCKBACK);
                enchantKnockback = EnchantmentHelper.getItemEnchantmentLevel(holder, held);
            } catch (Throwable ignored) {
            }
        }
        double sprintBonus = player.isSprinting() ? 3.0 : 0.0;
        double totalSpeed = baseSpeed + (attrKnockback + enchantKnockback) * 4.5 + sprintBonus;

        double effectiveMass = Math.min(body.getConfig().mass(), 40.0f);
        // Slight upward lift so grounded boxes tumble/slide cleanly
        Vec3 impulseDir = new Vec3(dir.x, Math.max(dir.y, 0.15), dir.z).normalize();
        return impulseDir.scale(totalSpeed * effectiveMass);
    }

    /**
     * Called after a punch impulse is applied to {@code body}.
     */
    public void onPunched(Player player, PhysicsBody body, Vec3 hitPoint, Vec3 appliedImpulse) {
    }

    /**
     * Returns whether {@code player} can grab {@code body} with an empty-hand right-click.
     */
    public boolean canBeGrabbed(Player player, PhysicsBody body) {
        return !body.isRemoved() && body.getConfig().motionType() == MotionType.DYNAMIC;
    }

    /**
     * Returns whether walking {@code entity} should apply push impulses to {@code body}.
     */
    public boolean canBePushedByEntity(Entity entity, PhysicsBody body) {
        return !body.isRemoved() && body.getConfig().motionType() == MotionType.DYNAMIC;
    }

    /**
     * Multiplier on how hard {@code body} resists being pushed by walking entities (`1.0f` = default,
     * `< 1.0f` = easier to push, `> 1.0f` = harder to push).
     */
    public float getPushResistanceMultiplier(Entity entity, PhysicsBody body) {
        return 1.0f;
    }
}
