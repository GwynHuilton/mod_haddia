package com.razlom.boon;

import com.razlom.RazlomConfig;
import net.minecraft.util.RandomSource;

public enum BoonRarity {
    COMMON, RARE, EPIC;

    public double multiplier() {
        return switch (this) {
            case COMMON -> 1.0;
            case RARE -> RazlomConfig.RARE_MULT.get();
            case EPIC -> RazlomConfig.EPIC_MULT.get();
        };
    }

    public int color() {
        return switch (this) {
            case COMMON -> 0xFFFFFF;
            case RARE -> 0x55AAFF;
            case EPIC -> 0xC060FF;
        };
    }

    public static BoonRarity roll(RandomSource random) {
        int c = RazlomConfig.COMMON_WEIGHT.get(), r = RazlomConfig.RARE_WEIGHT.get(), e = RazlomConfig.EPIC_WEIGHT.get();
        int total = Math.max(1, c + r + e);
        int x = random.nextInt(total);
        if (x < c) return COMMON;
        if (x < c + r) return RARE;
        return EPIC;
    }

    public static BoonRarity byId(int id) {
        return values()[Math.max(0, Math.min(values().length - 1, id))];
    }
}
