package com.razlom.block;

import com.razlom.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class MaskBlockEntity extends BlockEntity {
    public MaskBlockEntity(BlockPos pos, BlockState state) { super(ModRegistry.MASK_BE.get(), pos, state); }
}
