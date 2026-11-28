package com.razlom.run;

import com.razlom.Razlom;
import com.razlom.RazlomConfig;
import com.razlom.registry.ModRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/**
 * Временное состояние игрока на время забега. Обычные предметы убираются в тайник (persistent data игрока —
 * переживает выход и падение сервера) и возвращаются в хабе.
 */
public final class PlayerStash {
    public static final String KEY = "razlom_stash";
    public static final ResourceLocation HEALTH_ID = ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "run_health");
    public static final ResourceLocation SPEED_ID = ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "run_speed");
    public static final ResourceLocation ATTACK_SPEED_ID = ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "run_attack_speed");

    public static boolean hasStash(ServerPlayer p) {
        return p.getPersistentData().contains(KEY);
    }

    /** Убрать предметы, выдать оружие забега, выставить здоровье/скорость/режим. */
    public static void enterRun(ServerPlayer p) {
        if (!hasStash(p)) {
            CompoundTag stash = new CompoundTag();
            stash.put("Inv", p.getInventory().save(new ListTag()));
            stash.putInt("Mode", p.gameMode.getGameModeForPlayer().getId());
            stash.putInt("Xp", p.totalExperience);
            p.getPersistentData().put(KEY, stash);
        }
        p.getInventory().clearContent();
        p.getInventory().selected = 0;
        p.getInventory().setItem(0, new ItemStack(ModRegistry.HAMMER.get()));
        p.closeContainer();
        if (p.gameMode.getGameModeForPlayer() != GameType.ADVENTURE) p.setGameMode(GameType.ADVENTURE);
        p.removeAllEffects();
        p.clearFire();
        p.setRemainingFireTicks(0);

        double extra = RazlomConfig.RUN_MAX_HEALTH.get() - 20.0;
        modifier(p.getAttribute(Attributes.MAX_HEALTH), new AttributeModifier(HEALTH_ID, extra, AttributeModifier.Operation.ADD_VALUE));
        modifier(p.getAttribute(Attributes.MOVEMENT_SPEED), new AttributeModifier(SPEED_ID, RazlomConfig.RUN_SPEED_BONUS.get(),
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        // ванильный кулдаун атаки не используется: индикатор всегда полный
        modifier(p.getAttribute(Attributes.ATTACK_SPEED), new AttributeModifier(ATTACK_SPEED_ID, 100.0, AttributeModifier.Operation.ADD_VALUE));
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(0f);
        p.setSprinting(false);
    }

    /** Вернуть всё как было. Безопасно вызывать повторно. */
    public static void leaveRun(ServerPlayer p) {
        AttributeInstance h = p.getAttribute(Attributes.MAX_HEALTH);
        if (h != null) h.removeModifier(HEALTH_ID);
        AttributeInstance s = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (s != null) s.removeModifier(SPEED_ID);
        AttributeInstance a = p.getAttribute(Attributes.ATTACK_SPEED);
        if (a != null) a.removeModifier(ATTACK_SPEED_ID);

        p.closeContainer();
        // инвентарь и режим меняем только если есть тайник: повторный вызов ничего не стирает
        if (hasStash(p)) {
            CompoundTag stash = p.getPersistentData().getCompound(KEY);
            p.getInventory().clearContent();
            p.getInventory().load(stash.getList("Inv", Tag.TAG_COMPOUND));
            GameType mode = GameType.byId(stash.getInt("Mode"));
            if (p.gameMode.getGameModeForPlayer() != mode) p.setGameMode(mode);
            p.getPersistentData().remove(KEY);
        }
        p.removeAllEffects();
        p.clearFire();
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5f);
        p.inventoryMenu.broadcastChanges();
    }

    private static void modifier(AttributeInstance inst, AttributeModifier mod) {
        if (inst != null) inst.addOrUpdateTransientModifier(mod);
    }

    private PlayerStash() {}
}
