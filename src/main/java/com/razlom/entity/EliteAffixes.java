package com.razlom.entity;

import com.razlom.registry.ModRegistry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;

public final class EliteAffixes {
    public enum Affix {
        SCORCHING, CAST, MIRROR, RINGING, ERASING, POSTHUMOUS, FAST;

        public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
        public int bit() { return 1 << ordinal(); }
    }

    private EliteAffixes() {}

    public static int roll(RandomSource random, int count) {
        var pool = new ArrayList<>(List.of(Affix.values()));
        Collections.shuffle(pool, new Random(random.nextLong()));
        int mask = 0;
        for (int i = 0; i < count; i++) mask |= pool.get(i).bit();
        return mask;
    }

    public static List<Affix> fromMask(int mask) {
        return java.util.Arrays.stream(Affix.values()).filter(affix -> (mask & affix.bit()) != 0).toList();
    }

    public static void equip(Mob mob, EnemyCore core, int mask) {
        if (mask == 0) return;
        core.setEliteAffixes(mask);
        var health = mob.getAttribute(Attributes.MAX_HEALTH);
        double normalHealth = health.getBaseValue();
        if (mob.getType() == ModRegistry.ELITE_FOUNDER.get()) normalHealth /= 2.5;
        if (mob.getType() == ModRegistry.ELITE_CHAIN_HUNTER.get()) normalHealth = SoulArcher.BASE_HEALTH;
        health.setBaseValue(normalHealth * 2.5 * (core.hasAffix(Affix.FAST) ? 0.8 : 1));
        mob.setHealth(mob.getMaxHealth());
        if (core.hasAffix(Affix.FAST)) {
            var speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
            speed.setBaseValue(speed.getBaseValue() * 1.4);
        }
        MutableComponent name = Component.translatable(mob.getType().getDescriptionId().replace("elite_", ""));
        for (var affix : fromMask(mask)) name.append(" · ").append(Component.translatable("razlom.affix." + affix.key()));
        mob.setCustomName(name.withStyle(ChatFormatting.AQUA));
        mob.setCustomNameVisible(true);
        mob.setGlowingTag(true);
    }
}
