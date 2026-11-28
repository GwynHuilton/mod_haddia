package com.razlom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.razlom.entity.HealingOrb;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Зелёная парящая сфера с сердцами, отличается от золотой звезды дара. */
public class HealingOrbRenderer extends EntityRenderer<HealingOrb> {
    private final ItemRenderer items;
    private final ItemStack stack = new ItemStack(Items.SLIME_BALL);
    public HealingOrbRenderer(EntityRendererProvider.Context ctx) { super(ctx); items = ctx.getItemRenderer(); }
    @Override public void render(HealingOrb e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int light) {
        float age = e.tickCount + pt;
        pose.pushPose();
        pose.translate(0, 0.2 + Math.sin(age * 0.12) * 0.1, 0);
        pose.mulPose(Axis.YP.rotationDegrees(age * 3));
        pose.scale(1.5f, 1.5f, 1.5f);
        items.renderStatic(stack, ItemDisplayContext.GROUND, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buf, e.level(), e.getId());
        pose.popPose();
        super.render(e, yaw, pt, pose, buf, light);
    }
    @Override public ResourceLocation getTextureLocation(HealingOrb e) { return TextureAtlas.LOCATION_BLOCKS; }
}
