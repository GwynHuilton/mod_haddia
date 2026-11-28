package com.razlom.boon;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.razlom.Razlom;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Дары из датапака: data/&lt;ns&gt;/razlom_boons/*.json. Новые комбинации эффектов добавляются без кода. */
public final class BoonRegistry extends SimpleJsonResourceReloadListener {
    public static final BoonRegistry INSTANCE = new BoonRegistry();
    private static volatile Map<String, BoonDef> boons = Map.of();

    private BoonRegistry() {
        super(new Gson(), "razlom_boons");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> map, ResourceManager rm, ProfilerFiller profiler) {
        Map<String, BoonDef> out = new LinkedHashMap<>();
        map.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            String id = e.getKey().toString();
            try {
                out.put(id, BoonDef.parse(id, e.getValue().getAsJsonObject()));
            } catch (Exception ex) {
                Razlom.LOG.error("Razlom: bad boon {}: {}", id, ex.getMessage());
            }
        });
        boons = java.util.Collections.unmodifiableMap(out);
        Razlom.LOG.info("Razlom: loaded {} boons", boons.size());
    }

    /** Загрузить сразу из менеджера ресурсов сервера (если событие перезагрузки данных не пришло). */
    public void loadNow(ResourceManager rm) {
        apply(prepare(rm, net.minecraft.util.profiling.InactiveProfiler.INSTANCE), rm, net.minecraft.util.profiling.InactiveProfiler.INSTANCE);
    }

    public static Collection<BoonDef> all() {
        return boons.values();
    }

    @Nullable
    public static BoonDef get(String id) {
        return boons.get(id);
    }
}
