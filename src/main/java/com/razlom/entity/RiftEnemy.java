package com.razlom.entity;

import net.minecraft.world.phys.Vec3;

/** Враг Разлома. */
public interface RiftEnemy {
    EnemyCore core();

    /** Броня и окно уязвимости для всех источников урона мода. */
    default float incomingDamageMultiplier() { return 1f; }
    default double knockbackMultiplier() { return 1; }
    default int hitStopTicks(int requested) { return requested; }

    /** Применить числа из конфига (здоровье и т.п.) — при появлении. */
    void applyConfigStats();

    /**
     * Множитель урона от направленного удара (щит/спина). 0 — удар заблокирован.
     * @param from откуда пришёл удар
     * @param pierceShield удар проходит сквозь щит (волна молота)
     */
    default float directionalMultiplier(Vec3 from, boolean pierceShield) {
        return 1f;
    }
}
