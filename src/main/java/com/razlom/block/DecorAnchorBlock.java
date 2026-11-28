package com.razlom.block;

import com.mojang.serialization.MapCodec;
import com.razlom.world.DecorModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Невидимый якорь декора: модель (индекс в DecorModel.IDS) и фасад — в состоянии блока, клиент получает их сам. */
public class DecorAnchorBlock extends BaseEntityBlock {
    public static final MapCodec<DecorAnchorBlock> CODEC = simpleCodec(DecorAnchorBlock::new);
    public static final IntegerProperty MODEL = IntegerProperty.create("model", 0, 15);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;

    public DecorAnchorBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(MODEL, 0).setValue(FACING, Direction.SOUTH).setValue(OPEN, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(MODEL, FACING, OPEN); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.empty(); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new DecorBlockEntity(pos, state); }

    /** Пламя, искры и дым у жаровен и печей (только клиент). */
    @Override
    public void animateTick(BlockState s, net.minecraft.world.level.Level level, BlockPos pos, net.minecraft.util.RandomSource rnd) {
        DecorModel m = model(s);
        if ("erasure_altar".equals(m.id) || ("ossuary_bell".equals(m.id) && s.getValue(OPEN))) {
            level.addParticle(net.minecraft.core.particles.ParticleTypes.SOUL,
                    pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5,
                    (rnd.nextDouble() - 0.5) * 0.05, 0.025, (rnd.nextDouble() - 0.5) * 0.05);
        }
        if ("casting_mold".equals(m.id) && s.getValue(OPEN)) {
            level.addParticle(net.minecraft.core.particles.ParticleTypes.FLAME,
                    pos.getX() + 0.5, pos.getY() + 1.3, pos.getZ() + 1.0,
                    (rnd.nextDouble() - 0.5) * 0.06, 0.05, 0.02);
        }
        int q = quarter(s.getValue(FACING));
        for (float[] f : DecorModel.fires(m.id)) {
            float[] r = DecorModel.rot(f[0], f[2], q);
            double x = pos.getX() + 0.5 + r[0], y = pos.getY() + f[1] - 0.4, z = pos.getZ() + 0.5 + r[1];
            for (int i = 0; i < 2; i++) {
                level.addParticle(net.minecraft.core.particles.ParticleTypes.FLAME, x + (rnd.nextDouble() - 0.5) * 0.9, y + rnd.nextDouble() * 0.4,
                        z + (rnd.nextDouble() - 0.5) * 0.9, 0, 0.02, 0);
            }
            if (rnd.nextInt(3) == 0) level.addParticle(net.minecraft.core.particles.ParticleTypes.LAVA, x, y + 0.3, z, 0, 0, 0);
            if (rnd.nextInt(2) == 0) level.addParticle(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, x, y + 0.9, z, 0, 0.03, 0);
        }
    }

    /** Четверть оборота для фасада: south 0, east 1, north 2, west 3. */
    public static int quarter(Direction d) {
        return switch (d) {
            case EAST -> 1;
            case NORTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    public static DecorModel model(BlockState s) {
        return DecorModel.byIndex(s.getValue(MODEL));
    }
}
