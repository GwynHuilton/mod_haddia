package com.razlom.client.render;

import com.razlom.entity.SparkMage;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.IllagerRenderer;
import net.minecraft.resources.ResourceLocation;

public class MageRenderer extends IllagerRenderer<SparkMage> {
    private static final ResourceLocation TEX = ResourceLocation.withDefaultNamespace("textures/entity/illager/evoker.png");

    public MageRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new MageModel(ctx.bakeLayer(ModelLayers.EVOKER)), 0.5f);
    }

    @Override
    protected void scale(SparkMage mage, com.mojang.blaze3d.vertex.PoseStack pose, float partialTick) {
        if (mage instanceof com.razlom.entity.NameKeeper) pose.scale(1.42f, 1.42f, 1.42f);
        super.scale(mage, pose, partialTick);
    }

    @Override
    public ResourceLocation getTextureLocation(SparkMage mage) {
        if (mage instanceof com.razlom.entity.EmberAcolyte) {
            return ResourceLocation.withDefaultNamespace("textures/entity/illager/pillager.png");
        }
        return mage instanceof com.razlom.entity.GraveRinger || mage instanceof com.razlom.entity.NameKeeper
                ? ResourceLocation.withDefaultNamespace("textures/entity/illager/illusioner.png") : TEX;
    }
}
