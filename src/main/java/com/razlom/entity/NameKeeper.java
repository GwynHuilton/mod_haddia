package com.razlom.entity;

import com.razlom.combat.AttackShape;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Хранитель чередует приговор по полосе и метку под ногами. Ниже половины у каждого удара есть эхо. */
public final class NameKeeper extends SparkMage {
    private static final EntityDataAccessor<Boolean> ECHO = SynchedEntityData.defineId(NameKeeper.class, EntityDataSerializers.BOOLEAN);
    private final ServerBossEvent bar = new ServerBossEvent(Component.translatable("entity.razlom.name_keeper"),
            BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
    private int attackIndex;
    private boolean castingEcho;

    public NameKeeper(EntityType<? extends AbstractIllager> type, Level level) {
        super(type, level);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ECHO, false);
    }

    @Override public void applyConfigStats() {
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(118);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.25);
        setHealth(getMaxHealth());
        core().cooldown = 28;
    }

    public boolean hasEcho() { return entityData.get(ECHO); }
    public boolean exposed() { return core().phase() == EnemyCore.RECOVER; }

    @Override public float incomingDamageMultiplier() { return exposed() ? 1.45f : 0.64f; }
    @Override public double knockbackMultiplier() { return exposed() ? 0.3 : 0; }
    @Override public int hitStopTicks(int requested) { return exposed() ? Math.min(2, requested) : 0; }
    @Override public int getTeamColor() { return 0x39D9C5; }

    @Override protected void ai() {
        if (!hasEcho() && getHealth() * 2 < getMaxHealth()) {
            entityData.set(ECHO, true);
            level().playSound(null, blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 1.4f, 0.5f);
        }
        Player target = core().target();
        switch (core().phase()) {
            case EnemyCore.MOVE -> prepare(target);
            case EnemyCore.WINDUP -> {
                standStill();
                if (core().phaseDone()) resolve(target);
            }
            case EnemyCore.RECOVER -> {
                standStill();
                if (core().phaseDone()) {
                    core().setPhase(EnemyCore.MOVE, 0);
                    core().cooldown = 10;
                }
            }
            default -> core().setPhase(EnemyCore.MOVE, 0);
        }
        updateBar();
    }

    private void prepare(Player target) {
        if (target == null) { getNavigation().stop(); return; }
        getLookControl().setLookAt(target, 30, 30);
        boolean sight = hasLineOfSight(target);
        if (distanceToSqr(target) > 13 * 13 || !sight) {
            if (tickCount % 5 == 0) getNavigation().moveTo(target, 1.1);
            return;
        }
        getNavigation().stop();
        if (core().cooldown > 0) return;
        castingEcho = false;
        AttackShape shape;
        int pattern = attackIndex++ % 3;
        Vec3 point = core().intercept(target, 7, 2.5);
        if (pattern == 1) {
            Vec3 dir = point.subtract(position()).multiply(1, 0, 1).normalize();
            if (dir.lengthSqr() == 0) dir = Vec3.directionFromRotation(0, getYRot());
            Vec3 end = position().add(dir.scale(15));
            shape = new AttackShape.Line(getX(), getY(), getZ(), end.x, end.z, 1.25f);
        } else if (pattern == 2) {
            var run = RunManager.byId(core().runId);
            double west = run == null ? point.x - 7 : run.arenaInner().minX + 1;
            double east = run == null ? point.x + 7 : run.arenaInner().maxX - 1;
            shape = new AttackShape.Rect(west, point.y, point.z - 2.1, east, point.z + 2.1);
        } else {
            shape = new AttackShape.Circle(point.x, point.y, point.z, 3.35f);
        }
        warn(shape, 24, Messages.STYLE_RUNE);
    }

    private void resolve(Player target) {
        AttackShape shape = core().shape;
        if (shape != null) {
            for (ServerPlayer player : core().targetsInArea(shape)) {
                if (!(shape instanceof AttackShape.Line) || hasLineOfSight(player))
                    com.razlom.combat.Damage.enemyHitsPlayer(this, player, castingEcho ? 5f : 7f);
            }
            Vec3 origin = shape.center();
            if (shape instanceof AttackShape.Rect && level() instanceof ServerLevel server) {
                for (Vec3 point : shape.telegraphPoints(1.2)) {
                    server.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME,
                            point.x, point.y, point.z, 2, 0.1, 0.3, 0.15, 0.035);
                }
            }
            Net.toTracking(this, Messages.Fx.at(Messages.FX_BURST, origin.x, origin.y, origin.z, (float) Math.min(4, shape.reach())));
            level().playSound(null, origin.x, origin.y, origin.z, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 1.2f, castingEcho ? 0.65f : 0.9f);
        }
        if (hasEcho() && !castingEcho && target != null) {
            castingEcho = true;
            warn(new AttackShape.Circle(target.getX(), target.getY(), target.getZ(), 2.75f), 20, Messages.STYLE_MEMORY);
            return;
        }
        var run = RunManager.byId(core().runId);
        if (run != null && run.player() != null) run.hazards().resonateBell(run.player(), position());
        core().setPhase(EnemyCore.RECOVER, castingEcho ? 44 : 32);
    }

    public void staggerFromDevice() {
        if (isAlive() && core().phase() == EnemyCore.MOVE) core().setPhase(EnemyCore.RECOVER, 32);
    }

    private void warn(AttackShape shape, int ticks, byte style) {
        core().beginWindup(shape, ticks, style);
        level().playSound(null, blockPosition(), SoundEvents.EVOKER_PREPARE_ATTACK, SoundSource.HOSTILE, 1f, castingEcho ? 0.55f : 0.8f);
    }

    private void standStill() {
        getNavigation().stop();
        setDeltaMovement(0, getDeltaMovement().y, 0);
    }

    private boolean eligible(ServerPlayer player) {
        Run run = RunManager.byId(core().runId);
        return player.level() == level() && !player.isSpectator() && distanceToSqr(player) <= 40 * 40
                && (core().runId == 0 || run != null && run.playerId().equals(player.getUUID()));
    }

    private void updateBar() {
        bar.setProgress(getHealth() / getMaxHealth());
        bar.setColor(exposed() ? BossEvent.BossBarColor.GREEN : hasEcho() ? BossEvent.BossBarColor.BLUE : BossEvent.BossBarColor.PURPLE);
        bar.setName(Component.translatable(exposed() ? "razlom.boss.keeper.exposed" : hasEcho() ? "razlom.boss.keeper.echo" : "entity.razlom.name_keeper"));
        setGlowingTag(exposed());
        bar.getPlayers().stream().filter(p -> !eligible(p)).toList().forEach(bar::removePlayer);
        if (level() instanceof ServerLevel server) {
            for (ServerPlayer player : server.players()) if (eligible(player)) bar.addPlayer(player);
        }
    }

    @Override public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bar.removePlayer(player);
    }

    @Override public void remove(RemovalReason reason) {
        bar.removeAllPlayers();
        super.remove(reason);
    }

    @Override protected void tickDeath() {
        bar.removeAllPlayers();
        super.tickDeath();
    }
}
