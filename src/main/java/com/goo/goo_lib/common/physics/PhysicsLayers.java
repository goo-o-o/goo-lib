package com.goo.goo_lib.common.physics;

import com.github.stephengold.joltjni.BroadPhaseLayerInterfaceTable;
import com.github.stephengold.joltjni.ObjectLayerPairFilterTable;
import com.github.stephengold.joltjni.ObjectVsBroadPhaseLayerFilterTable;

/**
 * Object and broad-phase collision layers for GLib's Jolt PhysicsSystem.
 */
public final class PhysicsLayers {
    public static final int STATIC_TERRAIN = 0;
    public static final int DYNAMIC = 1;
    public static final int KINEMATIC_ENTITY = 2;
    public static final int SENSOR = 3;
    public static final int DEBRIS = 4;
    public static final int NUM_OBJECT_LAYERS = 5;

    public static final int BP_NON_MOVING = 0;
    public static final int BP_MOVING = 1;
    public static final int NUM_BROADPHASE_LAYERS = 2;

    private PhysicsLayers() {
    }

    public static ObjectLayerPairFilterTable createObjectLayerPairFilter() {
        ObjectLayerPairFilterTable table = new ObjectLayerPairFilterTable(NUM_OBJECT_LAYERS);
        table.enableCollision(STATIC_TERRAIN, DYNAMIC);
        table.enableCollision(STATIC_TERRAIN, DEBRIS);

        table.enableCollision(DYNAMIC, DYNAMIC);
        table.enableCollision(DYNAMIC, KINEMATIC_ENTITY);
        table.enableCollision(DYNAMIC, SENSOR);
        table.enableCollision(DYNAMIC, DEBRIS);

        table.enableCollision(KINEMATIC_ENTITY, SENSOR);
        table.enableCollision(KINEMATIC_ENTITY, DEBRIS);

        table.enableCollision(DEBRIS, DEBRIS);
        return table;
    }

    public static BroadPhaseLayerInterfaceTable createBroadPhaseLayerInterface() {
        BroadPhaseLayerInterfaceTable table = new BroadPhaseLayerInterfaceTable(NUM_OBJECT_LAYERS, NUM_BROADPHASE_LAYERS);
        table.mapObjectToBroadPhaseLayer(STATIC_TERRAIN, BP_NON_MOVING);
        table.mapObjectToBroadPhaseLayer(DYNAMIC, BP_MOVING);
        table.mapObjectToBroadPhaseLayer(KINEMATIC_ENTITY, BP_MOVING);
        table.mapObjectToBroadPhaseLayer(SENSOR, BP_MOVING);
        table.mapObjectToBroadPhaseLayer(DEBRIS, BP_MOVING);
        return table;
    }

    public static ObjectVsBroadPhaseLayerFilterTable createObjectVsBroadPhaseLayerFilter(
            BroadPhaseLayerInterfaceTable broadPhaseLayers,
            ObjectLayerPairFilterTable objectLayerPairs
    ) {
        return new ObjectVsBroadPhaseLayerFilterTable(
                broadPhaseLayers, NUM_BROADPHASE_LAYERS,
                objectLayerPairs, NUM_OBJECT_LAYERS
        );
    }
}
