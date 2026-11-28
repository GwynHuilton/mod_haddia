package com.razlom.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** Медное устройство арены. Срабатывание определяет серверный бой. */
public final class ArenaControlBlock extends Block {
    public static final MapCodec<ArenaControlBlock> CODEC = simpleCodec(ArenaControlBlock::new);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final BooleanProperty VALVE = BooleanProperty.create("valve");

    public static final BooleanProperty RELAY = BooleanProperty.create("relay");

    public ArenaControlBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(LIT, true).setValue(VALVE, false).setValue(RELAY, false));
    }

    @Override protected MapCodec<ArenaControlBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT, VALVE, RELAY);
    }
}
