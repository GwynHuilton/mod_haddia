package com.razlom.entity;

import com.razlom.combat.Damage;
import com.razlom.combat.AttackShape;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.registry.ModRegistry;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Притягивает игрока вдоль простреливаемой полосы. Укрытие разрывает цепь. */
public final class ChainHunter extends SoulArcher {
    private AttackShape.Circle chainBreak;
    private int breakIn;

    private boolean elite() { return getType() == ModRegistry.ELITE_CHAIN_HUNTER.get(); }

    @Override public int getTeamColor() { return elite() && getCustomName() == null ? 0xEC8F43 : super.getTeamColor(); }
    public ChainHunter(EntityType<? extends Monster> type, Level level) {
        super(type, level);
    }

    @Override
    public void applyConfigStats() {
        super.applyConfigStats();
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        if (elite()) {
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(45);
            setHealth(getMaxHealth());
            setGlowingTag(true);
        }
    }

    @Override
    protected int shotWindup() {
        return 23;
    }

    @Override
    protected void hitWithShot(ServerPlayer player) {
        if (!Damage.enemyHitsPlayer(this, player, 5)) return;
        var pull = position().subtract(player.position()).multiply(1, 0, 1).normalize().scale(0.85);
        player.setDeltaMovement(player.getDeltaMovement().add(pull));
        player.hurtMarked = true;
        level().playSound(null, player.blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.HOSTILE, 1f, 0.65f);
        if (elite()) {
            chainBreak = new AttackShape.Circle(getX(), getY(), getZ(), 2.8f);
            breakIn = 20;
            Net.toTracking(this, new Messages.Telegraph(getId(), Messages.STYLE_SPARKS, breakIn, chainBreak));
        }
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide || !isAlive() || chainBreak == null || --breakIn > 0) return;
        var blast = chainBreak;
        chainBreak = null;
        core().resolve(blast, 5f);
        Net.toTracking(this, Messages.Fx.at(Messages.FX_SLAM, blast.x(), blast.y(), blast.z(), blast.radius()));
        level().playSound(null, blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1f, 0.7f);
    }
}
