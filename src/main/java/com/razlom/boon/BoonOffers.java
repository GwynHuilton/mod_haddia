package com.razlom.boon;

import com.razlom.RazlomConfig;
import com.razlom.run.RiftClass;
import com.razlom.run.WeaponId;
import java.util.Set;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Выбор 1 из 3.
 * Правила: уже взятые дары могут предлагаться как улучшения до MAX_LEVEL; пока у игрока нет ни одного дара школы, её дары предлагаются только слотовые;
 * дуэт — только если у игрока по 2+ дара каждой школы.
 */
public final class BoonOffers {
    public record Option(BoonDef def, BoonRarity rarity, @Nullable Loadout.Owned replaces) {}

    public static List<Option> roll(Loadout loadout, @Nullable BoonDef.School onlySchool, RandomSource random) {
        return roll(loadout, onlySchool, random, java.util.Set.of());
    }

    public static List<Option> roll(Loadout loadout, @Nullable BoonDef.School onlySchool, RandomSource random, java.util.Set<String> exclude) {
        return rollFiltered(loadout, onlySchool == null ? null : java.util.Set.of(onlySchool), random, exclude);
    }

    public static List<Option> rollFiltered(Loadout loadout, @Nullable java.util.Set<BoonDef.School> schools,
                                            RandomSource random, java.util.Set<String> exclude) {
        return rollForClass(loadout, schools, null, random, exclude);
    }

    public static List<Option> rollForClass(Loadout loadout, @Nullable Set<BoonDef.School> schools, @Nullable RiftClass type,
                                            RandomSource random, Set<String> exclude) {
        return rollForWeapon(loadout, schools, type, null, random, exclude);
    }

    public static List<Option> rollForWeapon(Loadout loadout, @Nullable Set<BoonDef.School> schools,
                                             @Nullable RiftClass type, @Nullable WeaponId weapon,
                                             RandomSource random, Set<String> exclude) {
        List<BoonDef> pool = new ArrayList<>();
        boolean duoAllowed = loadout.countSchool(BoonDef.School.FLAME) >= 2 && loadout.countSchool(BoonDef.School.STORM) >= 2;
        for (BoonDef def : BoonRegistry.all()) {
            if (!def.availableFor(type, weapon) || loadout.has(def.id()) || schools != null && !schools.contains(def.school())) continue;
            if (def.school() == BoonDef.School.DUO) {
                if (!duoAllowed) continue;
            } else {
                if (loadout.countSchool(def.school()) == 0 && !def.slot().isSlot()) continue;
            }
            pool.add(def);
        }
        List<Option> out = new ArrayList<>();
        int n = RazlomConfig.BOON_CHOICES.get();
        List<BoonDef> fresh = pool.stream().filter(d -> !exclude.contains(d.id())).toList();
        if (fresh.size() >= Math.min(n, pool.size())) pool = new ArrayList<>(fresh);
        var featured = pool.stream().filter(def -> def.weapon() != null && !exclude.contains(def.id())).toList();
        if (featured.isEmpty()) {
            featured = pool.stream().filter(def -> !def.classes().isEmpty() && !exclude.contains(def.id())).toList();
        }
        if (!featured.isEmpty() && n > 0) {
            BoonDef card = featured.get(random.nextInt(featured.size()));
            pool.remove(card);
            out.add(option(loadout, random, card));
        }
        while (!pool.isEmpty() && out.size() < n) {
            BoonDef def = pool.remove(random.nextInt(pool.size()));
            out.add(option(loadout, random, def));
        }
        // Не более одного усиления в предложении; при исчерпании новых даров остаётся путь прокачки.
        List<Loadout.Owned> upgrades = loadout.all().stream()
                .filter(o -> o.def().availableFor(type, weapon))
                .filter(o -> o.level() < Loadout.MAX_LEVEL && (schools == null || schools.contains(o.def().school())))
                .filter(o -> !exclude.contains(o.def().id())).toList();
        if (!upgrades.isEmpty() && RazlomConfig.BOON_DUPLICATE_CHANCE.get() > 0 && (out.isEmpty() || random.nextDouble() < RazlomConfig.BOON_DUPLICATE_CHANCE.get())) {
            Loadout.Owned old = upgrades.get(random.nextInt(upgrades.size()));
            BoonRarity rolled = BoonRarity.roll(random);
            BoonRarity rarity = rolled.ordinal() > old.rarity().ordinal() ? rolled : old.rarity();
            Option upgrade = new Option(old.def(), rarity, old);
            if (out.size() < n) out.add(upgrade);
            else if (featured.isEmpty()) out.set(random.nextInt(out.size()), upgrade);
            else if (out.size() > 1) out.set(1 + random.nextInt(out.size() - 1), upgrade);
        }
        return out;
    }

    private static Option option(Loadout loadout, RandomSource random, BoonDef def) {
        var old = def.slot().isSlot() ? loadout.inSlot(def.slot()) : null;
        return new Option(def, BoonRarity.roll(random), old);
    }

    private BoonOffers() {}
}
