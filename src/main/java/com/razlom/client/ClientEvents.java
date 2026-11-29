package com.razlom.client;

import com.razlom.client.fx.FxRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;

/** Клиентские события шины Forge. */
public final class ClientEvents {

    /** ЛКМ/ПКМ в забеге: ванильное действие отменяется, на сервер уходит команда. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void interaction(InputEvent.InteractionKeyMappingTriggered e) {
        if (!ClientState.inRun) return;
        if (e.isAttack()) {
            e.setCanceled(true);
            e.setSwingHand(false);
            ClientCombat.tryAttack(false);
        } else if (e.isUseItem()) {
            e.setCanceled(true);
            e.setSwingHand(false);
            ClientCombat.trySpecial();
        }
    }

    @SubscribeEvent
    public static void clientTick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        if (mc.isPaused()) return;
        ClientState.clientTicks++;
        ClientState.GUARDS.values().removeIf(guard -> guard.end() <= ClientState.clientTicks);
        if (!ClientState.inRun) {
            while (ClientProxy.DASH.consumeClick()) { /* вне забега рывка нет */ }
            while (ClientProxy.BOONS.consumeClick()) { /* */ }
            FxRenderer.tick();
            return;
        }
        // спринт на Ctrl в забеге отключён (скорость бега дана атрибутом)
        if (mc.options.keySprint.isDown()) {
            mc.options.keySprint.setDown(mc.options.toggleSprint().get());
        }
        p.setSprinting(false);
        p.getInventory().selected = 0;
        // F в забеге не меняет руки (в 0.2 на F будет каст)
        while (mc.options.keySwapOffhand.consumeClick()) { /* */ }

        if (mc.screen == null) {
            if (ClientProxy.BOONS.consumeClick()) {
                mc.setScreen(new com.razlom.client.screen.BoonsScreen(null, net.minecraft.client.gui.screens.Screen.hasShiftDown() ? 1 : 0));
                return;
            }
            while (ClientProxy.DASH.consumeClick()) ClientCombat.tryDash();
            if (mc.options.keyAttack.isDown()) ClientCombat.tryAttack(true);
        } else {
            while (ClientProxy.DASH.consumeClick()) { /* */ }
            while (ClientProxy.BOONS.consumeClick()) { /* */ }
        }
        ClientCombat.tick();
        ClientCombat.applyDashMotion(p);
        if (ClientCombat.dashing()) FxRenderer.dashTrail(p);
        // локальная перезарядка рывка между пакетами сервера
        if (ClientState.dashCharges < ClientState.hud.dashCharges() && ClientState.dashTicksLeft == 0
                && ClientState.clientTicks - ClientState.dashStartTick > 6) {
            ClientState.dashCharges = ClientState.hud.dashCharges();
        }
        ClientState.shake = Math.max(0, ClientState.shake * 0.8f - 0.02f);
        FxRenderer.tick();
    }

    @SubscribeEvent
    public static void clientTickEnd(ClientTickEvent.Post e) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null && ClientState.inRun && p.isSprinting()) p.setSprinting(false);
    }

    private static int cryptPreviewTick;

    @SubscribeEvent
    public static void captureCryptPreview(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        if (!ClientState.inRun || server == null || mc.player == null || mc.screen != null) return;
        mc.options.hideGui = true;
        int tick = ++cryptPreviewTick;
        if (tick == 45) takePreview("crypt-entry.png", mc, false);
        if (tick == 55 || tick == 115) {
            var uuid = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                var run = player == null ? null : com.razlom.run.RunManager.get(player);
                if (run == null) return;
                int x = tick == 55 ? 4 : 6;
                int z = tick == 55 ? 2 : -5;
                var pos = com.razlom.run.ArenaBuilder.standPos(run.center(), x, z);
                player.teleportTo(run.level(), pos.x, pos.y, pos.z, tick == 55 ? -145 : -90, tick == 55 ? 0 : -5);
            });
        }
        if (tick == 100) takePreview("crypt-aisle.png", mc, false);
        if (tick == 155) takePreview("crypt-masks.png", mc, false);
        if (tick == 168 || tick == 245) {
            var uuid = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                var run = player == null ? null : com.razlom.run.RunManager.get(player);
                if (run == null) return;
                if (tick == 168) {
                    player.getAbilities().invulnerable = true;
                    var pos = com.razlom.run.ArenaBuilder.standPos(run.center(), -1, 11);
                    player.teleportTo(run.level(), pos.x, pos.y, pos.z, -166, 12);
                    run.waves().startNextWave(0);
                } else {
                    var from = com.razlom.run.ArenaBuilder.standPos(run.center(), -1, 9);
                    var to = com.razlom.run.ArenaBuilder.standPos(run.center(), 1, 9);
                    run.hazards().onDash(player, from, to);
                }
            });
        }
        if (tick == 253) takePreview("crypt-warning.png", mc, true);
    }

    private static void takePreview(String file, Minecraft mc, boolean finish) {
        net.minecraft.client.Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), message -> {
            if (finish) mc.execute(mc::stop);
        });
    }

    /** FOV: в забеге не зависит от бонуса скорости; при рывке — короткий «рывок» поля зрения. */
    @SubscribeEvent
    public static void fov(ComputeFovModifierEvent e) {
        if (!ClientState.inRun) return;
        float kick = 0f;
        long since = ClientState.clientTicks - ClientState.dashStartTick;
        int len = ClientState.tuning.dashTicks() + 4;
        if (since >= 0 && since < len) {
            float t = (float) since / len;
            kick = (float) (RazlomClientConfig.DASH_FOV.get() * Mth.sin(t * Mth.PI));
        }
        e.setNewFovModifier(1.0f + kick);
    }

    /** Наклон камеры при рывке и тряска на тяжёлых ударах. */
    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (!ClientState.inRun) return;
        float partial = (float) e.getPartialTick();
        long since = ClientState.clientTicks - ClientState.dashStartTick;
        int len = ClientState.tuning.dashTicks() + 4;
        if (since >= 0 && since < len) {
            float t = (since + partial) / len;
            e.setRoll(e.getRoll() - ClientState.dashSide * RazlomClientConfig.DASH_TILT.get().floatValue() * Mth.sin(t * Mth.PI));
        }
        float s = ClientState.shake * RazlomClientConfig.SHAKE.get().floatValue();
        if (s > 0.01f) {
            float time = (ClientState.clientTicks + partial) * 2.3f;
            e.setYaw(e.getYaw() + Mth.sin(time * 3.1f) * s * 0.9f);
            e.setPitch(e.getPitch() + Mth.cos(time * 2.7f) * s * 0.7f);
        }
    }

    /** Мир «Разлом»: туман цвета смога, видимость до ~140 блоков — город растворяется вдали. */
    private static boolean inRiftBiome() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.player != null
                && mc.level.getBiome(mc.player.blockPosition()).is(com.razlom.run.HubManager.RIFT_BIOME);
    }

    /** Задымление: 0..1, плавно нарастает и спадает (~1,5 с), чтобы туман не щёлкал при входе в комнату. */
    private static float smoke;
    private static long smokeTick = -1;

    private static float smoke() {
        long now = ClientState.clientTicks;
        if (now != smokeTick) {
            boolean on = ClientState.inRun && "smoke".equals(ClientState.hud.modifier());
            smoke = Math.max(0f, Math.min(1f, smoke + (on ? 1f : -1f) / 30f * (smokeTick < 0 ? 1 : Math.max(1, now - smokeTick))));
            smokeTick = now;
        }
        return smoke;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    @SubscribeEvent
    public static void fogDistance(ViewportEvent.RenderFog e) {
        if (!inRiftBiome()) return;
        float s = smoke();
        if (e.getMode() == net.minecraft.client.renderer.FogRenderer.FogMode.FOG_SKY) {
            e.setNearPlaneDistance(0f);
            e.setFarPlaneDistance(lerp(24f, 6f, s)); // небо тонет в смоге
        } else {
            // Задымление: туман начинается с 2 блоков и к 8 закрывает всё — видно только ближнее
            e.setNearPlaneDistance(lerp(ClientState.inRun ? 14f : 10f, 2f, s));
            e.setFarPlaneDistance(lerp(ClientState.inRun ? 100f : 120f, 8f, s));
        }
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void fogColor(ViewportEvent.ComputeFogColor e) {
        if (!inRiftBiome()) return;
        // в дыму — тёплая серая гарь вместо бирюзовой мглы
        float s = smoke();
        e.setRed(lerp(0x3B / 255f * 0.82f, 0x4A / 255f, s));
        e.setGreen(lerp(0x48 / 255f * 0.82f, 0x42 / 255f, s));
        e.setBlue(lerp(0x48 / 255f * 0.82f, 0x3C / 255f, s));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        ClientState.reset();
        FxRenderer.clear();
    }

    private ClientEvents() {}
}
