package com.razlom.entity;

import com.razlom.combat.Damage;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Брошенный молот: летит по прямой и возвращается к владельцу. Движение и попадания — только на сервере. */
public class ThrownHammer extends Entity {
    private static final EntityDataAccessor<Integer> MODEL =
            SynchedEntityData.defineId(ThrownHammer.class, EntityDataSerializers.INT);
    private UUID owner;
    private long runId;
    private Vec3 dir = Vec3.ZERO;
    private double maxDistance, speed, traveled;
    private float damage;
    private boolean pierceShield;
    private int leg; // 0 — туда, 1 — обратно
    private final Set<Integer> hitThisLeg = new HashSet<>();

    public ThrownHammer(EntityType<? extends ThrownHammer> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static ThrownHammer create(ServerLevel level, ServerPlayer owner, long runId, Vec3 dir, double distance, double speed,
                                      float damage, boolean pierceShield, boolean light, boolean legendary) {
        ThrownHammer h = new ThrownHammer(com.razlom.registry.ModRegistry.THROWN_HAMMER.get(), level);
        h.owner = owner.getUUID();
        h.runId = runId;
        h.dir = dir.normalize();
        h.maxDistance = distance;
        h.speed = speed;
        h.damage = damage;
        h.pierceShield = pierceShield;
        h.entityData.set(MODEL, legendary ? 2 : light ? 1 : 0);
        h.setPos(owner.getX(), owner.getY() + 1.0, owner.getZ());
        return h;
    }

    public int leg() {
        return leg;
    }

    public boolean isLightHammer() {
        return entityData.get(MODEL) == 1;
    }

    public boolean isLegendaryHammer() {
        return entityData.get(MODEL) == 2;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(MODEL, 0);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        ServerPlayer player = owner == null ? null : ((ServerLevel) level()).getServer().getPlayerList().getPlayer(owner);
        Run run = RunManager.byId(runId);
        if (player == null || run == null || tickCount > 200) {
            finish(run);
            return;
        }
        Vec3 from = position();
        Vec3 to;
        boolean turn = false;
        if (leg == 0) {
            to = from.add(dir.scale(speed));
            HitResult hit = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (hit.getType() != HitResult.Type.MISS) {
                to = hit.getLocation().subtract(dir.scale(0.3));
                turn = true;
                level().playSound(null, to.x, to.y, to.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.4f, 1.6f);
            } else {
                traveled += speed;
                if (traveled >= maxDistance) turn = true;
            }
        } else {
            Vec3 home = player.position().add(0, 1.0, 0);
            Vec3 v = home.subtract(from);
            double step = speed * 1.15;
            if (v.length() <= step * 1.2) {
                damageAlong(player, from, home);
                finish(run);
                return;
            }
            to = from.add(v.normalize().scale(step));
        }
        damageAlong(player, from, to);
        setPos(to.x, to.y, to.z);
        // разворот — только после того, как последний участок пути наружу нанёс урон
        if (turn) switchLeg();
    }

    private void switchLeg() {
        if (leg == 0) {
            leg = 1;
            hitThisLeg.clear();
        }
    }

    private void damageAlong(ServerPlayer player, Vec3 from, Vec3 to) {
        AABB swept = getBoundingBox().move(to.subtract(position())).minmax(getBoundingBox()).inflate(0.4);
        com.razlom.run.Run run = com.razlom.run.RunManager.get(player);
        if (run != null) run.hazards().onSweep(player, swept, leg == 0);
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, swept, e -> e instanceof RiftEnemy && e.isAlive())) {
            if (!hitThisLeg.add(e.getId())) continue;
            boolean reflected = Damage.reflectsSpecial(player, e);
            float dealt = Damage.playerHits(player, e, damage, Damage.Kind.SPECIAL, from, true, pierceShield, 0.5, 3);
            if (reflected) {
                switchLeg();
                hitThisLeg.add(e.getId());
                break;
            }
            if (dealt > 0) {
                if (leg == 1) com.razlom.boon.BoonEvents.fire(player, com.razlom.boon.BoonEvent.RETURN_HIT, e, e.position());
                level().playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.8f, 0.7f);
            }
        }
    }

    private void finish(Run run) {
        if (run != null) run.combat().onHammerReturned();
        discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }
}
