package com.razlom.client.render;

import com.razlom.entity.EnemyCore;
import com.razlom.entity.SparkMage;
import net.minecraft.client.model.IllagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/** Модель мага — наследник модели иллагера. Поза каста (SPELLCASTING) задаётся фазой замаха через getArmPose. */
public class MageModel extends IllagerModel<SparkMage> {
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final ModelPart body;
    private final ModelPart foldedArms;

    public MageModel(ModelPart root) {
        super(root);
        this.rightArm = root.getChild("right_arm");
        this.leftArm = root.getChild("left_arm");
        this.body = root.getChild("body");
        this.foldedArms = root.getChild("arms");
    }

    @Override
    public void setupAnim(SparkMage mage, float limbSwing, float limbAmount, float age, float yaw, float pitch) {
        super.setupAnim(mage, limbSwing, limbAmount, age, yaw, pitch);
        body.xRot = 0;
        body.zRot = Mth.sin(age * 0.1f) * 0.02f;
        foldedArms.zRot = body.zRot;
        if (mage.core().phase() == EnemyCore.WINDUP) {
            float p = mage.core().clientPhaseProgress(age - (int) age);
            float raise = 0.6f + 0.8f * p;
            rightArm.xRot -= raise * 0.6f;
            leftArm.xRot -= raise * 0.6f;
            rightArm.zRot += Mth.sin(age * 0.9f) * 0.15f * p;
            leftArm.zRot -= Mth.sin(age * 0.9f) * 0.15f * p;
            body.xRot = -0.12f * p;
        } else if (mage.core().phase() == EnemyCore.ACTIVE) {
            body.xRot = 0.15f * (1 - mage.core().clientPhaseProgress(age - (int) age));
        }
        if (mage.hurtTime > 0) body.zRot += Mth.sin(age * 2f) * mage.hurtTime * 0.01f;
    }
}
