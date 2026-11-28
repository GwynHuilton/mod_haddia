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

public final class SlagDroplet extends RiftMonster {
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(SlagDroplet.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> LENGTH = SynchedEntityData.defineId(SlagDroplet.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> BURN = SynchedEntityData.defineId(SlagDroplet.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> CHARGE = SynchedEntityData.defineId(SlagDroplet.class, EntityDataSerializers.BYTE);
    private static final EnemyCore.Data DATA = new EnemyCore.Data(PHASE, LENGTH, BURN, CHARGE);

    public SlagDroplet(EntityType<? extends Monster> type, Level level) { super(type, level); }
    public boolean small() { return getType() == ModRegistry.SLAG_SPLINTER.get(); }
    public static net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 12).add(Attributes.MOVEMENT_SPEED, 0.22)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override protected EnemyCore.Data coreData() { return DATA; }
    @Override public void applyConfigStats() {
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(small() ? 5 : 12);
        setHealth(getMaxHealth());
    }

    @Override protected void ai() {
        if (small() && tickCount % 25 == 5 && onGround()) {
            var run = RunManager.byId(core.runId);
            if (run != null) run.hazards().addSlagPool(position());
        }
        switch (core.phase()) {
            case EnemyCore.MOVE -> {
                var target = core.target();
                if (target == null) return;
                getLookControl().setLookAt(target, 30, 30);
                if (core.cooldown <= 0 && distanceTo(target) < 1.6 && hasLineOfSight(target)) {
                    lockMovement();
                    core.beginWindup(new AttackShape.Circle(getX(), getY(), getZ(), 1.65f), 12, Messages.STYLE_FIRE);
                } else if (tickCount % 5 == 0) {
                    getNavigation().moveTo(target, 1.05);
                }
            }
            case EnemyCore.WINDUP -> {
                lockMovement();
                if (core.phaseDone()) {
                    if (core.shape != null) core.resolve(core.shape, small() ? 2 : 3);
                    playSound(SoundEvents.SLIME_ATTACK, 0.8f, 0.65f);
                    core.setPhase(EnemyCore.RECOVER, 14);
                }
            }
            default -> {
                if (core.phaseDone()) {
                    core.cooldown = 24;
                    core.setPhase(EnemyCore.MOVE, 0);
                }
            }
        }
    }

    public void split() {
        var run = RunManager.byId(core.runId);
        if (run == null || small()) return;
        if (getPersistentData().getBoolean("RazlomSlagSummon") && run.hazards().slagStage() != null) {
            run.hazards().slagStage().splitDroplet(position());
        } else {
            run.waves().reinforce(this, ModRegistry.SLAG_SPLINTER.get(), position(), 2);
        }
    }
}
