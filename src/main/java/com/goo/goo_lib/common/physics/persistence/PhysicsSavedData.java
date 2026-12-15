package com.goo.goo_lib.common.physics.persistence;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import com.goo.goo_lib.common.physics.api.PhysicsBodyConfig;
import com.mojang.serialization.DataResult;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * World {@link SavedData} that persists bodies marked {@code persistent = true}.
 */
public final class PhysicsSavedData extends SavedData {
    private static final String DATA_NAME = GooLib.MOD_ID + "_physics";
    private static final String KEY_BODIES = "bodies";

    private List<PhysicsBodyConfig> savedBodies = new ArrayList<>();

    public static PhysicsSavedData getOrCreate(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new Factory<>(PhysicsSavedData::new, PhysicsSavedData::load),
                DATA_NAME
        );
    }

    public List<PhysicsBodyConfig> getSavedBodies() {
        return savedBodies;
    }

    public void updateFromWorld(Collection<PhysicsBody> bodies) {
        List<PhysicsBodyConfig> next = new ArrayList<>();
        for (PhysicsBody body : bodies) {
            if (!body.isRemoved() && body.getConfig().persistent()) {
                next.add(body.snapshotConfig());
            }
        }
        this.savedBodies = next;
        setDirty();
    }

    private static PhysicsSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        PhysicsSavedData data = new PhysicsSavedData();
        if (tag.contains(KEY_BODIES, Tag.TAG_LIST)) {
            ListTag list = tag.getList(KEY_BODIES, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                DataResult<PhysicsBodyConfig> parsed = PhysicsBodyConfig.CODEC.parse(NbtOps.INSTANCE, list.getCompound(i));
                parsed.resultOrPartial(err -> GooLib.LOGGER.warn("Failed to parse saved PhysicsBodyConfig: {}", err))
                        .ifPresent(data.savedBodies::add);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (PhysicsBodyConfig cfg : savedBodies) {
            PhysicsBodyConfig.CODEC.encodeStart(NbtOps.INSTANCE, cfg)
                    .resultOrPartial(err -> GooLib.LOGGER.warn("Failed to encode PhysicsBodyConfig: {}", err))
                    .ifPresent(list::add);
        }
        tag.put(KEY_BODIES, list);
        return tag;
    }
}
