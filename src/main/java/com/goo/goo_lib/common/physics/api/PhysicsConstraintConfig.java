package com.goo.goo_lib.common.physics.api;

import com.github.stephengold.joltjni.ConeConstraintSettings;
import com.github.stephengold.joltjni.DistanceConstraintSettings;
import com.github.stephengold.joltjni.FixedConstraintSettings;
import com.github.stephengold.joltjni.HingeConstraintSettings;
import com.github.stephengold.joltjni.PointConstraintSettings;
import com.github.stephengold.joltjni.SixDofConstraintSettings;
import com.github.stephengold.joltjni.SwingTwistConstraintSettings;
import com.github.stephengold.joltjni.TwoBodyConstraintSettings;
import com.github.stephengold.joltjni.enumerate.EConstraintSpace;
import com.goo.goo_lib.common.physics.JoltMath;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Constraint configurations linking two {@link PhysicsBody} instances.
 */
public sealed interface PhysicsConstraintConfig permits
        PhysicsConstraintConfig.Fixed,
        PhysicsConstraintConfig.Point,
        PhysicsConstraintConfig.Distance,
        PhysicsConstraintConfig.Hinge,
        PhysicsConstraintConfig.Cone,
        PhysicsConstraintConfig.SwingTwist,
        PhysicsConstraintConfig.SixDof {

    int bodyIdA();
    int bodyIdB();

    TwoBodyConstraintSettings toJoltSettings();

    record Fixed(int bodyIdA, int bodyIdB, Vec3 anchorWorld) implements PhysicsConstraintConfig {
        @Override
        public TwoBodyConstraintSettings toJoltSettings() {
            FixedConstraintSettings s = new FixedConstraintSettings();
            s.setSpace(EConstraintSpace.WorldSpace);
            s.setPoint1(JoltMath.toRVec3(anchorWorld));
            s.setPoint2(JoltMath.toRVec3(anchorWorld));
            return s;
        }
    }

    record Point(int bodyIdA, int bodyIdB, Vec3 anchorWorld) implements PhysicsConstraintConfig {
        @Override
        public TwoBodyConstraintSettings toJoltSettings() {
            PointConstraintSettings s = new PointConstraintSettings();
            s.setSpace(EConstraintSpace.WorldSpace);
            s.setPoint1(JoltMath.toRVec3(anchorWorld));
            s.setPoint2(JoltMath.toRVec3(anchorWorld));
            return s;
        }
    }

    record Distance(int bodyIdA, int bodyIdB, Vec3 anchorA, Vec3 anchorB, float minDistance, float maxDistance) implements PhysicsConstraintConfig {
        @Override
        public TwoBodyConstraintSettings toJoltSettings() {
            DistanceConstraintSettings s = new DistanceConstraintSettings();
            s.setSpace(EConstraintSpace.WorldSpace);
            s.setPoint1(JoltMath.toRVec3(anchorA));
            s.setPoint2(JoltMath.toRVec3(anchorB));
            s.setMinDistance(minDistance);
            s.setMaxDistance(maxDistance);
            return s;
        }
    }

    record Hinge(
            int bodyIdA,
            int bodyIdB,
            Vec3 anchorWorld,
            Vector3f hingeAxis,
            Vector3f normalAxis,
            float minAngleRad,
            float maxAngleRad
    ) implements PhysicsConstraintConfig {
        @Override
        public TwoBodyConstraintSettings toJoltSettings() {
            HingeConstraintSettings s = new HingeConstraintSettings();
            s.setSpace(EConstraintSpace.WorldSpace);
            s.setPoint1(JoltMath.toRVec3(anchorWorld));
            s.setPoint2(JoltMath.toRVec3(anchorWorld));
            s.setHingeAxis1(JoltMath.toVec3(hingeAxis));
            s.setHingeAxis2(JoltMath.toVec3(hingeAxis));
            s.setNormalAxis1(JoltMath.toVec3(normalAxis));
            s.setNormalAxis2(JoltMath.toVec3(normalAxis));
            s.setLimitsMin(minAngleRad);
            s.setLimitsMax(maxAngleRad);
            return s;
        }
    }

    record Cone(
            int bodyIdA,
            int bodyIdB,
            Vec3 anchorWorld,
            Vector3f twistAxis,
            float halfConeAngleRad
    ) implements PhysicsConstraintConfig {
        @Override
        public TwoBodyConstraintSettings toJoltSettings() {
            ConeConstraintSettings s = new ConeConstraintSettings();
            s.setSpace(EConstraintSpace.WorldSpace);
            s.setPoint1(JoltMath.toRVec3(anchorWorld));
            s.setPoint2(JoltMath.toRVec3(anchorWorld));
            s.setTwistAxis1(JoltMath.toVec3(twistAxis));
            s.setTwistAxis2(JoltMath.toVec3(twistAxis));
            s.setHalfConeAngle(halfConeAngleRad);
            return s;
        }
    }

    record SwingTwist(
            int bodyIdA,
            int bodyIdB,
            Vec3 anchorWorld,
            Vector3f twistAxis,
            Vector3f planeAxis,
            float normalHalfConeAngleRad,
            float planeHalfConeAngleRad,
            float twistMinRad,
            float twistMaxRad
    ) implements PhysicsConstraintConfig {
        @Override
        public TwoBodyConstraintSettings toJoltSettings() {
            SwingTwistConstraintSettings s = new SwingTwistConstraintSettings();
            s.setSpace(EConstraintSpace.WorldSpace);
            s.setPosition1(JoltMath.toRVec3(anchorWorld));
            s.setPosition2(JoltMath.toRVec3(anchorWorld));
            s.setTwistAxis1(JoltMath.toVec3(twistAxis));
            s.setTwistAxis2(JoltMath.toVec3(twistAxis));
            s.setPlaneAxis1(JoltMath.toVec3(planeAxis));
            s.setPlaneAxis2(JoltMath.toVec3(planeAxis));
            s.setNormalHalfConeAngle(normalHalfConeAngleRad);
            s.setPlaneHalfConeAngle(planeHalfConeAngleRad);
            s.setTwistMinAngle(twistMinRad);
            s.setTwistMaxAngle(twistMaxRad);
            return s;
        }
    }

    record SixDof(int bodyIdA, int bodyIdB, Vec3 anchorWorld) implements PhysicsConstraintConfig {
        @Override
        public TwoBodyConstraintSettings toJoltSettings() {
            SixDofConstraintSettings s = new SixDofConstraintSettings();
            s.setSpace(EConstraintSpace.WorldSpace);
            s.setPosition1(JoltMath.toRVec3(anchorWorld));
            s.setPosition2(JoltMath.toRVec3(anchorWorld));
            return s;
        }
    }
}
