package com.razlom.entity;

import com.razlom.RazlomConfig;
import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Искровой маг: модель заклинателя. Держится на дистанции, ставит 3 руны под игроком, убегает телепортом. */
public class SparkMage extends AbstractIllager implements RiftEnemy {
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(SparkMage.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> PHASE_LEN = SynchedEntityData.defineId(SparkMage.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> BURN = SynchedEntityData.defineId(SparkMage.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> CHARGE = SynchedEntityData.defineId(SparkMage.class, EntityDataSerializers.BYTE);
    private static final EnemyCore.Data DATA = new EnemyCore.Data(PHASE, PHASE_LEN, BURN, CHARGE);

    private final EnemyCore core;
    private final List<AttackShape> runes = new ArrayList<>();
    private int teleportCooldown;
    private BlockPos focusedUrn;
    private static final int URN_WINDUP = 20;

    public SparkMage(EntityType<? extends AbstractIllager> type, Level level) {
        super(type, level);
        this.core = new EnemyCore(this, DATA);
        this.xpReward = 0;
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 16.0)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    @Override
    public EnemyCore core() {
        return core;
    }

    @Override
    public void applyConfigStats() {
        double hp = RazlomConfig.balance(RazlomConfig.MAGE_HEALTH, 36);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        setHealth((float) hp);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        DATA.define(builder);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (core != null) core.onSyncedData(key);
    }

    @Override
    protected void registerGoals() {}

    @Override
    public void tick() {
        if (!level().isClientSide && core.tickHitStop()) return;
        super.tick();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!core.serverTick()) return;
        if (teleportCooldown > 0) teleportCooldown--;
        ai();
    }

    protected void ai() {
        Player target = core.target();
        switch (core.phase()) {
            case EnemyCore.MOVE -> {
                if (target == null) { getNavigation().stop(); return; }
                getLookControl().setLookAt(target, 30f, 30f);
                double dist = distanceTo(target);
                double keep = RazlomConfig.MAGE_KEEP_DISTANCE.get();
                if (dist < RazlomConfig.MAGE_PANIC_DISTANCE.get() && teleportCooldown <= 0) {
                    teleportAway(target);
                    return;
                }
                if (tickCount % 8 == 0) {
                    if (dist < keep - 1.5) {
                        Vec3 away = position().subtract(target.position()).multiply(1, 0, 1);
                        away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
                        Vec3 dest = clampToArena(position().add(away.scale(4)));
                        getNavigation().moveTo(dest.x, dest.y, dest.z, 1.1);
                    } else if (dist > keep + 2) {
                        getNavigation().moveTo(target, 1.0);
                    } else {
                        getNavigation().stop();
                    }
                }
                if (core.cooldown <= 0 && hasLineOfSight(target)) {
                    Run run = RunManager.byId(core.runId);
                    BlockPos urn = target instanceof ServerPlayer player && run != null
                            ? run.hazards().urnNear(player, position()) : null;
                    if (urn != null) focusUrn(urn);
                    else castRunes(target);
                }
            }
            case EnemyCore.WINDUP -> {
                getNavigation().stop();
                setDeltaMovement(0, getDeltaMovement().y, 0);
                if (target != null) getLookControl().setLookAt(target, 30f, 30f);
                if (focusedUrn != null && tickCount % 3 == 0) drawUrnTether();
                if (core.phaseDone()) {
                    if (focusedUrn != null) {
                        Run run = RunManager.byId(core.runId);
                        if (run != null && run.player() != null) run.hazards().igniteUrn(run.player(), focusedUrn);
                        focusedUrn = null;
                    } else explodeRunes();
                    core.setPhase(EnemyCore.RECOVER, 10);
                }
            }
            default -> {
                if (core.phaseDone()) core.setPhase(EnemyCore.MOVE, 0);
            }
        }
    }

    private void focusUrn(BlockPos block) {
        focusedUrn = block;
        runes.clear();
        Vec3 urn = Vec3.atBottomCenterOf(block);
        core.beginWindup(new AttackShape.Circle(urn.x, urn.y, urn.z, com.razlom.run.Hazards.URN_RADIUS),
                URN_WINDUP, Messages.STYLE_MEMORY);
        core.cooldown = RazlomConfig.ticks(RazlomConfig.MAGE_COOLDOWN);
        level().playSound(null, block, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.HOSTILE, 1f, 0.66f);
    }

    private void drawUrnTether() {
        if (!(level() instanceof ServerLevel server)) return;
        Vec3 start = getEyePosition(), end = Vec3.atCenterOf(focusedUrn);
        for (int i = 1; i <= 7; i++) {
            Vec3 point = start.lerp(end, i / 8.0);
            server.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, point.x, point.y, point.z, 1, 0.03, 0.03, 0.03, 0.01);
        }
    }

    private void castRunes(Player target) {
        getNavigation().stop();
        runes.clear();
        float r = (float) RazlomConfig.MAGE_RUNE_RADIUS.get().doubleValue();
        double y = target.getY();
        Vec3 intercept = core.intercept(target, 9, 3.5);
        runes.add(new AttackShape.Circle(intercept.x, y, intercept.z, r));
        Vec3 motion = intercept.subtract(target.position()).multiply(1, 0, 1);
        if (motion.lengthSqr() > 0.48) {
            Vec3 direction = motion.normalize();
            addRune(intercept.add(direction.scale(2.0)), r);
            addRune(target.position().subtract(direction.scale(0.7)), r);
        } else {
            double base = random.nextDouble() * Math.PI * 2;
            for (int i = 0; i < 2; i++) {
                double a = base + Math.PI * (0.6 + 0.8 * i) + (random.nextDouble() - 0.5) * 0.5;
                double d = 1.8 + random.nextDouble() * 0.9;
                addRune(target.position().add(Math.cos(a) * d, 0, Math.sin(a) * d), r);
            }
        }
        int windup = RazlomConfig.ticks(RazlomConfig.MAGE_WINDUP);
        core.shape = runes.get(0);
        core.setPhase(EnemyCore.WINDUP, windup);
        for (AttackShape s : runes) core.telegraph(s, windup, Messages.STYLE_RUNE);
        core.cooldown = RazlomConfig.ticks(RazlomConfig.MAGE_COOLDOWN);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.EVOKER_PREPARE_ATTACK, SoundSource.HOSTILE, 1f, 1.3f);
    }

    private void addRune(Vec3 pos, float radius) {
        Vec3 clamped = clampToArena(pos);
        runes.add(new AttackShape.Circle(clamped.x, clamped.y, clamped.z, radius));
    }

    /** Взрыв рун: каждый игрок получает урон не больше одного раза, даже если стоит в нескольких рунах. */
    private void explodeRunes() {
        Set<ServerPlayer> hit = new HashSet<>();
        for (AttackShape s : runes) {
            for (ServerPlayer p : core.targetsInArea(s)) {
                if (hit.add(p)) Damage.enemyHitsPlayer(this, p, (float) RazlomConfig.balance(RazlomConfig.MAGE_DAMAGE, 9));
            }
            if (s instanceof AttackShape.Circle c) {
                Net.toTracking(this, Messages.Fx.at(Messages.FX_BURST, c.x(), c.y(), c.z(), c.radius()));
                level().playSound(null, c.x(), c.y(), c.z(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 0.7f, 1.4f);
            }
        }
        runes.clear();
    }

    private void teleportAway(Player target) {
        Vec3 from = position();
        double keep = RazlomConfig.MAGE_KEEP_DISTANCE.get();
        for (int attempt = 0; attempt < 16; attempt++) {
            double a = random.nextDouble() * Math.PI * 2;
            Vec3 dest = clampToArena(new Vec3(target.getX() + Math.cos(a) * keep, getY(), target.getZ() + Math.sin(a) * keep));
            if (dest.distanceToSqr(target.position()) < 16) continue;
            if (randomTeleport(dest.x, dest.y + 0.5, dest.z, false)) {
                teleportCooldown = RazlomConfig.ticks(RazlomConfig.MAGE_TELEPORT_COOLDOWN);
                Net.toTracking(this, new Messages.Fx(Messages.FX_TELEPORT, from.x, from.y, from.z, getX(), getY(), getZ(), 0));
                level().playSound(null, from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.8f, 1.5f);
                return;
            }
        }
        teleportCooldown = 20;
    }

    private Vec3 clampToArena(Vec3 p) {
        if (core.runId == 0) return p;
        Run run = RunManager.byId(core.runId);
        if (run == null) return p;
        AABB box = run.arenaInner().deflate(1.0, 0, 1.0);
        return new Vec3(Mth.clamp(p.x, box.minX, box.maxX), run.arenaCenter().y, Mth.clamp(p.z, box.minZ, box.maxZ));
    }

    @Override
    public AbstractIllager.IllagerArmPose getArmPose() {
        return core.phase() == EnemyCore.WINDUP ? AbstractIllager.IllagerArmPose.SPELLCASTING : AbstractIllager.IllagerArmPose.CROSSED;
    }

    @Override
    public void applyRaidBuffs(ServerLevel level, int wave, boolean unused) {}

    @Override
    public SoundEvent getCelebrateSound() {
        return SoundEvents.EVOKER_CELEBRATE;
    }

    @Override
    public boolean canJoinRaid() {
        return false;
    }

    @Override
    public boolean canBeLeader() {
        return false;
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance diff, MobSpawnType reason, @Nullable SpawnGroupData data) {
        SpawnGroupData d = super.finalizeSpawn(level, diff, reason, data);
        setPatrolLeader(false);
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
    protected SoundEvent getAmbientSound() {
        return SoundEvents.EVOKER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource src) {
        return SoundEvents.EVOKER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.EVOKER_DEATH;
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
