package com.razlom.entity;

import com.razlom.RazlomConfig;
import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.net.Messages;
import com.razlom.run.RunManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Потерянная душа: предупреждает о прыжке и наносит урон только телом во время движения. */
public class CoalImp extends RiftMonster {
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(CoalImp.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> PHASE_LEN = SynchedEntityData.defineId(CoalImp.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> BURN = SynchedEntityData.defineId(CoalImp.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> CHARGE = SynchedEntityData.defineId(CoalImp.class, EntityDataSerializers.BYTE);
    private static final EnemyCore.Data DATA = new EnemyCore.Data(PHASE, PHASE_LEN, BURN, CHARGE);
    public static final int LEAP_TICKS = 5;
    public static final int RECOVER_TICKS = 14;

    private Vec3 leapDir = Vec3.ZERO;
    private Vec3 leapStepFrom;
    private final Set<UUID> leapContacts = new HashSet<>();

    public CoalImp(EntityType<? extends Monster> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 8.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 3.0)
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.0);
    }

    @Override
    protected EnemyCore.Data coreData() {
        return DATA;
    }

    @Override
    public void applyConfigStats() {
        double hp = getType() == com.razlom.registry.ModRegistry.BONE_SHARD.get() ? 4 : RazlomConfig.balance(RazlomConfig.IMP_HEALTH, 20);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        setHealth((float) hp);
        core.cooldown = random.nextInt(7);
    }

    @Override
    protected void ai() {
        Player target = core.target();
        switch (core.phase()) {
            case EnemyCore.MOVE -> {
                if (target == null) { getNavigation().stop(); return; }
                getLookControl().setLookAt(target, 30f, 30f);
                double leap = RazlomConfig.IMP_LEAP.get();
                double dist = distanceTo(target);
                if (core.cooldown <= 0 && dist <= leap + 0.8 && onGround() && hasLineOfSight(target) && attackSlotAvailable()) {
                    getNavigation().stop();
                    Vec3 dir = new Vec3(target.getX() - getX(), 0, target.getZ() - getZ());
                    leapDir = dir.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, getYRot()) : dir.normalize();
                    float yaw = EnemyCore.yawTo(this, position().add(leapDir));
                    setYRot(yaw); yBodyRot = yaw; yHeadRot = yaw;
                    AttackShape shape = new AttackShape.Line(getX(), getY(), getZ(),
                            getX() + leapDir.x * leap, getZ() + leapDir.z * leap, 0.7f);
                    core.beginWindup(shape, RazlomConfig.ticks(RazlomConfig.IMP_WINDUP), Messages.STYLE_SPARKS);
                    core.cooldown = Math.max(8, RazlomConfig.ticks(RazlomConfig.IMP_COOLDOWN) - (core.tactical() ? 5 : 0))
                            + random.nextInt(7);
                    level().playSound(null, getX(), getY(), getZ(), SoundEvents.VEX_CHARGE, SoundSource.HOSTILE, 1.0f, 0.6f);
                    level().playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.5f, 1.8f);
                } else if (tickCount % 5 == 0) {
                    getNavigation().moveTo(target, 1.15);
                }
            }
            case EnemyCore.WINDUP -> {
                getNavigation().stop();
                setDeltaMovement(0, getDeltaMovement().y, 0);
                if (core.phaseDone() && core.shape != null) {
                    leapContacts.clear();
                    core.setPhase(EnemyCore.ACTIVE, LEAP_TICKS);
                    leapMotion(true);
                    level().playSound(null, getX(), getY(), getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 0.6f, 1.6f);
                }
            }
            case EnemyCore.ACTIVE -> {
                if (core.phaseDone()) {
                    setDeltaMovement(Vec3.ZERO);
                    core.setPhase(EnemyCore.RECOVER, RECOVER_TICKS);
                } else leapMotion(false);
            }
            default -> {
                if (core.phaseDone()) core.setPhase(EnemyCore.MOVE, 0);
            }
        }
    }

    private boolean attackSlotAvailable() {
        if (core.runId == 0) return true;
        var run = RunManager.byId(core.runId);
        return run != null && run.trySoulAttack(this);
    }

    private void leapMotion(boolean first) {
        leapStepFrom = position(); // после возможного возврата в арену; телепортация не является атакой
        double speed = RazlomConfig.IMP_LEAP.get() / LEAP_TICKS;
        setDeltaMovement(leapDir.x * speed, first ? 0.25 : getDeltaMovement().y, leapDir.z * speed);
    }

    /** Точный проход хитбокса между фактическими позициями, включая быстрый прыжок и диагональ. */
    public boolean leapTouches(AABB target, Vec3 from, Vec3 to) {
        AABB expanded = target.inflate(getBbWidth() / 2.0, getBbHeight() / 2.0, getBbWidth() / 2.0);
        Vec3 a = from.add(0, getBbHeight() / 2.0, 0), b = to.add(0, getBbHeight() / 2.0, 0);
        return expanded.contains(a) || expanded.contains(b) || expanded.clip(a, b).isPresent();
    }

    private void resolveLeapContacts(Vec3 from) {
        Vec3 to = position();
        AABB swept = getBoundingBox().expandTowards(from.subtract(to)).inflate(0.001);
        for (ServerPlayer p : level().getEntitiesOfClass(ServerPlayer.class, swept,
                p -> p.isAlive() && !p.isSpectator() && !leapContacts.contains(p.getUUID()))) {
            if (!leapTouches(p.getBoundingBox(), from, to)) continue;
            // Уклонение тоже погашает контакт: этот прыжок не ударит после окончания неуязвимости.
            leapContacts.add(p.getUUID());
            Damage.enemyHitsPlayer(this, p, (float) RazlomConfig.balance(RazlomConfig.IMP_DAMAGE, 5));
        }
    }

    /** Клиент: души-искры над хвостом и из глазниц. */
    @Override
    public void tick() {
        leapStepFrom = null;
        super.tick();
        if (!level().isClientSide && leapStepFrom != null && isAlive() && core.phase() == EnemyCore.ACTIVE)
            resolveLeapContacts(leapStepFrom);
        if (level().isClientSide && random.nextInt(4) == 0) {
            float yaw = yBodyRot * net.minecraft.util.Mth.DEG_TO_RAD;
            double back = -0.75 * 1.15;
            level().addParticle(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME,
                    getX() - net.minecraft.util.Mth.sin(yaw) * back + (random.nextDouble() - 0.5) * 0.2,
                    getY() + 0.75 + random.nextDouble() * 0.2,
                    getZ() + net.minecraft.util.Mth.cos(yaw) * back + (random.nextDouble() - 0.5) * 0.2, 0, 0.02, 0);
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.VEX_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource src) {
        return SoundEvents.SKELETON_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.VEX_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 0.7f + random.nextFloat() * 0.1f;
    }
}
