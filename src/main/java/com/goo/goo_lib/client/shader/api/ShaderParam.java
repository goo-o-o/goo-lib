package com.goo.goo_lib.client.shader.api;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Typed parameter key for configuring {@link ShaderEffect} and {@link PostShader} uniforms
 * without untyped magic numbers or shader-specific {@code if/else} chains.
 *
 * @param name         the parameter's logical name
 * @param type         the parameter value class
 * @param defaultValue the fallback value used when not explicitly set on a {@link ShaderEffect}
 * @param <T>          the value type
 */
@OnlyIn(Dist.CLIENT)
public record ShaderParam<T>(String name, Class<T> type, T defaultValue) {
}
