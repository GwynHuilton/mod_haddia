package com.razlom.client.render;

import com.razlom.entity.EnemyCore;
import com.razlom.entity.SoulArcher;
import com.razlom.registry.ModRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Ванильная геометрия скелета, собственная поза натяжения и отдачи. */
public class SoulArcherRenderer extends HumanoidMobRenderer<SoulArcher, SoulArcherRenderer.Model> {
    public SoulArcherRenderer(EntityRendererProvider.Context ctx) { super(ctx, new Model(ctx.bakeLayer(ModelLayers.SKELETON)), 0.45f); }
    @Override public ResourceLocation getTextureLocation(SoulArcher e) {
        if (e.getType() == ModRegistry.VOLLEY_ARCHER.get()) {
            return ResourceLocation.withDefaultNamespace("textures/entity/skeleton/bogged.png");
        }
        if (e instanceof com.razlom.entity.ChainHunter) {
            return ResourceLocation.withDefaultNamespace("textures/entity/skeleton/wither_skeleton.png");
        }
        return ResourceLocation.withDefaultNamespace(e instanceof com.razlom.entity.FrostArcher
                ? "textures/entity/skeleton/stray.png" : "textures/entity/skeleton/skeleton.png");
    }
    public static class Model extends HumanoidModel<SoulArcher> {
        public Model(ModelPart root) { super(root); }
        @Override public void setupAnim(SoulArcher e, float swing, float amount, float age, float yaw, float pitch) {
            super.setupAnim(e, swing, amount, age, yaw, pitch);
            body.zRot = Mth.sin(age * 0.12f) * 0.015f;
            if (e.core().phase() == EnemyCore.WINDUP || e.core().phase() == EnemyCore.RECOVER) {
                float p = e.core().clientPhaseProgress(age - (int) age);
                float raise = e.core().phase() == EnemyCore.WINDUP ? Math.min(1, p * 3) : 1 - p;
                rightArm.xRot = Mth.lerp(raise, rightArm.xRot, -Mth.HALF_PI + head.xRot);
                leftArm.xRot = Mth.lerp(raise, leftArm.xRot, -Mth.HALF_PI + head.xRot);
                rightArm.yRot = -0.1f + head.yRot;
                leftArm.yRot = 0.4f + head.yRot;
                body.yRot = -0.12f * raise;
                body.xRot = e.core().phase() == EnemyCore.RECOVER ? -0.12f * (1 - p) : 0;
            }
        }
    }
}
