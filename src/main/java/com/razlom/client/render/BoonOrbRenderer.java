package com.razlom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.razlom.entity.BoonOrb;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Сфера дара: парящая звезда с огнём и искрами вокруг (частицы — в FxRenderer). */
public class BoonOrbRenderer extends EntityRenderer<BoonOrb> {
    private final ItemRenderer items;
    private final ItemStack stack = new ItemStack(Items.NETHER_STAR);

    public BoonOrbRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.items = ctx.getItemRenderer();
    }

    @Override
    public void render(BoonOrb e, float yaw, float partial, PoseStack pose, MultiBufferSource buf, int light) {
        float t = e.tickCount + partial;
        pose.pushPose();
        pose.translate(0, 0.3 + Mth.sin(t * 0.1f) * 0.12, 0);
        pose.mulPose(Axis.YP.rotationDegrees(t * 4f));
        pose.scale(1.6f, 1.6f, 1.6f);
        items.renderStatic(stack, ItemDisplayContext.GROUND, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buf, e.level(), e.getId());
        pose.popPose();
        super.render(e, yaw, partial, pose, buf, light);
    }

    @Override
    public ResourceLocation getTextureLocation(BoonOrb e) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
