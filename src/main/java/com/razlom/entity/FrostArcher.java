package com.razlom.entity;

import com.razlom.combat.Damage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;

/** Элита, которая держит длинный, широкий прицел и замедляет при попадании. */
public final class FrostArcher extends SoulArcher {
    public FrostArcher(EntityType<? extends Monster> type, Level level) {
        super(type, level);
    }

    @Override
    public void applyConfigStats() {
        setCustomName(Component.translatable(getType().getDescriptionId()));
        setCustomNameVisible(true);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(34);
        super.applyConfigStats();
    }

    @Override
    protected float shotWidth() {
        return 0.85f;
    }

    @Override
    protected int shotWindup() {
        return 24;
    }

    @Override
    protected void hitWithShot(ServerPlayer player) {
        if (Damage.enemyHitsPlayer(this, player, SHOT_DAMAGE)) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 45, 0), this);
        }
    }
}
