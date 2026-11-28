package com.razlom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.razlom.entity.EnemyCore;
import com.razlom.entity.SlagGrabber;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Direct render of the exported editable Blockbench bones, UVs and seven clips. */
public class SlagGrabberRenderer extends EntityRenderer<SlagGrabber> {
    public SlagGrabberRenderer(EntityRendererProvider.Context ctx) { super(ctx); shadowRadius = 0.95f; }
    @Override public void render(SlagGrabber e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        BoneModel model = BoneModel.get("slag_grabber");
        String anim; float time;
        byte phase = e.core().phase(); float p = e.core().clientPhaseProgress(pt);
        if (e.deathTime > 0) { anim = "death"; time = (e.deathTime + pt) / 20f; }
        else if (phase == EnemyCore.ACTIVE && e.attackKind() == SlagGrabber.RUSH) {
            anim = "walk";
            time = p * 0.6f;
        } else if (phase == EnemyCore.WINDUP || phase == EnemyCore.ACTIVE) {
            boolean slam = e.attackKind() != SlagGrabber.SWEEP;
            anim = slam ? "claw_slam" : "claw_sweep";
            float impact = slam ? 1.02f : 1.12f;
            time = phase == EnemyCore.WINDUP ? p * impact : Mth.lerp(p, impact, slam ? 1.6f : 1.65f);
        } else if (phase == EnemyCore.RECOVER) { anim = "overheat"; time = p * 2.6f; }
        else if (e.hurtTime > 0) { anim = "hurt"; time = (10 - e.hurtTime + pt) / 20f; }
        else if (e.walkAnimation.speed(pt) > 0.035) { anim = "walk"; time = e.walkAnimation.position(pt) * 0.38f; }
        else { anim = "idle"; time = (e.tickCount + pt) / 20f; }
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot)));
        ps.scale(1 / 16f, 1 / 16f, 1 / 16f);
        model.render(ps, buf, anim, time, light, LivingEntityRenderer.getOverlayCoords(e, 0));
        ps.popPose(); super.render(e, yaw, pt, ps, buf, light);
    }
    @Override public ResourceLocation getTextureLocation(SlagGrabber e) { return BoneModel.get("slag_grabber").textures.get(0); }
}
