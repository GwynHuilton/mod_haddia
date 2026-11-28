package com.razlom.client.anim;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.razlom.client.ClientState;
import com.razlom.client.RazlomClientConfig;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/** Поза щита на время серверной защиты мечника. */
public final class GuardClientExtensions implements IClientItemExtensions {
    public static final GuardClientExtensions INSTANCE = new GuardClientExtensions();

    @Override
    public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        return hand == InteractionHand.OFF_HAND && RazlomClientConfig.ANIMATIONS.get() && ClientState.guarding(entity.getId())
                ? HumanoidModel.ArmPose.BLOCK : null;
    }

    @Override
    public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                           float partialTick, float equip, float swing) {
        var guard = ClientState.GUARDS.get(player.getId());
        if (!RazlomClientConfig.ANIMATIONS.get() || arm == player.getMainArm()
                || guard == null || !ClientState.guarding(player.getId())) return false;
        float elapsed = ClientState.clientTicks - guard.start() + partialTick;
        float lift = Mth.clamp(Math.min(elapsed, guard.duration() - elapsed) / 3f, 0f, 1f);
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        pose.translate(side * (0.56F - .22F * lift), -0.52F - equip * 0.6F + .24F * lift, -0.72F - .13F * lift);
        pose.mulPose(Axis.XP.rotationDegrees(-18f * lift));
        pose.mulPose(Axis.YP.rotationDegrees(side * -28f * lift));
        return true;
    }

    private GuardClientExtensions() {}
}
