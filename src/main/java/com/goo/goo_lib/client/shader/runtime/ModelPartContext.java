package com.goo.goo_lib.client.shader.runtime;

import net.minecraft.client.model.geom.ModelPart;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tracks {@link ModelPart} child names and the active render-thread {@link ModelPart} hierarchy stack
 * so {@link com.goo.goo_lib.client.shader.api.ShaderFilter} can filter individual model parts by name or path.
 */
@OnlyIn(Dist.CLIENT)
public final class ModelPartContext {

    private record Entry(ModelPart part, @Nullable String name) {}

    // ModelPart uses reference identity equals/hashCode, so a synchronized WeakHashMap is both identity-based and leak-free.
    private static final Map<ModelPart, String> PART_NAMES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Deque<Entry> STACK = new ArrayDeque<>();
    private static List<String> cachedPath = List.of();

    private ModelPartContext() {}

    /**
     * Associates a child {@link ModelPart} instance with its key name from its parent's {@code children} map.
     *
     * @param child the child model part
     * @param name  the child's name (e.g. {@code "head"}, {@code "lid"}, {@code "right_arm"})
     */
    public static void registerChildName(ModelPart child, String name) {
        if (child != null && name != null) {
            PART_NAMES.put(child, name);
        }
    }

    /**
     * Pushes a {@link ModelPart} onto the active render-thread stack.
     *
     * @param part the model part being rendered
     */
    public static void push(ModelPart part) {
        STACK.addLast(new Entry(part, PART_NAMES.get(part)));
        rebuildCachedPath();
    }

    /** Pops the most recently pushed {@link ModelPart} from the render-thread stack. */
    public static void pop() {
        if (!STACK.isEmpty()) {
            STACK.removeLast();
            rebuildCachedPath();
        }
    }

    /**
     * Returns the innermost active {@link ModelPart}, or {@code null} if none is rendering.
     *
     * @return the current {@link ModelPart}, or {@code null}
     */
    @Nullable
    public static ModelPart currentPart() {
        Entry last = STACK.peekLast();
        return last != null ? last.part() : null;
    }

    /**
     * Returns the registered name of the innermost active {@link ModelPart}, or {@code null} if unnamed/none.
     *
     * @return the current part name, or {@code null}
     */
    @Nullable
    public static String currentName() {
        Entry last = STACK.peekLast();
        return last != null ? last.name() : null;
    }

    /**
     * Returns the list of named {@link ModelPart}s from the outermost ancestor down to the innermost active part.
     *
     * @return immutable-order path of active part names
     */
    public static List<String> currentPath() {
        return cachedPath;
    }

    private static void rebuildCachedPath() {
        if (STACK.isEmpty()) {
            cachedPath = List.of();
            return;
        }
        List<String> path = new ArrayList<>(STACK.size());
        for (Entry entry : STACK) {
            if (entry.name() != null) {
                path.add(entry.name());
            }
        }
        cachedPath = path.isEmpty() ? List.of() : List.copyOf(path);
    }

    /** Clears the active model-part stack. */
    public static void clearStack() {
        STACK.clear();
        cachedPath = List.of();
    }
}
