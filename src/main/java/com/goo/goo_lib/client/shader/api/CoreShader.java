package com.goo.goo_lib.client.shader.api;

import com.mojang.blaze3d.vertex.VertexFormat;
import lombok.Getter;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.function.Consumer;

/**
 * Open, extensible descriptor for a core geometry {@link ShaderInstance}.
 * External mods can instantiate and register their own {@code CoreShader} instances
 * via {@link com.goo.goo_lib.client.shader.runtime.ShaderManager#registerCore(CoreShader)}
 * or {@link RegisterGooShadersEvent#registerCore(CoreShader)}.
 */
@OnlyIn(Dist.CLIENT)
@Getter
public class CoreShader {

    private final ResourceLocation location;
    private final VertexFormat format;
    @Nullable
    private final Consumer<ShaderInstance> onBind;
    @Nullable
    private ShaderInstance instance;

    /**
     * Creates a new {@code CoreShader} with no bind-time callback.
     *
     * @param location resource location of the core shader JSON (e.g. {@code modid:rendertype_custom})
     * @param format   vertex format expected by the shader
     */
    public CoreShader(ResourceLocation location, VertexFormat format) {
        this(location, format, null);
    }

    /**
     * Creates a new {@code CoreShader} with an optional bind-time callback.
     *
     * @param location resource location of the core shader JSON
     * @param format   vertex format expected by the shader
     * @param onBind   optional callback invoked whenever {@link #getInstance()} is accessed and loaded
     */
    public CoreShader(ResourceLocation location, VertexFormat format, @Nullable Consumer<ShaderInstance> onBind) {
        this.location = location;
        this.format = format;
        this.onBind = onBind;
    }

    /**
     * Registers this core shader with Minecraft's shader registry during {@link RegisterShadersEvent}.
     *
     * @param event the NeoForge shader registration event
     * @throws IOException if the shader JSON or GLSL sources fail to load
     */
    public void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(
                new ShaderInstance(event.getResourceProvider(), this.location, this.format),
                this::setInstance
        );
    }

    /**
     * Updates the loaded {@link ShaderInstance} reference.
     *
     * @param instance the newly compiled shader instance, or {@code null} on reload reset
     */
    public void setInstance(@Nullable ShaderInstance instance) {
        this.instance = instance;
    }

    /**
     * Returns the loaded {@link ShaderInstance}, running {@code onBind} if present.
     *
     * @return the active shader instance, or {@code null} if not yet loaded
     */
    @Nullable
    public ShaderInstance getInstance() {
        if (this.instance != null && this.onBind != null) {
            this.onBind.accept(this.instance);
        }
        return this.instance;
    }

    /**
     * Creates a default {@link ShaderEffect} backed by this core shader.
     *
     * @return a new {@link ShaderEffect} configured to render using this core shader
     */
    public ShaderEffect effect() {
        return ShaderEffect.core(this);
    }
}
