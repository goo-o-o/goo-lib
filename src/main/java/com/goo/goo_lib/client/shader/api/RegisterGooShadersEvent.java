package com.goo.goo_lib.client.shader.api;

import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.client.shader.runtime.ShaderTargetRegistry;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.Event;

/**
 * Fired on {@code NeoForge.EVENT_BUS} during client setup so external mods can register
 * custom {@link CoreShader}s, {@link PostShader}s, and declarative target rules.
 */
@OnlyIn(Dist.CLIENT)
public class RegisterGooShadersEvent extends Event {

    /**
     * Registers a custom {@link CoreShader} with the central {@link ShaderManager}.
     *
     * @param coreShader the core shader to register
     */
    public void registerCore(CoreShader coreShader) {
        ShaderManager.registerCore(coreShader);
    }

    /**
     * Registers a custom {@link PostShader} with the central {@link ShaderManager}.
     *
     * @param postShader the post-processing shader to register
     */
    public void registerPost(PostShader postShader) {
        ShaderManager.registerPost(postShader);
    }

    /**
     * Returns the {@link ShaderTargetRegistry} class for registering declarative target rules.
     *
     * @return {@code ShaderTargetRegistry.class}
     */
    public Class<ShaderTargetRegistry> targets() {
        return ShaderTargetRegistry.class;
    }
}
