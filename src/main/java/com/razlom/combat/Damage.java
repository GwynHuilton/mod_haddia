package com.razlom.combat;

import com.razlom.boon.BoonEvent;
import com.razlom.boon.BoonEvents;
import com.razlom.entity.RiftEnemy;
import com.razlom.entity.EliteAffixes.Affix;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.registry.ModRegistry;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Весь урон мода идёт через этот класс. Типы урона мода входят в теги
 * minecraft:bypasses_cooldown (ванильные 10 тиков неуязвимости не съедают быстрые удары и тики статусов),
 * minecraft:no_knockback (отбрасывание считаем сами по направлению удара), bypasses_armor, bypasses_shield.
 */
public final class Damage {

    public enum Kind { STRIKE, DASH_STRIKE, SPECIAL, LIGHTNING, BURN, OTHER, ENVIRONMENT }

    public static DamageSource source(ServerLevel level, ResourceKey<DamageType> key, @Nullable Entity attacker) {
        var holder = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key);
        return new DamageSource(holder, attacker, attacker);
    }

    /**
     * Урон игрока по врагу.
     * @return фактически нанесённый урон (0 — промах/блок)
     */
    public static float playerHits(@Nullable ServerPlayer player, LivingEntity target, float amount, Kind kind, Vec3 from,
                                   boolean directional, boolean pierceShield, double knockback, int hitStop) {
        return playerHits(player, target, amount, kind, from, directional, pierceShield, knockback, hitStop, false);
    }

    public static boolean reflectsSpecial(@Nullable ServerPlayer player, LivingEntity target) {
        Run run = player == null ? null : RunManager.get(player);
        return run != null && target instanceof RiftEnemy foe && foe.core().runId == run.id()
                && foe.core().hasAffix(Affix.MIRROR);
    }

    public static float playerHits(@Nullable ServerPlayer player, LivingEntity target, float amount, Kind kind, Vec3 from,
                                   boolean directional, boolean pierceShield, double knockback, int hitStop, boolean finisher) {
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive() || target.isDeadOrDying()
                || target instanceof net.minecraft.world.entity.player.Player) return 0;
        if (kind == Kind.SPECIAL && reflectsSpecial(player, target) && target instanceof Mob mirror) {
            level.playSound(null, mirror.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1f, 1.35f);
            Net.toTracking(mirror, Messages.Fx.at(Messages.FX_SHIELD, mirror.getX(), mirror.getY() + 1, mirror.getZ(), 0));
            enemyHitsPlayer(mirror, player, 2);
            return 0;
        }
        float mult = 1f;
        if (directional && target instanceof RiftEnemy enemy) {
            mult = enemy.directionalMultiplier(from, pierceShield);
            if (mult <= 0f) {
                Net.toTracking(target, Messages.Fx.at(Messages.FX_SHIELD, target.getX(), target.getY() + 1.0, target.getZ(), 0));
                level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1f, 0.8f);
                return 0;
            }
        }
        if (player != null && kind != Kind.BURN) {
            amount = BoonEvents.modifyOutgoing(player, target, amount, kind);
        }
        float dealt = amount * mult * (target instanceof RiftEnemy enemy ? enemy.incomingDamageMultiplier() : 1f);
        if (target instanceof RiftEnemy enemy) dealt *= enemy.core().castProtection(finisher || kind == Kind.ENVIRONMENT, dealt);
        Run attackingRun = player == null ? null : RunManager.get(player);
        ResourceKey<DamageType> type = switch (kind) {
            case LIGHTNING -> ModRegistry.DMG_LIGHTNING;
            case SPECIAL -> attackingRun != null && attackingRun.combatClass() == com.razlom.run.RiftClass.HAMMER ? ModRegistry.DMG_THROW : ModRegistry.DMG_STRIKE;
            case BURN -> ModRegistry.DMG_BURN;
            default -> ModRegistry.DMG_STRIKE;
        };
        float before = target.getHealth();
        boolean ok = target.hurt(source(level, type, player), dealt);
        if (!ok) return 0;
        float actual = before - Math.max(0, target.getHealth());
        // смерть засчитывает только тот вызов, чей урон её вызвал (вложенные эффекты даров не дублируют убийство)
        boolean killedHere = target.isDeadOrDying();

        Vec3 dir = new Vec3(target.getX() - from.x, 0, target.getZ() - from.z);
        if (dir.lengthSqr() < 1e-4 && player != null) dir = Vec3.directionFromRotation(0, player.getYRot());
        dir = dir.normalize();
        Vec3 kb = new Vec3(dir.x * knockback, knockback > 0 ? Math.min(0.4, 0.15 + knockback * 0.15) : 0, dir.z * knockback);
        if (target instanceof RiftEnemy enemy) {
            enemy.core().applyHitStop(enemy.hitStopTicks(hitStop), kb.scale(enemy.knockbackMultiplier()));
        } else if (knockback > 0) {
            target.setDeltaMovement(target.getDeltaMovement().add(kb));
            target.hurtMarked = true;
        }

        if (player != null) {
            Run run = RunManager.get(player);
            if (run != null) {
                if (target instanceof RiftEnemy foe && foe.core().runId == run.id()) {
                    boolean environment = kind == Kind.ENVIRONMENT;
                    run.telemetry().outgoing(actual, killedHere, environment);
                    if (actual > 0 && target instanceof Mob mob) run.eliteEffects().successfulHit(player, mob, foe);
                    if (killedHere && environment) {
                        run.stats().gold++;
                        BoonEvents.fire(player, BoonEvent.ENVIRONMENT_KILL, target, target.position());
                    }
                }
                run.combat().onDamageDealt(player, target, actual, kind);
            }
            if (killedHere) onKill(player, target);
        }
        return actual;
    }

    public static void onKill(ServerPlayer player, LivingEntity target) {
        Run run = RunManager.get(player);
        if (run == null) return;
        run.stats().kills++;
        BoonEvents.fire(player, BoonEvent.KILL, target, target.position());
    }

    /** Молния: визуальный эффект и урон. Без щита и отбрасывания (кроме лёгкого толчка). */
    public static float lightning(@Nullable ServerPlayer owner, LivingEntity target, float amount, boolean fromStatus) {
        if (!(target.level() instanceof ServerLevel level)) return 0;
        Net.toTracking(target, new Messages.Fx(Messages.FX_LIGHTNING, target.getX(), target.getY() + 12, target.getZ(),
                        target.getX(), target.getY() + 0.1, target.getZ(), 1f));
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.8f, 1.6f);
        float dealt = playerHits(owner, target, amount, Kind.LIGHTNING, target.position(), false, true, 0.1, 2);
        if (owner != null && dealt > 0) BoonEvents.onLightning(owner, target);
        return dealt;
    }

    public static void burn(@Nullable ServerPlayer owner, LivingEntity target, float amount) {
        if (amount <= 0) return;
        playerHits(owner, target, amount, Kind.BURN, target.position(), false, true, 0, 0);
    }

    /** Урон врага по игроку. Учитывает неуязвимость рывка. */
    public static boolean enemyHitsPlayer(Mob attacker, ServerPlayer target, float amount) {
        if (!(target.level() instanceof ServerLevel level) || amount <= 0) return false;
        Run run = RunManager.get(target);
        if (run != null && run.combat().isInvulnerable(target)) return false;
        if (run != null && attacker instanceof RiftEnemy enemy && enemy.core().runId == run.id()) {
            if (!(attacker instanceof com.razlom.entity.SlagGrabber) || run.hazards().slagStage() == null) {
                amount *= (float) Run.damageForRoom(run.stats().rooms, attacker);
            }
            if (enemy.core().eliteAffixes() != 0) amount *= 1.3f;
        }
        boolean ok = target.hurt(source(level, ModRegistry.DMG_ENEMY, attacker), amount);
        if (ok && (run == null || RunManager.get(target) == run)) {
            Vec3 dir = new Vec3(target.getX() - attacker.getX(), 0, target.getZ() - attacker.getZ());
            if (dir.lengthSqr() > 1e-4) {
                dir = dir.normalize().scale(0.5);
                target.setDeltaMovement(target.getDeltaMovement().add(dir.x, 0.2, dir.z));
                target.hurtMarked = true;
            }
            Net.toPlayer(target, Messages.Fx.at(Messages.FX_SHAKE, 0, 0, 0, 0.6f));
        }
        return ok;
    }

    private Damage() {}
}
