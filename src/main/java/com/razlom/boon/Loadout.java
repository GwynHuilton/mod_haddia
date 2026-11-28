package com.razlom.boon;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Дары игрока в текущем забеге: по одному в слотах Удар/Особая/Рывок/Каст и любое число пассивных. */
public final class Loadout {
    public static final int MAX_LEVEL = 5;
    public static final double POWER_PER_LEVEL = 0.20;
    public record Owned(BoonDef def, BoonRarity rarity, int level) {
        public double multiplier() { return power(rarity, level); }
    }
    public static double power(BoonRarity rarity, int level) {
        return rarity.multiplier() * (1 + POWER_PER_LEVEL * (Math.max(1, Math.min(MAX_LEVEL, level)) - 1));
    }

    private final Map<BoonDef.Slot, Owned> slots = new EnumMap<>(BoonDef.Slot.class);
    private final List<Owned> passives = new ArrayList<>();
    /** Счётчики и кулдауны условий: ключ "id#rule". */
    final Map<String, Integer> counters = new HashMap<>();
    final Map<String, Long> cooldowns = new HashMap<>();

    /** Добавить дар. Возвращает вытесненный дар из того же слота или null. */
    @Nullable
    public Owned add(BoonDef def, BoonRarity rarity) {
        Owned same = get(def.id());
        if (same != null) {
            BoonRarity kept = rarity.ordinal() > same.rarity().ordinal() ? rarity : same.rarity();
            Owned upgraded = new Owned(def, kept, Math.min(MAX_LEVEL, same.level() + 1));
            if (def.slot().isSlot()) slots.put(def.slot(), upgraded);
            else passives.set(passives.indexOf(same), upgraded);
            return same;
        }
        Owned owned = new Owned(def, rarity, 1);
        if (def.slot().isSlot()) {
            Owned old = slots.put(def.slot(), owned);
            if (old != null) counters.keySet().removeIf(k -> k.startsWith(old.def().id() + "#"));
            return old;
        }
        passives.add(owned);
        return null;
    }

    @Nullable
    public Owned inSlot(BoonDef.Slot slot) {
        return slots.get(slot);
    }

    public boolean has(String id) {
        return get(id) != null;
    }

    @Nullable public Owned get(String id) {
        return all().stream().filter(o -> o.def().id().equals(id)).findFirst().orElse(null);
    }

    public int countSchool(BoonDef.School school) {
        return (int) all().stream().filter(o -> o.def().school() == school).count();
    }

    public List<Owned> all() {
        List<Owned> list = new ArrayList<>();
        for (BoonDef.Slot s : BoonDef.Slot.values()) {
            Owned o = slots.get(s);
            if (o != null) list.add(o);
        }
        list.addAll(passives);
        return list;
    }

    public void clear() {
        slots.clear();
        passives.clear();
        counters.clear();
        cooldowns.clear();
    }
}
