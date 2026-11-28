package com.razlom.entity;

import com.razlom.combat.AttackShape;
import com.razlom.net.Messages;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** Проводит ритуал лечения рядом с ранеными союзниками, затем возвращается к боевым рунам. */
public final class EmberAcolyte extends SparkMage {
    public static final float WARD_RADIUS = 4f, WARD_HEAL = 5f;
    private static final int WARD_WINDUP = 24;
    private AttackShape.Circle ward;
    private int wardsLeft = 2;

    public EmberAcolyte(EntityType<? extends AbstractIllager> type, Level level) {
        super(type, level);
    }

    @Override
    protected void ai() {
        if (ward != null) {
            getNavigation().stop();
            setDeltaMovement(0, getDeltaMovement().y, 0);
            if (core().phaseDone()) {
                for (Mob ally : woundedAllies(ward)) {
                    ally.heal(WARD_HEAL);
                    ((ServerLevel) level()).sendParticles(ParticleTypes.HAPPY_VILLAGER,
                            ally.getX(), ally.getY() + 1, ally.getZ(), 7, 0.3, 0.45, 0.3, 0.1);
                }
                level().playSound(null, blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 0.8f, 1.3f);
                ward = null;
                core().cooldown = 65;
                core().setPhase(EnemyCore.RECOVER, 18);
            }
            return;
        }
        if (core().phase() == EnemyCore.MOVE && core().cooldown <= 0 && wardsLeft > 0 && core().target() != null) {
            var area = new AttackShape.Circle(getX(), getY(), getZ(), WARD_RADIUS);
            if (!woundedAllies(area).isEmpty()) {
                wardsLeft--;
                ward = area;
                getNavigation().stop();
                core().beginWindup(area, WARD_WINDUP, Messages.STYLE_WARD);
                level().playSound(null, blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 0.8f, 0.85f);
                return;
            }
        }
        super.ai();
    }

    private List<Mob> woundedAllies(AttackShape.Circle area) {
        return level().getEntitiesOfClass(Mob.class, new AABB(area.center(), area.center()).inflate(WARD_RADIUS),
                mob -> mob != this && mob.isAlive() && mob.getHealth() < mob.getMaxHealth()
                        && mob instanceof RiftEnemy enemy && enemy.core().runId == core().runId
                        && area.hits(mob.getBoundingBox()) && hasLineOfSight(mob));
    }
}
