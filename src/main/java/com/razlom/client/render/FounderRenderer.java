package com.razlom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.razlom.entity.Founder;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;

public class FounderRenderer extends HumanoidMobRenderer<Founder, FounderModel> {
    private static final ResourceLocation TEX = ResourceLocation.withDefaultNamespace("textures/entity/zombie/husk.png");
    public static final float SCALE = 1.15f;

    public FounderRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new FounderModel(ctx.bakeLayer(ModelLayers.ZOMBIE)), 0.5f * SCALE);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.ZOMBIE_INNER_ARMOR)),
                new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.ZOMBIE_OUTER_ARMOR)), ctx.getModelManager()));
    }

    @Override
    protected void scale(Founder f, PoseStack pose, float partial) {
        pose.scale(SCALE, SCALE, SCALE);
    }

    @Override
    public ResourceLocation getTextureLocation(Founder f) {
        return TEX;
    }
}
