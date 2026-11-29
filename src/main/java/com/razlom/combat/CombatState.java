package com.razlom.combat;

import com.razlom.RazlomConfig;
import com.razlom.boon.BoonEvent;
import com.razlom.boon.BoonEvents;
import com.razlom.entity.RiftEnemy;
import com.razlom.entity.ThrownHammer;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.run.HammerWeapon;
import com.razlom.run.LegendaryWeapon;
import com.razlom.run.RiftClass;
import com.razlom.run.Run;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Бой игрока в забеге — только сервер. Клиент присылает намерения (удар, особая, рывок),
 * здесь проверяются окна комбо, перезарядки, заряды, попадания.
 */
public final class CombatState {
    public static final byte WEAPON_HAMMER = 0;
    public static final int STEP_THROW = -1;
    /** За сколько тиков до конца минимального интервала нажатие запоминается и выполняется вовремя. */
    public static final int BUFFER_TICKS = 5;

    private final Run run;
    private final ClassAbilities classAbilities;
    public ClassAbilities classAbilities() { return classAbilities; }
    private final DashCharges dash;

    // комбо
    private int comboStep;
    private long lastStrike = -10_000;
    private boolean buffered;
    private long stunnedUntil;

    // особая
    private long specialReady;
    private boolean hammerFlying;

    // рывок
    private long dashStart = -10_000, dashEnd = -10_000, invulnUntil = -10_000, dashCheckAt = -1;
    private Vec3 dashOrigin = Vec3.ZERO;
    private boolean dashStrikeUsed = true;

    // следы рывков
    private final List<DashTrail> trails = new ArrayList<>();

    private boolean hudDirty = true;

    public CombatState(Run run) {
        this.run = run;
        this.classAbilities = new ClassAbilities(run);
        this.dash = new DashCharges(RazlomConfig.DASH_CHARGES.get(), RazlomConfig.ticks(RazlomConfig.DASH_RECHARGE));
    }

    public DashCharges dash() {
        return dash;
    }

    public static int tolerance() {
        return Math.round(RazlomConfig.PING_TOLERANCE.get().floatValue() * 20f);
    }

    public static Messages.Tuning tuning() {
        return tuning(hammerInterval(), hammerWindow());
    }

    public Messages.Tuning runTuning() {
        return tuning(minInterval(), comboWindow());
    }

    private static Messages.Tuning tuning(int interval, int window) {
        return new Messages.Tuning(interval, window,
                RazlomConfig.DASH_CHARGES.get(), RazlomConfig.ticks(RazlomConfig.DASH_RECHARGE), dashTicks(),
                RazlomConfig.f(RazlomConfig.DASH_DISTANCE), RazlomConfig.ticks(RazlomConfig.DASH_STRIKE_WINDOW),
                RazlomConfig.ticks(RazlomConfig.THROW_COOLDOWN));
    }

    public static int dashTicks() {
        return Math.max(1, RazlomConfig.ticks(RazlomConfig.DASH_DURATION));
    }

    // ------------------------------------------------------------------ тик

    public void tick(ServerPlayer p) {
        long now = p.level().getGameTime();
        int before = dash.charges();
        dash.tick();
        if (dash.charges() != before) hudDirty = true;

        if (buffered && !stunned(now) && now - lastStrike >= minInterval()) {
            buffered = false;
            doStrike(p, now);
        }
        if (dashCheckAt > 0 && now >= dashCheckAt) {
            dashCheckAt = -1;
            validateDash(p);
        }
        tickTrails(p, now);
        classAbilities.tick(p, now);
        if (com.razlom.run.RunManager.get(p) != run) return;
        if (hudDirty || now % 10 == 0) {
            hudDirty = false;
            run.sendHud(p);
        }
    }

    public void markHudDirty() {
        hudDirty = true;
    }

    public int specialReadyIn(long now) {
        return (int) Math.max(0, specialReady - now);
    }

    public boolean hammerFlying() {
        return hammerFlying;
    }

    public boolean isInvulnerable(ServerPlayer p) {
        return p.level().getGameTime() < invulnUntil;
    }

    private int minInterval() {
        return run.equipment().stats().interval();
    }

    public void discardBufferedAttack() {
        buffered = false;
    }

    private int comboWindow() {
        return switch (run.combatClass()) {
            case ARCHER -> run.archerBow().comboWindow();
            case SWORD -> hammerWindow() + run.swordWeapon().extraTicks();
            default -> hammerWindow();
        };
    }

    private static int hammerInterval() {
        return RazlomConfig.ticks(RazlomConfig.HAMMER_MIN_INTERVAL);
    }

    private static int hammerWindow() {
        return RazlomConfig.ticks(RazlomConfig.HAMMER_WINDOW);
    }

    // ------------------------------------------------------------------ комбо

    public boolean stunned(long now) { return now < stunnedUntil; }

    public void stun(ServerPlayer player, int ticks) {
        if (player.getAbilities().invulnerable) return;
        stunnedUntil = Math.max(stunnedUntil, player.level().getGameTime() + ticks);
        buffered = false;
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, ticks, 4, false, false));
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("razlom.affix.stunned"), true);
    }

    public void requestAttack(ServerPlayer p) {
        if (run.choosingBranch() || hammerFlying || stunned(p.level().getGameTime())) return; // пока молот летит, комбо недоступно
        long now = p.level().getGameTime();
        long since = now - lastStrike;
        if (since < minInterval()) {
            if (since >= minInterval() - BUFFER_TICKS) buffered = true;
            return;
        }
        buffered = false;
        doStrike(p, now);
    }

    /** Текущий шаг, который получит следующий удар в момент now (для тестов и HUD). */
    public boolean comboThreat(long now) {
        long gap = now - lastStrike;
        return comboStep != 0 && gap >= 2 && gap <= comboWindow() + tolerance();
    }

    public int nextStep(long now) {
        return now - lastStrike > comboWindow() + tolerance() ? 0 : comboStep;
    }

    private void doStrike(ServerPlayer p, long now) {
        ServerLevel level = p.serverLevel();
        int step = nextStep(now);
        boolean dashStrike = !dashStrikeUsed && now >= dashStart
                && now <= dashEnd + RazlomConfig.ticks(RazlomConfig.DASH_STRIKE_WINDOW) + tolerance();
        if (dashStrike) dashStrikeUsed = true;
        lastStrike = now;
        comboStep = (step + 1) % 3;
        if (run.combatClass() != RiftClass.HAMMER) {
            classAbilities.strike(p, step, dashStrike);
            return;
        }
        boolean finisher = step == 2;

        float yaw = p.getYRot();
        var stats = run.equipment().stats();
        float waveRadius = stats.finisherReach();
        AttackShape shape = finisher
                ? new AttackShape.Circle(p.getX(), p.getY(), p.getZ(), waveRadius)
                : new AttackShape.Arc(p.getX(), p.getY(), p.getZ(), yaw, stats.angle(), stats.reach());
        float damage = finisher ? stats.finisher() : stats.hit();
        if (dashStrike) damage *= RazlomConfig.DASH_STRIKE_MULT.get().floatValue();
        double kb = finisher ? RazlomConfig.HAMMER_WAVE_KNOCKBACK.get().doubleValue() : RazlomConfig.HAMMER_KNOCKBACK.get().doubleValue();
        int hitStop = finisher ? RazlomConfig.HITSTOP_FINISHER_TICKS.get() : RazlomConfig.HITSTOP_TICKS.get();

        List<LivingEntity> targets = enemiesIn(level, shape, p.position());
        run.hazards().onStrike(p, shape);
        if (finisher) run.hazards().onFinisher(p, shape);
        LivingEntity firstHit = null;
        for (LivingEntity t : targets) {
            float dealt = Damage.playerHits(p, t, damage, dashStrike ? Damage.Kind.DASH_STRIKE : Damage.Kind.STRIKE,
                    p.position(), true, finisher, kb, hitStop, finisher);
            if (dealt > 0) {
                if (firstHit == null) firstHit = t;
                level.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9f,
                        finisher ? 0.6f : 0.8f + 0.1f * step);
            }
        }

        // звук и картинка
        if (finisher) {
            level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 0.9f, 0.75f);
            Net.toTrackingAndSelf(p, Messages.Fx.at(Messages.FX_SLAM, p.getX(), p.getY(), p.getZ(), waveRadius));
            Net.toPlayer(p, Messages.Fx.at(Messages.FX_SHAKE, 0, 0, 0, 1.0f));
        } else {
            level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8f,
                    step == 0 ? 0.7f : 0.85f);
            if (firstHit != null && dashStrike) Net.toPlayer(p, Messages.Fx.at(Messages.FX_SHAKE, 0, 0, 0, 0.5f));
        }
        Net.toTrackingAndSelf(p, new Messages.Strike(p.getId(), WEAPON_HAMMER, (byte) step, dashStrike, finisher, yaw));

        if (firstHit != null) {
            BoonEvents.fire(p, BoonEvent.STRIKE, firstHit, p.position());
            if (finisher) {
                BoonEvents.fire(p, BoonEvent.FINISHER, firstHit, p.position());
                if (run.equipment().legend() == LegendaryWeapon.THUNDER_ANVIL) classAbilities.thunderAnvil(p);
            }
        }
    }

    public static List<LivingEntity> enemiesIn(ServerLevel level, AttackShape shape, Vec3 center) {
        // область поиска — по размеру фигуры (+запас на крупные хитбоксы), без скрытого предела дальности
        Vec3 c = shape.center();
        double r = shape.reach() + 3;
        AABB area = new AABB(c.x - r, c.y - 2, c.z - r, c.x + r, c.y + AttackShape.HEIGHT + 2, c.z + r);
        return level.getEntitiesOfClass(LivingEntity.class, area, e -> e instanceof RiftEnemy && e.isAlive() && shape.hits(e.getBoundingBox()));
    }

    /** Вызывается из Damage после каждого успешного попадания игрока. */
    public void onDamageDealt(ServerPlayer p, LivingEntity target, float amount, Damage.Kind kind) {
        switch (kind) {
            case STRIKE -> BoonEvents.fire(p, BoonEvent.HIT, target, target.position());
            case DASH_STRIKE -> {
                BoonEvents.fire(p, BoonEvent.HIT, target, target.position());
                BoonEvents.fire(p, BoonEvent.DASH_STRIKE, target, target.position());
            }
            case SPECIAL -> BoonEvents.fire(p, BoonEvent.SPECIAL, target, target.position());
            default -> {}
        }
    }

    // ------------------------------------------------------------------ особая

    public void requestSpecial(ServerPlayer p, float clientYaw) {
        long now = p.level().getGameTime();
        if (run.choosingBranch() || hammerFlying || now < specialReady || stunned(now)) return;
        if (run.combatClass() != RiftClass.HAMMER) {
            buffered = false;
            specialReady = now + run.combatClass().specialTicks();
            classAbilities.special(p);
            hudDirty = true;
            return;
        }
        hammerFlying = true;
        buffered = false;
        specialReady = now + RazlomConfig.ticks(RazlomConfig.THROW_COOLDOWN);
        Vec3 dir = Vec3.directionFromRotation(0, Mth.wrapDegrees(clientYaw));
        ThrownHammer h = ThrownHammer.create(p.serverLevel(), p, run.id(), dir, RazlomConfig.THROW_DISTANCE.get(),
                RazlomConfig.THROW_SPEED.get(), RazlomConfig.f(RazlomConfig.THROW_DAMAGE), false,
                run.hammerWeapon() == HammerWeapon.LIGHT, run.equipment().legend() == LegendaryWeapon.THUNDER_ANVIL);
        p.serverLevel().addFreshEntity(h);
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 1f, 0.6f);
        Net.toTrackingAndSelf(p, new Messages.Strike(p.getId(), WEAPON_HAMMER, (byte) STEP_THROW, false, false, clientYaw));
        hudDirty = true;
    }

    public void onHammerReturned() {
        if (!hammerFlying) return;
        hammerFlying = false;
        ServerPlayer p = run.player();
        if (p != null) {
            p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8f, 0.7f);
        }
        hudDirty = true;
    }

    // ------------------------------------------------------------------ рывок

    public void requestDash(ServerPlayer p, float dx, float dz) {
        if (run.choosingBranch()) return;
        long now = p.level().getGameTime();
        // проверка предыдущего рывка не теряется: если она ещё не прошла, выполняем её сейчас
        if (dashCheckAt > 0 && now >= dashEnd) {
            dashCheckAt = -1;
            if (!validateDash(p)) return;
        }
        if (now < dashEnd || stunned(now) || !dash.tryConsume()) {
            // нет заряда: возвращаем игрока туда, где его видит сервер
            p.connection.teleport(p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
            Net.toPlayer(p, new Messages.DashReject(dash.charges()));
            hudDirty = true;
            return;
        }
        int ticks = dashTicks();
        dashStart = now;
        dashEnd = now + ticks;
        invulnUntil = now + Math.max(0, RazlomConfig.ticks(RazlomConfig.DASH_INVULN)) + 1;
        dashOrigin = p.position();
        dashCheckAt = dashEnd + 4;
        dashStrikeUsed = false;
        hudDirty = true;
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.6f, 1.5f);
        BoonEvents.fire(p, BoonEvent.DASH, null, p.position());
    }

    public boolean isDashing(long now) {
        return now >= dashStart && now <= dashEnd;
    }

    /** Сервер проверяет итог рывка: не дальше дистанции (с запасом) и не внутри стены. Иначе — назад. */
    /** @return true — рывок в порядке; false — игрок возвращён назад. */
    private boolean validateDash(ServerPlayer p) {
        Vec3 pos = p.position();
        double horiz = Math.sqrt(Mth.square(pos.x - dashOrigin.x) + Mth.square(pos.z - dashOrigin.z));
        boolean tooFar = horiz > RazlomConfig.DASH_DISTANCE.get() + 2.5;
        boolean inWall = !p.level().noCollision(p, p.getBoundingBox().deflate(0.05));
        if (tooFar || inWall) {
            p.connection.teleport(dashOrigin.x, dashOrigin.y, dashOrigin.z, p.getYRot(), p.getXRot());
            Net.toPlayer(p, new Messages.DashReject(dash.charges()));
            return false;
        }
        run.hazards().onDash(p, dashOrigin, pos);
        return true;
    }

    // ------------------------------------------------------------------ следы рывков

    private static final class DashTrail {
        final List<Vec3> points = new ArrayList<>();
        final List<Long> born = new ArrayList<>();
        final long recordUntil;
        final int duration, stacks, interval;
        final double width;
        final boolean frost;

        DashTrail(long recordUntil, int duration, int stacks, double width, int interval, boolean frost) {
            this.recordUntil = recordUntil;
            this.duration = duration;
            this.stacks = stacks;
            this.width = width;
            this.interval = Math.max(1, interval);
            this.frost = frost;
        }
    }

    public void addFireTrail(int duration, int stacks, double width, int interval) {
        trails.add(new DashTrail(dashEnd, duration, stacks, width, interval, false));
    }

    public void addFrostTrail(int duration) {
        trails.add(new DashTrail(dashEnd, duration, 0, 1.15, 5, true));
    }

    private void tickTrails(ServerPlayer p, long now) {
        Iterator<DashTrail> it = trails.iterator();
        while (it.hasNext()) {
            DashTrail t = it.next();
            if (now <= t.recordUntil) {
                Vec3 pos = p.position();
                Vec3 prev = t.points.isEmpty() ? null : t.points.get(t.points.size() - 1);
                t.points.add(pos);
                t.born.add(now);
                if (t.frost) {
                    p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.SNOWFLAKE,
                            pos.x, pos.y + .1, pos.z, 7, .32, .06, .32, .015);
                } else if (prev != null) {
                    Net.toTrackingAndSelf(p, new Messages.Fx(Messages.FX_FIRE_TRAIL, prev.x, prev.y, prev.z, pos.x, pos.y, pos.z, t.duration));
                }
            }
            // удаляем отгоревшие точки
            while (!t.born.isEmpty() && now - t.born.get(0) > t.duration) {
                t.born.remove(0);
                t.points.remove(0);
            }
            if (t.points.isEmpty() && now > t.recordUntil) {
                it.remove();
                continue;
            }
            if ((now - t.recordUntil) % t.interval == 0) {
                for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, run.arenaInner().inflate(2),
                        e -> e instanceof RiftEnemy && e.isAlive())) {
                    if (!nearTrail(t, e)) continue;
                    if (t.frost) {
                        e.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                                net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 24, 2));
                    } else {
                        ((RiftEnemy) e).core().addBurn(t.stacks, p);
                    }
                }
            }
        }
    }

    private static boolean nearTrail(DashTrail t, LivingEntity e) {
        double w = t.width / 2 + e.getBbWidth() / 2; // width в JSON — полная ширина полосы
        for (int i = 0; i < t.points.size(); i++) {
            Vec3 a = t.points.get(i);
            Vec3 b = i + 1 < t.points.size() ? t.points.get(i + 1) : a;
            AttackShape.Line seg = new AttackShape.Line(a.x, a.y, a.z, b.x, b.z, (float) w);
            if (seg.contains(e.getX(), e.getY(), e.getZ())) return true;
        }
        return false;
    }

    /** Сброс в начале комнаты. */
    public void resetForRoom() {
        stunnedUntil = 0;
        trails.clear();
        buffered = false;
        hammerFlying = false; // брошенный молот удаляется вместе с сущностями прошлой комнаты
        comboStep = 0;
    }
}
