package com.razlom.run;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.razlom.Razlom;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Раскладка комнаты из data/&lt;ns&gt;/razlom_rooms/*.json: размер, колонны, точки спавна, вход.
 * Координаты — смещения от центра комнаты. Комната строится кодом ({@link ArenaBuilder}).
 */
public record RoomLayout(String id, int size, int wallHeight, Block floor, Block floorAccent, Block wall, Block light,
                         Block pillar, int pillarHeight, List<int[]> pillars, List<int[]> spawns, int[] entry,
                         RoomExtra extra) {

    /** Зеркальная копия по оси X (если в JSON "mirror": true, забег выбирает её в половине случаев). */
    public RoomLayout mirrored() {
        return new RoomLayout(id, size, wallHeight, floor, floorAccent, wall, light, pillar, pillarHeight,
                RoomExtra.mx(pillars), RoomExtra.mx(spawns), RoomExtra.mx(entry), extra.mirrored());
    }

    public int half() {
        return size / 2;
    }

    public static RoomLayout parse(String id, JsonObject j) {
        int size = GsonHelper.getAsInt(j, "size");
        if (size < 15 || size > 37) throw new IllegalArgumentException("size должен быть 15..37");
        int wallHeight = GsonHelper.getAsInt(j, "wall_height", 5);
        if (wallHeight < 3 || wallHeight > 12) throw new IllegalArgumentException("wall_height должен быть 3..12");
        int pillarHeight = GsonHelper.getAsInt(j, "pillar_height", 4);
        // фонарь на колонне ставится на pillar_height+1 — он должен попасть в объём очистки (до wall_height+1)
        if (pillarHeight < 1 || pillarHeight > wallHeight) throw new IllegalArgumentException("pillar_height должен быть 1..wall_height");
        int inner = size / 2 - 1; // колонны, спавны и вход — внутри комнаты, не на стенах
        List<int[]> pillars = points(j, "pillars"), spawns = points(j, "spawns");
        int[] entry = pointsOrDefault(j, "entry", new int[]{0, size / 2 - 2});
        for (int[] p : pillars) inside(p, inner, "pillars");
        for (int[] p : spawns) inside(p, inner, "spawns");
        inside(entry, inner, "entry");
        if (spawns.isEmpty()) throw new IllegalArgumentException("нужна хотя бы одна точка spawns");
        for (int[] p : pillars) {
            if (p[0] == 0 && p[1] == 0) throw new IllegalArgumentException("колонна в центре закрыла бы дар и портал");
            for (int[] s : spawns) if (s[0] == p[0] && s[1] == p[1]) throw new IllegalArgumentException("спавн внутри колонны " + p[0] + "," + p[1]);
            if (entry[0] == p[0] && entry[1] == p[1]) throw new IllegalArgumentException("вход внутри колонны");
        }
        RoomExtra extra = RoomExtra.parse(j, size / 2, inner, wallHeight);
        for (var wall : extra.walls()) {
            var area = wall.area();
            if (area.contains(entry) || area.contains(new int[]{0, 0}) || spawns.stream().anyMatch(area::contains)
                    || extra.hazards().stream().anyMatch(hazard -> area.contains(hazard.pos()))
                    || extra.doors().stream().anyMatch(door -> {
                        boolean alongX = Math.abs(door[1]) >= Math.abs(door[0]);
                        for (int depth = 0; depth <= 3; depth++) for (int w = -1; w <= 1; w++) {
                            int x = door[0] + (alongX ? w : -depth * Integer.signum(door[0]));
                            int z = door[1] + (alongX ? -depth * Integer.signum(door[1]) : w);
                            if (area.contains(new int[]{x, z})) return true;
                        }
                        return false;
                    })) throw new IllegalArgumentException("walls: стеллаж перекрывает вход, выход или точку боя");
        }
        int[] healingPoint = extra.healingPoint();
        if (healingPoint != null && pillars.stream().anyMatch(point -> java.util.Arrays.equals(point, healingPoint))) {
            throw new IllegalArgumentException("точка лечения внутри колонны");
        }
        return new RoomLayout(id, size,
                wallHeight,
                block(j, "floor", Blocks.POLISHED_BLACKSTONE_BRICKS),
                block(j, "floor_accent", Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS),
                block(j, "wall", Blocks.BLACKSTONE),
                block(j, "light", Blocks.SHROOMLIGHT),
                block(j, "pillar", Blocks.POLISHED_BASALT),
                pillarHeight, pillars, spawns, entry,
                extra);
    }

    private static void inside(int[] p, int inner, String what) {
        if (Math.abs(p[0]) > inner || Math.abs(p[1]) > inner) {
            throw new IllegalArgumentException(what + ": точка " + p[0] + "," + p[1] + " вне комнаты (допустимо ±" + inner + ")");
        }
    }

    private static Block block(JsonObject j, String key, Block def) {
        if (!j.has(key)) return def;
        ResourceLocation rl = ResourceLocation.parse(GsonHelper.getAsString(j, key));
        return BuiltInRegistries.BLOCK.getOptional(rl).orElseThrow(() -> new IllegalArgumentException("нет блока " + rl));
    }

    private static List<int[]> points(JsonObject j, String key) {
        List<int[]> list = new ArrayList<>();
        if (!j.has(key)) return list;
        for (JsonElement e : GsonHelper.getAsJsonArray(j, key)) {
            JsonArray a = e.getAsJsonArray();
            if (a.size() != 2) throw new IllegalArgumentException(key + ": точка должна быть [x, z]");
            list.add(new int[]{a.get(0).getAsInt(), a.get(1).getAsInt()});
        }
        return List.copyOf(list);
    }

    private static int[] pointsOrDefault(JsonObject j, String key, int[] def) {
        if (!j.has(key)) return def;
        JsonArray a = GsonHelper.getAsJsonArray(j, key);
        if (a.size() != 2) throw new IllegalArgumentException(key + ": точка должна быть [x, z]");
        return new int[]{a.get(0).getAsInt(), a.get(1).getAsInt()};
    }

    /** Загрузчик раскладок. */
    public static final class Loader extends SimpleJsonResourceReloadListener {
        public static final Loader INSTANCE = new Loader();
        private static volatile Map<String, RoomLayout> layouts = Map.of();

        private Loader() {
            super(new Gson(), "razlom_rooms");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> map, ResourceManager rm, ProfilerFiller profiler) {
            Map<String, RoomLayout> out = new LinkedHashMap<>();
            map.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
                try {
                    out.put(e.getKey().toString(), parse(e.getKey().toString(), e.getValue().getAsJsonObject()));
                } catch (Exception ex) {
                    Razlom.LOG.error("Razlom: bad room layout {}: {}", e.getKey(), ex.getMessage());
                }
            });
            layouts = Collections.unmodifiableMap(out);
            Razlom.LOG.info("Razlom: loaded {} room layouts", layouts.size());
        }

        /** Загрузить сразу из менеджера ресурсов сервера (если событие перезагрузки данных не пришло). */
        public void loadNow(ResourceManager rm) {
            apply(prepare(rm, net.minecraft.util.profiling.InactiveProfiler.INSTANCE), rm, net.minecraft.util.profiling.InactiveProfiler.INSTANCE);
        }

        @Nullable
        public static RoomLayout get(String id) {
            return layouts.get(id);
        }

        /** Раскладки, с которых может начаться забег ("start": true, по умолчанию). */
        public static List<RoomLayout> starts() {
            return all().stream().filter(l -> l.extra().start()).toList();
        }

        public static List<RoomLayout> all() {
            return List.copyOf(layouts.values());
        }

        /** Запасная раскладка, если датапак пуст. */
        public static RoomLayout fallback() {
            return new RoomLayout("razlom:fallback", 21, 5, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS,
                    Blocks.BLACKSTONE, Blocks.SHROOMLIGHT, Blocks.POLISHED_BASALT, 4,
                    List.of(new int[]{-5, -5}, new int[]{5, -5}, new int[]{-5, 5}, new int[]{5, 5}),
                    List.of(new int[]{-8, -8}, new int[]{8, -8}, new int[]{0, -8}, new int[]{-8, 0}, new int[]{8, 0}, new int[]{-8, 4}, new int[]{8, 4}),
                    new int[]{0, 8}, RoomExtra.DEFAULT);
        }
    }
}
