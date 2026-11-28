package com.razlom.entity;

import com.razlom.RazlomConfig;
import com.razlom.combat.AttackShape;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.registry.ModRegistry;
import net.minecraft.world.level.ClipContext;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Литейщик: зомби в броне со щитом. Медленно поворачивается — его можно обойти.
 * Щит спереди (дуга 90°) блокирует направленные удары, удар в спину ×1,5, волна молота бьёт сквозь щит.
 */
public class Founder extends RiftMonster {
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(Founder.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> PHASE_LEN = SynchedEntityData.defineId(Founder.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> BURN = SynchedEntityData.defineId(Founder.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> CHARGE = SynchedEntityData.defineId(Founder.class, EntityDataSerializers.BYTE);
    private static final EnemyCore.Data DATA = new EnemyCore.Data(PHASE, PHASE_LEN, BURN, CHARGE);
    public static final float TURN_SPEED = 7f;
    private boolean cleaveNext = true;

    public Founder(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.moveControl = new SlowTurnMoveControl(this);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 30.0)
                .add(Attributes.MOVEMENT_SPEED, 0.2)
                .add(Attributes.ATTACK_DAMAGE, 8.0)
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.4)
                .add(Attributes.ARMOR, 0.0);
    }

    @Override
    protected EnemyCore.Data coreData() {
        return DATA;
    }

    private boolean elite() { return getType() == ModRegistry.ELITE_FOUNDER.get(); }

    @Override
    public int getTeamColor() {
        return elite() ? 0x41E0CD : super.getTeamColor();
    }

    @Override
    public void applyConfigStats() {
        double hp = RazlomConfig.balance(RazlomConfig.FOUNDER_HEALTH, 70) * (elite() ? 2.5 : 1);
        if (elite()) setGlowingTag(true);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        setHealth((float) hp);
        setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.CHAINMAIL_LEGGINGS));
        setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        for (EquipmentSlot s : EquipmentSlot.values()) setDropChance(s, 0f);
    }

    @Override
    protected BodyRotationControl createBodyControl() {
        // тело всегда смотрит туда же, куда yaw — щит поворачивается вместе с литейщиком
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                Founder.this.yBodyRot = Founder.this.getYRot();
                Founder.this.yHeadRot = Mth.approachDegrees(Founder.this.yHeadRot, Founder.this.getYRot(), 20f);
            }
        };
    }

    @Override
    public float directionalMultiplier(Vec3 from, boolean pierceShield) {
        if (elite() && core.phase() == EnemyCore.RECOVER) return 1f;
        float toAttacker = EnemyCore.yawTo(this, from);
        float diff = Math.abs(Mth.wrapDegrees(toAttacker - getYRot()));
        float half = (float) (RazlomConfig.FOUNDER_SHIELD_ARC.get() / 2.0);
        if (diff <= half) return pierceShield ? 1f : frontalGuard();
        if (diff >= 135f) return (float) RazlomConfig.FOUNDER_BACKSTAB_MULT.get().doubleValue();
        return 1f;
    }

    protected float frontalGuard() { return elite() ? 0f : 0.2f; }

    @Override
    protected void ai() {
        Player target = core.target();
        switch (core.phase()) {
            case EnemyCore.MOVE -> {
                if (target == null) { getNavigation().stop(); return; }
                float want = EnemyCore.yawTo(this, target.position());
                boolean cleave = elite() && cleaveNext;
                double r = cleave ? 7 : RazlomConfig.FOUNDER_RADIUS.get();
                double dist = distanceTo(target);
                if (dist > r - 0.6) {
                    if (tickCount % 5 == 0) getNavigation().moveTo(target, 1.0);
                } else {
                    getNavigation().stop();
                    turnTowards(want);
                }
                if (core.cooldown <= 0 && dist <= r - 0.3) {
                    getNavigation().stop();
                    AttackShape shape = cleave ? cleave(target, r) : new AttackShape.Circle(getX(), getY(), getZ(), (float) r);
                    if (elite()) cleaveNext = !cleaveNext;
                    core.beginWindup(shape, cleave ? 20 : RazlomConfig.ticks(RazlomConfig.FOUNDER_WINDUP), Messages.STYLE_FIRE);
                    level().playSound(null, getX(), getY(), getZ(), SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 1.0f, 0.5f);
                    level().playSound(null, getX(), getY(), getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 0.6f, 0.6f);
                }
            }
            case EnemyCore.WINDUP -> {
                getNavigation().stop();
                setDeltaMovement(0, getDeltaMovement().y, 0);
                if (core.phaseDone() && core.shape != null) {
                    core.resolve(core.shape, (float) RazlomConfig.balance(RazlomConfig.FOUNDER_DAMAGE, 12) * (elite() && core.eliteAffixes() == 0 ? 1.3f : 1f));
                    if (core.shape instanceof AttackShape.Line lane && level() instanceof ServerLevel server) {
                        for (Vec3 point : lane.telegraphPoints(0.5)) {
                            server.sendParticles(ParticleTypes.FLAME,
                                    point.x, point.y, point.z, 2, 0.12, 0.2, 0.12, 0.03);
                        }
                    } else if (core.shape instanceof AttackShape.Circle circle) {
                        Net.toTracking(this, Messages.Fx.at(Messages.FX_SLAM, getX(), getY(), getZ(), circle.radius()));
                    }
                    level().playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.9f, 0.55f);
                    core.setPhase(EnemyCore.ACTIVE, 4);
                }
            }
            case EnemyCore.ACTIVE -> {
                if (core.phaseDone()) {
                    core.setPhase(EnemyCore.RECOVER, RazlomConfig.ticks(RazlomConfig.FOUNDER_RECOVER));
                    core.cooldown = 10;
                }
            }
            default -> {
                if (core.phaseDone()) core.setPhase(EnemyCore.MOVE, 0);
            }
        }
    }

    private AttackShape.Line cleave(Player target, double range) {
        Vec3 start = position().add(0, 1, 0);
        Vec3 dir = Vec3.directionFromRotation(0, EnemyCore.yawTo(this, target.position()));
        Vec3 end = start.add(dir.scale(range));
        Vec3 stop = level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getLocation();
        return new AttackShape.Line(getX(), getY(), getZ(), stop.x, stop.z, 0.9f);
    }

    private void turnTowards(float yaw) {
        float y = Mth.approachDegrees(getYRot(), yaw, TURN_SPEED);
        setYRot(y);
        yBodyRot = y;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.ZOMBIE_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource src) {
        return SoundEvents.ZOMBIE_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ZOMBIE_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 0.6f + random.nextFloat() * 0.1f;
    }

    /** Поворот при движении не быстрее TURN_SPEED градусов за тик. */
    static class SlowTurnMoveControl extends MoveControl {
        SlowTurnMoveControl(Mob mob) {
            super(mob);
        }

        @Override
        protected float rotlerp(float from, float to, float max) {
            return super.rotlerp(from, to, Math.min(max, TURN_SPEED));
        }
    }
}
