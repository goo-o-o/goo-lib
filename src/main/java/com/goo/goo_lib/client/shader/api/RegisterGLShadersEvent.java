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
public class RegisterGLShadersEvent extends Event {

    public void registerCore(CoreShader coreShader) {
        ShaderManager.registerCore(coreShader);
    }

    public void registerPost(PostShader postShader) {
        ShaderManager.registerPost(postShader);
    }

    public Class<ShaderTargetRegistry> targets() {
        return ShaderTargetRegistry.class;
    }
}
