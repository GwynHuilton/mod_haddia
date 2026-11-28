package com.razlom.combat;

/**
 * Заряды рывка. Восстанавливаются по одному, по очереди: rechargeTicks на заряд.
 * Новый рывок не сбрасывает таймер копящегося заряда.
 */
public final class DashCharges {
    private int max;
    private int charges;
    private int progress;
    private final int rechargeTicks;

    public DashCharges(int max, int rechargeTicks) {
        this.max = max;
        this.charges = max;
        this.rechargeTicks = Math.max(1, rechargeTicks);
    }

    public void tick() {
        if (charges >= max) {
            progress = 0;
            return;
        }
        if (++progress >= rechargeTicks) {
            charges++;
            progress = 0;
        }
    }

    public boolean tryConsume() {
        if (charges <= 0) return false;
        charges--;
        return true;
    }

    public void restore(int n) {
        charges = Math.min(max, charges + Math.max(0, n));
        if (charges >= max) progress = 0;
    }

    public void setMax(int max) {
        this.max = Math.max(1, max);
        charges = Math.min(charges, this.max);
    }

    public int charges() { return charges; }
    public int max() { return max; }
    public int progress() { return progress; }
    public int rechargeTicks() { return rechargeTicks; }
}
