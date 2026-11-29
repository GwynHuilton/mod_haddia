package com.razlom.run;

import com.razlom.boon.BoonEvent;
import com.razlom.boon.BoonEvents;
import com.razlom.boon.BoonRegistry;
import com.razlom.combat.CombatState;
import com.razlom.entity.BoonOrb;
import com.razlom.entity.EnemyCore;
import com.razlom.entity.RiftEnemy;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.registry.ModRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;

/** Серверные события мода (шина Forge). */
public final class ServerEvents {

    /** Отладка: -Drazlom.debugRoom=razlom:foundry_yard — через 10 с после входа игрок сразу в этой комнате. */
    private static final String DEBUG_ROOM = System.getProperty("razlom.debugRoom");
    private static final java.util.Set<java.util.UUID> DEBUG_DONE = new java.util.HashSet<>();

    @SubscribeEvent
    public static void debugRoom(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
        if (DEBUG_ROOM == null || e.getServer().getTickCount() % 20 != 0) return;
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            if (p.tickCount < 200 || RunManager.get(p) != null || DEBUG_DONE.contains(p.getUUID())) continue;
            RoomLayout l = RoomLayout.Loader.get(DEBUG_ROOM);
            if (l == null) continue;
            DEBUG_DONE.add(p.getUUID());
            Run run = RunManager.startRunUnchecked(p, l);
            if (run != null) run.telemetry().markDebug();
            if (run != null && Boolean.getBoolean("razlom.debugWave")) {
                run.waves().startNextWave(60);
                p.getAbilities().invulnerable = true; // только отладка: снимок волны
                p.onUpdateAbilities();
            }
        }
    }

    /** /razlom room <id> — отладка: забег сразу в нужной раскладке. /razlom rooms — список. Только оператор. */
    @SubscribeEvent
    public static void onCommands(net.neoforged.neoforge.event.RegisterCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("razlom")
                .then(net.minecraft.commands.Commands.literal("stats").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    RunTelemetry.Summary telemetry = RunManager.telemetryFor(player);
                    if (telemetry == null) {
                        c.getSource().sendFailure(net.minecraft.network.chat.Component.translatable("razlom.stats.none"));
                        return 0;
                    }
                    c.getSource().sendSuccess(telemetry::text, false);
                    if (telemetry.file() != null) c.getSource().sendSuccess(() ->
                            net.minecraft.network.chat.Component.translatable("razlom.stats.file", telemetry.file().getFileName().toString()), false);
                    return 1;
                }))
                .then(net.minecraft.commands.Commands.literal("rooms").requires(src -> src.hasPermission(2)).executes(c -> {
                    String ids = String.join(", ", RoomLayout.Loader.all().stream().map(RoomLayout::id).sorted().toList());
                    c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Раскладки: " + ids), false);
                    return 1;
                }))
                .then(net.minecraft.commands.Commands.literal("room").requires(src -> src.hasPermission(2))
                        .then(net.minecraft.commands.Commands.argument("id", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                        RoomLayout.Loader.all().stream().map(RoomLayout::id), b))
                                .executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    String id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "id").toString();
                                    RoomLayout l = RoomLayout.Loader.get(id);
                                    if (l == null) {
                                        c.getSource().sendFailure(net.minecraft.network.chat.Component.literal("Нет раскладки " + id + ". Список: /razlom rooms"));
                                        return 0;
                                    }
                                    if (RunManager.get(p) != null) {
                                        c.getSource().sendFailure(net.minecraft.network.chat.Component.literal("Сначала закончи текущий забег"));
                                        return 0;
                                    }
                                    Run run = RunManager.startRunUnchecked(p, l);
                                    if (run != null) run.telemetry().markDebug();
                                    c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Забег в " + id), true);
                                    return 1;
                                })))
                // /razlom mod <ключ|none> — отладка: модификатор текущей комнаты
                .then(net.minecraft.commands.Commands.literal("mod").requires(src -> src.hasPermission(2))
                        .then(net.minecraft.commands.Commands.argument("key", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                        java.util.stream.Stream.concat(java.util.Arrays.stream(Run.Modifier.values()).map(m -> m.key),
                                                java.util.stream.Stream.of("none")), b))
                                .executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    Run run = RunManager.get(p);
                                    if (run == null) {
                                        c.getSource().sendFailure(net.minecraft.network.chat.Component.literal("Нет забега"));
                                        return 0;
                                    }
                                    String key = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "key");
                                    Run.Modifier m = java.util.Arrays.stream(Run.Modifier.values()).filter(x -> x.key.equals(key)).findFirst().orElse(null);
                                    if (m == null && !key.equals("none")) {
                                        c.getSource().sendFailure(net.minecraft.network.chat.Component.literal("Нет модификатора " + key));
                                        return 0;
                                    }
                                    run.setModifier(m);
                                    run.sendHud(p);
                                    c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Модификатор: " + key), true);
                                    return 1;
                                }))));
    }

    @SubscribeEvent
    public static void reload(AddReloadListenerEvent e) {
        e.addListener(BoonRegistry.INSTANCE);
        e.addListener(RoomLayout.Loader.INSTANCE);
        e.addListener(Guardian.INSTANCE);
    }

    @SubscribeEvent
    public static void starting(ServerStartingEvent e) {
        RunManager.reset();
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent e) {
        // страховка: если событие перезагрузки данных не дошло до мода, читаем данные напрямую
        if (BoonRegistry.all().isEmpty()) BoonRegistry.INSTANCE.loadNow(e.getServer().getResourceManager());
        if (RoomLayout.Loader.all().isEmpty()) RoomLayout.Loader.INSTANCE.loadNow(e.getServer().getResourceManager());
        HubManager.onServerStarted(e.getServer());
        RunManager.cleanupStale(e.getServer());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        RunManager.shutdown(e.getServer());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        RunManager.reset();
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        RunManager.tick(e.getServer());
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        // выход во время забега или падение сервера: вернуть предметы и поставить в хаб
        if (PlayerStash.hasStash(p) && RunManager.get(p) == null) {
            PlayerStash.leaveRun(p);
            HubManager.sendToHub(p);
        }
        if (HubManager.isRazlomWorld(p.server)) HubManager.onFirstJoin(p);
        HubManager.protectPlayer(p);
        Net.toPlayer(p, new Messages.RunState(false, CombatState.tuning()));
        HubManager.queueArrivalIntro(p);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            Run run = RunManager.get(p);
            if (run != null) RunManager.endRun(run, RunManager.EndReason.LOGOUT);
        }
    }

    @SubscribeEvent
    public static void playerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        HubManager.protectPlayer(p);
        Run run = RunManager.get(p);
        if (run == null || run.combatClass() != RiftClass.HAMMER) return;
        Inventory inv = p.getInventory();
        var equippedHammer = run.hammerWeapon().item();
        if (!inv.getItem(0).is(equippedHammer)) {
            for (int i = 1; i < inv.getContainerSize(); i++) {
                if (inv.getItem(i).is(equippedHammer)) {
                    ItemStack h = inv.removeItemNoUpdate(i);
                    ItemStack other = inv.getItem(0);
                    inv.setItem(0, h);
                    inv.setItem(i, other);
                    break;
                }
            }
        }
    }

    /** Смерть в забеге: инвентарь не выпадает, игрок оказывается в хабе. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void death(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            Run run = RunManager.get(p);
            if (run != null) {
                e.setCanceled(true);
                run.telemetry().death(e.getSource());
                p.setHealth(1f);
                RunManager.endRun(run, RunManager.EndReason.DEATH);
            } else if (HubManager.isRazlomWorld(p.server)) {
                e.setCanceled(true);
                p.setHealth(p.getMaxHealth());
                HubManager.sendToHub(p);
            }
        }
    }

    /** Срабатывает один раз при реальной смерти, включая убийства урнами и статусами. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void enemyDeath(LivingDeathEvent e) {
        if (e.getEntity() instanceof net.minecraft.world.entity.Mob mob && mob instanceof com.razlom.entity.RiftEnemy enemy
                && !e.getSource().is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)) {
            Run run = RunManager.byId(enemy.core().runId);
            if (run != null) {
                if (mob instanceof com.razlom.entity.SlagDroplet droplet && !e.getSource().is(ModRegistry.DMG_THROW)) {
                    droplet.split();
                }
                run.eliteEffects().death(mob, enemy);
                com.razlom.entity.HealingOrb.tryDrop(run, mob);
            }
        }
    }

    @SubscribeEvent
    public static void preserveClass(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer original && event.getEntity() instanceof ServerPlayer player) {
            RiftClass.copySelection(original, player);
        }
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && HubManager.isRazlomWorld(p.server) && RunManager.get(p) == null) {
            if (PlayerStash.hasStash(p)) PlayerStash.leaveRun(p);
            HubManager.sendToHub(p);
        }
    }

    /** В забеге здоровье не восстанавливается само — только через Run.heal. */
    @SubscribeEvent
    public static void heal(LivingHealEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !Run.healing && RunManager.get(p) != null) e.setCanceled(true);
    }

    /** Неуязвимость рывка. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attacked(LivingIncomingDamageEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            Run run = RunManager.get(p);
            if (run != null && run.combat().isInvulnerable(p)) e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void guard(LivingDamageEvent.Pre event) {
        if (event.getEntity() instanceof ServerPlayer player && RunManager.get(player) != null) {
            var abilities = RunManager.get(player).combat().classAbilities();
            var source = event.getSource();
            var attacker = source.getEntity() instanceof net.minecraft.world.entity.LivingEntity living ? living : null;
            event.setNewDamage(abilities.guarded(player, source.getSourcePosition(), attacker, event.getNewDamage()));
        }
    }

    @SubscribeEvent
    public static void hurt(LivingDamageEvent.Post e) {
        if (e.getNewDamage() > 0 && e.getEntity() instanceof com.razlom.entity.UrnBearer bearer) bearer.interruptThrow();
        if (e.getEntity() instanceof ServerPlayer p && RunManager.get(p) != null && e.getNewDamage() > 0) {
            Run run = RunManager.get(p);
            run.telemetry().incoming(e.getSource(), e.getNewDamage(), p);
            if (run.pressCrypt() != null) run.pressCrypt().onDamage(p);
            Entity src = e.getSource().getEntity();
            BoonEvents.fire(p, BoonEvent.HURT, src instanceof net.minecraft.world.entity.LivingEntity le ? le : null, p.position());
        }
    }

    /** Ванильная атака в забеге отключена: удары идут через команды мода. */
    @SubscribeEvent
    public static void vanillaAttack(AttackEntityEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && RunManager.get(p) != null) e.setCanceled(true);
    }

    /** F (смена рук) в забеге не перекладывает молот в левую руку. */
    @SubscribeEvent
    public static void swapHands(net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent.Hands e) {
        if (e.getEntity() instanceof ServerPlayer p && RunManager.get(p) != null) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void toss(ItemTossEvent e) {
        if (e.getPlayer() instanceof ServerPlayer p && RunManager.get(p) != null) {
            e.setCanceled(true);
            p.getInventory().add(e.getEntity().getItem());
        }
    }

    @SubscribeEvent
    public static void drops(LivingDropsEvent e) {
        if (e.getEntity() instanceof RiftEnemy) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void xp(LivingExperienceDropEvent e) {
        if (e.getEntity() instanceof RiftEnemy) e.setCanceled(true);
    }

    /** Сущности завершённых забегов не возвращаются в мир (например, после падения сервера). */
    @SubscribeEvent
    public static void join(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide) return;
        long runId = 0;
        if (e.getEntity() instanceof RiftEnemy enemy) runId = enemy.core().runId;
        else if (e.getEntity() instanceof BoonOrb orb) runId = orb.runId;
        else if (e.getEntity() instanceof net.minecraft.world.entity.Mob mob) runId = mob.getPersistentData().getLong("RazlomRun");
        if (runId != 0 && !RunManager.isActive(runId)) e.setCanceled(true);
    }

    private ServerEvents() {}
}
