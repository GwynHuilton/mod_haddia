package com.razlom.block;

import com.razlom.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class DecorBlockEntity extends BlockEntity {
    public DecorBlockEntity(BlockPos pos, BlockState state) { super(ModRegistry.DECOR_BE.get(), pos, state); }
}
