package com.razlom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.razlom.block.DecorAnchorBlock;
import com.razlom.block.DecorBlockEntity;
import com.razlom.world.DecorModel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Рендер моделей декора (DecorModel): 16 ед. = 1 блок, фасад модели на юг, поворот по FACING якоря. */
public class DecorRenderer implements BlockEntityRenderer<DecorBlockEntity> {
    private static final float[][] NORMALS = {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    public DecorRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(DecorBlockEntity be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        var state = be.getBlockState();
        DecorModel m = DecorAnchorBlock.model(state);
        int raw = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above());
        // камень и медь читаются и в темноте арены
        int lit = LightTexture.pack(Math.max(LightTexture.block(raw), 9), LightTexture.sky(raw));
        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(90f * DecorAnchorBlock.quarter(state.getValue(DecorAnchorBlock.FACING))));
        ps.scale(1 / 16f, 1 / 16f, 1 / 16f);
        PoseStack.Pose pose = ps.last();
        boolean active = state.getValue(DecorAnchorBlock.OPEN);
        var gate = m.gateMesh(active);
        float sway = "ossuary_bell".equals(m.id) && active
                ? 21f * net.minecraft.util.Mth.sin(((be.getLevel().getGameTime() % 24000) + pt) * 0.5f) : 0;
        // по текстуре за проход: смена RenderType сбрасывает пакет
        for (int t = 0; t < m.textures.size(); t++) {
            VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(m.textures.get(t)));
            if ("gate".equals(m.id)) {
                for (var patch : gate) if (patch.face().tex() == t) {
                    int l = patch.cube().emissive() ? LightTexture.FULL_BRIGHT : lit;
                    face(vc, pose, patch.cube(), patch.face(), l, patch.s0(), patch.t0(), patch.s1(), patch.t1());
                }
            } else {
                for (DecorModel.Cube c : m.cubes(active)) {
                    int l = c.emissive() ? LightTexture.FULL_BRIGHT : lit;
                    boolean swinging = sway != 0 && "bell_swing".equals(c.group());
                    if (swinging) {
                        ps.pushPose();
                        ps.translate(0, 23, 0);
                        ps.mulPose(Axis.XP.rotationDegrees(sway));
                        ps.translate(0, -23, 0);
                    }
                    for (DecorModel.Face f : c.faces()) {
                        if (f != null && f.tex() == t) face(vc, ps.last(), c, f, l, 0, 0, 1, 1);
                    }
                    if (swinging) ps.popPose();
                }
            }
        }
        ps.popPose();
        fires(be, m, ps, buf);
    }

    /** Ореолы огня жаровен и печей: аддитивно, к камере, с мерцанием. */
    private static void fires(DecorBlockEntity be, DecorModel m, PoseStack ps, MultiBufferSource buf) {
        float[][] fs = DecorModel.fires(m.id);
        if (fs.length == 0) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        float t = (be.getLevel().getGameTime() % 24000) + mc.getTimer().getGameTimeDeltaPartialTick(false);
        int q = DecorAnchorBlock.quarter(be.getBlockState().getValue(DecorAnchorBlock.FACING));
        VertexConsumer vc = buf.getBuffer(RenderType.eyes(MaskRenderer.GLOW));
        for (float[] f : fs) {
            float[] r = DecorModel.rot(f[0], f[2], q);
            float flick = 0.75f + 0.25f * net.minecraft.util.Mth.sin(t * 0.9f + r[0] * 3) * net.minecraft.util.Mth.sin(t * 0.37f + r[1] * 5);
            ps.pushPose();
            ps.translate(0.5 + r[0], f[1], 0.5 + r[1]);
            ps.mulPose(mc.gameRenderer.getMainCamera().rotation());
            float s = f[3] * (0.95f + 0.05f * flick);
            MaskRenderer.quad(vc, ps.last(), -s, -s, s, s, 0, (int) f[4], Math.min(1f, flick * 1.1f));
            ps.popPose();
        }
    }

    private static void face(VertexConsumer vc, PoseStack.Pose pose, DecorModel.Cube c, DecorModel.Face f, int light, float s0, float t0, float s1, float t1) {
        float x0 = c.from()[0], y0 = c.from()[1], z0 = c.from()[2], x1 = c.to()[0], y1 = c.to()[1], z1 = c.to()[2];
        float[][] q = switch (f.dir()) {
            case 0 -> new float[][]{{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}};
            case 1 -> new float[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}};
            case 2 -> new float[][]{{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}};
            case 3 -> new float[][]{{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}};
            case 4 -> new float[][]{{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
            default -> new float[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}};
        };
        float[][] t = {{f.u0(), f.v0()}, {f.u1(), f.v0()}, {f.u1(), f.v1()}, {f.u0(), f.v1()}};
        int rot = Math.floorMod(Math.round(f.rot() / 90f), 4);
        float[] n = NORMALS[f.dir()];
        for (int i = 0; i < 4; i++) {
            float s = i == 0 || i == 3 ? s0 : s1;
            float v = i < 2 ? t0 : t1;
            float x = interpolate(q, 0, s, v, 0);
            float y = interpolate(q, 1, s, v, 0);
            float z = interpolate(q, 2, s, v, 0);
            vc.addVertex(pose, x, y, z).setColor(255, 255, 255, 255)
                    .setUv(interpolate(t, 0, s, v, rot), interpolate(t, 1, s, v, rot))
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n[0], n[1], n[2]);
        }
    }

    private static float interpolate(float[][] corners, int axis, float s, float t, int rotation) {
        float origin = corners[rotation][axis];
        return origin + s * (corners[(rotation + 1) % 4][axis] - origin)
                + t * (corners[(rotation + 3) % 4][axis] - origin);
    }

    @Override public boolean shouldRenderOffScreen(DecorBlockEntity be) { return true; }
    @Override public int getViewDistance() { return 128; }

    @Override
    public AABB getRenderBoundingBox(DecorBlockEntity be) {
        DecorModel m = DecorAnchorBlock.model(be.getBlockState());
        float r = m.reach();
        BlockPos o = be.getBlockPos();
        return new AABB(o.getX() - r, o.getY(), o.getZ() - r, o.getX() + 1 + r, o.getY() + m.max[1] + 1, o.getZ() + 1 + r);
    }
}
