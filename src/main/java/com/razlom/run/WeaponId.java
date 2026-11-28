package com.razlom.run;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;

/** Идентификаторы оружия в определениях даров. */
public enum WeaponId {
    RIFT_HAMMER(RiftClass.HAMMER, "item.razlom.hammer"),
    LIGHT_HAMMER(RiftClass.HAMMER, "item.razlom.light_hammer"),
    SWORD_AND_SHIELD(RiftClass.SWORD, "razlom.class.sword"),
    HEAVY_SWORD(RiftClass.SWORD, "item.razlom.heavy_sword"),
    SHORT_BOW(RiftClass.ARCHER, "razlom.bow.short"),
    LONG_BOW(RiftClass.ARCHER, "razlom.bow.long"),
    SPELLBINDER_STAFF(RiftClass.MAGE, "item.razlom.spellbinder_staff"),
    BINDING_STAFF(RiftClass.MAGE, "item.razlom.binding_staff");

    private final RiftClass type;
    private final String titleKey;

    WeaponId(RiftClass type, String titleKey) {
        this.type = type;
        this.titleKey = titleKey;
    }

    public static List<WeaponId> forClass(RiftClass type) {
        return switch (type) {
            case HAMMER -> List.of(RIFT_HAMMER, LIGHT_HAMMER);
            case SWORD -> List.of(SWORD_AND_SHIELD, HEAVY_SWORD);
            case ARCHER -> List.of(SHORT_BOW, LONG_BOW);
            case MAGE -> List.of(SPELLBINDER_STAFF, BINDING_STAFF);
        };
    }

    public HammerWeapon hammer() { return this == LIGHT_HAMMER ? HammerWeapon.LIGHT : HammerWeapon.STANDARD; }
    public SwordWeapon sword() { return this == HEAVY_SWORD ? SwordWeapon.HEAVY : SwordWeapon.STANDARD; }
    public ArcherBow bow() { return this == LONG_BOW ? ArcherBow.LONG : ArcherBow.SHORT; }
    public MageStaff staff() { return this == BINDING_STAFF ? MageStaff.BINDING : MageStaff.SPELLBINDER; }

    public Item item() {
        return switch (type) {
            case HAMMER -> hammer().item();
            case SWORD -> sword().item();
            case ARCHER -> this == LONG_BOW ? com.razlom.registry.ModRegistry.LONG_BOW.get() : Items.BOW;
            case MAGE -> staff().item();
        };
    }

    public RiftClass type() { return type; }
    public String titleKey() { return titleKey; }
}
