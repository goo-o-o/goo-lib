package com.goo.goo_lib.common.physics.api;

import com.github.stephengold.joltjni.BoxShapeSettings;
import com.github.stephengold.joltjni.CapsuleShapeSettings;
import com.github.stephengold.joltjni.ConvexHullShapeSettings;
import com.github.stephengold.joltjni.CylinderShapeSettings;
import com.github.stephengold.joltjni.Quat;
import com.github.stephengold.joltjni.ShapeSettings;
import com.github.stephengold.joltjni.SphereShapeSettings;
import com.github.stephengold.joltjni.StaticCompoundShapeSettings;
import com.github.stephengold.joltjni.Vec3;
import com.goo.goo_lib.common.physics.JoltMath;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Serializable, network-syncable collision shape descriptor that converts to Jolt ShapeSettings.
 */
public sealed interface PhysicsShape permits
        PhysicsShape.Box,
        PhysicsShape.Sphere,
        PhysicsShape.Capsule,
        PhysicsShape.Cylinder,
        PhysicsShape.ConvexHull,
        PhysicsShape.Compound {

    Codec<Quaternionf> QUAT_CODEC = ExtraCodecs.QUATERNIONF;
    Codec<Vector3f> VEC3F_CODEC = ExtraCodecs.VECTOR3F;

    StreamCodec<FriendlyByteBuf, Vector3f> VEC3F_STREAM = StreamCodec.of(
            (buf, v) -> {
                buf.writeFloat(v.x);
                buf.writeFloat(v.y);
                buf.writeFloat(v.z);
            },
            buf -> new Vector3f(buf.readFloat(), buf.readFloat(), buf.readFloat())
    );

    StreamCodec<FriendlyByteBuf, Quaternionf> QUAT_STREAM = StreamCodec.of(
            (buf, q) -> {
                buf.writeFloat(q.x);
                buf.writeFloat(q.y);
                buf.writeFloat(q.z);
                buf.writeFloat(q.w);
            },
            buf -> new Quaternionf(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat())
    );

    Codec<PhysicsShape> CODEC = Codec.lazyInitialized(() -> Codec.STRING.dispatch("type", PhysicsShape::typeId, type -> switch (type) {
        case "box" -> Box.MAP_CODEC;
        case "sphere" -> Sphere.MAP_CODEC;
        case "capsule" -> Capsule.MAP_CODEC;
        case "cylinder" -> Cylinder.MAP_CODEC;
        case "convex_hull" -> ConvexHull.MAP_CODEC;
        case "compound" -> Compound.MAP_CODEC;
        default -> throw new IllegalArgumentException("Unknown PhysicsShape type: " + type);
    }));

    StreamCodec<FriendlyByteBuf, PhysicsShape> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PhysicsShape decode(FriendlyByteBuf buf) {
            return switch (buf.readVarInt()) {
                case 0 -> new Box(VEC3F_STREAM.decode(buf));
                case 1 -> new Sphere(buf.readFloat());
                case 2 -> new Capsule(buf.readFloat(), buf.readFloat());
                case 3 -> new Cylinder(buf.readFloat(), buf.readFloat());
                case 4 -> {
                    int n = buf.readVarInt();
                    List<Vector3f> pts = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) {
                        pts.add(VEC3F_STREAM.decode(buf));
                    }
                    yield new ConvexHull(pts);
                }
                case 5 -> {
                    int n = buf.readVarInt();
                    List<SubShape> children = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) {
                        PhysicsShape child = decode(buf);
                        Vector3f offset = VEC3F_STREAM.decode(buf);
                        Quaternionf rot = QUAT_STREAM.decode(buf);
                        children.add(new SubShape(child, offset, rot));
                    }
                    yield new Compound(children);
                }
                default -> throw new IllegalArgumentException("Unknown PhysicsShape ordinal");
            };
        }

        @Override
        public void encode(FriendlyByteBuf buf, PhysicsShape shape) {
            switch (shape) {
                case Box b -> {
                    buf.writeVarInt(0);
                    VEC3F_STREAM.encode(buf, b.halfExtents());
                }
                case Sphere s -> {
                    buf.writeVarInt(1);
                    buf.writeFloat(s.radius());
                }
                case Capsule c -> {
                    buf.writeVarInt(2);
                    buf.writeFloat(c.halfHeight());
                    buf.writeFloat(c.radius());
                }
                case Cylinder cy -> {
                    buf.writeVarInt(3);
                    buf.writeFloat(cy.halfHeight());
                    buf.writeFloat(cy.radius());
                }
                case ConvexHull hull -> {
                    buf.writeVarInt(4);
                    buf.writeVarInt(hull.points().size());
                    for (Vector3f p : hull.points()) {
                        VEC3F_STREAM.encode(buf, p);
                    }
                }
                case Compound comp -> {
                    buf.writeVarInt(5);
                    buf.writeVarInt(comp.children().size());
                    for (SubShape sub : comp.children()) {
                        encode(buf, sub.shape());
                        VEC3F_STREAM.encode(buf, sub.offset());
                        QUAT_STREAM.encode(buf, sub.rotation());
                    }
                }
            }
        }
    };

    String typeId();

    ShapeSettings toJoltShapeSettings();

    Vector3f approximateHalfExtents();

    static Box box(float hx, float hy, float hz) {
        return new Box(new Vector3f(hx, hy, hz));
    }

    static Sphere sphere(float radius) {
        return new Sphere(radius);
    }

    static Capsule capsule(float halfHeight, float radius) {
        return new Capsule(halfHeight, radius);
    }

    static Cylinder cylinder(float halfHeight, float radius) {
        return new Cylinder(halfHeight, radius);
    }

    record Box(Vector3f halfExtents) implements PhysicsShape {
        public static final MapCodec<Box> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                VEC3F_CODEC.fieldOf("half_extents").forGetter(Box::halfExtents)
        ).apply(i, Box::new));

        @Override
        public String typeId() {
            return "box";
        }

        @Override
        public ShapeSettings toJoltShapeSettings() {
            float hx = Math.max(0.01f, halfExtents.x);
            float hy = Math.max(0.01f, halfExtents.y);
            float hz = Math.max(0.01f, halfExtents.z);
            float convexRadius = Math.min(0.05f, Math.min(hx, Math.min(hy, hz)) * 0.4f);
            return new BoxShapeSettings(hx, hy, hz, convexRadius);
        }

        @Override
        public Vector3f approximateHalfExtents() {
            return new Vector3f(halfExtents);
        }
    }

    record Sphere(float radius) implements PhysicsShape {
        public static final MapCodec<Sphere> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.FLOAT.fieldOf("radius").forGetter(Sphere::radius)
        ).apply(i, Sphere::new));

        @Override
        public String typeId() {
            return "sphere";
        }

        @Override
        public ShapeSettings toJoltShapeSettings() {
            return new SphereShapeSettings(radius);
        }

        @Override
        public Vector3f approximateHalfExtents() {
            return new Vector3f(radius, radius, radius);
        }
    }

    record Capsule(float halfHeight, float radius) implements PhysicsShape {
        public static final MapCodec<Capsule> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.FLOAT.fieldOf("half_height").forGetter(Capsule::halfHeight),
                Codec.FLOAT.fieldOf("radius").forGetter(Capsule::radius)
        ).apply(i, Capsule::new));

        @Override
        public String typeId() {
            return "capsule";
        }

        @Override
        public ShapeSettings toJoltShapeSettings() {
            return new CapsuleShapeSettings(halfHeight, radius);
        }

        @Override
        public Vector3f approximateHalfExtents() {
            return new Vector3f(radius, halfHeight + radius, radius);
        }
    }

    record Cylinder(float halfHeight, float radius) implements PhysicsShape {
        public static final MapCodec<Cylinder> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.FLOAT.fieldOf("half_height").forGetter(Cylinder::halfHeight),
                Codec.FLOAT.fieldOf("radius").forGetter(Cylinder::radius)
        ).apply(i, Cylinder::new));

        @Override
        public String typeId() {
            return "cylinder";
        }

        @Override
        public ShapeSettings toJoltShapeSettings() {
            return new CylinderShapeSettings(halfHeight, radius);
        }

        @Override
        public Vector3f approximateHalfExtents() {
            return new Vector3f(radius, halfHeight, radius);
        }
    }

    record ConvexHull(List<Vector3f> points) implements PhysicsShape {
        public static final MapCodec<ConvexHull> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                VEC3F_CODEC.listOf().fieldOf("points").forGetter(ConvexHull::points)
        ).apply(i, ConvexHull::new));

        @Override
        public String typeId() {
            return "convex_hull";
        }

        @Override
        public ShapeSettings toJoltShapeSettings() {
            ConvexHullShapeSettings settings = new ConvexHullShapeSettings();
            for (Vector3f p : points) {
                settings.addPoint(new Vec3(p.x, p.y, p.z));
            }
            return settings;
        }

        @Override
        public Vector3f approximateHalfExtents() {
            float maxX = 0.05f, maxY = 0.05f, maxZ = 0.05f;
            for (Vector3f p : points) {
                maxX = Math.max(maxX, Math.abs(p.x));
                maxY = Math.max(maxY, Math.abs(p.y));
                maxZ = Math.max(maxZ, Math.abs(p.z));
            }
            return new Vector3f(maxX, maxY, maxZ);
        }
    }

    record SubShape(PhysicsShape shape, Vector3f offset, Quaternionf rotation) {
        public static final Codec<SubShape> CODEC = RecordCodecBuilder.create(i -> i.group(
                PhysicsShape.CODEC.fieldOf("shape").forGetter(SubShape::shape),
                VEC3F_CODEC.optionalFieldOf("offset", new Vector3f()).forGetter(SubShape::offset),
                QUAT_CODEC.optionalFieldOf("rotation", new Quaternionf()).forGetter(SubShape::rotation)
        ).apply(i, SubShape::new));
    }

    record Compound(List<SubShape> children) implements PhysicsShape {
        public static final MapCodec<Compound> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                SubShape.CODEC.listOf().fieldOf("children").forGetter(Compound::children)
        ).apply(i, Compound::new));

        @Override
        public String typeId() {
            return "compound";
        }

        @Override
        public ShapeSettings toJoltShapeSettings() {
            StaticCompoundShapeSettings compound = new StaticCompoundShapeSettings();
            for (SubShape sub : children) {
                compound.addShape(
                        JoltMath.toVec3(sub.offset()),
                        JoltMath.toQuat(sub.rotation()),
                        sub.shape().toJoltShapeSettings()
                );
            }
            return compound;
        }

        @Override
        public Vector3f approximateHalfExtents() {
            float maxX = 0.1f, maxY = 0.1f, maxZ = 0.1f;
            for (SubShape sub : children) {
                Vector3f ext = sub.shape().approximateHalfExtents();
                maxX = Math.max(maxX, Math.abs(sub.offset().x) + ext.x);
                maxY = Math.max(maxY, Math.abs(sub.offset().y) + ext.y);
                maxZ = Math.max(maxZ, Math.abs(sub.offset().z) + ext.z);
            }
            return new Vector3f(maxX, maxY, maxZ);
        }
    }
}
