package com.razlom.run;

import com.razlom.registry.ModRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** Параметры обычной атаки посоха. Особая атака зависит от ветки. */
public enum MageStaff {
    SPELLBINDER(1.35f, 2.4f, 4.5f, 6f, 0),
    BINDING(2.65f, 3.5f, 3f, 4f, 24);

    private static final String SELECTED = "RazlomBindingStaff";

    private final float radius, finisherRadius, damage, finisherDamage;
    private final int slowTicks;

    MageStaff(float radius, float finisherRadius, float damage, float finisherDamage, int slowTicks) {
        this.radius = radius;
        this.finisherRadius = finisherRadius;
        this.damage = damage;
        this.finisherDamage = finisherDamage;
        this.slowTicks = slowTicks;
    }

    public float radius(boolean finisher) { return finisher ? finisherRadius : radius; }
    public float damage(boolean finisher) { return finisher ? finisherDamage : damage; }
    public int slowTicks() { return slowTicks; }

    public Item item() {
        return this == BINDING ? ModRegistry.BINDING_STAFF.get() : ModRegistry.SPELLBINDER_STAFF.get();
    }

    public Component title() { return item().getDescription(); }
    public Component description() { return Component.translatable(item().getDescriptionId() + ".desc"); }

    static MageStaff selected(ServerPlayer player) {
        return player.getPersistentData().getBoolean(SELECTED) ? BINDING : SPELLBINDER;
    }

    void save(ServerPlayer player) {
        player.getPersistentData().putBoolean(SELECTED, this == BINDING);
    }
}
