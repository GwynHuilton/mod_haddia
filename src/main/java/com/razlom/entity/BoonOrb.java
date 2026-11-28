package com.razlom.entity;

import com.razlom.run.RunManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** Награда-дар в комнате: подойди к сфере, чтобы выбрать дар. Пока выбор не сделан, сфера остаётся. */
public class BoonOrb extends Entity {
    public long runId;

    public BoonOrb(EntityType<? extends BoonOrb> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && (runId == 0 || !RunManager.isActive(runId))) discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        runId = tag.getLong("RazlomRun");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("RazlomRun", runId);
    }

    @Override
    public boolean isPickable() {
        return false;
    }
}
