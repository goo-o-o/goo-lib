package com.goo.goo_lib.client;

import com.goo.goo_lib.client.shader.api.RegisterGLShadersEvent;
import com.goo.goo_lib.client.shader.builtin.Shaders;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.common.GooLib;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

// This class will not load on dedicated servers. Accessing client side code from here is safe.

@Mod(value = GooLib.MOD_ID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = GooLib.MOD_ID, value = Dist.CLIENT)
public class GooLibClient {
    private static volatile boolean clientSetupComplete = false;

    public static boolean isClientSetupComplete() {
        return clientSetupComplete;
    }

    public GooLibClient(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        Shaders.registerBuiltins();
        if (container.getEventBus() != null) {
            // register manually so the neoforge mod class loaders do not inspect them on worker threads during startup
            container.getEventBus().addListener(ShaderManager::onRegisterMinecraftShaders);
        }
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        NeoForge.EVENT_BUS.post(new RegisterGLShadersEvent());
        clientSetupComplete = true;
    }
}
