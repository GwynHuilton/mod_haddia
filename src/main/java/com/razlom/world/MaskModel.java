package com.razlom.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Данные маски из art/razlom-funeral-mask.bbmodel (конвертер tools/convert_bbmodel.py). Общие для сервера и клиента. */
public final class MaskModel {
    public record Cube(float[] from, float[] to, boolean emissive, float[][] uv) {}

    public static final String PATH = "/assets/razlom/decor/funeral_mask.json";
    private static MaskModel instance;

    public final List<net.minecraft.resources.ResourceLocation> textures = new ArrayList<>();
    public final float z0, scale;
    public final List<Cube> cubes = new ArrayList<>();
    public final List<int[]> cells = new ArrayList<>();

    private MaskModel(JsonObject o) {
        for (JsonElement t : o.getAsJsonArray("textures")) textures.add(net.minecraft.resources.ResourceLocation.parse(t.getAsString()));
        z0 = o.get("z0").getAsFloat();
        scale = o.get("s").getAsFloat();
        for (JsonElement el : o.getAsJsonArray("cubes")) {
            JsonObject c = el.getAsJsonObject();
            float[][] uv = new float[6][];
            JsonArray faces = c.getAsJsonArray("uv");
            for (int i = 0; i < 6; i++) {
                if (faces.get(i).isJsonNull()) continue;
                JsonArray a = faces.get(i).getAsJsonArray();
                uv[i] = new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat(), a.get(3).getAsFloat(), a.get(4).getAsFloat(), a.get(5).getAsFloat()};
            }
            cubes.add(new Cube(vec(c.getAsJsonArray("f")), vec(c.getAsJsonArray("t")), c.get("e").getAsInt() == 1, uv));
        }
        for (JsonElement el : o.getAsJsonArray("cells")) {
            JsonArray a = el.getAsJsonArray();
            cells.add(new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()});
        }
    }

    private static float[] vec(JsonArray a) { return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()}; }

    public static synchronized MaskModel get() {
        if (instance == null) {
            try (var in = MaskModel.class.getResourceAsStream(PATH)) {
                if (in == null) throw new IllegalStateException("нет " + PATH);
                instance = new MaskModel(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (java.io.IOException e) {
                throw new IllegalStateException("не прочитать " + PATH, e);
            }
        }
        return instance;
    }
}
