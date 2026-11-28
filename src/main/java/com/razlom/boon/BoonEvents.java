package com.razlom.boon;

import net.minecraft.util.GsonHelper;

import com.google.gson.JsonObject;
import com.razlom.Razlom;
import com.razlom.combat.Damage;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Диспетчер событий даров. */
public final class BoonEvents {
    /** Защита от бесконечных цепочек (эффект вызывает событие, которое вызывает эффект…). */
    private static int depth;

    public static void fire(ServerPlayer player, BoonEvent event, @Nullable LivingEntity target, Vec3 pos) {
        Run run = RunManager.get(player);
        if (run == null || depth > 4) return;
        depth++;
        try {
            for (Loadout.Owned owned : run.loadout().all()) {
                if (owned.def().weapon() != null && owned.def().weapon() != run.weaponId()) continue;
                var rules = owned.def().rules();
                for (int i = 0; i < rules.size(); i++) {
                    BoonDef.Rule rule = rules.get(i);
                    if (rule.event() != event) continue;
                    BoonContext ctx = new BoonContext(player, run, event, target, pos, owned, owned.def().id() + "#" + i);
                    boolean ok = true;
                    try {
                        for (JsonObject c : rule.conditions()) {
                            if (!BoonConditions.test(ctx, c)) { ok = false; break; }
                        }
                    } catch (Exception ex) {
                        Razlom.LOG.error("Razlom: boon condition failed: {}", owned.def().id(), ex);
                        ok = false;
                    }
                    if (!ok) continue;
                    for (JsonObject e : rule.effects()) {
                        try {
                            BoonEffects.apply(ctx, e);
                        } catch (Exception ex) {
                            Razlom.LOG.error("Razlom: boon effect failed: {}", owned.def().id(), ex);
                        }
                    }
                }
            }
        } finally {
            depth--;
        }
    }

    /** Вид урона, который сейчас считается (для условия damage_kind в событии outgoing). */
    @Nullable public static Damage.Kind currentKind;

    /**
     * Исходящий урон: правила с событием outgoing, у которых прошли условия, умножают урон
     * эффектом damage_mult {mult}. Прибавка сверх 1 растёт с редкостью: 1 + (mult − 1) × редкость.
     */
    public static float modifyOutgoing(ServerPlayer player, LivingEntity target, float amount, Damage.Kind kind) {
        Run run = RunManager.get(player);
        if (run == null) return amount;
        Damage.Kind prev = currentKind;
        currentKind = kind;
        try {
            for (Loadout.Owned owned : run.loadout().all()) {
                if (owned.def().weapon() != null && owned.def().weapon() != run.weaponId()) continue;
                var rules = owned.def().rules();
                for (int i = 0; i < rules.size(); i++) {
                    BoonDef.Rule rule = rules.get(i);
                    if (rule.event() != BoonEvent.OUTGOING) continue;
                    BoonContext ctx = new BoonContext(player, run, BoonEvent.OUTGOING, target, target.position(), owned, owned.def().id() + "#" + i);
                    boolean ok = true;
                    for (JsonObject c : rule.conditions()) if (!BoonConditions.test(ctx, c)) { ok = false; break; }
                    if (!ok) continue;
                    for (JsonObject e : rule.effects()) {
                        if ("damage_mult".equals(GsonHelper.getAsString(e, "type")))
                            amount *= (float) (1 + ctx.scaled(GsonHelper.getAsDouble(e, "mult") - 1));
                    }
                }
            }
        } finally {
            currentKind = prev;
        }
        return amount;
    }

    /** Хук: на врага наложен Ожог (Пожар — с вехи 0.2). */
    public static void onBurnApplied(ServerPlayer owner, LivingEntity target, int stacks) {}

    /** Хук: молния ударила врага (Цепь, Грозовая плавка — с вехи 0.2). */
    public static void onLightning(ServerPlayer owner, LivingEntity target) {}

    private BoonEvents() {}
}
