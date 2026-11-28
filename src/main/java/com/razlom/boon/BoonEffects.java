package com.razlom.boon;

import com.razlom.net.Net;
import com.razlom.net.Messages;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import com.google.gson.JsonObject;
import com.razlom.combat.Damage;
import com.razlom.entity.RiftEnemy;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Обработчики эффектов. Принципиально новый эффект = новый обработчик здесь;
 * новые комбинации существующих эффектов — только JSON.
 * Числовые поля (damage, stacks, amount, duration) умножаются на редкость дара.
 */
public final class BoonEffects {
    private static final Map<String, BiConsumer<BoonContext, JsonObject>> TYPES = new HashMap<>();

    static {
        TYPES.put("frost_trail", (ctx, j) -> ctx.run().combat().addFrostTrail(
                ctx.scaledInt(GsonHelper.getAsDouble(j, "ticks", 40))));
        TYPES.put("frost", (ctx, j) -> {
            var target = ctx.target();
            if (target != null && target.isAlive()) target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN,
                    ctx.scaledInt(GsonHelper.getAsDouble(j, "ticks", 35)), 2));
        });
        TYPES.put("poison_cloud", (ctx, j) -> {
            var point = center(ctx, j);
            for (var enemy : enemiesNear(ctx.player().serverLevel(), point, GsonHelper.getAsDouble(j, "radius", 1))) {
                ctx.run().combat().classAbilities().poison(enemy, (float) ctx.scaled(GsonHelper.getAsDouble(j, "damage", 1)));
            }
        });
        TYPES.put("void_field", (ctx, j) -> ctx.run().combat().classAbilities().field(ctx.pos(),
                (float) ctx.scaled(GsonHelper.getAsDouble(j, "strength", 1)), GsonHelper.getAsDouble(j, "radius", 4.5)));
        TYPES.put("space_portal", (ctx, j) -> ctx.run().combat().classAbilities().portal(ctx.player(), center(ctx, j),
                (float) ctx.scaled(GsonHelper.getAsDouble(j, "strength", 1))));
        TYPES.put("call_ally", (ctx, j) -> ctx.run().combat().classAbilities().summon(ctx.player(), center(ctx, j)));
        // add_burn {stacks} — Ожог цели события
        TYPES.put("add_burn", (ctx, j) -> {
            if (ctx.target() instanceof RiftEnemy e) e.core().addBurn(ctx.scaledInt(GsonHelper.getAsDouble(j, "stacks", 1)), ctx.player());
        });
        // add_charge {stacks} — Заряд цели события
        TYPES.put("add_charge", (ctx, j) -> {
            if (ctx.target() instanceof RiftEnemy e) e.core().addCharge(ctx.scaledInt(GsonHelper.getAsDouble(j, "stacks", 1)), ctx.player());
        });
        // lightning {damage, target: event_target|nearest, radius, chain, chain_radius, chain_multiplier}
        TYPES.put("lightning", (ctx, j) -> {
            float damage = (float) ctx.scaled(GsonHelper.getAsDouble(j, "damage"));
            String mode = GsonHelper.getAsString(j, "target", "event_target");
            double radius = GsonHelper.getAsDouble(j, "radius", 8);
            LivingEntity first = "nearest".equals(mode)
                    ? nearestEnemy(ctx.player().level(), ctx.player().position(), radius, Set.of())
                    : ctx.target();
            if (first == null || !first.isAlive()) return;
            Set<Integer> struck = new HashSet<>();
            struck.add(first.getId());
            Vec3 from = first.position();
            Damage.lightning(ctx.player(), first, damage, false);
            int chain = GsonHelper.getAsInt(j, "chain", 0);
            double chainRadius = GsonHelper.getAsDouble(j, "chain_radius", 5);
            float chainDamage = (float) (damage * GsonHelper.getAsDouble(j, "chain_multiplier", 1.0));
            for (int i = 0; i < chain; i++) {
                LivingEntity next = nearestEnemy(ctx.player().level(), from, chainRadius, struck);
                if (next == null) break;
                struck.add(next.getId());
                Damage.lightning(ctx.player(), next, chainDamage, false);
            }
        });
        // fire_trail {duration, stacks, width, interval} — полоса огня по пути рывка
        TYPES.put("fire_trail", (ctx, j) -> ctx.run().combat().addFireTrail(
                (int) Math.round(ctx.scaled(GsonHelper.getAsDouble(j, "duration", 2)) * 20),
                Math.max(1, ctx.scaledInt(GsonHelper.getAsDouble(j, "stacks", 1))),
                GsonHelper.getAsDouble(j, "width", 1.0),
                (int) Math.round(GsonHelper.getAsDouble(j, "interval", 0.5) * 20)));
        // restore_dash {amount}
        TYPES.put("restore_dash", (ctx, j) -> ctx.run().combat().dash().restore(ctx.scaledInt(GsonHelper.getAsDouble(j, "amount", 1))));
        // heal {amount}
        TYPES.put("heal", (ctx, j) -> ctx.run().heal(ctx.player(), (float) ctx.scaled(GsonHelper.getAsDouble(j, "amount"))));
        // damage_mult {mult} — только в событии outgoing (считается в BoonEvents.modifyOutgoing)
        TYPES.put("damage_mult", (ctx, j) -> {});
        // explode {damage, radius, burn, at: target|self} — огненный взрыв, бьёт всех врагов в круге
        TYPES.put("explode", (ctx, j) -> {
            Vec3 c = center(ctx, j);
            float damage = (float) ctx.scaled(GsonHelper.getAsDouble(j, "damage"));
            double r = GsonHelper.getAsDouble(j, "radius", 2.5);
            int burn = GsonHelper.getAsInt(j, "burn", 0);
            ServerLevel level = ctx.player().serverLevel();
            for (LivingEntity e : enemiesNear(level, c, r)) {
                Damage.playerHits(ctx.player(), e, damage, Damage.Kind.OTHER, c, false, true, 0.6, 2);
                if (burn > 0 && e instanceof RiftEnemy re && e.isAlive()) re.core().addBurn(burn, ctx.player());
            }
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, c.x, c.y + 0.4, c.z, 24, r * 0.4, 0.2, r * 0.4, 0.05);
            level.playSound(null, c.x, c.y, c.z, net.minecraft.sounds.SoundEvents.FIRECHARGE_USE, net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.8f);
            Net.toTrackingAndSelf(ctx.player(), Messages.Fx.at(Messages.FX_BURST, c.x, c.y, c.z, (float) r));
        });
        // pull {radius, strength, at: target|self} — стянуть врагов к точке
        TYPES.put("pull", (ctx, j) -> {
            Vec3 c = center(ctx, j);
            double r = GsonHelper.getAsDouble(j, "radius", 5), k = ctx.scaled(GsonHelper.getAsDouble(j, "strength", 0.8));
            ServerLevel level = ctx.player().serverLevel();
            for (LivingEntity e : enemiesNear(level, c, r)) {
                Vec3 d = c.subtract(e.position());
                if (d.lengthSqr() < 0.5) continue;
                Vec3 v = d.normalize().scale(Math.min(k, d.length() * 0.35));
                e.setDeltaMovement(v.x, 0.15, v.z);
                e.hurtMarked = true;
            }
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL, c.x, c.y + 0.5, c.z, 20, r * 0.4, 0.3, r * 0.4, 0.02);
            level.playSound(null, c.x, c.y, c.z, net.minecraft.sounds.SoundEvents.SOUL_ESCAPE.value(), net.minecraft.sounds.SoundSource.PLAYERS, 1f, 0.7f);
        });
        // shield {amount, max} — щит (поглощение) игроку, не выше max
        TYPES.put("shield", (ctx, j) -> {
            ServerPlayer p = ctx.player();
            float max = (float) GsonHelper.getAsDouble(j, "max", 8);
            // ванильный предел поглощения по умолчанию 0 — поднимаем на время забега (сброс в RunManager.endRun)
            var cap = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_ABSORPTION);
            if (cap != null && cap.getBaseValue() < max) cap.setBaseValue(max);
            p.setAbsorptionAmount(Math.min(max, p.getAbsorptionAmount() + (float) ctx.scaled(GsonHelper.getAsDouble(j, "amount"))));
            p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME, p.getX(), p.getY() + 1, p.getZ(), 10, 0.4, 0.5, 0.4, 0.01);
        });
        // gold {amount} — золото забега
        TYPES.put("gold", (ctx, j) -> {
            ctx.run().stats().gold += ctx.scaledInt(GsonHelper.getAsDouble(j, "amount"));
            ctx.run().combat().markHudDirty();
        });
        // spread_burn {radius, fraction} — Ожоги цели переходят на врагов рядом (доля стаков, не меньше 1)
        TYPES.put("spread_burn", (ctx, j) -> {
            if (!(ctx.target() instanceof RiftEnemy src)) return;
            int n = src.core().burnStacks();
            if (n <= 0) return;
            int give = Math.min(n, Math.max(1, (int) Math.round(n * ctx.scaled(GsonHelper.getAsDouble(j, "fraction", 0.5)))));
            for (LivingEntity e : enemiesNear(ctx.player().serverLevel(), ctx.target().position(), GsonHelper.getAsDouble(j, "radius", 4))) {
                if (e != ctx.target() && e instanceof RiftEnemy re) re.core().addBurn(give, ctx.player());
            }
        });
    }

    public static void apply(BoonContext ctx, JsonObject effect) {
        TYPES.get(GsonHelper.getAsString(effect, "type")).accept(ctx, effect);
    }

    static void validate(JsonObject e) {
        String type = GsonHelper.getAsString(e, "type");
        if (!TYPES.containsKey(type)) throw new IllegalArgumentException("неизвестный эффект " + type);
        switch (type) {
            case "frost", "frost_trail" -> JsonCheck.num(e, "ticks", false, 1, 200);
            case "poison_cloud" -> {
                JsonCheck.num(e, "radius", false, 0.5, 6);
                JsonCheck.num(e, "damage", false, 0.1, 10);
            }
            case "void_field", "space_portal" -> {
                JsonCheck.num(e, "strength", false, 0.1, 4);
                if (type.equals("void_field")) JsonCheck.num(e, "radius", false, 1, 8);
            }
            case "add_burn", "add_charge" -> JsonCheck.num(e, "stacks", false, 0.01, 100);
            case "lightning" -> {
                JsonCheck.num(e, "damage", true, 0, 10000);
                JsonCheck.oneOf(e, "target", java.util.Set.of("event_target", "nearest"));
                JsonCheck.num(e, "radius", false, 0.1, 64);
                JsonCheck.integer(e, "chain", false, 0, 20);
                JsonCheck.num(e, "chain_radius", false, 0.1, 64);
                JsonCheck.num(e, "chain_multiplier", false, 0, 100);
            }
            case "fire_trail" -> {
                JsonCheck.num(e, "duration", false, 0.05, 60);
                JsonCheck.num(e, "stacks", false, 0.01, 100);
                JsonCheck.num(e, "width", false, 0.1, 16);
                JsonCheck.num(e, "interval", false, 0.05, 60);
            }
            case "restore_dash" -> JsonCheck.num(e, "amount", false, 0.01, 20);
            case "heal" -> JsonCheck.num(e, "amount", true, 0, 1000);
            case "damage_mult" -> JsonCheck.num(e, "mult", true, 0.1, 10);
            case "explode" -> {
                JsonCheck.num(e, "damage", true, 0, 10000);
                JsonCheck.num(e, "radius", false, 0.5, 16);
                JsonCheck.integer(e, "burn", false, 0, 100);
                JsonCheck.oneOf(e, "at", java.util.Set.of("target", "self"));
            }
            case "pull" -> {
                JsonCheck.num(e, "radius", false, 0.5, 16);
                JsonCheck.num(e, "strength", false, 0.05, 5);
                JsonCheck.oneOf(e, "at", java.util.Set.of("target", "self"));
            }
            case "shield" -> {
                JsonCheck.num(e, "amount", true, 0, 100);
                JsonCheck.num(e, "max", false, 0, 100);
            }
            case "gold" -> JsonCheck.num(e, "amount", true, 0, 1000);
            case "spread_burn" -> {
                JsonCheck.num(e, "radius", false, 0.5, 16);
                JsonCheck.num(e, "fraction", false, 0.01, 10);
            }
            default -> {}
        }
    }

    /** Точка эффекта: "at": "self" — игрок, иначе цель события (если её нет — игрок). */
    private static Vec3 center(BoonContext ctx, JsonObject j) {
        boolean self = "self".equals(GsonHelper.getAsString(j, "at", "target")) || ctx.target() == null;
        return self ? ctx.player().position() : ctx.target().position();
    }

    private static List<LivingEntity> enemiesNear(net.minecraft.world.level.Level level, Vec3 c, double r) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r, 2, r),
                e -> e instanceof RiftEnemy && e.isAlive() && e.position().distanceToSqr(c.x, e.getY(), c.z) <= r * r);
    }

    @Nullable
    public static LivingEntity nearestEnemy(net.minecraft.world.level.Level level, Vec3 center, double radius, Set<Integer> exclude) {
        List<LivingEntity> list = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                e -> e instanceof RiftEnemy && e.isAlive() && !exclude.contains(e.getId())
                        && e.position().distanceToSqr(center) <= radius * radius));
        return list.stream().min(Comparator.comparingDouble(e -> e.position().distanceToSqr(center))).orElse(null);
    }

    private BoonEffects() {}
}
