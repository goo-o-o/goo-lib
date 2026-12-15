package com.goo.goo_lib.common.command;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.network.clientbound.PhysicsDebugTogglePayload;
import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.PhysicsWorldManager;
import com.goo.goo_lib.common.physics.api.BuoyancyConfig;
import com.goo.goo_lib.common.physics.api.PhysicsBodyConfig;
import com.goo.goo_lib.common.physics.api.PhysicsShape;
import com.goo.goo_lib.common.physics.ragdoll.RagdollProfileRegistry;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.CompoundTagArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

@EventBusSubscriber(modid = GooLib.MOD_ID)
public class PhysicsCommand {

    private static final List<Block> VISUAL_BOX_BLOCKS = List.of(
            Blocks.OAK_PLANKS,
            Blocks.SPRUCE_PLANKS,
            Blocks.STONE_BRICKS,
            Blocks.CHISELED_STONE_BRICKS,
            Blocks.BARREL,
            Blocks.BOOKSHELF,
            Blocks.COPPER_BLOCK,
            Blocks.TNT,
            Blocks.MOSS_BLOCK,
            Blocks.MOSSY_COBBLESTONE,
            Blocks.HAY_BLOCK,
            Blocks.CRAFTING_TABLE,
            Blocks.MELON,
            Blocks.CARVED_PUMPKIN,
            Blocks.TERRACOTTA,
            Blocks.GOLD_BLOCK,
            Blocks.IRON_BLOCK,
            Blocks.BRICKS
    );

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("glib_physics")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("spawn")
                                .then(shapeLiteral("box"))
                                .then(shapeLiteral("sphere"))
                                .then(shapeLiteral("capsule"))
                                .then(shapeLiteral("cylinder"))
                                .then(Commands.literal("stack")
                                        .executes(ctx -> spawnStack(ctx.getSource(), new CompoundTag()))
                                        .then(Commands.argument("params", CompoundTagArgument.compoundTag())
                                                .executes(ctx -> spawnStack(ctx.getSource(), CompoundTagArgument.getCompoundTag(ctx, "params")))))
                                .then(Commands.literal("ragdoll")
                                        .executes(ctx -> spawnRagdoll(ctx.getSource(), EntityType.PLAYER, new CompoundTag()))
                                        .then(Commands.argument("entity", ResourceLocationArgument.id())
                                                .executes(ctx -> spawnRagdoll(ctx.getSource(), resolveEntityType(ResourceLocationArgument.getId(ctx, "entity")), new CompoundTag()))
                                                .then(Commands.argument("params", CompoundTagArgument.compoundTag())
                                                        .executes(ctx -> spawnRagdoll(ctx.getSource(), resolveEntityType(ResourceLocationArgument.getId(ctx, "entity")), CompoundTagArgument.getCompoundTag(ctx, "params"))))))
                        )
                        .then(Commands.literal("pause")
                                .executes(ctx -> setPaused(ctx.getSource(), true)))
                        .then(Commands.literal("resume")
                                .executes(ctx -> setPaused(ctx.getSource(), false)))
                        .then(Commands.literal("step")
                                .executes(ctx -> stepPhysics(ctx.getSource(), 1))
                                .then(Commands.argument("steps", IntegerArgumentType.integer(1, 600))
                                        .executes(ctx -> stepPhysics(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "steps")))))
                        .then(Commands.literal("clear")
                                .executes(ctx -> clearBodies(ctx.getSource())))
                        .then(Commands.literal("reset")
                                .executes(ctx -> resetWorld(ctx.getSource())))
                        .then(Commands.literal("debug")
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(ctx -> toggleDebug(ctx.getSource(), BoolArgumentType.getBool(ctx, "enabled")))))
                        .then(Commands.literal("stats")
                                .executes(ctx -> showStats(ctx.getSource())))
        );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> shapeLiteral(String shapeName) {
        return Commands.literal(shapeName)
                .executes(ctx -> spawnShape(ctx.getSource(), shapeName, new CompoundTag()))
                .then(Commands.argument("params", CompoundTagArgument.compoundTag())
                        .executes(ctx -> spawnShape(ctx.getSource(), shapeName, CompoundTagArgument.getCompoundTag(ctx, "params"))));
    }

    private static int spawnShape(CommandSourceStack source, String shapeName, CompoundTag params) {
        PhysicsWorld world = PhysicsWorldManager.get(source.getLevel());
        if (world == null) {
            source.sendFailure(Component.literal("PhysicsWorld is not active in this level."));
            return 0;
        }
        PhysicsShape shape = buildShape(shapeName, params);
        float throwSpeed = params.contains("throw", Tag.TAG_ANY_NUMERIC) ? params.getFloat("throw") : 0f;

        Vec3 pos = source.getPosition();
        Vec3 vel = Vec3.ZERO;
        if (source.getEntity() instanceof ServerPlayer player) {
            pos = player.getEyePosition().add(player.getLookAngle().scale(2.0));
            if (throwSpeed > 0f) {
                vel = player.getLookAngle().scale(throwSpeed);
            }
        }

        PhysicsBodyConfig.Builder builder = applyParams(PhysicsBodyConfig.builder(shape, pos), params)
                .linearVelocity(vel)
                .useCcd(params.contains("ccd") ? params.getBoolean("ccd") : throwSpeed > 15f);
        if ("box".equals(shapeName)) {
            builder.visualBlock(resolveBoxVisualBlock(params));
        }
        PhysicsBodyConfig cfg = builder.build();

        var created = world.createBody(cfg);
        if (created == null) {
            source.sendFailure(Component.literal("Dynamic body cap reached (evictOldestOnCap=false)."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "Spawned %s (mass=%.1f, restitution=%.2f, friction=%.2f).",
                shape.typeId(), cfg.mass(), cfg.restitution(), cfg.friction())), false);
        return 1;
    }

    private static int spawnStack(CommandSourceStack source, CompoundTag params) {
        PhysicsWorld world = PhysicsWorldManager.get(source.getLevel());
        if (world == null) return 0;
        Vec3 base = source.getPosition();
        if (source.getEntity() instanceof ServerPlayer player) {
            base = player.position().add(player.getLookAngle().scale(4.0));
        }
        int count = params.contains("count", Tag.TAG_ANY_NUMERIC) ? Math.max(1, Math.min(20, params.getInt("count"))) : 5;
        PhysicsShape shape = buildShape("box", params);
        float heightStep = shape.approximateHalfExtents().y * 2.05f;
        for (int y = 0; y < count; y++) {
            PhysicsBodyConfig cfg = applyParams(
                    PhysicsBodyConfig.builder(shape, base.add(0, shape.approximateHalfExtents().y + 0.05 + y * heightStep, 0)),
                    params
            ).visualBlock(resolveBoxVisualBlock(params)).build();
            world.createBody(cfg);
        }
        source.sendSuccess(() -> Component.literal("Spawned " + count + "-box physics stack."), false);
        return 1;
    }

    private static EntityType<?> resolveEntityType(ResourceLocation id) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(EntityType.PLAYER);
    }

    private static int spawnRagdoll(CommandSourceStack source, EntityType<?> entityType, CompoundTag params) {
        PhysicsWorld world = PhysicsWorldManager.get(source.getLevel());
        if (world == null) return 0;
        float scale = params.contains("scale", Tag.TAG_ANY_NUMERIC) ? Math.max(0.2f, Math.min(5.0f, params.getFloat("scale"))) : 1.0f;
        float throwSpeed = params.contains("throw", Tag.TAG_ANY_NUMERIC) ? params.getFloat("throw") : 0f;
        Vec3 base = source.getPosition();
        Vec3 vel = Vec3.ZERO;
        java.util.UUID skinUuid = null;
        if (source.getEntity() instanceof ServerPlayer player) {
            base = player.position().add(player.getLookAngle().scale(3.0));
            skinUuid = player.getUUID();
            if (throwSpeed > 0f) {
                vel = player.getLookAngle().scale(throwSpeed);
            }
        }
        RagdollProfileRegistry.spawnRagdoll(world, entityType, base.add(0, 1.0, 0), scale, skinUuid, params, vel);
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entityType);
        source.sendSuccess(() -> Component.literal("Spawned " + key + " ragdoll (scale=" + scale + ")."), false);
        return 1;
    }

    private static int setPaused(CommandSourceStack source, boolean paused) {
        PhysicsWorld world = PhysicsWorldManager.get(source.getLevel());
        if (world == null) {
            source.sendFailure(Component.literal("PhysicsWorld is not active in this level."));
            return 0;
        }
        world.setPaused(paused);
        source.sendSuccess(() -> Component.literal("Physics simulation " + (paused ? "PAUSED" : "RESUMED") + "."), false);
        return 1;
    }

    private static int stepPhysics(CommandSourceStack source, int steps) {
        PhysicsWorld world = PhysicsWorldManager.get(source.getLevel());
        if (world == null) {
            source.sendFailure(Component.literal("PhysicsWorld is not active in this level."));
            return 0;
        }
        world.stepOnce(steps);
        source.sendSuccess(() -> Component.literal("Stepped physics simulation by " + steps + " step(s)."), false);
        return steps;
    }

    private static BlockState resolveBoxVisualBlock(CompoundTag params) {
        if (params.contains("block", Tag.TAG_STRING)) {
            ResourceLocation id = ResourceLocation.tryParse(params.getString("block"));
            if (id != null) {
                var opt = BuiltInRegistries.BLOCK.getOptional(id);
                if (opt.isPresent() && opt.get() != Blocks.AIR) {
                    return opt.get().defaultBlockState();
                }
            }
        }
        Block pick = VISUAL_BOX_BLOCKS.get(ThreadLocalRandom.current().nextInt(VISUAL_BOX_BLOCKS.size()));
        return pick.defaultBlockState();
    }

    private static PhysicsShape buildShape(String shapeName, CompoundTag params) {
        return switch (shapeName) {
            case "box" -> {
                if (params.contains("size", Tag.TAG_LIST)) {
                    ListTag list = params.getList("size", Tag.TAG_ANY_NUMERIC);
                    if (list.size() >= 3) {
                        yield PhysicsShape.box(
                                Math.max(0.05f, list.getFloat(0)),
                                Math.max(0.05f, list.getFloat(1)),
                                Math.max(0.05f, list.getFloat(2))
                        );
                    }
                }
                float s = params.contains("size", Tag.TAG_ANY_NUMERIC) ? Math.max(0.05f, params.getFloat("size")) : 0.5f;
                yield PhysicsShape.box(s, s, s);
            }
            case "sphere" -> {
                float r = params.contains("radius", Tag.TAG_ANY_NUMERIC) ? Math.max(0.05f, params.getFloat("radius")) : 0.45f;
                yield PhysicsShape.sphere(r);
            }
            case "capsule" -> {
                float r = params.contains("radius", Tag.TAG_ANY_NUMERIC) ? Math.max(0.05f, params.getFloat("radius")) : 0.3f;
                float h = params.contains("height", Tag.TAG_ANY_NUMERIC) ? Math.max(0.05f, params.getFloat("height")) : 0.5f;
                yield PhysicsShape.capsule(h, r);
            }
            case "cylinder" -> {
                float r = params.contains("radius", Tag.TAG_ANY_NUMERIC) ? Math.max(0.05f, params.getFloat("radius")) : 0.4f;
                float h = params.contains("height", Tag.TAG_ANY_NUMERIC) ? Math.max(0.05f, params.getFloat("height")) : 0.5f;
                yield PhysicsShape.cylinder(h, r);
            }
            default -> PhysicsShape.box(0.5f, 0.5f, 0.5f);
        };
    }

    private static PhysicsBodyConfig.Builder applyParams(PhysicsBodyConfig.Builder b, CompoundTag params) {
        if (params.contains("mass", Tag.TAG_ANY_NUMERIC)) b.mass(Math.max(0.01f, params.getFloat("mass")));
        if (params.contains("restitution", Tag.TAG_ANY_NUMERIC)) b.restitution(Math.max(0f, Math.min(1.5f, params.getFloat("restitution"))));
        if (params.contains("friction", Tag.TAG_ANY_NUMERIC)) b.friction(Math.max(0f, params.getFloat("friction")));
        if (params.contains("linearDamping", Tag.TAG_ANY_NUMERIC)) b.linearDamping(Math.max(0f, params.getFloat("linearDamping")));
        if (params.contains("angularDamping", Tag.TAG_ANY_NUMERIC)) b.angularDamping(Math.max(0f, params.getFloat("angularDamping")));
        if (params.contains("gravity", Tag.TAG_ANY_NUMERIC)) b.gravityFactor(params.getFloat("gravity"));
        if (params.contains("persistent")) b.persistent(params.getBoolean("persistent"));
        if (params.contains("entityCollidable")) b.entityCollidable(params.getBoolean("entityCollidable"));
        if (params.contains("buoyancy", Tag.TAG_ANY_NUMERIC)) {
            float factor = params.getFloat("buoyancy");
            if (factor <= 0f) {
                b.buoyancy(BuoyancyConfig.DISABLED);
            } else {
                float drag = params.contains("waterDrag", Tag.TAG_ANY_NUMERIC) ? params.getFloat("waterDrag") : 0.5f;
                b.buoyancy(new BuoyancyConfig(true, factor, drag, drag * 0.6f));
            }
        }
        return b;
    }

    private static int clearBodies(CommandSourceStack source) {
        PhysicsWorld world = PhysicsWorldManager.get(source.getLevel());
        if (world == null) return 0;
        int removed = world.clearAllBodies();
        source.sendSuccess(() -> Component.literal("Cleared " + removed + " physics bodies."), false);
        return removed;
    }

    private static int resetWorld(CommandSourceStack source) {
        PhysicsWorldManager.resetWorld(source.getLevel());
        source.sendSuccess(() -> Component.literal("Physics world reset (fresh PhysicsThread started)."), false);
        return 1;
    }

    private static int toggleDebug(CommandSourceStack source, boolean enabled) {
        if (source.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new PhysicsDebugTogglePayload(enabled));
        }
        source.sendSuccess(() -> Component.literal("Physics debug renderer: " + (enabled ? "ON" : "OFF")), false);
        return 1;
    }

    private static int showStats(CommandSourceStack source) {
        PhysicsWorld world = PhysicsWorldManager.get(source.getLevel());
        if (world == null) {
            source.sendFailure(Component.literal("PhysicsWorld is not active in this level."));
            return 0;
        }
        PhysicsWorld.WorldStats s = world.getStats();
        source.sendSuccess(() -> Component.literal(String.format(
                "Physics stats: bodies=%d (awake=%d), terrainSections=%d, step=%.3f ms",
                s.totalBodies(), s.activeBodies(), s.loadedTerrainSections(), s.lastStepMs()
        )), false);
        return 1;
    }
}
