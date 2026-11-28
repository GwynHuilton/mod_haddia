package com.razlom.entity;

import com.razlom.combat.AttackShape;
import com.razlom.net.Messages;
import com.razlom.run.RunManager;
import com.razlom.registry.ModRegistry;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Костяной стрелок некрополя: держит дистанцию и простреливает заранее показанную полосу. */
public class SoulArcher extends RiftMonster {
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(SoulArcher.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> PHASE_LEN = SynchedEntityData.defineId(SoulArcher.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> BURN = SynchedEntityData.defineId(SoulArcher.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> CHARGE = SynchedEntityData.defineId(SoulArcher.class, EntityDataSerializers.BYTE);
    private static final EnemyCore.Data DATA = new EnemyCore.Data(PHASE, PHASE_LEN, BURN, CHARGE);
    public static final int WINDUP_TICKS = 16;
    public static final float SHOT_DAMAGE = 7;
    static final double BASE_HEALTH = 28;
    private List<AttackShape.Line> sideShots = List.of();

    public SoulArcher(EntityType<? extends Monster> type, Level level) { super(type, level); }
    @Override protected EnemyCore.Data coreData() { return DATA; }
    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, BASE_HEALTH).add(Attributes.MOVEMENT_SPEED, 0.29)
                .add(Attributes.FOLLOW_RANGE, 32).add(Attributes.KNOCKBACK_RESISTANCE, 0.15);
    }
    @Override public void applyConfigStats() {
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        setDropChance(EquipmentSlot.MAINHAND, 0);
        setHealth(getMaxHealth());
        core.cooldown = random.nextInt(10);
    }
    @Override protected void ai() {
        var target = core.target();
        switch (core.phase()) {
            case EnemyCore.MOVE -> {
                if (target == null) { getNavigation().stop(); return; }
                getLookControl().setLookAt(target, 30, 30);
                if (core.cooldown <= 0 && distanceToSqr(target) <= 16 * 16 && hasLineOfSight(target)) {
                    getNavigation().stop();
                    Vec3 aimAt = core.intercept(target, 8, 2.8);
                    var trace = new ClipContext(getEyePosition(), aimAt.add(0, target.getEyeHeight(), 0),
                            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this);
                    if (level().clip(trace).getType() != net.minecraft.world.phys.HitResult.Type.MISS) aimAt = target.position();
                    Vec3 dir = aimAt.subtract(position()).multiply(1, 0, 1).normalize();
                    if (dir.lengthSqr() < 0.01) dir = Vec3.directionFromRotation(0, getYRot());
                    float yaw = EnemyCore.yawTo(this, position().add(dir));
                    setYRot(yaw); yBodyRot = yaw; yHeadRot = yaw;
                    boolean volley = getType() == ModRegistry.VOLLEY_ARCHER.get();
                    int windup = volley ? 24 : shotWindup();
                    core.beginWindup(aim(dir), windup, Messages.STYLE_RUNE);
                    if (volley) {
                        sideShots = List.of(aim(Vec3.directionFromRotation(0, yaw - 18)),
                                aim(Vec3.directionFromRotation(0, yaw + 18)));
                        sideShots.forEach(line -> core.telegraph(line, windup, Messages.STYLE_MEMORY));
                    }
                    core.cooldown = (core.tactical() ? 28 : 34) + random.nextInt(11);
                    level().playSound(null, blockPosition(), SoundEvents.SKELETON_AMBIENT, SoundSource.HOSTILE, 0.6f, 0.6f);
                } else if (tickCount % 10 == 0) {
                    if (distanceToSqr(target) > 10 * 10) getNavigation().moveTo(target, 1.1);
                    else {
                        Vec3 away = position().subtract(target.position()).multiply(1, 0, 1).normalize();
                        double side = (getId() % 2 == 0 ? 1 : -1) * 2;
                        Vec3 dest = position().add(away.scale(distanceToSqr(target) < 5 * 5 ? 3 : 0.6))
                                .add(-away.z * side, 0, away.x * side);
                        var run = RunManager.byId(core.runId);
                        if (run != null) {
                            var box = run.arenaInner().deflate(1, 0, 1);
                            dest = new Vec3(net.minecraft.util.Mth.clamp(dest.x, box.minX, box.maxX), dest.y,
                                    net.minecraft.util.Mth.clamp(dest.z, box.minZ, box.maxZ));
                        }
                        getNavigation().moveTo(dest.x, dest.y, dest.z, 1.15);
                    }
                }
            }
            case EnemyCore.WINDUP -> {
                getNavigation().stop();
                setDeltaMovement(0, getDeltaMovement().y, 0);
                if (core.phaseDone()) {
                    fire();
                    core.setPhase(EnemyCore.RECOVER, 10);
                }
            }
            default -> { if (core.phaseDone()) core.setPhase(EnemyCore.MOVE, 0); }
        }
    }
    protected float shotWidth() { return 0.3f; }

    protected int shotWindup() { return WINDUP_TICKS; }

    protected void hitWithShot(ServerPlayer player) {
        com.razlom.combat.Damage.enemyHitsPlayer(this, player, SHOT_DAMAGE);
    }

    private AttackShape.Line aim(Vec3 dir) {
        Vec3 start = position().add(0, 1, 0), end = start.add(dir.scale(16));
        Vec3 stop = level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getLocation();
        return new AttackShape.Line(getX(), getY(), getZ(), stop.x, stop.z, shotWidth());
    }

    private void fire() {
        if (!(core.shape instanceof AttackShape.Line line)) return;
        Set<ServerPlayer> hit = new HashSet<>();
        fireLine(line, hit);
        for (AttackShape.Line side : sideShots) fireLine(side, hit);
        sideShots = List.of();
        level().playSound(null, blockPosition(), SoundEvents.SKELETON_SHOOT, SoundSource.HOSTILE, 0.8f, 0.8f);
    }

    private void fireLine(AttackShape.Line line, Set<ServerPlayer> hit) {
        for (var p : core.targetsInArea(line)) if (hasLineOfSight(p) && hit.add(p)) hitWithShot(p);
        ServerLevel sl = (ServerLevel) level();
        Vec3 a = new Vec3(line.sx(), line.y() + 1, line.sz()), b = new Vec3(line.ex(), line.y() + 1, line.ez());
        int steps = Math.max(1, (int) Math.ceil(a.distanceTo(b) / 0.3));
        for (int i = 0; i <= steps; i++) {
            Vec3 p = a.lerp(b, i / (double) steps);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }
}
