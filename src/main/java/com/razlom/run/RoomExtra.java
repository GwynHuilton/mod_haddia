package com.razlom.run;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.razlom.RazlomConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Расширенные поля раскладки (ROOMS_PLAN шаг 2, ROOMS_DESIGN раздел 8).
 * <pre>
 * "type": "combat|entry|forge|trial|rest|shop|boss", "theme": "necropolis", "mirror": true,
 * "arches": [[x, z]], "doors": [[x, z]], "side_drains": true, "glows": [[x, y, z, size, "FF8A3C"]],
 * "hazards": [{"type": "press", "pos": [x, z], "dir": "north"}],
 * "encounter": [{"pattern": "pincer", "enemies": {"imp": 4, "founder": 1}}]
 * </pre>
 */
public record RoomExtra(String type, String theme, boolean mirror, List<int[]> arches, List<int[]> doors,
                        List<Glow> glows, List<Hazard> hazards, List<Wave> encounter, List<Decor> decor,
                        List<String> next, boolean start, boolean sideDrains, Map<Integer, Route> routes, List<Wave> lateEncounter, int[] healingPoint, List<Wall> walls, List<FloorArea> memorySectors, List<FloorMark> floorMarks) {

    public static final Set<String> TYPES = Set.of("combat", "entry", "forge", "trial", "rest", "shop", "boss", "inferno");
    public static final Set<String> HAZARDS = Set.of("press", PressCrypt.PRESS, "pillar", "urn", "slag", "steam", "bell", "rod", "edge", "conduit", "casting_mold", "valve", "relay");
    public static final Set<String> PATTERNS = Set.of("pincer", "ambush", "cover", "swarm", "hunt", "flank_hunt", "plain", "west", "east", "crossfire", "guarded_crossfire", "bridge_pincer", "bridge_north", "bridge_south");
    public static final Set<String> DIRS = Set.of("north", "south", "east", "west");
    /** Не больше 10 врагов одновременно (ТЗ). */
    public static final int MAX_WAVE = 10;

    public record Glow(double x, double y, double z, float size, int rgb) {}
    public record Hazard(String type, int[] pos, String dir) {}
    public record Route(String room, Run.Reward reward, int depth) {
        boolean available(int nextRoom) {
            return (depth == 0 || depth == nextRoom) && RoomLayout.Loader.get(room) != null;
        }
    }

    public record FloorArea(int minX, int minZ, int maxX, int maxZ) {
        boolean contains(int[] pos) {
            return pos[0] >= minX && pos[0] <= maxX && pos[1] >= minZ && pos[1] <= maxZ;
        }

        boolean overlaps(FloorArea other) {
            return minX <= other.maxX && maxX >= other.minX && minZ <= other.maxZ && maxZ >= other.minZ;
        }

        FloorArea mirrored() { return new FloorArea(-maxX, minZ, -minX, maxZ); }
    }

    public record Wall(FloorArea area, int height, net.minecraft.world.level.block.Block block, boolean rack) {
        Wall mirrored() { return new Wall(area.mirrored(), height, block, rack); }
    }
    public record FloorMark(FloorArea area, net.minecraft.world.level.block.Block block) {
        FloorMark mirrored() { return new FloorMark(area.mirrored(), block); }
    }
    public record Wave(String pattern, Map<String, Integer> enemies) {}
    /** Модель декора (DecorModel.IDS) в точке [x, z] на полу, фасадом в сторону facing. */
    public record Decor(String model, int[] pos, String facing) {}

    public static final RoomExtra DEFAULT = new RoomExtra("combat", "necropolis", false, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), true, false, Map.of(), List.of(), null, List.of(), List.of(), List.of());

    static RoomExtra parse(JsonObject j, int half, int inner, int wallHeight) {
        String type = oneOf(GsonHelper.getAsString(j, "type", "combat"), TYPES, "type");
        String theme = GsonHelper.getAsString(j, "theme", "necropolis");
        boolean mirror = GsonHelper.getAsBoolean(j, "mirror", false);

        // арки и двери стоят в стенах — допускаем до ±half
        List<int[]> arches = pts(j, "arches", half), doors = pts(j, "doors", half);

        List<Glow> glows = new ArrayList<>();
        if (j.has("glows")) for (JsonElement e : GsonHelper.getAsJsonArray(j, "glows")) {
            var a = e.getAsJsonArray();
            if (a.size() != 5) throw new IllegalArgumentException("glows: нужно [x, y, z, размер, \"RRGGBB\"]");
            double x = a.get(0).getAsDouble(), y = a.get(1).getAsDouble(), z = a.get(2).getAsDouble();
            if (Math.abs(x) > half + 4 || Math.abs(z) > half + 4 || y < -8 || y > wallHeight + 12)
                throw new IllegalArgumentException("glows: точка " + x + "," + y + "," + z + " далеко от комнаты");
            float size = a.get(3).getAsFloat();
            if (size < 0.25f || size > 8f) throw new IllegalArgumentException("glows: размер 0.25..8");
            String hex = a.get(4).getAsString();
            if (!hex.matches("[0-9A-Fa-f]{6}")) throw new IllegalArgumentException("glows: цвет как \"FF8A3C\"");
            glows.add(new Glow(x, y, z, size, Integer.parseInt(hex, 16)));
        }

        List<Hazard> hazards = new ArrayList<>();
        if (j.has("hazards")) for (JsonElement e : GsonHelper.getAsJsonArray(j, "hazards")) {
            JsonObject h = e.getAsJsonObject();
            String t = oneOf(GsonHelper.getAsString(h, "type"), HAZARDS, "hazards.type");
            var a = GsonHelper.getAsJsonArray(h, "pos");
            if (a.size() != 2) throw new IllegalArgumentException("hazards.pos: нужно [x, z]");
            int[] pos = {a.get(0).getAsInt(), a.get(1).getAsInt()};
            if (Math.abs(pos[0]) > inner || Math.abs(pos[1]) > inner)
                throw new IllegalArgumentException("hazards: точка " + pos[0] + "," + pos[1] + " вне комнаты (±" + inner + ")");
            if ("pillar".equals(t) && (wallHeight < 4 || Math.abs(pos[0]) + 5 > inner || pos[1] + 1 > inner))
                throw new IllegalArgumentException("hazards: обвал опоры выходит за пределы комнаты");
            if ("bell".equals(t) && wallHeight < 6)
                throw new IllegalArgumentException("hazards: для колокола нужно 6 блоков по высоте");
            if ("casting_mold".equals(t) && wallHeight < 7)
                throw new IllegalArgumentException("hazards: для подвешенной изложницы нужно 7 блоков по высоте");
            String dir = oneOf(GsonHelper.getAsString(h, "dir", "north"), DIRS, "hazards.dir");
            Hazard hazard = new Hazard(t, pos, dir);
            if (PressCrypt.PRESS.equals(t)) {
                var pedal = PressCrypt.pedal(net.minecraft.core.BlockPos.ZERO.offset(pos[0], 0, pos[1]),
                        net.minecraft.core.Direction.byName(dir));
                if (wallHeight < 5 || Math.abs(pedal.getX()) > inner || Math.abs(pedal.getZ()) > inner)
                    throw new IllegalArgumentException("hazards: пресс и педаль должны помещаться в комнате");
            }
            if (ArenaDevice.isDevice(t)) {
                var end = new ArenaDevice(net.minecraft.core.BlockPos.ZERO.offset(pos[0], 0, pos[1]), hazard).shape;
                var point = end instanceof com.razlom.combat.AttackShape.Line line
                        ? new net.minecraft.world.phys.Vec3(line.ex(), line.y(), line.ez()) : end.center();
                double width = end instanceof com.razlom.combat.AttackShape.Line line ? line.halfWidth() : end.reach();
                if (Math.max(Math.abs(point.x - 0.5), Math.abs(point.z - 0.5)) + width > half
                        || hazards.stream().anyMatch(other -> java.util.Arrays.equals(other.pos(), pos))) {
                    throw new IllegalArgumentException("hazards: устройство выходит за границу или пересекает другую опасность");
                }
            }
            Hazards.LaneKind lane = Hazards.LaneKind.forType(t);
            if (lane != null) {
                var shape = lane.shape(net.minecraft.core.BlockPos.ZERO, hazard);
                double x = Math.max(Math.abs(shape.sx() - 0.5), Math.abs(shape.ex() - 0.5));
                double z = Math.max(Math.abs(shape.sz() - 0.5), Math.abs(shape.ez() - 0.5));
                if (Math.max(x, z) + shape.halfWidth() > half) {
                    throw new IllegalArgumentException("hazards: полоса " + t + " выходит за край пола");
                }
            }
            hazards.add(hazard);
        }

        List<Wave> encounter = waves(j, "encounter", inner);
        List<Wave> lateEncounter = waves(j, "late_encounter", inner);
        List<int[]> healing = pts(j, "healing_points", inner);
        if (healing.size() > 1) throw new IllegalArgumentException("healing_points: одна точка на комнату");
        List<Decor> decor = new ArrayList<>();
        if (j.has("decor")) for (JsonElement e : GsonHelper.getAsJsonArray(j, "decor")) {
            JsonObject d = e.getAsJsonObject();
            String model = GsonHelper.getAsString(d, "model");
            if (!com.razlom.world.DecorModel.IDS.contains(model))
                throw new IllegalArgumentException("decor: нет модели " + model + " (есть " + com.razlom.world.DecorModel.IDS + ")");
            var a = GsonHelper.getAsJsonArray(d, "pos");
            int[] pos = {a.get(0).getAsInt(), a.get(1).getAsInt()};
            if (Math.abs(pos[0]) > half || Math.abs(pos[1]) > half)
                throw new IllegalArgumentException("decor: точка " + pos[0] + "," + pos[1] + " вне комнаты (±" + half + ")");
            decor.add(new Decor(model, pos, oneOf(GsonHelper.getAsString(d, "facing", "south"), DIRS, "decor.facing")));
        }
        // следующая комната: id раскладок (одна выбирается случайно); пусто — выход ведёт к победе
        List<String> next = new ArrayList<>();
        if (j.has("next")) for (JsonElement e : GsonHelper.getAsJsonArray(j, "next")) next.add(e.getAsString());
        Map<Integer, Route> routes = new LinkedHashMap<>();
        if (j.has("routes")) for (JsonElement e : GsonHelper.getAsJsonArray(j, "routes")) {
            JsonObject route = e.getAsJsonObject();
            int door = GsonHelper.getAsInt(route, "door");
            if (door < 0 || door >= doors.size() || routes.containsKey(door)) {
                throw new IllegalArgumentException("routes: неверный или повторный индекс двери " + door);
            }
            String room = ResourceLocation.parse(GsonHelper.getAsString(route, "room")).toString();
            Run.Reward reward = switch (GsonHelper.getAsString(route, "reward")) {
                case "boon" -> Run.Reward.BOON;
                case "gold" -> Run.Reward.GOLD;
                case "rare_boon" -> Run.Reward.RARE_BOON;
                case "item" -> Run.Reward.ITEM;
                default -> throw new IllegalArgumentException("routes.reward: допустимо boon, rare_boon, gold или item");
            };
            int depth = GsonHelper.getAsInt(route, "depth", 0);
            if (depth < 0 || depth > Run.FLOOR_ROOMS) throw new IllegalArgumentException("routes.depth: вне этажа");
            routes.put(door, new Route(room, reward, depth));
        }
        List<Wall> walls = new ArrayList<>();
        if (j.has("walls")) for (JsonElement e : GsonHelper.getAsJsonArray(j, "walls")) {
            JsonObject wall = e.getAsJsonObject();
            FloorArea area = area(GsonHelper.getAsJsonArray(wall, "bounds"), inner, "walls");
            int height = GsonHelper.getAsInt(wall, "height");
            if (height < 1 || height > wallHeight || (area.minX != area.maxX && area.minZ != area.maxZ))
                throw new IllegalArgumentException("walls: нужен прямой отрезок высотой 1.." + wallHeight);
            var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .getOptional(ResourceLocation.parse(GsonHelper.getAsString(wall, "block")))
                    .orElseThrow(() -> new IllegalArgumentException("walls: неизвестный блок"));
            String style = oneOf(GsonHelper.getAsString(wall, "style", "plain"), Set.of("plain", "rack"), "walls.style");
            walls.add(new Wall(area, height, block, "rack".equals(style)));
        }
        List<FloorArea> sectors = new ArrayList<>();
        if (j.has("memory_sectors")) for (JsonElement e : GsonHelper.getAsJsonArray(j, "memory_sectors")) {
            FloorArea area = area(e.getAsJsonArray(), inner, "memory_sectors");
            if (sectors.stream().anyMatch(area::overlaps)) throw new IllegalArgumentException("memory_sectors: зоны пересекаются");
            sectors.add(area);
        }
        List<FloorMark> marks = new ArrayList<>();
        if (j.has("floor_marks")) for (JsonElement e : GsonHelper.getAsJsonArray(j, "floor_marks")) {
            JsonObject mark = e.getAsJsonObject();
            FloorArea area = area(GsonHelper.getAsJsonArray(mark, "bounds"), inner, "floor_marks");
            var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .getOptional(ResourceLocation.parse(GsonHelper.getAsString(mark, "block")))
                    .orElseThrow(() -> new IllegalArgumentException("floor_marks: неизвестный блок"));
            if (!net.minecraft.world.level.block.Block.isShapeFullBlock(block.defaultBlockState()
                    .getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO))) {
                throw new IllegalArgumentException("floor_marks: для разметки пола нужен полный блок");
            }
            marks.add(new FloorMark(area, block));
        }
        // может ли забег начаться с этой комнаты
        boolean start = GsonHelper.getAsBoolean(j, "start", true);
        return new RoomExtra(type, theme, mirror, arches, doors, List.copyOf(glows), List.copyOf(hazards), List.copyOf(encounter), List.copyOf(decor),
                List.copyOf(next), start, GsonHelper.getAsBoolean(j, "side_drains", false), Map.copyOf(routes), lateEncounter, healing.isEmpty() ? null : healing.getFirst(),
                List.copyOf(walls), List.copyOf(sectors), List.copyOf(marks));
    }

    /** Зеркально по оси X (запад ↔ восток). */
    public RoomExtra mirrored() {
        return new RoomExtra(type, theme, mirror, mx(arches), mx(doors),
                glows.stream().map(g -> new Glow(-g.x(), g.y(), g.z(), g.size(), g.rgb())).toList(),
                hazards.stream().map(h -> new Hazard(h.type(), mx(h.pos()), mirrorDir(h.dir()))).toList(),
                mirrorWaves(encounter),
                decor.stream().map(d -> new Decor(d.model(), mx(d.pos()), mirrorDir(d.facing()))).toList(), next, start, sideDrains, routes, mirrorWaves(lateEncounter),
                healingPoint == null ? null : mx(healingPoint), walls.stream().map(Wall::mirrored).toList(),
                memorySectors.stream().map(FloorArea::mirrored).toList(), floorMarks.stream().map(FloorMark::mirrored).toList());
    }

    public List<Wave> encounterForRoom(int room) {
        return room >= 4 && !lateEncounter.isEmpty() ? lateEncounter : encounter;
    }

    private static List<Wave> mirrorWaves(List<Wave> waves) {
        return waves.stream().map(w -> new Wave(
                w.pattern().equals("west") ? "east" : w.pattern().equals("east") ? "west" : w.pattern(),
                w.enemies())).toList();
    }

    private static List<Wave> waves(JsonObject j, String key, int inner) {
        List<Wave> encounter = new ArrayList<>();
        if (j.has(key)) for (JsonElement e : GsonHelper.getAsJsonArray(j, key)) {
            JsonObject w = e.getAsJsonObject();
            String pattern = oneOf(GsonHelper.getAsString(w, "pattern", "plain"), PATTERNS, "encounter.pattern");
            if ((pattern.equals("west") || pattern.equals("east")) && pts(j, "spawns", inner).stream()
                    .noneMatch(p -> pattern.equals("west") ? p[0] < 0 : p[0] > 0))
                throw new IllegalArgumentException("encounter: нет точек спавна для стороны " + pattern);
            Map<String, Integer> enemies = new LinkedHashMap<>();
            int total = 0;
            for (var en : GsonHelper.getAsJsonObject(w, "enemies").entrySet()) {
                if (!RazlomConfig.ENEMY_KEYS.contains(en.getKey()))
                    throw new IllegalArgumentException("encounter: нет врага " + en.getKey() + " (есть " + RazlomConfig.ENEMY_KEYS + ")");
                int n = en.getValue().getAsInt();
                if (n < 1) throw new IllegalArgumentException("encounter: количество от 1");
                enemies.put(en.getKey(), n);
                total += n;
            }
            if (total < 1 || total > MAX_WAVE) throw new IllegalArgumentException("encounter: в волне 1.." + MAX_WAVE + " врагов, указано " + total);
            encounter.add(new Wave(pattern, Map.copyOf(enemies)));
        }
        return List.copyOf(encounter);
    }

    static int[] mx(int[] p) {
        return new int[]{-p[0], p[1]};
    }

    static List<int[]> mx(List<int[]> list) {
        return list.stream().map(RoomExtra::mx).toList();
    }

    private static String mirrorDir(String d) {
        return switch (d) {
            case "east" -> "west";
            case "west" -> "east";
            default -> d;
        };
    }

    private static String oneOf(String v, Set<String> allowed, String what) {
        String s = v.toLowerCase(Locale.ROOT);
        if (!allowed.contains(s)) throw new IllegalArgumentException(what + ": \"" + v + "\" — допустимо " + allowed);
        return s;
    }

    private static FloorArea area(com.google.gson.JsonArray a, int limit, String field) {
        if (a.size() != 4) throw new IllegalArgumentException(field + ": нужны [x0, z0, x1, z1]");
        int x0 = a.get(0).getAsInt(), z0 = a.get(1).getAsInt(), x1 = a.get(2).getAsInt(), z1 = a.get(3).getAsInt();
        if (x0 > x1 || z0 > z1 || x0 < -limit || z0 < -limit || x1 > limit || z1 > limit)
            throw new IllegalArgumentException(field + ": неверные границы");
        return new FloorArea(x0, z0, x1, z1);
    }

    private static List<int[]> pts(JsonObject j, String key, int lim) {
        List<int[]> list = new ArrayList<>();
        if (!j.has(key)) return list;
        for (JsonElement e : GsonHelper.getAsJsonArray(j, key)) {
            var a = e.getAsJsonArray();
            if (a.size() != 2) throw new IllegalArgumentException(key + ": точка должна быть [x, z]");
            int[] p = {a.get(0).getAsInt(), a.get(1).getAsInt()};
            if (Math.abs(p[0]) > lim || Math.abs(p[1]) > lim)
                throw new IllegalArgumentException(key + ": точка " + p[0] + "," + p[1] + " вне комнаты (±" + lim + ")");
            list.add(p);
        }
        return List.copyOf(list);
    }
}
