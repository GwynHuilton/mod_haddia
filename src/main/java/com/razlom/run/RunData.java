package com.razlom.run;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Map;

/**
 * Сохраняемое состояние мода в мире: построен ли хаб и какие участки сетки заняты блоками забегов.
 * Нужно, чтобы при запуске сервера очистить незавершённые забеги.
 */
public final class RunData extends SavedData {
    public static final String NAME = "razlom";
    public boolean hubBuilt;
    public int hubSafetyVersion;
    /** Индекс участка → объём, где стоят блоки комнаты. */
    public final Map<Integer, AABB> dirtySlots = new HashMap<>();

    public static RunData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(RunData::new, RunData::load, null), NAME);
    }

    private static RunData load(CompoundTag tag, HolderLookup.Provider provider) {
        RunData d = new RunData();
        d.hubBuilt = tag.getBoolean("HubBuilt");
        d.hubSafetyVersion = tag.getInt("HubSafetyVersion");
        ListTag list = tag.getList("Dirty", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            d.dirtySlots.put(t.getInt("Slot"), new AABB(t.getDouble("X0"), t.getDouble("Y0"), t.getDouble("Z0"),
                    t.getDouble("X1"), t.getDouble("Y1"), t.getDouble("Z1")));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putBoolean("HubBuilt", hubBuilt);
        tag.putInt("HubSafetyVersion", hubSafetyVersion);
        ListTag list = new ListTag();
        dirtySlots.forEach((slot, box) -> {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slot);
            t.putDouble("X0", box.minX); t.putDouble("Y0", box.minY); t.putDouble("Z0", box.minZ);
            t.putDouble("X1", box.maxX); t.putDouble("Y1", box.maxY); t.putDouble("Z1", box.maxZ);
            list.add(t);
        });
        tag.put("Dirty", list);
        return tag;
    }
}
