package com.goo.goo_lib.common.event;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.network.clientbound.ImpactFramePayload;
import com.goo.goo_lib.util.impactframe.ImpactFrameInstance;
import com.goo.goo_lib.util.impactframe.ImpactFrameStyle;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;

@EventBusSubscriber(modid = GooLib.MOD_ID)
public class GLImpactFrameEvents {

    @SubscribeEvent
    public static void onMaceCrit(CriticalHitEvent event) {
        if (!event.isCriticalHit()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(player.getMainHandItem().getItem() instanceof MaceItem)) return;

        boolean isSmash = MaceItem.canSmashAttack(player);
        Vec3 hitCenter = event.getTarget().getBoundingBox().getCenter();
        double radius = isSmash ? 20.0 : 16.0;

        ImpactFrameInstance instance = isSmash
                ? ImpactFrameInstance.builder()
                        .style(ImpactFrameStyle.POWER_SHOCKWAVE)
                        .durationTicks(7)
                        .freezeTicks(4)
                        .cameraRoll(12.0F)
                        .fovPunch(-18.0F)
                        .screenShakeIntensity(2.2F)
                        .position(hitCenter, radius)
                        .build()
                : ImpactFrameInstance.builder()
                        .style(ImpactFrameStyle.CLASSIC_CLASH)
                        .durationTicks(5)
                        .freezeTicks(3)
                        .cameraRoll(10.0F)
                        .fovPunch(-14.0F)
                        .screenShakeIntensity(1.6F)
                        .position(hitCenter, radius)
                        .build();

        ImpactFramePayload.sendToNear(player.serverLevel(), hitCenter, radius, instance);
    }
}
