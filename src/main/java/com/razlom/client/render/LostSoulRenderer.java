package com.razlom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.razlom.entity.CoalImp;
import com.razlom.entity.EnemyCore;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Заблудшая душа (бывший бес): модель владельца + анимации Blockbench по состоянию моба. */
public class LostSoulRenderer extends EntityRenderer<CoalImp> {
    public static final float SCALE = 1.15f;
    /** Доля анимации атаки, отведённая на замах (остальное — бросок). */
    private static final float WINDUP_SHARE = 0.35f;

    public LostSoulRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.5f;
    }

    @Override
    public void render(CoalImp e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        BoneModel m = BoneModel.get("lost_soul");
        String anim;
        float time;
        float age = (e.tickCount + pt) / 20f;
        byte phase = e.core().phase();
        if (phase == EnemyCore.WINDUP || phase == EnemyCore.ACTIVE) {
            float len = m.anims.containsKey("attack") ? m.anims.get("attack").length() : 0.7f;
            float p = e.core().clientPhaseProgress(pt);
            anim = "attack";
            time = phase == EnemyCore.WINDUP ? p * WINDUP_SHARE * len : (WINDUP_SHARE + p * (1 - WINDUP_SHARE)) * len;
        } else if (phase == EnemyCore.RECOVER) {
            anim = "attack";
            float len = m.anims.containsKey("attack") ? m.anims.get("attack").length() : 0.7f;
            time = len - 0.12f * (1 - e.core().clientPhaseProgress(pt));
        } else if (e.hurtTime > 0) {
            anim = "hurt";
            time = (10 - e.hurtTime + pt) / 20f;
        } else if (e.walkAnimation.speed(pt) > 0.08f) {
            anim = "walk";
            time = e.walkAnimation.position(pt) * 0.12f;
        } else {
            anim = "idle";
            time = age;
        }
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot)));
        float progress = e.core().clientPhaseProgress(pt);
        if (phase == EnemyCore.WINDUP) ps.mulPose(Axis.XP.rotationDegrees(6f * progress));
        else if (phase == EnemyCore.ACTIVE) ps.mulPose(Axis.XP.rotationDegrees(-10f * Mth.sin(progress * Mth.PI)));
        else if (phase == EnemyCore.RECOVER) {
            ps.translate(0, -0.025f * Mth.sin(progress * Mth.PI), 0);
            ps.mulPose(Axis.XP.rotationDegrees(4f * Mth.sin(progress * Mth.PI)));
        }
        if (e.deathTime > 0) ps.mulPose(Axis.ZP.rotationDegrees(Math.min(1f, (e.deathTime + pt - 1) / 20f * 1.6f) * 90f));
        ps.scale(SCALE / 16f, SCALE / 16f, SCALE / 16f);
        m.render(ps, buf, anim, time, light, LivingEntityRenderer.getOverlayCoords(e, 0));
        ps.popPose();
        super.render(e, yaw, pt, ps, buf, light);
    }

    @Override
    public ResourceLocation getTextureLocation(CoalImp e) {
        return BoneModel.get("lost_soul").textures.get(0);
    }
}
