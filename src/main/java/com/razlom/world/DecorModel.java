package com.razlom.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Модели декора из Blockbench (tools/convert_decor.py): общие для сервера (клетки барьеров) и клиента (рендер).
 * Индекс в IDS хранится в состоянии блока-якоря, поэтому порядок не менять — только дописывать в конец.
 */
public final class DecorModel {
    public static final List<String> IDS = List.of("gate", "column", "furnace", "brazier", "wall_bay",
            "archive_plaque", "archive_erased", "erasure_altar", "ossuary_bell", "casting_mold", "press_mask", "press_mask_cracked");

    /** Грань: uv 0..1, поворот, индекс текстуры. */
    public record Face(int dir, float u0, float v0, float u1, float v1, int rot, int tex) {}
    public record Cube(float[] from, float[] to, boolean emissive, String group, Face[] faces) {}

    public final String id;
    public final List<ResourceLocation> textures = new ArrayList<>();
    public final float[] min, max;
    public final List<Cube> cubes = new ArrayList<>();
    public final List<int[]> cells = new ArrayList<>();
    private final List<Cube> closedCubes, openCubes;
    private final List<GateMesh.Patch> closedGateMesh, openGateMesh;

    private static final Map<String, DecorModel> CACHE = new HashMap<>();

    private DecorModel(JsonObject o) {
        id = o.get("id").getAsString();
        for (JsonElement t : o.getAsJsonArray("textures")) textures.add(ResourceLocation.parse(t.getAsString()));
        min = vec(o.getAsJsonArray("min"));
        max = vec(o.getAsJsonArray("max"));
        for (JsonElement el : o.getAsJsonArray("cubes")) {
            JsonObject c = el.getAsJsonObject();
            JsonArray uv = c.getAsJsonArray("uv");
            Face[] faces = new Face[6];
            for (int i = 0; i < 6; i++) {
                if (uv.get(i).isJsonNull()) continue;
                JsonArray a = uv.get(i).getAsJsonArray();
                faces[i] = new Face(i, a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat(), a.get(3).getAsFloat(),
                        a.get(4).getAsInt(), a.get(5).getAsInt());
            }
            cubes.add(new Cube(vec(c.getAsJsonArray("f")), vec(c.getAsJsonArray("t")), c.get("e").getAsInt() == 1,
                    c.has("g") ? c.get("g").getAsString() : "", faces));
        }
        boolean gate = "gate".equals(id);
        boolean mold = "casting_mold".equals(id);
        closedCubes = mold ? cubes.stream().filter(c -> !"mold_broken".equals(c.group()) && !"mold_glow".equals(c.group())).toList() : cubes;
        openCubes = gate ? cubes.stream().filter(DecorModel::staysWhenGateOpens).toList()
                : mold ? cubes.stream().filter(c -> !"mold_intact".equals(c.group())).toList() : cubes;
        closedGateMesh = gate ? GateMesh.build(cubes) : List.of();
        openGateMesh = gate ? GateMesh.build(openCubes) : List.of();
        for (JsonElement el : o.getAsJsonArray("cells")) {
            JsonArray a = el.getAsJsonArray();
            cells.add(new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()});
        }
    }

    public List<Cube> cubes(boolean open) {
        return open ? openCubes : closedCubes;
    }

    public List<GateMesh.Patch> gateMesh(boolean open) {
        return open ? openGateMesh : closedGateMesh;
    }

    private static boolean staysWhenGateOpens(Cube cube) {
        if ("left_leaf".equals(cube.group()) || "right_leaf".equals(cube.group())) return false;
        // Опускаем порог и перекрытия внутри проёма 3×3. Координаты модели заданы в шестнадцатых блока.
        return cube.to()[0] <= -24 || cube.from()[0] >= 24 || cube.to()[1] <= 0 || cube.from()[1] >= 48;
    }

    private static float[] vec(JsonArray a) {
        return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }

    public static synchronized DecorModel get(String id) {
        return CACHE.computeIfAbsent(id, k -> {
            String path = "/assets/razlom/decor/" + k + ".json";
            try (var in = DecorModel.class.getResourceAsStream(path)) {
                if (in == null) throw new IllegalStateException("нет " + path);
                return new DecorModel(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (java.io.IOException e) {
                throw new IllegalStateException("не прочитать " + path, e);
            }
        });
    }

    public static DecorModel byIndex(int i) {
        return get(IDS.get(Math.floorMod(i, IDS.size())));
    }

    /** Поворот локальной клетки/точки (x, z) для фасада: south 0°, east 90°, north 180°, west 270°. */
    public static int[] rotate(int x, int z, int quarter) {
        return switch (Math.floorMod(quarter, 4)) {
            case 1 -> new int[]{z, -x};
            case 2 -> new int[]{-x, -z};
            case 3 -> new int[]{-z, x};
            default -> new int[]{x, z};
        };
    }

    /** Поворот локальной точки как у модели (south 0, east 1, north 2, west 3). */
    public static float[] rot(float x, float z, int q) {
        return switch (Math.floorMod(q, 4)) {
            case 1 -> new float[]{z, -x};
            case 2 -> new float[]{-x, -z};
            case 3 -> new float[]{-z, x};
            default -> new float[]{x, z};
        };
    }

    /** Тёплые огни моделей (локально, блоки): x, y, z, размер ореола, цвет. Пламя в bbmodel — только превью. */
    public static float[][] fires(String id) {
        return switch (id) {
            case "brazier" -> new float[][]{{0, 2.6f, 0, 2.8f, 0xFF8A3C}, {0, 3.0f, 0, 1.2f, 0xFFD27A}};
            case "furnace" -> new float[][]{{-1.6f, 1.6f, 1.4f, 2.6f, 0xFF7A2C}, {1.6f, 1.6f, 1.4f, 2.6f, 0xFF7A2C}};
            default -> new float[0][];
        };
    }

    /** Наибольший вынос модели от якоря по горизонтали, блоков. */
    public float reach() {
        float r = 0;
        for (int i : new int[]{0, 2}) r = Math.max(r, Math.max(Math.abs(min[i]), Math.abs(max[i])));
        return r + 1;
    }
}
