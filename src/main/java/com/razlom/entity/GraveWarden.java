package com.razlom.entity;

import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.net.Messages;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Элитный щитоносец. Фронт открыт после тяжёлого взмаха. */
public final class GraveWarden extends Founder {
    public static final float SWEEP_RADIUS = 3.8f, SWEEP_ARC = 135f, SWEEP_DAMAGE = 9f;

    public GraveWarden(EntityType<? extends Monster> type, Level level) {
        super(type, level);
    }

    @Override
    public void applyConfigStats() {
        setCustomName(Component.translatable(getType().getDescriptionId()));
        setCustomNameVisible(true);
        super.applyConfigStats();
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(38);
        setHealth(getMaxHealth());
        setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
    }

    @Override
    public float directionalMultiplier(Vec3 from, boolean pierceShield) {
        return super.directionalMultiplier(from, pierceShield || core().phase() == EnemyCore.RECOVER);
    }

    @Override
    protected float frontalGuard() { return 0f; }

    @Override
    protected void ai() {
        var target = core().target();
        switch (core().phase()) {
            case EnemyCore.MOVE -> {
                if (target == null) { getNavigation().stop(); return; }
                if (core().cooldown <= 0 && distanceTo(target) <= SWEEP_RADIUS - 0.5 && hasLineOfSight(target)) {
                    float yaw = EnemyCore.yawTo(this, target.position());
                    setYRot(yaw);
                    yBodyRot = yaw;
                    getNavigation().stop();
                    core().beginWindup(new AttackShape.Arc(getX(), getY(), getZ(), yaw, SWEEP_ARC, SWEEP_RADIUS),
                            22, Messages.STYLE_FIRE);
                    level().playSound(null, blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.HOSTILE, 0.9f, 0.65f);
                } else if (tickCount % 5 == 0) {
                    getNavigation().moveTo(target, 1.1);
                }
            }
            case EnemyCore.WINDUP -> {
                getNavigation().stop();
                setDeltaMovement(0, getDeltaMovement().y, 0);
                if (core().phaseDone() && core().shape != null) {
                    for (var player : core().targetsInArea(core().shape)) {
                        if (hasLineOfSight(player)) Damage.enemyHitsPlayer(this, player, SWEEP_DAMAGE);
                    }
                    level().playSound(null, blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1f, 0.65f);
                    core().cooldown = 38;
                    core().setPhase(EnemyCore.RECOVER, 26);
                }
            }
            default -> {
                if (core().phaseDone()) core().setPhase(EnemyCore.MOVE, 0);
            }
        }
    }
}
