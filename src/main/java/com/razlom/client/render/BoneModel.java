package com.razlom.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Модель моба из Blockbench (tools/convert_mob.py): кости с осями, кубоиды с UV по граням, анимации.
 * Поворот кости — как в Blockbench (порядок Z, Y, X); ключи анимации: поворот (−x, −y, z), сдвиг (−x, y, z).
 */
public final class BoneModel {
    record Bone(String name, int parent, float[] pivot, float[] rot, List<Integer> children, List<Cube> cubes) {}
    record Cube(float[] from, float[] to, boolean glow, float[][] uv) {}
    record Anim(float length, boolean loop, Map<Integer, Map<String, float[][]>> tracks) {}

    final List<ResourceLocation> textures = new ArrayList<>();
    final List<Bone> bones = new ArrayList<>();
    final List<Integer> roots = new ArrayList<>();
    final Map<String, Anim> anims = new HashMap<>();
    private static final Map<String, BoneModel> CACHE = new HashMap<>();

    private BoneModel(JsonObject o) {
        for (JsonElement t : o.getAsJsonArray("textures")) textures.add(ResourceLocation.parse(t.getAsString()));
        for (JsonElement el : o.getAsJsonArray("bones")) {
            JsonObject b = el.getAsJsonObject();
            int parent = b.get("parent").getAsInt();
            bones.add(new Bone(b.get("name").getAsString(), parent, vec(b.getAsJsonArray("pivot")), vec(b.getAsJsonArray("rot")), new ArrayList<>(), new ArrayList<>()));
            if (parent < 0) roots.add(bones.size() - 1);
            else bones.get(parent).children().add(bones.size() - 1);
        }
        for (JsonElement el : o.getAsJsonArray("cubes")) {
            JsonObject c = el.getAsJsonObject();
            JsonArray uv = c.getAsJsonArray("uv");
            float[][] faces = new float[6][];
            for (int i = 0; i < 6; i++) {
                if (uv.get(i).isJsonNull()) continue;
                JsonArray a = uv.get(i).getAsJsonArray();
                faces[i] = new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat(), a.get(3).getAsFloat(), a.get(4).getAsFloat(), a.get(5).getAsFloat()};
            }
            int b = c.get("b").getAsInt();
            if (b >= 0) bones.get(b).cubes().add(new Cube(vec(c.getAsJsonArray("f")), vec(c.getAsJsonArray("t")), c.get("e").getAsInt() == 1, faces));
        }
        for (var e : o.getAsJsonObject("anims").entrySet()) {
            JsonObject a = e.getValue().getAsJsonObject();
            Map<Integer, Map<String, float[][]>> tracks = new HashMap<>();
            for (var t : a.getAsJsonObject("tracks").entrySet()) {
                Map<String, float[][]> ch = new HashMap<>();
                for (var c : t.getValue().getAsJsonObject().entrySet()) {
                    JsonArray keys = c.getValue().getAsJsonArray();
                    float[][] k = new float[keys.size()][];
                    for (int i = 0; i < k.length; i++) {
                        JsonArray v = keys.get(i).getAsJsonArray();
                        k[i] = new float[]{v.get(0).getAsFloat(), v.get(1).getAsFloat(), v.get(2).getAsFloat(), v.get(3).getAsFloat()};
                    }
                    ch.put(c.getKey(), k);
                }
                tracks.put(Integer.parseInt(t.getKey()), ch);
            }
            anims.put(e.getKey(), new Anim(a.get("length").getAsFloat(), a.get("loop").getAsBoolean(), tracks));
        }
    }

    private static float[] vec(JsonArray a) {
        return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }

    public static synchronized BoneModel get(String id) {
        return CACHE.computeIfAbsent(id, k -> {
            String path = "/assets/razlom/mobs/" + k + ".json";
            try (var in = BoneModel.class.getResourceAsStream(path)) {
                if (in == null) throw new IllegalStateException("нет " + path);
                return new BoneModel(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (java.io.IOException e) {
                throw new IllegalStateException("не прочитать " + path, e);
            }
        });
    }

    /** Значение канала в момент t (линейно); null — канала нет. */
    private static float[] sample(float[][] keys, float t) {
        if (keys == null || keys.length == 0) return null;
        if (t <= keys[0][0]) return new float[]{keys[0][1], keys[0][2], keys[0][3]};
        for (int i = 1; i < keys.length; i++) {
            if (t <= keys[i][0]) {
                float[] a = keys[i - 1], b = keys[i];
                float f = b[0] > a[0] ? (t - a[0]) / (b[0] - a[0]) : 1;
                return new float[]{a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f, a[3] + (b[3] - a[3]) * f};
            }
        }
        float[] l = keys[keys.length - 1];
        return new float[]{l[1], l[2], l[3]};
    }

    /** Рисует модель: 1 ед. = 1 px. anim может быть null; time — секунды от начала анимации. */
    public void render(PoseStack ps, MultiBufferSource buf, String anim, float time, int light, int overlay) {
        Anim a = anim == null ? null : anims.get(anim);
        float t = a == null ? 0 : (a.loop() && a.length() > 0 ? time % a.length() : Math.min(time, a.length()));
        for (int tex = 0; tex < textures.size(); tex++) {
            VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(textures.get(tex)));
            for (int r : roots) bone(ps, vc, r, a, t, light, overlay, tex);
        }
    }

    private void bone(PoseStack ps, VertexConsumer vc, int i, Anim a, float t, int light, int overlay, int tex) {
        Bone b = bones.get(i);
        Map<String, float[][]> tr = a == null ? null : a.tracks().get(i);
        float[] ar = tr == null ? null : sample(tr.get("rotation"), t);
        float[] ap = tr == null ? null : sample(tr.get("position"), t);
        float rx = b.rot()[0] - (ar == null ? 0 : ar[0]), ry = b.rot()[1] - (ar == null ? 0 : ar[1]), rz = b.rot()[2] + (ar == null ? 0 : ar[2]);
        ps.pushPose();
        if (ap != null) ps.translate(-ap[0], ap[1], ap[2]);
        float[] p = b.pivot();
        ps.translate(p[0], p[1], p[2]);
        if (rz != 0) ps.mulPose(Axis.ZP.rotationDegrees(rz));
        if (ry != 0) ps.mulPose(Axis.YP.rotationDegrees(ry));
        if (rx != 0) ps.mulPose(Axis.XP.rotationDegrees(rx));
        ps.translate(-p[0], -p[1], -p[2]);
        PoseStack.Pose pose = ps.last();
        for (Cube c : b.cubes()) cube(vc, pose, c, c.glow() ? LightTexture.FULL_BRIGHT : light, overlay, tex);
        for (int ch : b.children()) bone(ps, vc, ch, a, t, light, overlay, tex);
        ps.popPose();
    }

    private static final float[][] NORMALS = {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    private static void cube(VertexConsumer vc, PoseStack.Pose pose, Cube c, int light, int overlay, int tex) {
        float x0 = c.from()[0], y0 = c.from()[1], z0 = c.from()[2], x1 = c.to()[0], y1 = c.to()[1], z1 = c.to()[2];
        float[][][] q = {
                {{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}},
                {{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}},
                {{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}},
                {{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}},
                {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}},
                {{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}}};
        for (int f = 0; f < 6; f++) {
            float[] uv = c.uv()[f];
            if (uv == null || (int) uv[5] != tex) continue;
            float[][] tc = {{uv[0], uv[1]}, {uv[2], uv[1]}, {uv[2], uv[3]}, {uv[0], uv[3]}};
            int rot = Math.floorMod(Math.round(uv[4] / 90f), 4);
            float[] n = NORMALS[f];
            for (int i = 0; i < 4; i++) {
                float[] p = q[f][i], uvp = tc[(i + rot) % 4];
                vc.addVertex(pose, p[0], p[1], p[2]).setColor(255, 255, 255, 255).setUv(uvp[0], uvp[1])
                        .setOverlay(overlay).setLight(light).setNormal(pose, n[0], n[1], n[2]);
            }
        }
    }
}
