package com.goo.goo_lib.client.shader.runtime;

import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Tracks the active render context (world vs. GUI) and nested GUI {@link ShaderEffect} stack
 * on the render thread so entities, items, text, and widgets always resolve the right {@link RenderSpace}.
 */
@OnlyIn(Dist.CLIENT)
public final class RenderContext {

    private static int worldRenderDepth = 0;
    private static final Deque<ShaderEffect> GUI_EFFECT_STACK = new ArrayDeque<>();
    private static final Deque<RenderTarget> GUI_FBO_STACK = new ArrayDeque<>();

    private RenderContext() {}

    /** Marks entry into {@code LevelRenderer.renderLevel}. Must be paired with {@link #endWorld()}. */
    public static void beginWorld() {
        worldRenderDepth++;
    }

    /** Marks exit from {@code LevelRenderer.renderLevel}. */
    public static void endWorld() {
        if (worldRenderDepth > 0) {
            worldRenderDepth--;
        }
    }

    /**
     * Returns whether the render thread is currently inside world rendering.
     *
     * @return {@code true} if inside {@code LevelRenderer.renderLevel}
     */
    public static boolean isRenderingWorld() {
        return worldRenderDepth > 0;
    }

    /**
     * Resolves the current {@link RenderSpace} based on whether world rendering is active.
     *
     * @return {@link RenderSpace#WORLD} when rendering the level, otherwise {@link RenderSpace#GUI}
     */
    public static RenderSpace currentSpace() {
        return isRenderingWorld() ? RenderSpace.WORLD : RenderSpace.GUI;
    }

    /**
     * Pushes a scoped GUI {@link ShaderEffect} onto the active stack (no-op if {@code null}).
     *
     * @param effect the GUI effect to activate
     */
    public static void pushGuiEffect(@Nullable ShaderEffect effect) {
        if (effect != null) {
            GUI_EFFECT_STACK.push(effect);
        }
    }

    /**
     * Pops the top scoped GUI {@link ShaderEffect} if {@code effect} is non-null.
     *
     * @param effect the effect previously passed to {@link #pushGuiEffect(ShaderEffect)}
     */
    public static void popGuiEffect(@Nullable ShaderEffect effect) {
        if (effect != null && !GUI_EFFECT_STACK.isEmpty()) {
            GUI_EFFECT_STACK.pop();
        }
    }

    /**
     * Returns the currently active scoped GUI {@link ShaderEffect}, or {@code null} if none.
     *
     * @return the active GUI effect, or {@code null}
     */
    @Nullable
    public static ShaderEffect getActiveGuiEffect() {
        return GUI_EFFECT_STACK.peek();
    }

    /** Resets world depth and clears any lingering GUI effect/FBO stacks. */
    public static void clear() {
        worldRenderDepth = 0;
        GUI_EFFECT_STACK.clear();
        GUI_FBO_STACK.clear();
    }

    /** Pushes an active offscreen GUI {@link RenderTarget} onto the stack so vanilla background blur can rebind it. */
    public static void pushGuiRenderTarget(@Nullable RenderTarget target) {
        if (target != null) {
            GUI_FBO_STACK.push(target);
        }
    }

    /** Pops the active offscreen GUI {@link RenderTarget} from the stack. */
    public static void popGuiRenderTarget(@Nullable RenderTarget target) {
        if (target != null && !GUI_FBO_STACK.isEmpty()) {
            GUI_FBO_STACK.pop();
        }
    }

    /** Returns the currently active offscreen GUI {@link RenderTarget}, or {@code null} if rendering to main. */
    @Nullable
    public static RenderTarget getActiveGuiRenderTarget() {
        return GUI_FBO_STACK.peek();
    }

    /**
     * Returns the {@link RenderTarget} that should be restored after finishing a post pass in {@code space}.
     * For nested {@link RenderSpace#GUI} passes, this restores the parent GUI FBO instead of kicking back to main.
     */
    public static RenderTarget getRestoreTarget(RenderSpace space) {
        if (space == RenderSpace.GUI) {
            RenderTarget parentGui = getActiveGuiRenderTarget();
            if (parentGui != null) {
                return parentGui;
            }
        }
        return Minecraft.getInstance().getMainRenderTarget();
    }
}
