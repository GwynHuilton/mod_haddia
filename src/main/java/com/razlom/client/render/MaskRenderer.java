package com.razlom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.razlom.Razlom;
import com.razlom.block.MaskBlockEntity;
import com.razlom.world.MaskModel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** Рендер маски из Blockbench-кубоидов: 1 блок = 16 единиц модели, лицо смотрит на юг (+Z). */
public class MaskRenderer implements BlockEntityRenderer<MaskBlockEntity> {
    // порядок граней как в конвертере: north, south, east, west, up, down
    static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "textures/misc/glow.png");
    /** Ореолы хаба: x, y, z, размер, цвет (ARGB без альфы), мерцание. */
    private static final float[][] HALOS = {
            {-10.5f, 66.6f, -10.5f, 3.2f, 0xFF8A3C, 1}, {11.5f, 66.6f, -10.5f, 3.2f, 0xFF8A3C, 1},     // жаровни
            {-13.5f, 67.4f, -11.5f, 2.2f, 0x3FE0C8, 0}, {14.5f, 67.4f, -11.5f, 2.2f, 0x3FE0C8, 0},     // фонари двора
            {-13.5f, 67.4f, 11.5f, 2.2f, 0x3FE0C8, 0}, {14.5f, 67.4f, 11.5f, 2.2f, 0x3FE0C8, 0},
            {-7.5f, 70.4f, 19.5f, 2.0f, 0x3FE0C8, 0}, {8.5f, 70.4f, 19.5f, 2.0f, 0x3FE0C8, 0}};        // фонари лестницы
    private static final float[][] NORMALS = {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    public MaskRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(MaskBlockEntity be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        MaskModel m = MaskModel.get();
        BlockPos o = be.getBlockPos();
        ps.pushPose();
        ps.translate(0.5 - o.getX(), 0, m.z0 - o.getZ());   // начало модели в мире: x=0.5, y=якорь, z=z0
        float k = m.scale / 16f;
        ps.scale(k, k, k);
        PoseStack.Pose pose = ps.last();
        BlockPos.MutableBlockPos lp = new BlockPos.MutableBlockPos();
        for (int tex = 0; tex < m.textures.size(); tex++) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(m.textures.get(tex)));
        for (MaskModel.Cube c : m.cubes) {
            int l;
            if (c.emissive()) l = LightTexture.FULL_BRIGHT;
            else {
                lp.set(Mth.floor(0.5 + (c.from()[0] + c.to()[0]) * k / 2), o.getY() + Mth.floor((c.from()[1] + c.to()[1]) * k / 2),
                        Mth.floor(m.z0 + c.to()[2] * k + 0.3f));
                int raw = LevelRenderer.getLightColor(be.getLevel(), lp);
                // медь читается и ночью: блочный свет не ниже 9, как от тлеющего города
                l = LightTexture.pack(Math.max(LightTexture.block(raw), 9), LightTexture.sky(raw));
            }
            cube(vc, pose, m, c, l, tex);
        }
        }
        ps.popPose();
        glows(be, ps, buf);
    }

    /** Ореолы, столб света из щели и пятно на плитах — аддитивно, всегда полная яркость. */
    private static void glows(MaskBlockEntity be, PoseStack ps, MultiBufferSource buf) {
        BlockPos o = be.getBlockPos();
        float t = (be.getLevel().getGameTime() % 24000) + net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        VertexConsumer vc = buf.getBuffer(RenderType.eyes(GLOW));
        var cam = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera();
        for (float[] h : HALOS) {
            float flick = h[5] > 0 ? 0.75f + 0.25f * Mth.sin(t * 0.9f + h[0]) * Mth.sin(t * 0.37f + h[2]) : 0.9f;
            ps.pushPose();
            ps.translate(h[0] - o.getX(), h[1] - o.getY(), h[2] - o.getZ());
            ps.mulPose(cam.rotation());
            float r = h[3] * (0.95f + 0.05f * flick);
            quad(vc, ps.last(), -r, -r, r, r, 0, (int) h[4], Math.min(1f, flick * 1.1f));
            ps.popPose();
        }
        // щель: вертикальный столб света и пятно на полу перед маской
        float pulse = 0.8f + 0.2f * Mth.sin(t * 0.08f);
        ps.pushPose();
        ps.translate(0.5 - o.getX(), 0, -13.0 - o.getZ());
        quad(vc, ps.last(), -2.2f, -0.5f, 2.2f, 8.5f, 0, 0x3FE0C8, 0.9f * pulse);
        quad(vc, ps.last(), -0.9f, 0.0f, 0.9f, 8.0f, 0.01f, 0xC8FFF4, 0.6f * pulse);
        ps.popPose();
        ps.pushPose();
        ps.translate(0.5 - o.getX(), 0.03, -10.5 - o.getZ());
        ps.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
        quad(vc, ps.last(), -3.5f, -4.0f, 3.5f, 4.0f, 0, 0x3FE0C8, 0.85f * pulse);
        ps.popPose();
    }

    static void quad(VertexConsumer vc, PoseStack.Pose pose, float x0, float y0, float x1, float y1, float z, int rgb, float a) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255, al = Mth.clamp((int) (a * 255), 0, 255);
        // аддитивный слой: яркость задаём цветом (альфа в «глазах» почти не участвует)
        r = r * al / 255; g = g * al / 255; b = b * al / 255;
        vc.addVertex(pose, x0, y1, z).setColor(r, g, b, 255).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 0, 1);
        vc.addVertex(pose, x0, y0, z).setColor(r, g, b, 255).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 0, 1);
        vc.addVertex(pose, x1, y0, z).setColor(r, g, b, 255).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 0, 1);
        vc.addVertex(pose, x1, y1, z).setColor(r, g, b, 255).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 0, 1);
    }

    private static void cube(VertexConsumer vc, PoseStack.Pose pose, MaskModel m, MaskModel.Cube c, int light, int tex) {
        float x0 = c.from()[0], y0 = c.from()[1], z0 = c.from()[2], x1 = c.to()[0], y1 = c.to()[1], z1 = c.to()[2];
        float[][][] q = {
                {{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}},   // north
                {{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}},   // south
                {{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}},   // east
                {{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}},   // west
                {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}},   // up
                {{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}}};  // down
        for (int f = 0; f < 6; f++) {
            float[] uv = c.uv()[f];
            if (uv == null || (int) uv[5] != tex) continue;
            float u0 = uv[0], v0 = uv[1], u1 = uv[2], v1 = uv[3];
            float[][] t = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
            int rot = Math.floorMod(Math.round(uv[4] / 90f), 4);
            float[] n = NORMALS[f];
            for (int i = 0; i < 4; i++) {
                float[] p = q[f][i], tc = t[(i + rot) % 4];
                vc.addVertex(pose, p[0], p[1], p[2]).setColor(255, 255, 255, 255).setUv(tc[0], tc[1])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n[0], n[1], n[2]);
            }
        }
    }

    @Override public boolean shouldRenderOffScreen(MaskBlockEntity be) { return true; }
    @Override public int getViewDistance() { return 256; }

    @Override
    public AABB getRenderBoundingBox(MaskBlockEntity be) {
        BlockPos o = be.getBlockPos();
        return new AABB(-18, o.getY() - 1, -17, 19, o.getY() + 21, 22);
    }
}
