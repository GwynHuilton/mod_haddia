package com.razlom.run;

import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.entity.EliteAffixes.Affix;
import com.razlom.entity.RiftEnemy;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

public final class EliteEffects {
    private record Pulse(Mob owner, AttackShape.Circle shape, long due, Affix affix) {}
    private record Ember(Mob owner, Vec3 origin, long expires) {}

    private final Run run;
    private final List<Pulse> pulses = new ArrayList<>();
    private final List<Ember> embers = new ArrayList<>();
    private long emberDamageAt;

    EliteEffects(Run run) { this.run = run; }

    public boolean suppressesHealing(ServerPlayer player) {
        if (run.phase() != Run.Phase.ARENA) return false;
        for (var entity : run.waves().aliveEntities()) {
            if (entity instanceof RiftEnemy enemy && enemy.core().hasAffix(Affix.ERASING)
                    && entity.distanceToSqr(player) <= 9) return true;
        }
        return false;
    }

    public void successfulHit(ServerPlayer player, Mob mob, RiftEnemy enemy) {
        if (mob.isAlive() && enemy.core().ringReady(run.level().getGameTime())) {
            warn(player, mob, Affix.RINGING, 2, 8);
        }
    }

    public void death(Mob mob, RiftEnemy enemy) {
        var player = run.player();
        if (player != null && enemy.core().hasAffix(Affix.POSTHUMOUS)) {
            warn(player, mob, Affix.POSTHUMOUS, 3, 20);
        }
    }

    private void warn(ServerPlayer player, Mob mob, Affix affix, float radius, int delay) {
        var area = new AttackShape.Circle(mob.getX(), mob.getY(), mob.getZ(), radius);
        pulses.add(new Pulse(mob, area, run.level().getGameTime() + delay, affix));
        Net.toPlayer(player, new Messages.Telegraph(-1, affix == Affix.RINGING ? Messages.STYLE_RUNE : Messages.STYLE_FIRE,
                delay, area));
        run.level().playSound(null, mob.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 0.65f, 1.35f);
    }

    void tick(ServerPlayer player) {
        long now = run.level().getGameTime();
        for (Iterator<Pulse> iterator = pulses.iterator(); iterator.hasNext();) {
            Pulse pulse = iterator.next();
            if (pulse.due > now) continue;
            iterator.remove();
            Vec3 pos = pulse.shape.center();
            run.level().sendParticles(pulse.affix == Affix.RINGING ? ParticleTypes.SONIC_BOOM : ParticleTypes.LAVA,
                    pos.x, pos.y + 0.25, pos.z, 5, 0.45, 0.12, 0.45, 0.01);
            if (!pulse.shape.hits(player.getBoundingBox()) || run.combat().isInvulnerable(player)) continue;
            if (pulse.affix == Affix.RINGING) run.combat().stun(player, 12);
            else affixDamage(pulse.owner, player, pulse.affix, 6);
            if (RunManager.get(player) != run) return;
        }

        if (now % 5 != 0) return;
        embers.removeIf(ember -> now >= ember.expires);
        if (run.phase() == Run.Phase.ARENA && now % 10 == 0) {
            for (var entity : run.waves().aliveEntities()) {
                if (!(entity instanceof Mob mob) || !(mob instanceof RiftEnemy enemy) || enemy.core().eliteAffixes() == 0) continue;
                var pos = mob.position();
                run.level().sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y + 0.5, pos.z,
                        4, 0.28, 0.35, 0.28, 0.005);
                if (enemy.core().hasAffix(Affix.SCORCHING) && embers.stream().noneMatch(ember ->
                        ember.owner == mob && ember.origin.distanceToSqr(pos) < 1.2)) {
                    embers.add(new Ember(mob, pos, now + 60));
                }
            }
        }
        for (Ember ember : embers) {
            Vec3 pos = ember.origin;
            run.level().sendParticles(ParticleTypes.FLAME, pos.x, pos.y + 0.12, pos.z, 1, 0.16, 0.05, 0.16, 0);
            if (now >= emberDamageAt && now > ember.expires - 60
                    && player.distanceToSqr(pos) <= 1 && affixDamage(ember.owner, player, Affix.SCORCHING, 2)) {
                emberDamageAt = now + 12;
                if (RunManager.get(player) != run) return;
            }
        }
    }

    private boolean affixDamage(Mob owner, ServerPlayer player, Affix affix, float amount) {
        return run.telemetry().hazardDamage("elite_" + affix.key(),
                () -> Damage.enemyHitsPlayer(owner, player, amount));
    }
}
