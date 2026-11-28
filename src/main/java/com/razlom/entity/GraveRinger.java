package com.razlom.entity;

import com.razlom.combat.AttackShape;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.run.RunManager;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.level.Level;

/** Звонарь запоминает позицию игрока и предупреждает о круге, который вынуждает уйти с места. */
public final class GraveRinger extends SparkMage {
    public static final float TOLL_RADIUS = 3.4f, TOLL_DAMAGE = 6f;
    public static final int TOLL_WINDUP = 25;

    public GraveRinger(EntityType<? extends AbstractIllager> type, Level level) {
        super(type, level);
    }

    @Override
    public void applyConfigStats() {
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(23);
        setHealth(getMaxHealth());
    }

    @Override
    protected void ai() {
        var target = core().target();
        switch (core().phase()) {
            case EnemyCore.MOVE -> {
                if (target == null) { getNavigation().stop(); return; }
                getLookControl().setLookAt(target, 30, 30);
                if (core().cooldown <= 0 && distanceToSqr(target) <= 14 * 14 && hasLineOfSight(target)) {
                    getNavigation().stop();
                    core().beginWindup(new AttackShape.Circle(target.getX(), target.getY(), target.getZ(), TOLL_RADIUS),
                            TOLL_WINDUP, Messages.STYLE_RUNE);
                    level().playSound(null, blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 1f, 0.75f);
                } else if (tickCount % 8 == 0 && (distanceToSqr(target) > 10 * 10 || !hasLineOfSight(target))) {
                    getNavigation().moveTo(target, 1.0);
                } else if (distanceToSqr(target) <= 8 * 8) {
                    getNavigation().stop();
                }
            }
            case EnemyCore.WINDUP -> {
                getNavigation().stop();
                setDeltaMovement(0, getDeltaMovement().y, 0);
                if (core().phaseDone() && core().shape instanceof AttackShape.Circle toll) {
                    core().resolve(toll, TOLL_DAMAGE);
                    var run = RunManager.byId(core().runId);
                    if (run != null && run.player() != null) run.hazards().resonateBell(run.player(), position());
                    Net.toTracking(this, Messages.Fx.at(Messages.FX_BURST, toll.x(), toll.y(), toll.z(), toll.radius()));
                    level().playSound(null, toll.x(), toll.y(), toll.z(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 1f, 0.8f);
                    core().cooldown = 62;
                    core().setPhase(EnemyCore.RECOVER, 16);
                }
            }
            default -> {
                if (core().phaseDone()) core().setPhase(EnemyCore.MOVE, 0);
            }
        }
    }
}
