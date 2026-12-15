package com.goo.goo_lib.common.physics.api;

import com.goo.goo_lib.common.physics.PhysicsWorld;

/**
 * Handle for an active constraint linking two {@link PhysicsBody} instances.
 */
public final class PhysicsConstraint {
    private final int id;
    private final PhysicsWorld world;
    private final PhysicsConstraintConfig config;
    private volatile boolean removed;

    public PhysicsConstraint(int id, PhysicsWorld world, PhysicsConstraintConfig config) {
        this.id = id;
        this.world = world;
        this.config = config;
    }

    public int getId() { return id; }
    public PhysicsConstraintConfig getConfig() { return config; }
    public boolean isRemoved() { return removed; }

    public void markRemoved() {
        this.removed = true;
    }

    public void remove() {
        world.removeConstraint(id);
    }
}
