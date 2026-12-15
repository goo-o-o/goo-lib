package com.goo.goo_lib.common;

import net.neoforged.neoforge.common.ModConfigSpec;

// An example config class. This is not required, but it's a good idea to have one to keep your config organized.
// Demonstrates how to use Neo's config APIs
public class CommonConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue PHYSICS_ENABLED;
    public static final ModConfigSpec.IntValue PHYSICS_TICK_RATE;
    public static final ModConfigSpec.IntValue JOLT_WORKER_THREADS;
    public static final ModConfigSpec.IntValue MAX_BODIES;
    public static final ModConfigSpec.IntValue MAX_DYNAMIC_BODIES;
    public static final ModConfigSpec.BooleanValue EVICT_OLDEST_ON_CAP;
    public static final ModConfigSpec.IntValue TERRAIN_RADIUS_SECTIONS;
    public static final ModConfigSpec.BooleanValue ENABLE_ENTITY_COLLISION;
    public static final ModConfigSpec.DoubleValue SYNC_RANGE_BLOCKS;

    // Explosions
    public static final ModConfigSpec.BooleanValue ENABLE_EXPLOSION_INTERACTION;
    public static final ModConfigSpec.DoubleValue EXPLOSION_IMPULSE_MULTIPLIER;

    // Bubble Columns
    public static final ModConfigSpec.BooleanValue ENABLE_BUBBLE_COLUMNS;
    public static final ModConfigSpec.DoubleValue BUBBLE_COLUMN_UP_FORCE;
    public static final ModConfigSpec.DoubleValue BUBBLE_COLUMN_DOWN_FORCE;

    // Redstone Triggers
    public static final ModConfigSpec.BooleanValue ENABLE_REDSTONE_TRIGGERS;
    public static final ModConfigSpec.DoubleValue WEIGHTED_PLATE_LIGHT_MASS_PER_SIGNAL;
    public static final ModConfigSpec.DoubleValue WEIGHTED_PLATE_HEAVY_MASS_PER_SIGNAL;

    // Impact Sounds
    public static final ModConfigSpec.BooleanValue ENABLE_IMPACT_SOUNDS;
    public static final ModConfigSpec.DoubleValue IMPACT_SOUND_MIN_SPEED;
    public static final ModConfigSpec.IntValue IMPACT_SOUND_COOLDOWN_TICKS;

    // Heavy Block Breaking
    public static final ModConfigSpec.BooleanValue ENABLE_HEAVY_BLOCK_BREAKING;
    public static final ModConfigSpec.DoubleValue HEAVY_BREAK_MIN_SPEED;
    public static final ModConfigSpec.DoubleValue HEAVY_BREAK_RESISTANCE_FACTOR;
    public static final ModConfigSpec.BooleanValue HEAVY_BREAK_DROP_ITEMS;

    static {
        BUILDER.push("physics");
        PHYSICS_ENABLED = BUILDER
                .comment("Enable the JoltJNI rigid-body physics system.")
                .define("physicsEnabled", true);
        PHYSICS_TICK_RATE = BUILDER
                .comment("Fixed simulation step rate in Hz for the dedicated physics thread.")
                .defineInRange("physicsTickRate", 60, 20, 240);
        JOLT_WORKER_THREADS = BUILDER
                .comment("Number of Jolt worker threads (0 = automatic based on CPU cores).")
                .defineInRange("joltWorkerThreads", 0, 0, 64);
        MAX_BODIES = BUILDER
                .comment("Maximum number of bodies per PhysicsWorld.")
                .defineInRange("maxBodies", 8192, 256, 65536);
        MAX_DYNAMIC_BODIES = BUILDER
                .comment("Maximum number of dynamic bodies allowed at once per PhysicsWorld.")
                .defineInRange("maxDynamicBodies", 512, 16, 16384);
        EVICT_OLDEST_ON_CAP = BUILDER
                .comment("If true, evict the oldest ephemeral dynamic body when maxDynamicBodies is reached; if false, reject new spawns.")
                .define("evictOldestOnCap", true);
        TERRAIN_RADIUS_SECTIONS = BUILDER
                .comment("Radius in 16x16x16 chunk sections around awake dynamic bodies to build terrain colliders.")
                .defineInRange("terrainRadiusSections", 2, 1, 6);
        ENABLE_ENTITY_COLLISION = BUILDER
                .comment("Enable two-way collision between vanilla entities and entity-collidable physics bodies.")
                .define("enableEntityCollision", true);
        SYNC_RANGE_BLOCKS = BUILDER
                .comment("Maximum distance in blocks to sync physics bodies to clients.")
                .defineInRange("syncRangeBlocks", 96.0, 16.0, 512.0);

        BUILDER.push("explosions");
        ENABLE_EXPLOSION_INTERACTION = BUILDER
                .comment("Apply blast impulses and torque to dynamic physics bodies during explosions.")
                .define("enableExplosionInteraction", true);
        EXPLOSION_IMPULSE_MULTIPLIER = BUILDER
                .comment("Multiplier applied to explosion blast impulses on physics bodies.")
                .defineInRange("explosionImpulseMultiplier", 1.0, 0.0, 20.0);
        BUILDER.pop();

        BUILDER.push("bubbleColumns");
        ENABLE_BUBBLE_COLUMNS = BUILDER
                .comment("Apply upward/downward forces to physics bodies inside Soul Sand / Magma bubble columns.")
                .define("enableBubbleColumns", true);
        BUBBLE_COLUMN_UP_FORCE = BUILDER
                .comment("Upward acceleration (m/s^2) applied by Soul Sand bubble columns.")
                .defineInRange("bubbleColumnUpForce", 28.0, 0.0, 200.0);
        BUBBLE_COLUMN_DOWN_FORCE = BUILDER
                .comment("Downward acceleration (m/s^2) applied by Magma Block bubble columns.")
                .defineInRange("bubbleColumnDownForce", 24.0, 0.0, 200.0);
        BUILDER.pop();

        BUILDER.push("redstone");
        ENABLE_REDSTONE_TRIGGERS = BUILDER
                .comment("Allow physics bodies to press pressure plates and trigger tripwires.")
                .define("enableRedstoneTriggers", true);
        WEIGHTED_PLATE_LIGHT_MASS_PER_SIGNAL = BUILDER
                .comment("Total mass (kg) per redstone signal level on Light Weighted (Gold) Pressure Plates.")
                .defineInRange("weightedPlateLightMassPerSignal", 10.0, 0.1, 10000.0);
        WEIGHTED_PLATE_HEAVY_MASS_PER_SIGNAL = BUILDER
                .comment("Total mass (kg) per redstone signal level on Heavy Weighted (Iron) Pressure Plates.")
                .defineInRange("weightedPlateHeavyMassPerSignal", 50.0, 0.1, 10000.0);
        BUILDER.pop();

        BUILDER.push("impactSounds");
        ENABLE_IMPACT_SOUNDS = BUILDER
                .comment("Play block SoundType sounds when physics bodies with a visualBlock collide.")
                .define("enableImpactSounds", true);
        IMPACT_SOUND_MIN_SPEED = BUILDER
                .comment("Minimum impact speed (m/s) required to play an impact sound.")
                .defineInRange("impactSoundMinSpeed", 2.5, 0.1, 100.0);
        IMPACT_SOUND_COOLDOWN_TICKS = BUILDER
                .comment("Minimum server ticks between impact sounds for the same body.")
                .defineInRange("impactSoundCooldownTicks", 4, 1, 100);
        BUILDER.pop();

        BUILDER.push("heavyBlockBreaking");
        ENABLE_HEAVY_BLOCK_BREAKING = BUILDER
                .comment("Allow fast/heavy physics bodies to break terrain blocks when kinetic energy exceeds threshold.")
                .define("enableHeavyBlockBreaking", true);
        HEAVY_BREAK_MIN_SPEED = BUILDER
                .comment("Minimum impact speed (m/s) required before kinetic-energy block breaking is evaluated.")
                .defineInRange("heavyBreakMinSpeed", 4.0, 0.5, 100.0);
        HEAVY_BREAK_RESISTANCE_FACTOR = BUILDER
                .comment("Required kinetic energy (J) per unit of block explosion resistance (Stone ~ 6.0 -> 4800 J).")
                .defineInRange("heavyBreakResistanceFactor", 800.0, 1.0, 100000.0);
        HEAVY_BREAK_DROP_ITEMS = BUILDER
                .comment("Drop block items when a heavy physics body breaks a block.")
                .define("heavyBreakDropItems", true);
        BUILDER.pop();

        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

}
