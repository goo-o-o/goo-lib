package com.goo.goo_lib.common.physics;

import com.github.stephengold.joltjni.Quat;
import com.github.stephengold.joltjni.RVec3;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.readonly.QuatArg;
import com.github.stephengold.joltjni.readonly.RVec3Arg;
import com.github.stephengold.joltjni.readonly.Vec3Arg;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Conversion helpers between JoltJNI math types and Minecraft / JOML math types.
 */
public final class JoltMath {
    private JoltMath() {
    }

    public static RVec3 toRVec3(net.minecraft.world.phys.Vec3 v) {
        return new RVec3(v.x, v.y, v.z);
    }

    public static Vec3 toVec3(net.minecraft.world.phys.Vec3 v) {
        return new Vec3((float) v.x, (float) v.y, (float) v.z);
    }

    public static Vec3 toVec3(Vector3f v) {
        return new Vec3(v.x, v.y, v.z);
    }

    public static net.minecraft.world.phys.Vec3 toMcVec3(RVec3Arg v) {
        return new net.minecraft.world.phys.Vec3(v.xx(), v.yy(), v.zz());
    }

    public static net.minecraft.world.phys.Vec3 toMcVec3(Vec3Arg v) {
        return new net.minecraft.world.phys.Vec3(v.getX(), v.getY(), v.getZ());
    }

    public static Vector3f toJomlVec3f(Vec3Arg v) {
        return new Vector3f(v.getX(), v.getY(), v.getZ());
    }

    public static Quat toQuat(Quaternionf q) {
        return new Quat(q.x, q.y, q.z, q.w);
    }

    public static Quaternionf toJomlQuat(QuatArg q) {
        return new Quaternionf(q.getX(), q.getY(), q.getZ(), q.getW());
    }
}
