package com.razlom.boon;

import com.razlom.run.Run;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Контекст срабатывания правила дара. */
public record BoonContext(ServerPlayer player, Run run, BoonEvent event, @Nullable LivingEntity target, Vec3 pos,
                          Loadout.Owned owned, String ruleKey) {

    /** Число из JSON с учётом редкости дара. */
    public double scaled(double base) {
        return base * owned.multiplier();
    }

    /** Целое число с учётом редкости: дробная часть превращается в шанс (1 × 1,3 = 1 и 30% на 2). */
    public int scaledInt(double base) {
        double v = scaled(base);
        int whole = (int) Math.floor(v);
        return whole + (player.getRandom().nextDouble() < v - whole ? 1 : 0);
    }
}
