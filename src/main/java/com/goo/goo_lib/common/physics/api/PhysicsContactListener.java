package com.goo.goo_lib.common.physics.api;

/**
 * Listener for rigid-body contact events, invoked on the main server thread.
 */
@FunctionalInterface
public interface PhysicsContactListener {
    void onContact(PhysicsContactEvent event);
}
