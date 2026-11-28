package com.razlom.run;

import com.razlom.combat.AttackShape;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Опора падает поперёк нефа. Обломки остаются до очистки комнаты. */
final class CollapsingSupport {
    static final int WARNING = 16;
    private final BlockPos base;
    private final AABB column;
    private AttackShape.Rect fall;
    private int fuse;

    CollapsingSupport(BlockPos base) {
        this.base = base;
        column = new AABB(base).expandTowards(0, 3, 0);
    }

    static void place(ServerLevel level, BlockPos base) {
        for (int y = 0; y < 4; y++) {
            Block block = switch (y) {
                case 0 -> Blocks.CRACKED_DEEPSLATE_BRICKS;
                case 3 -> Blocks.WAXED_OXIDIZED_CUT_COPPER;
                default -> Blocks.CHISELED_DEEPSLATE;
            };
            level.setBlock(base.above(y), block.defaultBlockState(), ArenaBuilder.FLAGS);
        }
    }

    boolean strike(ServerPlayer p, AttackShape shape) {
        if (fall != null || !shape.hits(column)) return false;
        warn(p, shape.center().x);
        return true;
    }

    private void warn(ServerPlayer p, double fromX) {
        int x = base.getX(), z = base.getZ();
        boolean towardsEast = fromX <= x + 0.5;
        fall = new AttackShape.Rect(towardsEast ? x : x - 5, base.getY(), z,
                towardsEast ? x + 6 : x + 1, z + 2);
        fuse = WARNING;
        Net.toPlayer(p, new Messages.Telegraph(-1, Messages.STYLE_MEMORY, WARNING, fall));
        p.serverLevel().playSound(null, base, SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 1f, 0.6f);
    }

    AttackShape.Rect tick(ServerLevel level) {
        if (fuse <= 0 || --fuse != 0) return null;
        for (int y = 0; y < 4; y++) {
            BlockPos pos = base.above(y);
            level.levelEvent(2001, pos, Block.getId(level.getBlockState(pos)));
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), ArenaBuilder.FLAGS);
        }
        level.playSound(null, base, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1f, 0.55f);
        for (Vec3 pos : fall.telegraphPoints(0.8)) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y, pos.z, 3, 0.12, 0.3, 0.12, 0.05);
        }
        return fall;
    }

    void leaveRubble(ServerLevel level, ServerPlayer p, List<? extends Entity> enemies) {
        int z = base.getZ();
        for (int x = (int) fall.minX(); x < fall.maxX(); x++) {
            BlockPos cell = new BlockPos(x, base.getY(), z);
            if (!level.isEmptyBlock(cell) || !level.isEmptyBlock(cell.above())) continue;
            AABB box = new AABB(cell).expandTowards(0, 1, 0);
            if (box.intersects(p.getBoundingBox()) || enemies.stream().anyMatch(e -> box.intersects(e.getBoundingBox()))) continue;
            level.setBlock(cell, Blocks.COBBLED_DEEPSLATE.defaultBlockState(), ArenaBuilder.FLAGS);
            level.setBlock(cell.above(), Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState(), ArenaBuilder.FLAGS);
        }
    }
}
