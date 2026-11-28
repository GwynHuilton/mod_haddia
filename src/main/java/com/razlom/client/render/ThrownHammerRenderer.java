package com.razlom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.razlom.entity.ThrownHammer;
import com.razlom.registry.ModRegistry;
import com.razlom.run.LegendaryWeapon;
import com.razlom.run.WeaponLoot;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Летящий молот: предмет, вращающийся в горизонтальной плоскости. */
public class ThrownHammerRenderer extends EntityRenderer<ThrownHammer> {
    private final ItemRenderer items;
    private final ItemStack stack = new ItemStack(ModRegistry.HAMMER.get());
    private final ItemStack lightHammer = new ItemStack(ModRegistry.LIGHT_HAMMER.get());
    private final ItemStack thunderAnvil = WeaponLoot.legendary(LegendaryWeapon.THUNDER_ANVIL).stack();

    public ThrownHammerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.items = ctx.getItemRenderer();
    }

    @Override
    public void render(ThrownHammer e, float yaw, float partial, PoseStack pose, MultiBufferSource buf, int light) {
        pose.pushPose();
        pose.translate(0, 0.4, 0);
        pose.mulPose(Axis.YP.rotationDegrees((e.tickCount + partial) * 45f));
        pose.mulPose(Axis.XP.rotationDegrees(90f));
        pose.mulPose(Axis.ZP.rotationDegrees((e.tickCount + partial) * 40f));
        pose.scale(1.4f, 1.4f, 1.4f);
        var model = e.isLegendaryHammer() ? thunderAnvil : e.isLightHammer() ? lightHammer : stack;
        items.renderStatic(model, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buf, e.level(), e.getId());
        pose.popPose();
        super.render(e, yaw, partial, pose, buf, light);
    }

    @Override
    public ResourceLocation getTextureLocation(ThrownHammer e) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
