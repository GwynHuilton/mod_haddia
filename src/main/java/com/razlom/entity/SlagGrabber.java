package com.razlom.entity;

import com.razlom.RazlomConfig;
import com.razlom.combat.AttackShape;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.run.RunManager;
import com.razlom.run.SlagStage;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;

/** Элитный противник Литейной: замах → фиксированный удар → перегрев/открытое ядро.
 * Перегрузка ниже 50%: два отдельных предупреждённых удара с тем же направлением и полным отдыхом.
 */
public class SlagGrabber extends RiftMonster {
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(SlagGrabber.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> PHASE_LEN = SynchedEntityData.defineId(SlagGrabber.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> BURN = SynchedEntityData.defineId(SlagGrabber.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> CHARGE = SynchedEntityData.defineId(SlagGrabber.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> ATTACK = SynchedEntityData.defineId(SlagGrabber.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> OVERLOAD = SynchedEntityData.defineId(SlagGrabber.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> STAGE = SynchedEntityData.defineId(SlagGrabber.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> WINDOW = SynchedEntityData.defineId(SlagGrabber.class, EntityDataSerializers.BYTE);
    private static final EnemyCore.Data DATA = new EnemyCore.Data(PHASE, PHASE_LEN, BURN, CHARGE);
    public static final byte SLAM = 0, SWEEP = 1, RUSH = 2;
    private net.minecraft.world.phys.Vec3 rushStep;
    private boolean rushHit;
    public static final int IMPACT_RECOVERY_TICKS = 6;
    private final ServerBossEvent boss = new ServerBossEvent(Component.translatable("entity.razlom.slag_grabber"), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.PROGRESS);
    private boolean nextSweep;
    private boolean comboPlanned;
    private int comboStep;
    private float lockedYaw;
    private AttackShape.Circle eruption;
    private int eruptionTicks;
    public static final int ERUPTION_WARNING = 17;
    public static final float ERUPTION_RADIUS = 2.35f, ERUPTION_DAMAGE = 8f;

    public SlagGrabber(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        moveControl = new MoveControl(this) {
            @Override protected float rotlerp(float from, float to, float max) {
                return super.rotlerp(from, to, Math.min(max, overloaded() ? 7f : 4f));
            }
        };
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 180).add(Attributes.MOVEMENT_SPEED, 0.18)
                .add(Attributes.FOLLOW_RANGE, 40).add(Attributes.KNOCKBACK_RESISTANCE, 0.85);
    }
    @Override protected EnemyCore.Data coreData() { return DATA; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b); b.define(ATTACK, SLAM); b.define(OVERLOAD, false); b.define(STAGE, (byte) 0); b.define(WINDOW, (byte) 0);
    }
    @Override public void applyConfigStats() {
        var run = RunManager.byId(core.runId);
        var stage = run == null ? null : run.hazards().slagStage();
        if (stage != null) entityData.set(STAGE, (byte) 1);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(stage != null ? RazlomConfig.SLAG_FOUNDRY_HEALTH.get()
                : RazlomConfig.balance(RazlomConfig.SLAG_HEALTH, 180));
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(chaseSpeed(false));
        setHealth(getMaxHealth()); core.cooldown = 20;
    }
    public byte attackKind() { return entityData.get(ATTACK); }
    public boolean overloaded() { return entityData.get(OVERLOAD); }
    public int foundryPhase() { return entityData.get(STAGE); }
    public boolean tempered() { return entityData.get(WINDOW) == 2; }

    public boolean coreExposed() {
        if (foundryPhase() != 0) return entityData.get(WINDOW) != 0;
        if (core.phase() != EnemyCore.RECOVER) return false;
        double progress = level().isClientSide ? core.clientPhaseProgress(0)
                : core.phaseTicks() / (double) Math.max(1, core.phaseDuration());
        return progress >= 0.12 && progress <= 0.80;
    }
    @Override public float incomingDamageMultiplier() {
        if (foundryPhase() != 0) return tempered() ? 2.5f : coreExposed() ? 2 : 0.72f;
        return coreExposed() ? RazlomConfig.SLAG_CORE_MULT.get().floatValue()
                : RazlomConfig.SLAG_CLOSED_MULT.get().floatValue() * 0.5f;
    }
    @Override public double knockbackMultiplier() { return coreExposed() ? 0.15 : 0; }
    @Override public int hitStopTicks(int requested) { return coreExposed() ? Math.min(requested, 2) : 0; }

    public static double chaseSpeed(boolean overloaded) {
        return (overloaded ? RazlomConfig.SLAG_PHASE2_SPEED : RazlomConfig.SLAG_SPEED).get() * 1.25;
    }

    @Override protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override public void clientTick() {
                yBodyRot = getYRot(); yHeadRot = Mth.approachDegrees(yHeadRot, getYRot(), 6);
            }
        };
    }
    @Override protected void ai() {
        double overloadAt = foundryPhase() == 0 ? RazlomConfig.SLAG_THRESHOLD.get() : 0.65;
        if (!overloaded() && getHealth() <= getMaxHealth() * overloadAt) entityData.set(OVERLOAD, true);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(chaseSpeed(overloaded()));
        var run = RunManager.byId(core.runId);
        ServerPlayer participant = run == null ? null : run.player();
        SlagStage stage = run == null ? null : run.hazards().slagStage();
        if (stage != null && participant != null) {
            boolean holds = stage.tick(this, participant);
            entityData.set(STAGE, (byte) stage.phase());
            entityData.set(WINDOW, stage.window(level().getGameTime()));
            if (holds || !isAlive()) {
                stayLocked();
                updateBoss();
                return;
            }
        }
        var target = core.target();
        tickEruption();
        switch (core.phase()) {
            case EnemyCore.MOVE -> {
                if (target == null) { getNavigation().stop(); return; }
                float want = EnemyCore.yawTo(this, target.position());
                float yaw = Mth.approachDegrees(getYRot(), want, overloaded() ? 7f : 4f);
                setYRot(yaw); yBodyRot = yaw;
                if (distanceTo(target) > RazlomConfig.SLAG_RANGE.get() - 1.0) {
                    if (tickCount % 5 == 0) getNavigation().moveTo(target, 1);
                } else getNavigation().stop();
                double reach = foundryPhase() == 2 ? 7 : RazlomConfig.SLAG_RANGE.get();
                boolean rushBand = stage == null ? overloaded() && distanceTo(target) > reach + 0.6 && distanceTo(target) <= 10
                        : distanceTo(target) >= 6 && distanceTo(target) <= 12;
                if (core.cooldown <= 0 && rushBand
                        && hasLineOfSight(target) && Math.abs(Mth.wrapDegrees(want - getYRot())) <= 25) {
                    lockedYaw = getYRot();
                    comboPlanned = false;
                    beginRush();
                } else if (core.cooldown <= 0 && distanceTo(target) <= reach - 0.3
                        && hasLineOfSight(target) && Math.abs(Mth.wrapDegrees(want - getYRot())) <= 30) {
                    lockedYaw = getYRot(); comboStep = 0; comboPlanned = overloaded();
                    var toward = target.position().subtract(position()).multiply(1, 0, 1).normalize();
                    boolean circling = stage != null && Math.abs(stage.playerMotion().cross(toward).y) > 0.12;
                    boolean far = foundryPhase() == 2 && distanceTo(target) > RazlomConfig.SLAG_RANGE.get() - 0.3;
                    beginAttack(far || circling || nextSweep ? SWEEP : SLAM, false);
                    nextSweep = !nextSweep;
                }
            }
            case EnemyCore.WINDUP -> {
                stayLocked();
                if (core.phaseDone()) {
                    // Shape and yaw have been frozen for the entire warning; never re-aim on impact.
                    if (core.shape != null && attackKind() != RUSH) {
                        float damage = (attackKind() == SLAM ? RazlomConfig.SLAG_SLAM_DAMAGE : RazlomConfig.SLAG_SWEEP_DAMAGE).get().floatValue();
                        for (var p : core.targetsInArea(core.shape)) if (hasLineOfSight(p))
                            com.razlom.combat.Damage.enemyHitsPlayer(this, p, damage);
                    }
                    if (overloaded() && attackKind() == SLAM) warnEruption();
                    Net.toTracking(this, Messages.Fx.at(Messages.FX_SLAM, getX(), getY(), getZ(), RazlomConfig.SLAG_RANGE.get().floatValue()));
                    level().playSound(null, blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1f, attackKind() == SLAM ? 0.5f : 0.7f);
                    core.setPhase(EnemyCore.ACTIVE, attackKind() == RUSH ? 8 : IMPACT_RECOVERY_TICKS);
                }
            }
            case EnemyCore.ACTIVE -> {
                stayLocked();
                if (attackKind() == RUSH && rushStep != null) {
                    move(net.minecraft.world.entity.MoverType.SELF, rushStep);
                    if (stage != null) {
                        stage.rushCollision(this);
                        if (core.phase() != EnemyCore.ACTIVE) return;
                    }
                    if (!rushHit && core.shape != null) {
                        for (ServerPlayer player : core.targetsInArea(core.shape)) {
                            if (distanceToSqr(player) <= 2.2 * 2.2 && hasLineOfSight(player)) {
                                rushHit = com.razlom.combat.Damage.enemyHitsPlayer(this, player,
                                        RazlomConfig.SLAG_SWEEP_DAMAGE.get().floatValue());
                                if (rushHit) break;
                            }
                        }
                    }
                }
                if (core.phaseDone()) {
                    if (comboPlanned && comboStep == 0) { comboStep = 1; beginAttack(attackKind() == SLAM ? SWEEP : SLAM, true); }
                    else {
                        int recovery = stage == null ? RazlomConfig.ticks(RazlomConfig.SLAG_OVERHEAT) : foundryPhase() == 2 ? 15 : 21;
                        core.setPhase(EnemyCore.RECOVER, recovery);
                        level().playSound(null, blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.2f, 0.6f);
                    }
                }
            }
            case EnemyCore.RECOVER -> {
                stayLocked();
                if (core.phaseDone()) { core.setPhase(EnemyCore.MOVE, 0); core.cooldown = Math.max(3, RazlomConfig.ticks(RazlomConfig.SLAG_COOLDOWN) * 2 / 3); }
            }
            default -> core.setPhase(EnemyCore.MOVE, 0);
        }
        updateBoss();
    }
    public void staggerFromDevice() {
        if (isAlive() && core.phase() == EnemyCore.MOVE) {
            lockedYaw = getYRot();
            core.setPhase(EnemyCore.RECOVER, 36);
        }
    }

    private void beginRush() {
        entityData.set(ATTACK, RUSH);
        rushHit = false;
        getNavigation().stop();
        var dir = net.minecraft.world.phys.Vec3.directionFromRotation(0, lockedYaw);
        var from = position().add(0, 1.1, 0);
        var end = level().clip(new net.minecraft.world.level.ClipContext(from, from.add(dir.scale(foundryPhase() == 0 ? 9 : 12)),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this)).getLocation();
        rushStep = dir.scale(Math.max(0, from.distanceTo(end) - 0.9) / 8);
        core.beginWindup(new AttackShape.Line(getX(), getY(), getZ(), end.x, end.z, 1.2f), foundryPhase() == 0 ? 22 : 16, Messages.STYLE_FIRE);
        level().playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 1.4f, 0.45f);
    }

    private void warnEruption() {
        var point = position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, lockedYaw)
                .scale(RazlomConfig.SLAG_RANGE.get() * 0.9));
        var run = RunManager.byId(core.runId);
        if (run != null && !run.arenaInner().contains(point.x, getY() + 0.1, point.z)) return;
        eruption = new AttackShape.Circle(point.x, getY(), point.z, ERUPTION_RADIUS);
        eruptionTicks = ERUPTION_WARNING;
        // Независимый телеграф для шлака: хит-стоп раскрытого ядра сдвигает только замах.
        if (run != null && run.player() != null) {
            Net.toPlayer(run.player(), new Messages.Telegraph(-1, Messages.STYLE_FIRE, eruptionTicks, eruption));
        } else {
            Net.toTracking(this, new Messages.Telegraph(-1, Messages.STYLE_FIRE, eruptionTicks, eruption));
        }
        level().playSound(null, net.minecraft.core.BlockPos.containing(point), SoundEvents.LAVA_POP, SoundSource.HOSTILE, 1f, 0.8f);
    }

    private void tickEruption() {
        if (eruption == null || --eruptionTicks > 0) return;
        var blast = eruption;
        eruption = null;
        for (var player : core.targetsInArea(blast)) {
            if (hasLineOfSight(player)) com.razlom.combat.Damage.enemyHitsPlayer(this, player, ERUPTION_DAMAGE);
        }
        Net.toTracking(this, Messages.Fx.at(Messages.FX_SLAM, blast.x(), blast.y(), blast.z(), blast.radius()));
        level().playSound(null, net.minecraft.core.BlockPos.containing(blast.center()), SoundEvents.LAVA_EXTINGUISH, SoundSource.HOSTILE, 1f, 0.65f);
    }

    private void beginAttack(byte kind, boolean combo) {
        entityData.set(ATTACK, kind); getNavigation().stop();
        double arc = (kind == SLAM ? RazlomConfig.SLAG_SLAM_ARC : RazlomConfig.SLAG_SWEEP_ARC).get();
        int ticks = RazlomConfig.ticks(combo ? RazlomConfig.SLAG_COMBO_WINDUP
                : kind == SLAM ? RazlomConfig.SLAG_SLAM_WINDUP : RazlomConfig.SLAG_SWEEP_WINDUP);
        float reach = RazlomConfig.SLAG_RANGE.get().floatValue();
        if (foundryPhase() == 2 && kind == SWEEP) {
            arc = 120;
            reach = 7;
            ticks = 18;
        }
        core.beginWindup(new AttackShape.Arc(getX(), getY(), getZ(), lockedYaw, (float) arc, reach), ticks, Messages.STYLE_FIRE);
        level().playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 0.9f, 0.5f);
    }
    public void resetFoundryMovement() {
        lockedYaw = getYRot();
        rushStep = null;
        eruption = null;
        core.shape = null;
        core.setPhase(EnemyCore.MOVE, 0);
        core.cooldown = 12;
        stayLocked();
    }

    public void foundryAttackAnimation(boolean warning, int ticks) {
        entityData.set(ATTACK, SLAM);
        core.setPhase(warning ? EnemyCore.WINDUP : EnemyCore.ACTIVE, ticks);
    }

    public void openFoundryCore(byte window, int ticks) {
        resetFoundryMovement();
        entityData.set(WINDOW, window);
        core.setPhase(EnemyCore.RECOVER, ticks);
    }

    private void stayLocked() {
        getNavigation().stop(); setDeltaMovement(0, getDeltaMovement().y, 0);
        setYRot(lockedYaw); yBodyRot = lockedYaw; yHeadRot = lockedYaw;
    }
    private boolean eligibleViewer(ServerPlayer p) {
        if (p.level() != level() || p.isSpectator() || distanceToSqr(p) > 48 * 48) return false;
        var run = RunManager.byId(core.runId);
        return core.runId == 0 || run != null && run.playerId().equals(p.getUUID());
    }
    private void updateBoss() {
        boss.setProgress(Mth.clamp(getHealth() / getMaxHealth(), 0, 1));
        boss.setName(Component.translatable(tempered() ? "razlom.boss.slag.tempered"
                : foundryPhase() != 0 && !coreExposed() ? "razlom.boss.slag.stage" + foundryPhase() : coreExposed() ? "razlom.boss.slag.exposed" : overloaded() ? "razlom.boss.slag.phase2" : "entity.razlom.slag_grabber"));
        boss.setColor(foundryPhase() == 3 && !coreExposed() ? BossEvent.BossBarColor.RED : coreExposed() ? BossEvent.BossBarColor.GREEN : overloaded() ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.BLUE);
        boss.getPlayers().stream().filter(p -> !eligibleViewer(p)).toList().forEach(boss::removePlayer);
        if (level() instanceof ServerLevel sl) for (ServerPlayer p : sl.players()) if (eligibleViewer(p)) boss.addPlayer(p);
    }
    @Override public void startSeenByPlayer(ServerPlayer p) { super.startSeenByPlayer(p); if (eligibleViewer(p)) boss.addPlayer(p); }
    @Override public void stopSeenByPlayer(ServerPlayer p) { super.stopSeenByPlayer(p); boss.removePlayer(p); }
    public int bossViewers() { return boss.getPlayers().size(); }
    @Override public void remove(RemovalReason reason) { boss.removeAllPlayers(); super.remove(reason); }
    @Override protected void tickDeath() {
        boss.removeAllPlayers(); deathTime++;
        if (deathTime >= 40 && !level().isClientSide) remove(RemovalReason.KILLED);
    }
    @Override public void tick() {
        super.tick();
        if (level().isClientSide && isAlive()) {
            for (int side : new int[]{-1, 1}) if (tickCount % (side < 0 ? 7 : 11) == 0) {
                float yaw = yBodyRot * Mth.DEG_TO_RAD;
                double x = side * 5.5 / 16, z = -5.6 / 16;
                level().addParticle(ParticleTypes.SMOKE, getX() + x * Math.cos(yaw) - z * Math.sin(yaw), getY() + (side < 0 ? 2.71 : 2.50),
                        getZ() + x * Math.sin(yaw) + z * Math.cos(yaw), 0, 0.025, 0);
            }
            if (coreExposed() && tickCount % 4 == 0) {
                var front = net.minecraft.world.phys.Vec3.directionFromRotation(0, yBodyRot).scale(0.55);
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, getX() + front.x, getY() + 1.55, getZ() + front.z, 0, 0.02, 0);
            }
        }
    }
    @Override protected void playStepSound(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        playSound(SoundEvents.IRON_GOLEM_STEP, 0.7f, overloaded() ? 0.8f : 0.6f);
    }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag); tag.putBoolean("SlagOverload", overloaded()); tag.putBoolean("NextSweep", nextSweep);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag); entityData.set(OVERLOAD, tag.getBoolean("SlagOverload")); nextSweep = tag.getBoolean("NextSweep");
    }
}
