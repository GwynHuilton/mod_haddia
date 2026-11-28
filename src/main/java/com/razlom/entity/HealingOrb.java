package com.razlom.entity;

import com.razlom.RazlomConfig;
import com.razlom.registry.ModRegistry;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Лечение с пола: только владелец забега, только текущая комната; при полном HP не тратится. */
public class HealingOrb extends Entity {
    public static final int LIFETIME = 1800;
    public long runId;
    public int room;
    private int age;

    public HealingOrb(EntityType<? extends HealingOrb> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    public static void tryDrop(Run run, Mob mob) {
        if (mob.getPersistentData().getBoolean("RazlomSupport") || mob.getPersistentData().getBoolean("RazlomSlagSummon") || !RazlomConfig.HEAL_ORBS.get() || run.modifier() == Run.Modifier.SILENCE || mob.level() != run.level() || run.player() == null
                || !run.player().isAlive() || mob.getRandom().nextDouble() >= RazlomConfig.HEAL_ORB_CHANCE.get()) return;
        if (!run.canSpawnHealingOrb()) return;
        var box = run.arenaInner().deflate(0.7, 0, 0.7);
        spawn(run, new Vec3(net.minecraft.util.Mth.clamp(mob.getX(), box.minX, box.maxX), run.arenaCenter().y,
                net.minecraft.util.Mth.clamp(mob.getZ(), box.minZ, box.maxZ)));
    }

    /** Сфера перед финальной волной для раненого игрока, если в комнате уже нет лечения. */
    public static boolean tryRespite(Run run, Vec3 pos) {
        var player = run.player();
        return RazlomConfig.HEAL_ORBS.get() && run.modifier() != Run.Modifier.SILENCE && player != null
                && player.isAlive() && player.getHealth() <= player.getMaxHealth() * 0.35f
                && roomOrbCount(run) == 0 && spawn(run, pos);
    }

    private static int roomOrbCount(Run run) {
        return run.level().getEntitiesOfClass(HealingOrb.class, run.arenaInner().inflate(2),
                orb -> orb.runId == run.id() && orb.room == run.stats().rooms).size();
    }

    private static boolean spawn(Run run, Vec3 pos) {
        if (!run.canSpawnHealingOrb()) return false;
        HealingOrb orb = ModRegistry.HEALING_ORB.get().create(run.level());
        if (orb == null) return false;
        orb.runId = run.id();
        orb.room = run.stats().rooms;
        orb.setPos(pos.x, pos.y + 0.25, pos.z);
        if (!run.level().addFreshEntity(orb)) return false;
        run.recordHealingOrb();
        return true;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (tickCount % 12 == 0) level().addParticle(ParticleTypes.HEART, getX(), getY() + 0.65, getZ(), 0, 0.02, 0);
            return;
        }
        Run run = RunManager.byId(runId);
        if (run == null || run.level() != level() || run.stats().rooms != room || ++age >= LIFETIME) { discard(); return; }
        var p = run.player();
        if (run.modifier() == Run.Modifier.SILENCE || p == null || !p.isAlive() || p.isSpectator() || p.level() != level() || p.getHealth() >= p.getMaxHealth()
                || p.distanceToSqr(position().subtract(0, 0.25, 0)) > 1.2 * 1.2) return;
        float before = p.getHealth();
        run.heal(p, RazlomConfig.HEAL_ORB_AMOUNT.get().floatValue());
        if (p.getHealth() <= before) return;
        discard(); // погашаем один раз до визуальных эффектов
        ServerLevel sl = (ServerLevel) level();
        sl.sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 2.2, p.getZ(), 3, 0.2, 0.1, 0.2, 0.01);
        sl.playSound(null, p.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7f, 1.4f);
        p.displayClientMessage(Component.translatable("razlom.msg.healing_orb", String.format(java.util.Locale.ROOT, "%.1f", (p.getHealth() - before) / 2)), true);
        run.combat().markHudDirty();
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        runId = tag.getLong("RazlomRun"); room = tag.getInt("Room"); age = tag.getInt("Age");
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("RazlomRun", runId); tag.putInt("Room", room); tag.putInt("Age", age);
    }
    @Override public boolean isPickable() { return false; }
}
