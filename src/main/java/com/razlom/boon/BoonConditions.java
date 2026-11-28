package com.razlom.boon;

import com.google.gson.JsonObject;
import com.razlom.entity.RiftEnemy;
import net.minecraft.util.GsonHelper;

import java.util.Map;
import java.util.function.BiPredicate;

/**
 * Условия правил дара:
 * every_nth {n} — каждое n-е срабатывание события;
 * chance {p} — с вероятностью p (0..1);
 * cooldown {seconds} — не чаще раза в N секунд;
 * target_burn_at_least {n} — у цели не меньше n Ожогов;
 * target_burning — цель горит;
 * target_charged — у цели есть Заряд;
 * target_health_below {fraction} — здоровье цели ниже доли (0..1);
 * player_health_below {fraction} — здоровье игрока ниже доли;
 * damage_kind {is: "strike,special"} — только для события outgoing: вид урона (strike, dash_strike, special, lightning, other).
 */
public final class BoonConditions {
    private static final Map<String, BiPredicate<BoonContext, JsonObject>> TYPES = Map.ofEntries(
            Map.entry("recent_guard", (ctx, j) -> ctx.run().combat().classAbilities().counterWindow()),
            Map.entry("min_range", (ctx, j) -> ctx.target() != null && ctx.player().distanceToSqr(ctx.target())
                    >= Math.pow(GsonHelper.getAsDouble(j, "blocks"), 2)),
            Map.entry("target_charged", (ctx, j) -> ctx.target() instanceof RiftEnemy e && e.core().chargeStacks() > 0),
            Map.entry("target_health_below", (ctx, j) -> ctx.target() != null && ctx.target().getHealth() < ctx.target().getMaxHealth() * GsonHelper.getAsDouble(j, "fraction")),
            Map.entry("player_health_below", (ctx, j) -> ctx.player().getHealth() < ctx.player().getMaxHealth() * GsonHelper.getAsDouble(j, "fraction")),
            Map.entry("damage_kind", (ctx, j) -> BoonEvents.currentKind != null && java.util.Arrays.asList(
                    GsonHelper.getAsString(j, "is").toLowerCase(java.util.Locale.ROOT).split("\\s*,\\s*"))
                    .contains(BoonEvents.currentKind.name().toLowerCase(java.util.Locale.ROOT))),
            Map.entry("every_nth", (ctx, j) -> {
                int n = Math.max(1, GsonHelper.getAsInt(j, "n"));
                int c = ctx.run().loadout().counters.merge(ctx.ruleKey() + "#nth", 1, Integer::sum);
                if (c >= n) {
                    ctx.run().loadout().counters.put(ctx.ruleKey() + "#nth", 0);
                    return true;
                }
                return false;
            }),
            Map.entry("chance", (ctx, j) -> ctx.player().getRandom().nextDouble() < GsonHelper.getAsDouble(j, "p")),
            Map.entry("cooldown", (ctx, j) -> {
                long now = ctx.player().level().getGameTime();
                long until = ctx.run().loadout().cooldowns.getOrDefault(ctx.ruleKey(), 0L);
                if (now < until) return false;
                ctx.run().loadout().cooldowns.put(ctx.ruleKey(), now + Math.round(GsonHelper.getAsDouble(j, "seconds") * 20));
                return true;
            }),
            Map.entry("target_burn_at_least", (ctx, j) -> ctx.target() instanceof RiftEnemy e && e.core().burnStacks() >= GsonHelper.getAsInt(j, "n")),
            Map.entry("target_not_burning", (ctx, j) -> ctx.target() instanceof RiftEnemy e && e.core().burnStacks() == 0),
            Map.entry("target_burning", (ctx, j) -> ctx.target() instanceof RiftEnemy e && e.core().burnStacks() > 0)
    );

    public static boolean test(BoonContext ctx, JsonObject cond) {
        return TYPES.get(GsonHelper.getAsString(cond, "type")).test(ctx, cond);
    }

    static void validate(JsonObject cond) {
        String type = GsonHelper.getAsString(cond, "type");
        if (!TYPES.containsKey(type)) throw new IllegalArgumentException("неизвестное условие " + type);
        switch (type) {
            case "min_range" -> JsonCheck.num(cond, "blocks", true, 1, 40);
            case "every_nth" -> JsonCheck.integer(cond, "n", true, 1, 1000);
            case "chance" -> JsonCheck.num(cond, "p", true, 0, 1);
            case "cooldown" -> JsonCheck.num(cond, "seconds", true, 0, 3600);
            case "target_burn_at_least" -> JsonCheck.integer(cond, "n", true, 0, 1000);
            case "target_health_below", "player_health_below" -> JsonCheck.num(cond, "fraction", true, 0, 1);
            case "damage_kind" -> {
                for (String k : GsonHelper.getAsString(cond, "is").toLowerCase(java.util.Locale.ROOT).split("\\s*,\\s*"))
                    if (!java.util.Set.of("strike", "dash_strike", "special", "lightning", "other").contains(k))
                        throw new IllegalArgumentException("damage_kind: нет вида " + k);
            }
            default -> {}
        }
    }

    private BoonConditions() {}
}
