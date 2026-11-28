package com.razlom.run;

import com.razlom.registry.ModRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** Масштабирует обычные удары относительно настроек Молота Разлома. */
public enum HammerWeapon {
    STANDARD(1),
    LIGHT(.75f);

    private static final String SELECTED = "RazlomLightHammer";
    private final float strikeScale;

    HammerWeapon(float strikeScale) {
        this.strikeScale = strikeScale;
    }

    public float strikeScale() { return strikeScale; }

    public Item item() {
        return this == LIGHT ? ModRegistry.LIGHT_HAMMER.get() : ModRegistry.HAMMER.get();
    }

    public Component title() {
        return this == LIGHT ? item().getDescription() : RiftClass.HAMMER.title();
    }

    public Component description() {
        return this == LIGHT ? Component.translatable("item.razlom.light_hammer.desc") : RiftClass.HAMMER.description();
    }

    static HammerWeapon selected(ServerPlayer player) {
        return player.getPersistentData().getBoolean(SELECTED) ? LIGHT : STANDARD;
    }

    void save(ServerPlayer player) {
        player.getPersistentData().putBoolean(SELECTED, this == LIGHT);
    }
}
