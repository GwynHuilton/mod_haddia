package com.razlom.entity;

import com.razlom.combat.AttackShape;
import com.razlom.net.Messages;
import com.razlom.registry.ModRegistry;
import com.razlom.run.RunManager;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class NicheKeeper extends RiftMonster {
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(NicheKeeper.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> LENGTH = SynchedEntityData.defineId(NicheKeeper.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> BURN = SynchedEntityData.defineId(NicheKeeper.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> CHARGE = SynchedEntityData.defineId(NicheKeeper.class, EntityDataSerializers.BYTE);
    private static final EnemyCore.Data DATA = new EnemyCore.Data(PHASE, LENGTH, BURN, CHARGE);
    private long summonAt;
    private Vec3 niche;

    public NicheKeeper(EntityType<? extends Monster> type, Level level) { super(type, level); }
    public static net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 28).add(Attributes.MOVEMENT_SPEED, 0.23)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override protected EnemyCore.Data coreData() { return DATA; }
    @Override public void applyConfigStats() {
        setHealth(getMaxHealth());
        summonAt = level().getGameTime() + 62;
    }

    boolean readyToSummon(long now) { return now >= summonAt; }

    @Override protected void ai() {
        var run = RunManager.byId(core.runId);
        var target = core.target();
        if (run == null || target == null) return;
        switch (core.phase()) {
            case EnemyCore.MOVE -> {
                getLookControl().setLookAt(target, 30, 30);
                long now = level().getGameTime();
                if (now >= summonAt) {
                    niche = run.hazards().nearestNiche(position());
                    var area = new AttackShape.Circle(niche.x, niche.y, niche.z, 1.5f);
                    lockMovement();
                    core.beginWindup(area, 20, Messages.STYLE_MEMORY);
                    summonAt = now + 120;
                    playSound(SoundEvents.EVOKER_PREPARE_SUMMON, 0.9f, 0.7f);
                } else if (core.cooldown <= 0 && distanceTo(target) <= 10 && hasLineOfSight(target)) {
                    niche = null;
                    Vec3 point = core.intercept(target, 6, 1.6);
                    lockMovement();
                    core.beginWindup(new AttackShape.Circle(point.x, point.y, point.z, 1.75f), 20, Messages.STYLE_RUNE);
                } else if (tickCount % 8 == 0 && (distanceTo(target) > 9 || !hasLineOfSight(target))) {
                    getNavigation().moveTo(target, 0.95);
                }
            }
            case EnemyCore.WINDUP -> {
                lockMovement();
                if (!core.phaseDone()) return;
                if (niche != null) {
                    run.waves().reinforce(this, ModRegistry.BONE_SHARD.get(), niche, 2);
                    run.hazards().restoreNiche(niche);
                    niche = null;
                } else if (core.shape != null) core.resolve(core.shape, 3);
                core.setPhase(EnemyCore.RECOVER, 15);
            }
            default -> {
                if (core.phaseDone()) {
                    core.cooldown = 58;
                    core.setPhase(EnemyCore.MOVE, 0);
                }
            }
        }
    }
}
