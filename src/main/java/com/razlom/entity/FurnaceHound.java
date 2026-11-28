package com.razlom.entity;

import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.net.Messages;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class FurnaceHound extends RiftMonster {
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(FurnaceHound.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> LENGTH = SynchedEntityData.defineId(FurnaceHound.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> BURN = SynchedEntityData.defineId(FurnaceHound.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> CHARGE = SynchedEntityData.defineId(FurnaceHound.class, EntityDataSerializers.BYTE);
    private static final EnemyCore.Data DATA = new EnemyCore.Data(PHASE, LENGTH, BURN, CHARGE);
    private Vec3 direction = Vec3.ZERO;
    private boolean hit;
    private boolean stunned;

    public FurnaceHound(EntityType<? extends Monster> type, Level level) { super(type, level); }

    public static net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 22).add(Attributes.MOVEMENT_SPEED, 0.34)
                .add(Attributes.FOLLOW_RANGE, 32).add(Attributes.KNOCKBACK_RESISTANCE, 0.2);
    }

    @Override protected EnemyCore.Data coreData() { return DATA; }
    @Override public void applyConfigStats() { setHealth(getMaxHealth()); core.cooldown = 18; }
    @Override public float incomingDamageMultiplier() { return stunned && core.phase() == EnemyCore.RECOVER ? 1.5f : 1; }
    @Override public int hitStopTicks(int requested) { return core.phase() == EnemyCore.ACTIVE ? 0 : requested; }
    @Override public double knockbackMultiplier() { return core.phase() == EnemyCore.ACTIVE ? 0 : 0.75; }

    @Override protected void ai() {
        switch (core.phase()) {
            case EnemyCore.MOVE -> {
                var target = core.target();
                if (target == null) { getNavigation().stop(); return; }
                double distance = distanceTo(target);
                if (core.cooldown > 0 || distance > 12 || !hasLineOfSight(target)) {
                    if (tickCount % 5 == 0) getNavigation().moveTo(target, 1.13);
                    return;
                }
                direction = core.intercept(target, 5, 1.3).subtract(position()).multiply(1, 0, 1).normalize();
                if (direction.lengthSqr() == 0) direction = Vec3.directionFromRotation(0, getYRot());
                var end = position().add(direction.scale(10));
                float yaw = EnemyCore.yawTo(this, end);
                setYRot(yaw); yBodyRot = yaw; yHeadRot = yaw;
                getNavigation().stop();
                hit = stunned = false;
                core.beginWindup(new AttackShape.Line(getX(), getY(), getZ(), end.x, end.z, 0.65f), 14, Messages.STYLE_FIRE);
                playSound(SoundEvents.WOLF_GROWL, 1, 0.7f);
            }
            case EnemyCore.WINDUP -> {
                lockMovement();
                if (core.phaseDone()) core.setPhase(EnemyCore.ACTIVE, 10);
            }
            case EnemyCore.ACTIVE -> {
                lockMovement();
                Vec3 from = position();
                move(MoverType.SELF, direction);
                if (!hit) {
                    var sweep = new AttackShape.Line(from.x, from.y, from.z, getX(), getZ(), 0.65f);
                    for (var player : core.targetsInArea(sweep)) if (hasLineOfSight(player)) {
                        hit = true;
                        if (Damage.enemyHitsPlayer(this, player, 5) && player.isAlive()
                                && com.razlom.run.RunManager.isActive(core.runId)) player.igniteForSeconds(2);
                        break;
                    }
                }
                if (horizontalCollision || position().distanceToSqr(from) < 0.70) {
                    stunned = true;
                    core.setPhase(EnemyCore.RECOVER, 40);
                    playSound(SoundEvents.ANVIL_LAND, 0.85f, 1.15f);
                } else if (core.phaseDone()) {
                    core.setPhase(EnemyCore.RECOVER, 14);
                }
            }
            default -> {
                lockMovement();
                if (core.phaseDone()) {
                    stunned = false;
                    core.cooldown = 20;
                    core.setPhase(EnemyCore.MOVE, 0);
                }
            }
        }
    }
}
