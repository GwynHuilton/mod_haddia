package com.razlom.client.render;

import com.razlom.entity.EnemyCore;
import com.razlom.entity.Founder;
import net.minecraft.client.model.AbstractZombieModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/** Модель литейщика — наследник модели зомби. Щит выставлен вперёд; замах — руки над головой; удар — вниз. */
public class FounderModel extends AbstractZombieModel<Founder> {
    public FounderModel(ModelPart root) {
        super(root);
    }

    @Override
    public boolean isAggressive(Founder f) {
        return f.core().phase() != EnemyCore.MOVE;
    }

    @Override
    public void setupAnim(Founder f, float limbSwing, float limbAmount, float age, float yaw, float pitch) {
        super.setupAnim(f, limbSwing, limbAmount, age, yaw, pitch);
        body.xRot = 0;
        body.yRot = Mth.sin(limbSwing * 0.6f) * limbAmount * 0.08f;
        body.zRot = Mth.sin(age * 0.12f) * 0.015f;
        byte phase = f.core().phase();
        float p = f.core().clientPhaseProgress(age - (int) age);
        // щит в левой руке — вперёд
        leftArm.xRot = -0.95f;
        leftArm.yRot = 0.45f;
        leftArm.zRot = 0f;
        switch (phase) {
            case EnemyCore.WINDUP -> {
                float u = Mth.sin(Math.min(1f, p * 1.3f) * Mth.HALF_PI);
                rightArm.xRot = Mth.lerp(u, -0.4f, -3.0f);
                rightArm.yRot = 0f;
                leftArm.xRot = Mth.lerp(u, -0.95f, -2.8f);
                leftArm.yRot = Mth.lerp(u, 0.45f, 0.1f);
                body.xRot = -0.18f * u;
                head.xRot = -0.25f * u;
                float shake = Mth.sin(age * 3f) * 0.04f * p;
                body.zRot = shake;
            }
            case EnemyCore.ACTIVE -> {
                rightArm.xRot = -0.35f;
                leftArm.xRot = -0.4f;
                body.xRot = 0.45f;
                head.xRot = 0.3f;
                rightLeg.xRot -= 0.15f;
                leftLeg.xRot += 0.18f;
            }
            case EnemyCore.RECOVER -> {
                float u = (1f - p) * (1f - p);
                rightArm.xRot = -0.35f * u - 0.4f * (1 - u);
                body.xRot = 0.45f * u;
            }
            default -> {
                rightArm.xRot += Mth.sin(age * 0.12f) * 0.03f;
            }
        }
        if (f.hurtTime > 0) body.zRot += Mth.sin(age * 2f) * f.hurtTime * 0.012f;
    }
}
