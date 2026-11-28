package com.razlom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.razlom.entity.EnemyCore;
import com.razlom.entity.RiftMonster;
import com.razlom.registry.ModRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class NewEnemyRenderer<T extends RiftMonster> extends EntityRenderer<T> {
    private static final ResourceLocation ATLAS = ResourceLocation.withDefaultNamespace("textures/atlas/blocks.png");
    private static final int GLOW = 0xf000f0;

    public NewEnemyRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = .36f;
    }

    @Override
    public void render(T mob, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, mob.yBodyRotO, mob.yBodyRot)));
        float time = mob.tickCount + partial;
        byte phase = mob.core().phase();
        if (mob.getType() == ModRegistry.FURNACE_HOUND.get()) {
            box(pose, buffers, Blocks.POLISHED_BLACKSTONE, light, -.36f, .38f, -.66f, .72f, .38f, 1.14f);
            box(pose, buffers, Blocks.MAGMA_BLOCK, GLOW, -.31f, .43f, -.4f, .62f, .35f, .63f);
            box(pose, buffers, Blocks.WAXED_WEATHERED_CUT_COPPER, light, -.27f, .44f, .35f, .54f, .42f, .37f);
            box(pose, buffers, Blocks.POLISHED_BLACKSTONE, light, -.20f, .43f, .70f, .40f, .16f, .20f);
            for (int side : new int[]{-1, 1}) {
                box(pose, buffers, Blocks.SHROOMLIGHT, GLOW, side*.17f-.05f, .64f, .718f, .1f, .09f, .04f);
                for (int end : new int[]{-1, 1}) {
                    float stride = Mth.sin(time * (phase == EnemyCore.ACTIVE ? 1.3f : .42f)) * .14f * side * end;
                    if (phase == EnemyCore.WINDUP || phase == EnemyCore.RECOVER) stride = 0;
                    box(pose, buffers, Blocks.BASALT, light, side*.25f-.09f, .02f, end*.39f+stride-.10f, .18f, .43f, .20f);
                }
            }
        } else if (mob.getType() == ModRegistry.URN_BEARER.get() || mob.getType() == ModRegistry.NICHE_KEEPER.get()) {
            boolean keeper = mob.getType() == ModRegistry.NICHE_KEEPER.get();
            Block robe = keeper ? Blocks.POLISHED_BLACKSTONE : Blocks.GRAY_TERRACOTTA;
            float stature = keeper ? 1.12f : 1;
            pose.scale(1, stature, 1);
            box(pose, buffers, robe, light, -.28f, .16f, -.20f, .56f, 1.21f, .4f);
            box(pose, buffers, Blocks.WAXED_OXIDIZED_CUT_COPPER, light, -.26f, .87f, -.22f, .52f, .15f, .44f);
            box(pose, buffers, Blocks.DEEPSLATE, light, -.26f, 1.28f, -.24f, .52f, .51f, .48f);
            box(pose, buffers, keeper ? Blocks.WAXED_OXIDIZED_CUT_COPPER : Blocks.BONE_BLOCK, light, -.20f, 1.35f, .24f, .4f, .30f, .06f);
            for (int side : new int[]{-1, 1}) {
                box(pose, buffers, keeper ? Blocks.SEA_LANTERN : Blocks.SHROOMLIGHT, GLOW,
                        side * .117f - .045f, 1.51f, .30f, .09f, .06f, .035f);
                float stride = phase == EnemyCore.MOVE ? Mth.sin(time * .4f)*.14f*side : 0;
                box(pose, buffers, Blocks.DEEPSLATE, light, side*.15f-.09f, .02f, -.12f+stride, .18f, .35f, .25f);
            }
            if (keeper) {
                float height = phase == EnemyCore.WINDUP ? .40f : 0;
                box(pose, buffers, Blocks.DARK_OAK_PLANKS, light, .34f, .1f+height, .05f, .09f, 1.39f, .09f);
                box(pose, buffers, Blocks.SEA_LANTERN, GLOW, .27f, 1.44f+height, -.03f, .23f, .24f, .25f);
            } else if (phase != EnemyCore.RECOVER) {
                float height = phase == EnemyCore.WINDUP ? 1.12f : .76f;
                box(pose, buffers, Blocks.TERRACOTTA, light, -.22f, height, .23f, .44f, .43f, .38f);
                box(pose, buffers, Blocks.ORANGE_TERRACOTTA, light, -.16f, height+.43f, .29f, .32f, .09f, .27f);
                box(pose, buffers, Blocks.SHROOMLIGHT, GLOW, -.07f, height+.12f, .61f, .14f, .14f, .025f);
            }
        } else {
            boolean bone = mob.getType() == ModRegistry.BONE_SHARD.get();
            float scale = mob.getType() == ModRegistry.SLAG_DROPLET.get() ? 1 : .62f;
            float pulse = 1 + Mth.sin(time * .35f) * .10f;
            pose.scale(scale / pulse, scale * pulse, scale / pulse);
            box(pose, buffers, bone ? Blocks.BONE_BLOCK : Blocks.BASALT, light, -.35f, .04f, -.31f, .7f, .34f, .62f);
            box(pose, buffers, bone ? Blocks.BONE_BLOCK : Blocks.BLACKSTONE, light, -.21f, .32f, -.22f, .45f, .24f, .44f);
            for (int side : new int[]{-1, 1}) {
                box(pose, buffers, bone ? Blocks.SEA_LANTERN : Blocks.MAGMA_BLOCK, GLOW,
                        side*.17f-.07f, .19f, .31f, .14f, .10f, .035f);
            }
        }
        pose.popPose();
        super.render(mob, yaw, partial, pose, buffers, light);
    }

    private static void box(PoseStack pose, MultiBufferSource buffers, Block block, int light,
                            float x, float y, float z, float width, float height, float depth) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(width, height, depth);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(), pose, buffers, light,
                OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override public ResourceLocation getTextureLocation(T mob) { return ATLAS; }
}
