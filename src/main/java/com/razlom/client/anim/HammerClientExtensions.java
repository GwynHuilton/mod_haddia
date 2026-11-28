package com.razlom.client.anim;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.razlom.client.ClientState;
import com.razlom.client.RazlomClientConfig;
import com.razlom.combat.CombatState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/**
 * Анимации молота средствами Forge, без библиотек:
 * первое лицо — {@link #applyForgeHandTransform}, третье лицо — своя поза рук {@code HumanoidModel.ArmPose.create}.
 * Стадия берётся из {@link ClientState#SWINGS} (у себя — предсказание, у других — пакет удара от сервера).
 */
public final class HammerClientExtensions implements IClientItemExtensions {
    public static final HammerClientExtensions INSTANCE = new HammerClientExtensions();
    /** Параметры расширения перечисления ArmPose (META-INF/enumextensions.json): хват двумя руками + своя поза. */
    @SuppressWarnings("unused")
    public static final EnumProxy<HumanoidModel.ArmPose> ARM_POSE_PARAMS = new EnumProxy<>(HumanoidModel.ArmPose.class,
            true, (IArmPoseTransformer) HammerClientExtensions::thirdPerson);
    public static HumanoidModel.ArmPose POSE;

    public static void init() {
        if (POSE == null) POSE = ARM_POSE_PARAMS.getValue();
    }

    /** Длительность анимации удара в тиках. */
    static float duration(ClientState.Swing s) {
        float base = s.step() == 2 ? 8f : (s.step() == CombatState.STEP_THROW ? 6f : 6f);
        return base / RazlomClientConfig.STRIKE_ANIM_SPEED.get().floatValue();
    }

    static float partial() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
    }

    /** Активная анимация сущности или null. t — прогресс 0..1. */
    static ClientState.Swing active(int entityId, float[] tOut, float partial) {
        ClientState.Swing s = ClientState.SWINGS.get(entityId);
        if (s == null) return null;
        float t = (ClientState.clientTicks - s.startTick() + partial) / duration(s);
        if (t >= 1f || t < 0f) return null;
        tOut[0] = t;
        return s;
    }

    static float easeOut(float t) {
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    @Override
    public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        if (!RazlomClientConfig.ANIMATIONS.get()) return null;
        return hand == InteractionHand.MAIN_HAND ? POSE : null;
    }

    // ------------------------------------------------------------------ первое лицо

    @Override
    public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                           float partialTick, float equip, float swing) {
        if (!ClientState.inRun || !RazlomClientConfig.ANIMATIONS.get()) return false;
        int i = arm == HumanoidArm.RIGHT ? 1 : -1;
        pose.translate(i * 0.56F, -0.52F + equip * -0.6F, -0.72F);
        if (ClientState.hammerFlying()) {
            pose.scale(0f, 0f, 0f); // молот в полёте — в руке его нет
            return true;
        }
        float[] tt = new float[1];
        ClientState.Swing s = active(player.getId(), tt, partialTick);
        // базовая хватка: молот на изготовку
        float bob = Mth.sin((ClientState.clientTicks + partialTick) * 0.1f) * 0.01f;
        pose.translate(0, bob, 0);
        if (s == null) {
            pose.mulPose(Axis.YP.rotationDegrees(i * -8f));
            pose.mulPose(Axis.ZP.rotationDegrees(i * -6f));
            return true;
        }
        float t = tt[0];
        float e = easeOut(t);
        float arcLift = Mth.sin(Mth.PI * t);
        switch (s.step()) {
            case 0 -> { // справа налево
                pose.translate(i * Mth.lerp(e, 0.15f, -0.45f), 0.05f * arcLift, -0.3f * arcLift);
                pose.mulPose(Axis.YP.rotationDegrees(i * Mth.lerp(e, 45f, -75f)));
                pose.mulPose(Axis.ZP.rotationDegrees(i * Mth.lerp(e, -25f, 35f)));
                pose.mulPose(Axis.XP.rotationDegrees(-35f * arcLift));
            }
            case 1 -> { // слева направо, обратным ходом
                pose.translate(i * Mth.lerp(e, -0.4f, 0.2f), -0.05f * arcLift, -0.3f * arcLift);
                pose.mulPose(Axis.YP.rotationDegrees(i * Mth.lerp(e, -70f, 55f)));
                pose.mulPose(Axis.ZP.rotationDegrees(i * Mth.lerp(e, 35f, -25f)));
                pose.mulPose(Axis.XP.rotationDegrees(-30f * arcLift));
            }
            case 2 -> { // замах вверх и удар в землю
                if (t < 0.45f) {
                    float u = easeOut(t / 0.45f);
                    pose.translate(i * -0.1f * u, 0.35f * u, 0.1f * u);
                    pose.mulPose(Axis.XP.rotationDegrees(70f * u));
                } else {
                    float d = Mth.clamp((t - 0.45f) / 0.25f, 0f, 1f);
                    d = d * d;
                    pose.translate(i * -0.1f, Mth.lerp(d, 0.35f, -0.3f), Mth.lerp(d, 0.1f, -0.35f));
                    pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(d, 70f, -70f)));
                }
            }
            case CombatState.STEP_THROW -> {
                pose.translate(0, 0.1f * arcLift, -0.45f * arcLift);
                pose.mulPose(Axis.XP.rotationDegrees(-60f * arcLift));
            }
            default -> {}
        }
        if (s.dashStrike()) pose.translate(0, 0, -0.35f * arcLift); // выпад вперёд
        return true;
    }

    // ------------------------------------------------------------------ третье лицо

    static void thirdPerson(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        ModelPart main = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        ModelPart off = arm == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;
        int i = arm == HumanoidArm.RIGHT ? 1 : -1;
        // хватка двумя руками
        main.xRot = -0.7f + model.head.xRot * 0.3f;
        main.yRot = i * -0.35f;
        off.xRot = -0.6f + model.head.xRot * 0.3f;
        off.yRot = i * 0.55f;
        float age = entity.tickCount + partial();
        float breath = Mth.sin(age * 0.12f);
        main.zRot = i * (-0.04f + breath * 0.025f);
        off.zRot = i * (0.06f - breath * 0.025f);
        main.xRot += breath * 0.025f;
        off.xRot += breath * 0.025f;
        model.body.zRot = breath * 0.012f;
        float baseMainX = main.xRot, baseMainY = main.yRot, baseOffX = off.xRot, baseOffY = off.yRot;
        float baseBodyY = model.body.yRot;
        model.body.yRot += Mth.sin(entity.walkAnimation.position(partial()) * 0.65f) * Math.min(0.08f, entity.walkAnimation.speed(partial()) * 0.1f);
        float[] tt = new float[1];
        ClientState.Swing s = active(entity.getId(), tt, partial());
        if (s == null) return;
        float t = tt[0];
        float e = easeOut(t);
        switch (s.step()) {
            case 0 -> {
                float y = Mth.lerp(e, -1.1f, 0.9f) * i;
                main.xRot = off.xRot = -1.35f;
                main.yRot = y;
                off.yRot = y + i * 0.5f;
                model.body.yRot = Mth.lerp(e, -0.35f, 0.4f) * i;
            }
            case 1 -> {
                float y = Mth.lerp(e, 0.9f, -1.1f) * i;
                main.xRot = off.xRot = -1.3f;
                main.yRot = y;
                off.yRot = y + i * 0.5f;
                model.body.yRot = Mth.lerp(e, 0.4f, -0.35f) * i;
            }
            case 2 -> {
                float x = t < 0.45f ? Mth.lerp(easeOut(t / 0.45f), -0.7f, -3.0f)
                        : Mth.lerp(Mth.clamp((t - 0.45f) / 0.25f, 0f, 1f), -3.0f, -0.4f);
                main.xRot = off.xRot = x;
                main.yRot = i * -0.1f;
                off.yRot = i * 0.1f;
            }
            case CombatState.STEP_THROW -> {
                main.xRot = Mth.lerp(e, -2.6f, -1.4f);
                main.yRot = 0f;
            }
            default -> {}
        }
        if (s.dashStrike()) {
            main.xRot = Math.min(main.xRot, -1.5f);
            off.xRot = Math.min(off.xRot, -1.5f);
        }
        float weight = (float) Math.pow(Math.max(0, Mth.sin(Mth.PI * t)), 0.4);
        main.xRot = Mth.lerp(weight, baseMainX, main.xRot);
        main.yRot = Mth.lerp(weight, baseMainY, main.yRot);
        off.xRot = Mth.lerp(weight, baseOffX, off.xRot);
        off.yRot = Mth.lerp(weight, baseOffY, off.yRot);
        model.body.yRot = Mth.lerp(weight, baseBodyY, model.body.yRot);
        float drive = Mth.sin(Mth.PI * t);
        model.body.xRot += (s.step() == 2 ? 0.24f : 0.10f) * drive;
        model.rightLeg.xRot -= 0.12f * drive;
        model.leftLeg.xRot += 0.16f * drive;
    }
}
