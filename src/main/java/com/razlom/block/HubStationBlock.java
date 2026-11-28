package com.razlom.block;

import com.mojang.serialization.MapCodec;
import com.razlom.RazlomConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/** Станции хаба: стойка оружия (клинки — веха 0.3/0.4) и Горн (веха 0.4). */
public class HubStationBlock extends HorizontalDirectionalBlock {
    public enum Kind { WEAPON_RACK, FORGE }

    private final Kind kind;

    public HubStationBlock(Kind kind, Properties props) {
        super(props);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return kind == Kind.FORGE ? FORGE_CODEC : RACK_CODEC;
    }

    private static final MapCodec<HubStationBlock> RACK_CODEC = simpleCodec(p -> new HubStationBlock(Kind.WEAPON_RACK, p));
    private static final MapCodec<HubStationBlock> FORGE_CODEC = simpleCodec(p -> new HubStationBlock(Kind.FORGE, p));

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            if (kind == Kind.WEAPON_RACK && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                com.razlom.run.RiftClass.showRack(serverPlayer, pos);
                return InteractionResult.CONSUME;
            }
            String key = "razlom.msg.forge_soon";
            player.displayClientMessage(Component.translatable(key, RazlomConfig.UNLOCK_ALL.get() ? "unlockAll" : ""), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
