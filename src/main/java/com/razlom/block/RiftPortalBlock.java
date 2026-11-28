package com.razlom.block;

import com.mojang.serialization.MapCodec;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import com.razlom.run.HubManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Маска в хабе: войти в портал или нажать ПКМ — начать забег.
 * В очищенной арене портал ведёт в следующую комнату, в конце этажа — в хаб.
 * (В забеге ПКМ занята особой атакой, поэтому выход — шагом в портал.)
 */
public class RiftPortalBlock extends Block {
    public static final MapCodec<RiftPortalBlock> CODEC = simpleCodec(RiftPortalBlock::new);

    public RiftPortalBlock(Properties props) {
        super(props);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp) {
            Run run = RunManager.get(sp);
            if (run == null && HubManager.isMaskEntrance(level, pos) && sp.isAlive() && !sp.isSpectator()) {
                RunManager.startRun(sp);
            } else if (run != null && run.phase() == Run.Phase.CLEARED) {
                run.onPortal(sp, pos);
            } else if (run != null) {
                sp.displayClientMessage(Component.translatable("razlom.msg.clear_first"), true);
            }
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof ServerPlayer sp) || !sp.isAlive() || sp.isSpectator()) return;
        Run run = RunManager.get(sp);
        if (run == null) {
            if (HubManager.isMaskEntrance(level, pos)) RunManager.startRun(sp);
        } else if (run.phase() == Run.Phase.CLEARED) run.onPortal(sp, pos);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(3) == 0) {
            level.addParticle(random.nextBoolean() ? ParticleTypes.SOUL_FIRE_FLAME : new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.25f, 0.88f, 0.78f), 0.8f), pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(),
                    pos.getZ() + random.nextDouble(), 0, 0.02, 0);
        }
    }
}
