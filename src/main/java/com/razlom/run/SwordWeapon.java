package com.razlom.run;

import com.razlom.registry.ModRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Обычные взмахи меча. Особая атака со щитом общая для двух вариантов. */
public enum SwordWeapon {
    STANDARD(105, 3.3f, 5.5f, 7f, 0),
    HEAVY(142, 3.8f, 7.5f, 10f, 6);

    private static final String SELECTED = "RazlomHeavySword";
    private final float arc, reach, damage, finisherDamage;
    private final int extraTicks;

    SwordWeapon(float arc, float reach, float damage, float finisherDamage, int extraTicks) {
        this.arc = arc;
        this.reach = reach;
        this.damage = damage;
        this.finisherDamage = finisherDamage;
        this.extraTicks = extraTicks;
    }

    public float arc() { return arc; }
    public float reach() { return reach; }
    public float damage(boolean finisher) { return finisher ? finisherDamage : damage; }
    public int extraTicks() { return extraTicks; }

    public Item item() {
        return this == HEAVY ? ModRegistry.HEAVY_SWORD.get() : Items.IRON_SWORD;
    }

    public Component title() {
        return this == HEAVY ? item().getDescription() : RiftClass.SWORD.title();
    }

    public Component description() {
        return this == HEAVY ? Component.translatable("item.razlom.heavy_sword.desc") : RiftClass.SWORD.description();
    }

    static SwordWeapon selected(ServerPlayer player) {
        return player.getPersistentData().getBoolean(SELECTED) ? HEAVY : STANDARD;
    }

    void save(ServerPlayer player) {
        player.getPersistentData().putBoolean(SELECTED, this == HEAVY);
    }
}
