package com.razlom.entity;

import com.razlom.RazlomConfig;
import com.razlom.combat.AttackShape;
import com.razlom.combat.Damage;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Общее состояние врага Разлома: цикл атаки «движение → замах → удар → восстановление»,
 * статусы Ожог и Заряд, хит-стоп, принадлежность к забегу.
 */
public final class EnemyCore {
    public static final byte MOVE = 0, WINDUP = 1, ACTIVE = 2, RECOVER = 3;

    /** Синхронизируемые поля задаёт каждый класс врага (SynchedEntityData требует владельца-класс). */
    public record Data(EntityDataAccessor<Byte> phase, EntityDataAccessor<Integer> phaseLen,
                       EntityDataAccessor<Byte> burn, EntityDataAccessor<Byte> charge) {
        public void define(SynchedEntityData.Builder b) {
            b.define(phase, MOVE);
            b.define(phaseLen, 0);
            b.define(burn, (byte) 0);
            b.define(charge, (byte) 0);
        }
    }

    private final Mob mob;
    private final Data data;

    public long runId;
    private int eliteAffixes;
    private boolean castBroken;
    private long nextRing;

    public int eliteAffixes() { return eliteAffixes; }
    public void setEliteAffixes(int mask) { eliteAffixes = mask; }
    public boolean hasAffix(EliteAffixes.Affix affix) { return (eliteAffixes & affix.bit()) != 0; }

    public float castProtection(boolean breaksArmor, float amount) {
        if (!hasAffix(EliteAffixes.Affix.CAST) || castBroken || amount <= 0) return 1;
        if (breaksArmor) {
            castBroken = true;
            mob.level().playSound(null, mob.blockPosition(), net.minecraft.sounds.SoundEvents.SHIELD_BREAK,
                    net.minecraft.sounds.SoundSource.HOSTILE, 0.9f, 0.8f);
            return 1;
        }
        float plated = Math.max(0, mob.getHealth() - mob.getMaxHealth() * 0.6f);
        return Math.min(1, Math.max(0.3f, 1 - plated * (1 / 0.3f - 1) / amount));
    }

    public boolean ringReady(long now) {
        if (!hasAffix(EliteAffixes.Affix.RINGING) || now < nextRing) return false;
        nextRing = now + 100;
        return true;
    }
    private int phaseTicks;
    private int phaseLen;
    public int cooldown;
    @Nullable public AttackShape shape;

    // статусы (сервер)
    private int burnStacks, burnTimer, burnTick;
    private int chargeStacks, chargeTimer;
    @Nullable private UUID statusOwner;

    // хит-стоп
    private int hitStop;
    @Nullable private Vec3 pendingKnockback;

    // клиент: тик, когда пришла смена фазы
    public int clientPhaseStart;

    public EnemyCore(Mob mob, Data data) {
        this.mob = mob;
        this.data = data;
    }

    boolean tactical() { return mob.getPersistentData().getBoolean("RazlomTactical"); }

    Vec3 intercept(net.minecraft.world.entity.player.Player target, int ticks, double limit) {
        Run run = tactical() ? RunManager.byId(runId) : null;
        return run != null && target instanceof ServerPlayer player && run.playerId().equals(player.getUUID())
                ? run.interceptPosition(player, ticks, limit) : target.position();
    }

    // ---------- фазы ----------

    public byte phase() {
        return mob.getEntityData().get(data.phase());
    }

    public void setPhase(byte phase, int length) {
        phaseTicks = 0;
        phaseLen = length;
        mob.getEntityData().set(data.phaseLen(), length);
        mob.getEntityData().set(data.phase(), phase);
    }

    public int phaseTicks() {
        return phaseTicks;
    }

    public boolean phaseDone() {
        return phaseTicks >= phaseLen;
    }

    /** Клиент: доля пройденной фазы 0..1. */
    public float clientPhaseProgress(float partial) {
        int len = mob.getEntityData().get(data.phaseLen());
        if (len <= 0) return 1f;
        return Mth.clamp((mob.tickCount - clientPhaseStart + partial) / len, 0f, 1f);
    }

    public int phaseDuration() { return mob.getEntityData().get(data.phaseLen()); }

    public void onSyncedData(EntityDataAccessor<?> key) {
        if (key.equals(data.phase())) clientPhaseStart = mob.tickCount;
    }

    public int clientBurn() {
        return mob.getEntityData().get(data.burn());
    }

    public int clientCharge() {
        return mob.getEntityData().get(data.charge());
    }

    /** Начать замах: фигура рассылается клиентам как телеграф. */
    public void beginWindup(AttackShape shape, int ticks, byte style) {
        this.shape = shape;
        setPhase(WINDUP, ticks);
        telegraph(shape, ticks, style);
    }

    public void telegraph(AttackShape shape, int ticks, byte style) {
        Net.toTracking(mob, new Messages.Telegraph(mob.getId(), style, ticks, shape));
    }

    /**
     * Конец замаха: урон получает каждый игрок, чей хитбокс к этому моменту находится в фигуре.
     * Возвращает игроков, по которым прошёл урон.
     */
    public List<ServerPlayer> resolve(AttackShape shape, float damage) {
        List<ServerPlayer> hit = new java.util.ArrayList<>();
        for (ServerPlayer p : targetsInArea(shape)) {
            if (Damage.enemyHitsPlayer(mob, p, damage)) hit.add(p);
        }
        return hit;
    }

    public List<ServerPlayer> targetsInArea(AttackShape shape) {
        if (runId != 0) {
            Run run = RunManager.byId(runId);
            ServerPlayer owner = run == null ? null : run.player();
            return owner != null && owner.level() == mob.level() && owner.isAlive() && !owner.isSpectator()
                    && shape.hits(owner.getBoundingBox()) ? List.of(owner) : List.of();
        }
        Vec3 c = shape.center();
        double r = shape.reach() + 3;
        AABB area = new AABB(c.x - r, c.y - 2, c.z - r, c.x + r, c.y + AttackShape.HEIGHT + 2, c.z + r);
        return mob.level().getEntitiesOfClass(ServerPlayer.class, area, p -> p.isAlive() && !p.isSpectator() && shape.hits(p.getBoundingBox()));
    }

    // ---------- серверный тик ----------

    /** true — тик врага пропускается (хит-стоп). */
    public boolean tickHitStop() {
        if (hitStop <= 0 || mob.isDeadOrDying()) return false;
        hitStop--;
        mob.setDeltaMovement(Vec3.ZERO);
        if (hitStop == 0 && pendingKnockback != null) {
            mob.setDeltaMovement(pendingKnockback);
            mob.hurtMarked = true;
            pendingKnockback = null;
        }
        return true;
    }

    public void applyHitStop(int ticks, Vec3 knockback) {
        if (ticks <= 0) {
            mob.setDeltaMovement(mob.getDeltaMovement().add(knockback));
            mob.hurtMarked = true;
            return;
        }
        int added = Math.max(0, ticks - hitStop);
        hitStop = Math.max(hitStop, ticks);
        // замах на паузе — телеграф у клиентов тоже сдвигается, чтобы не погаснуть раньше удара
        if (added > 0 && phase() == WINDUP) {
            Net.toTracking(mob, Messages.Fx.at(Messages.FX_TELEGRAPH_DELAY, mob.getId(), 0, 0, added));
        }
        pendingKnockback = pendingKnockback == null ? knockback : pendingKnockback.add(knockback);
    }

    public int hitStop() {
        return hitStop;
    }

    private double cooldownProgress;

    /** Вызывается из customServerAiStep. false — враг удалён (забег закончился). */
    public boolean serverTick() {
        if (runId != 0 && !RunManager.isActive(runId)) {
            mob.discard();
            return false;
        }
        phaseTicks++;
        if (cooldown > 0) {
            Run run = RunManager.byId(runId);
            double tempo = run == null ? 1 : Run.attackTempoForRoom(run.stats().rooms);
            if (run != null && run.modifier() == Run.Modifier.RAGE) tempo *= 1.2;
            cooldownProgress += tempo;
            int steps = (int) cooldownProgress;
            cooldown = Math.max(0, cooldown - steps);
            cooldownProgress -= steps;
        }
        if (cooldown == 0) cooldownProgress = 0;
        tickStatuses();
        keepInsideArena();
        return true;
    }

    private void keepInsideArena() {
        if (runId == 0) return;
        Run run = RunManager.byId(runId);
        if (run == null) return;
        AABB box = run.arenaInner();
        Vec3 p = mob.position();
        if (!box.contains(p.x, box.minY + 0.5, p.z) || p.y < box.minY - 3) {
            Vec3 c = run.arenaCenter();
            mob.teleportTo(c.x, c.y + 0.1, c.z);
        }
    }

    /** Цель: игрок забега, а вне забега (тесты, команды) — ближайший игрок. */
    @Nullable
    public Player target() {
        if (runId != 0) {
            Run run = RunManager.byId(runId);
            if (run == null) return null;
            ServerPlayer p = run.player();
            return p != null && p.isAlive() && p.level() == mob.level() ? p : null;
        }
        Player p = mob.level().getNearestPlayer(mob, 24);
        return p != null && !p.isSpectator() && !p.isCreative() ? p : null;
    }

    // ---------- статусы ----------

    public int burnStacks() { return burnStacks; }
    public int chargeStacks() { return chargeStacks; }
    public int burnTimer() { return burnTimer; }

    public void addBurn(int stacks, @Nullable ServerPlayer owner) {
        if (stacks <= 0 || mob.isDeadOrDying()) return;
        if (burnStacks == 0) burnTick = 0;
        burnStacks = Math.min(RazlomConfig.BURN_MAX.get(), burnStacks + stacks);
        burnTimer = RazlomConfig.ticks(RazlomConfig.BURN_DURATION);
        if (owner != null) statusOwner = owner.getUUID();
        mob.getEntityData().set(data.burn(), (byte) burnStacks);
        if (owner != null) com.razlom.boon.BoonEvents.onBurnApplied(owner, mob, burnStacks);
    }

    public void clearBurn() {
        burnStacks = 0;
        burnTimer = 0;
        mob.getEntityData().set(data.burn(), (byte) 0);
    }

    public void addCharge(int stacks, @Nullable ServerPlayer owner) {
        if (stacks <= 0 || mob.isDeadOrDying()) return;
        chargeStacks += stacks;
        chargeTimer = RazlomConfig.ticks(RazlomConfig.CHARGE_DURATION);
        if (owner != null) statusOwner = owner.getUUID();
        if (chargeStacks >= RazlomConfig.CHARGE_MAX.get()) {
            chargeStacks = 0;
            chargeTimer = 0;
            mob.getEntityData().set(data.charge(), (byte) 0);
            ServerPlayer p = owner != null ? owner : statusOwnerPlayer();
            Damage.lightning(p, mob, (float) RazlomConfig.CHARGE_DAMAGE.get().doubleValue(), true);
        } else {
            mob.getEntityData().set(data.charge(), (byte) chargeStacks);
        }
    }

    @Nullable
    public ServerPlayer statusOwnerPlayer() {
        if (statusOwner == null || !(mob.level() instanceof ServerLevel sl)) return null;
        return sl.getServer().getPlayerList().getPlayer(statusOwner);
    }

    private void tickStatuses() {
        if (burnStacks > 0) {
            burnTick++;
            if (burnTick % 20 == 0) {
                float dmg = (float) (burnStacks * RazlomConfig.BURN_DAMAGE_PER_STACK.get());
                Damage.burn(statusOwnerPlayer(), mob, dmg);
            }
            if (--burnTimer <= 0) clearBurn();
        }
        if (chargeStacks > 0 && --chargeTimer <= 0) {
            chargeStacks = 0;
            mob.getEntityData().set(data.charge(), (byte) 0);
        }
    }

    // ---------- сохранение ----------

    public void save(CompoundTag tag) {
        tag.putLong("RazlomRun", runId);
        if (eliteAffixes != 0) {
            tag.putInt("RazlomEliteAffixes", eliteAffixes);
            tag.putBoolean("RazlomCastBroken", castBroken);
            tag.putLong("RazlomNextRing", nextRing);
        }
    }

    public void load(CompoundTag tag) {
        runId = tag.getLong("RazlomRun");
        eliteAffixes = tag.getInt("RazlomEliteAffixes");
        castBroken = tag.getBoolean("RazlomCastBroken");
        nextRing = tag.getLong("RazlomNextRing");
    }

    /** Угол yaw от врага к точке. */
    public static float yawTo(Mob mob, Vec3 target) {
        double dx = target.x - mob.getX(), dz = target.z - mob.getZ();
        return (float) (Mth.atan2(dz, dx) * (180F / Math.PI)) - 90.0F;
    }
}
