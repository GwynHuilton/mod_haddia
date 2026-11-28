package com.razlom.entity;

import com.razlom.run.Run;
import com.razlom.run.RunManager;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Управляет перемещением до замаха. Таланты и анимации врагов остаются у их контроллеров боя. */
final class EnemyTactics {
    private long nextDecision, dodgeReady, evasiveUntil, routeUntil;
    private boolean routing;

    boolean tick(Mob mob, EnemyCore core) {
        if (core.phase() != EnemyCore.MOVE || core.runId == 0 || !core.tactical()) {
            routing = false;
            return false;
        }
        Run run = RunManager.byId(core.runId);
        if (run == null || run.phase() != Run.Phase.ARENA
                || mob instanceof SlagGrabber && run.hazards().slagStage() != null) return false;
        var player = run.player();
        if (player == null || !player.isAlive() || player.isSpectator()) return false;

        long now = run.level().getGameTime();
        if (now < evasiveUntil) return true;
        if (!mob.onGround()) return false;

        Vec3 toward = player.position().subtract(mob.position()).multiply(1, 0, 1);
        double distance = toward.length();
        if (distance < 0.2 || distance > 32) return false;
        boolean ranged = isRanged(mob);
        boolean heavy = mob instanceof Founder || mob instanceof SlagGrabber || mob instanceof NameKeeper;
        boolean hammerAway = !ranged && run.combat().hammerFlying();
        if (hammerAway && distance < 6) core.cooldown = Math.min(core.cooldown, 5);

        boolean scriptedCast = mob instanceof NicheKeeper keeper && keeper.readyToSummon(now)
                || core.cooldown <= 0 && (mob instanceof FurnaceHound && distance <= 12
                || mob instanceof UrnBearer && distance <= 13) && mob.hasLineOfSight(player);
        if (now < nextDecision) {
            if (scriptedCast) return false;
            return routing && now < routeUntil && !mob.getNavigation().isDone()
                    && (ranged ? core.cooldown > 0 || !mob.hasLineOfSight(player) : distance > 4);
        }

        nextDecision = now + 4 + mob.getRandom().nextInt(5);
        Vec3 forward = toward.scale(1 / distance);
        int side = assignedSide(run, mob);
        Vec3 flank = new Vec3(-forward.z, 0, forward.x).scale(side);
        boolean sight = mob.hasLineOfSight(player);
        boolean inSwing = distance < (heavy ? 3.8 : 5.0)
                && Vec3.directionFromRotation(0, player.getYRot()).dot(forward.reverse()) > 0.48;

        Vec3 danger = now >= dodgeReady ? run.hazards().warningAt(mob.getBoundingBox()) : null;
        if (danger != null || now >= dodgeReady && inSwing && !run.combat().hammerFlying() && run.combat().comboThreat(now) && sight) {
            Vec3 away = danger == null ? forward.scale(ranged ? -0.55 : -0.16)
                    : mob.position().subtract(danger).multiply(1, 0, 1).normalize().scale(1.5);
            if (dodge(run, mob, flank, away, heavy, now)) {
                if (!ranged && danger == null) core.cooldown = Math.min(core.cooldown, 9);
                return true;
            }
        }
        if (scriptedCast) {
            routing = false;
            return false;
        }
        if (routing && now < routeUntil && !mob.getNavigation().isDone()
                && (ranged ? core.cooldown > 0 || !sight : distance > 4)) return true;
        routing = false;
        if (ranged && (!sight || distance < 6.5 && core.cooldown > 0)) {
            Vec3 offset = forward.scale(sight ? -2.0 : 1.5);
            return steer(run, mob, offset, flank, player.getEyePosition(), 1.26, now);
        }
        if (!ranged && distance > 4 && distance < 18) {
            Vec3 intercept = run.interceptPosition(player, 7, 2.3);
            Vec3 target = mob.position().lerp(intercept, hammerAway ? 0.78 : 0.53);
            return steer(run, mob, target.subtract(mob.position()).multiply(1, 0, 1),
                    flank.scale(hammerAway ? 0.65 : 1.35), null, hammerAway ? 1.42 : 1.24, now);
        }
        return false;
    }

    private boolean dodge(Run run, Mob mob, Vec3 flank, Vec3 away, boolean heavy, long now) {
        for (Vec3 step : new Vec3[]{away.add(flank), away.subtract(flank), away.scale(1.6)}) {
            if (step.lengthSqr() < 0.01) continue;
            step = step.normalize();
            Vec3 end = mob.position().add(step.scale(heavy ? 1.35 : 1.9));
            if (!walkable(run, mob, end, true)) continue;
            dodgeReady = now + 38 + mob.getRandom().nextInt(26);
            evasiveUntil = now + 4;
            routing = false;
            mob.getNavigation().stop();
            mob.setDeltaMovement(mob.getDeltaMovement().multiply(0.3, 1, 0.3).add(step.scale(heavy ? 0.34 : 0.59)));
            mob.hurtMarked = true;
            run.level().sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.2,
                    mob.getZ(), 4, 0.18, 0.08, 0.18, 0.015);
            return true;
        }
        return false;
    }

    private boolean steer(Run run, Mob mob, Vec3 offset, Vec3 flank, Vec3 eye, double speed, long now) {
        var options = new ArrayList<Vec3>(4);
        for (Vec3 advance : new Vec3[]{offset, Vec3.ZERO}) for (int sign : new int[]{1, -1}) {
            Vec3 point = mob.position().add(advance).add(flank.scale(2.4 * sign));
            if (walkable(run, mob, point, false)) options.add(point);
        }
        if (eye != null) options.sort(Comparator.comparing(point -> !hasShot(run.level(), mob, point, eye)));
        for (Vec3 option : options) {
            var path = mob.getNavigation().createPath(BlockPos.containing(option), 0);
            if (path != null && path.canReach() && mob.getNavigation().moveTo(path, speed)) {
                routing = true;
                routeUntil = now + 14;
                return true;
            }
        }
        return false;
    }

    private static int assignedSide(Run run, Mob mob) {
        int rank = 0;
        for (Entity member : run.waves().aliveEntities()) {
            if (member == mob) return (rank & 1) == 0 ? 1 : -1;
            if (member instanceof Mob other && isRanged(other) == isRanged(mob)) rank++;
        }
        return (mob.getId() & 1) == 0 ? 1 : -1;
    }

    private static boolean isRanged(Mob mob) {
        return mob instanceof SoulArcher || mob instanceof SparkMage || mob instanceof NameKeeper
                || mob instanceof UrnBearer || mob instanceof NicheKeeper;
    }

    private static boolean hasShot(ServerLevel level, Mob mob, Vec3 point, Vec3 targetEye) {
        var line = new ClipContext(point.add(0, mob.getEyeHeight(), 0), targetEye,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob);
        return level.clip(line).getType() == HitResult.Type.MISS;
    }

    private static boolean walkable(Run run, Mob mob, Vec3 point, boolean swept) {
        var level = run.level();
        var floor = BlockPos.containing(point).below();
        if (!run.arenaInner().deflate(0.65, 0, 0.65).contains(point.x, run.arenaCenter().y + 0.2, point.z)
                || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return false;
        var destination = mob.getBoundingBox().move(point.subtract(mob.position()));
        var bounds = swept ? mob.getBoundingBox().minmax(destination) : destination;
        return !level.getBlockCollisions(mob, bounds).iterator().hasNext();
    }
}
