package com.razlom.run;

import net.minecraft.network.chat.Component;

public enum LegendaryWeapon {
    THUNDER_ANVIL(WeaponId.RIFT_HAMMER, "thunder_anvil"),
    WATCHBLADE(WeaponId.HEAVY_SWORD, "watchblade"),
    UMBRA_NEEDLE(WeaponId.LONG_BOW, "umbra_needle"),
    VOID_SPINDLE(WeaponId.BINDING_STAFF, "void_spindle");

    public static final int MODEL_DATA = 1;
    private final WeaponId weapon;
    private final String key;

    LegendaryWeapon(WeaponId weapon, String id) {
        this.weapon = weapon;
        this.key = "razlom.loot.legend." + id;
    }

    public WeaponId weapon() { return weapon; }
    public Component title() { return Component.translatable(key); }
    public Component description() { return Component.translatable(key + ".desc"); }

    public static LegendaryWeapon forClass(RiftClass type) {
        return switch (type) {
            case HAMMER -> THUNDER_ANVIL;
            case SWORD -> WATCHBLADE;
            case ARCHER -> UMBRA_NEEDLE;
            case MAGE -> VOID_SPINDLE;
        };
    }
}
