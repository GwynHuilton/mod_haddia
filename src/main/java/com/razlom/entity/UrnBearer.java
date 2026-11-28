package com.razlom.entity;

import com.razlom.combat.AttackShape;
import com.razlom.net.Messages;
import com.razlom.run.RunManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class UrnBearer extends RiftMonster {
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(UrnBearer.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> LENGTH = SynchedEntityData.defineId(UrnBearer.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> BURN = SynchedEntityData.defineId(UrnBearer.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> CHARGE = SynchedEntityData.defineId(UrnBearer.class, EntityDataSerializers.BYTE);
    private static final EnemyCore.Data DATA = new EnemyCore.Data(PHASE, LENGTH, BURN, CHARGE);
    private BlockPos landing;

    public UrnBearer(EntityType<? extends Monster> type, Level level) { super(type, level); }
    public static net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 14).add(Attributes.MOVEMENT_SPEED, 0.26)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override protected EnemyCore.Data coreData() { return DATA; }
    @Override public void applyConfigStats() { setHealth(getMaxHealth()); core.cooldown = 20; }

    @Override protected void ai() {
        var run = RunManager.byId(core.runId);
        if (run == null) return;
        switch (core.phase()) {
            case EnemyCore.MOVE -> {
                var target = core.target();
                if (target == null) { getNavigation().stop(); return; }
                getLookControl().setLookAt(target, 30, 30);
                if (core.cooldown <= 0 && distanceTo(target) <= 13 && hasLineOfSight(target)) {
                    landing = run.hazards().findPotLanding(core.intercept(target, 8, 2.2));
                    if (landing != null) {
                        var point = Vec3.atBottomCenterOf(landing);
                        lockMovement();
                        core.beginWindup(new AttackShape.Circle(point.x, point.y, point.z, 2.5f), 22, Messages.STYLE_RUNE);
                        playSound(SoundEvents.DECORATED_POT_HIT, 1, 0.65f);
                        return;
                    }
                }
                if (tickCount % 7 == 0) {
                    if (distanceTo(target) > 9 || !hasLineOfSight(target)) getNavigation().moveTo(target, 1.05);
                    else getNavigation().stop();
                }
            }
            case EnemyCore.WINDUP -> {
                lockMovement();
                if (core.phaseDone()) {
                    if (landing != null) run.hazards().launchPot(position().add(0, 1.4, 0), landing);
                    landing = null;
                    core.setPhase(EnemyCore.RECOVER, 18);
                }
            }
            default -> {
                if (core.phaseDone()) {
                    core.cooldown = 65;
                    core.setPhase(EnemyCore.MOVE, 0);
                }
            }
        }
    }

    public void interruptThrow() {
        if (landing == null || core.phase() != EnemyCore.WINDUP) return;
        landing = null;
        core.setPhase(EnemyCore.RECOVER, 30);
        var run = RunManager.byId(core.runId);
        if (run != null) run.hazards().detonateCarriedPot(position());
    }
}
