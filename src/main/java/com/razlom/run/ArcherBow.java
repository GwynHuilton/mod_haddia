package com.razlom.run;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Параметры оружия Лучника, общие для всех его веток. */
public enum ArcherBow {
    SHORT(6, 14, 20, .38, 5.5f, 7.5f, 24),
    LONG(18, 28, 34, .18, 9.5f, 12f, 38);

    private static final String SELECTED = "RazlomLongbow";
    private final int interval, comboWindow, reach, specialReach;
    private final double aimWidth;
    private final float damage, finisherDamage;

    ArcherBow(int interval, int comboWindow, int reach, double aimWidth,
              float damage, float finisherDamage, int specialReach) {
        this.interval = interval;
        this.comboWindow = comboWindow;
        this.reach = reach;
        this.aimWidth = aimWidth;
        this.damage = damage;
        this.finisherDamage = finisherDamage;
        this.specialReach = specialReach;
    }

    public int interval() { return interval; }
    public int comboWindow() { return comboWindow; }
    public int reach() { return reach; }
    public double aimWidth() { return aimWidth; }
    public float damage(boolean finisher) { return finisher ? finisherDamage : damage; }
    public int specialReach() { return specialReach; }

    public Component title() { return Component.translatable(key()); }
    public Component description() { return Component.translatable(key() + ".desc"); }
    private String key() { return this == SHORT ? "razlom.bow.short" : "razlom.bow.long"; }

    static ArcherBow selected(ServerPlayer player) {
        return player.getPersistentData().getBoolean(SELECTED) ? LONG : SHORT;
    }

    void save(ServerPlayer player) {
        player.getPersistentData().putBoolean(SELECTED, this == LONG);
    }
}
