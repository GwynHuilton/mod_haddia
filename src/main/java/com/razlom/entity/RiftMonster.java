package com.razlom.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;

import javax.annotation.Nullable;

/** Базовый класс бесa и литейщика: общая обвязка ядра, без ванильных целей ИИ, без дропа и опыта. */
public abstract class RiftMonster extends Monster implements RiftEnemy {
    protected final EnemyCore core;
    private final EnemyTactics tactics = new EnemyTactics();

    protected RiftMonster(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.core = new EnemyCore(this, coreData());
        this.xpReward = 0;
        this.setPersistenceRequired();
    }

    protected abstract EnemyCore.Data coreData();

    @Override public int getTeamColor() {
        return getCustomName() != null && getCustomName().getStyle().getColor() != null
                && getCustomName().getStyle().getColor().getValue() == 0x55FFFF ? 0x41E0CD : super.getTeamColor();
    }

    /** Логика врага, вызывается каждый серверный тик (кроме хит-стопа). */
    protected abstract void ai();

    protected final void lockMovement() {
        getNavigation().stop();
        setDeltaMovement(0, getDeltaMovement().y, 0);
    }

    @Override
    public EnemyCore core() {
        return core;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        coreData().define(builder);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (core != null) core.onSyncedData(key);
    }

    @Override
    protected void registerGoals() {
        // ИИ целиком в ai(): цикл атаки управляется ядром
    }

    @Override
    public void tick() {
        if (!level().isClientSide && core.tickHitStop()) return;
        super.tick();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (core.serverTick() && !tactics.tick(this, core)) ai();
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance diff, MobSpawnType reason, @Nullable SpawnGroupData data) {
        SpawnGroupData d = super.finalizeSpawn(level, diff, reason, data);
        applyConfigStats();
        return d;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        core.save(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        core.load(tag);
    }

    @Override
    protected int getBaseExperienceReward() {
        return 0;
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {}

    @Override
    protected void dropEquipment() {}

    /** Враги не дропают ничего: ванильная таблица лута даже не запрашивается. */
    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {}

    @Override
    public boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double dist) {
        return false;
    }

    @Override
    public void checkDespawn() {}

    @Override
    public boolean canPickUpLoot() {
        return false;
    }
}
