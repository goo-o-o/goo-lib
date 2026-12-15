package com.goo.goo_lib.common.registry;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.physics.entity.PhysicsEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Entity registrations for GLib.
 */
public final class GLEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, GooLib.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<PhysicsEntity>> PHYSICS_BODY =
            ENTITY_TYPES.register("physics_body", () ->
                    EntityType.Builder.<PhysicsEntity>of(PhysicsEntity::new, MobCategory.MISC)
                            .sized(1.0F, 1.0F)
                            .clientTrackingRange(10)
                            .updateInterval(Integer.MAX_VALUE)
                            .build(GooLib.loc("physics_body").toString())
            );

    private GLEntities() {
    }
}
