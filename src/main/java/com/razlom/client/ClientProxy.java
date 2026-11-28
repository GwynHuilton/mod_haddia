package com.razlom.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.razlom.Razlom;
import com.razlom.client.anim.HammerClientExtensions;
import com.razlom.client.fx.FxRenderer;
import com.razlom.client.render.BoonOrbRenderer;
import com.razlom.client.render.FounderRenderer;
import com.razlom.client.render.MageRenderer;
import com.razlom.client.render.ThrownHammerRenderer;
import com.razlom.client.screen.BoonChoiceScreen;
import com.razlom.client.screen.IntroScreen;
import com.razlom.client.screen.SummaryScreen;
import com.razlom.net.Messages;
import com.razlom.registry.ModRegistry;
import com.razlom.world.NecropolisHub;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.config.ModConfig;
import org.lwjgl.glfw.GLFW;

/** Клиентская часть. Создаётся через отражение только на физическом клиенте. */
public final class ClientProxy implements Razlom.Proxy {
    public static final KeyMapping DASH = new KeyMapping("key.razlom.dash", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL, "key.categories.razlom");
    /** Пропуск заставки. Контекст GUI: не конфликтует с ванильной сменой рук на F. */
    public static final KeyMapping SKIP_INTRO = new KeyMapping("key.razlom.skip_intro", KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F, "key.categories.razlom");
    public static final KeyMapping BOONS = new KeyMapping("key.razlom.boons", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.razlom");
    private boolean introShownThisSession;
    private Messages.Intro pendingIntro;

    @Override
    public void init(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, RazlomClientConfig.SPEC);
        // экран настроек мода из списка модов (встроенный в NeoForge)
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modBus.addListener(this::keys);
        NeoForge.EVENT_BUS.addListener(this::screenOpening);
        NeoForge.EVENT_BUS.addListener(this::tryShowIntro);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> pendingIntro = null);
        NeoForge.EVENT_BUS.addListener(com.razlom.client.fx.Atmosphere::tick);
        NeoForge.EVENT_BUS.addListener(this::clientCommands);
        modBus.addListener(this::renderers);
        modBus.addListener(this::layers);
        modBus.addListener(this::gui);
        modBus.addListener(this::extensions);
        NeoForge.EVENT_BUS.register(ClientEvents.class);
        HammerClientExtensions.init();
    }

    private void screenOpening(net.neoforged.neoforge.client.event.ScreenEvent.Opening e) {
        if (e.getNewScreen() instanceof net.minecraft.client.gui.screens.TitleScreen && RazlomClientConfig.TITLE_MENU.get()) {
            e.setNewScreen(new com.razlom.client.screen.RazlomTitleScreen());
        }
        if (e.getNewScreen() instanceof net.minecraft.client.gui.screens.PauseScreen ps && ps.showsPauseMenu() && RazlomClientConfig.TITLE_MENU.get()) {
            e.setNewScreen(new com.razlom.client.screen.RazlomPauseScreen());
        }
    }

    /** /razlompanorama — снять 6 граней панорамы с текущей точки в screenshots/ (для фона меню). */
    private void clientCommands(net.neoforged.neoforge.client.event.RegisterClientCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("razlomui")
                .then(net.minecraft.commands.Commands.literal("boon").executes(c -> { Minecraft.getInstance().tell(() -> Minecraft.getInstance().setScreen(
                        new com.razlom.client.screen.BoonChoiceScreen(java.util.List.of(
                                new com.razlom.net.Messages.OfferEntry("razlom:storm_stride", (byte) 2, "razlom:storm_step",
                                        "minecraft:lightning_rod", (byte) 2, (byte) 1, 1, 1.6, false, "razlom.bow.short"),
                                new com.razlom.net.Messages.OfferEntry("razlom:crucible", (byte) 1, "", "minecraft:prismarine_crystals", (byte) 4, (byte) 1),
                                new com.razlom.net.Messages.OfferEntry("razlom:ash_step", (byte) 0, "", "minecraft:campfire", (byte) 2, (byte) 0, 2, 1.2, true, ""))))); return 1; }))
                .then(net.minecraft.commands.Commands.literal("summary").executes(c -> { Minecraft.getInstance().tell(() -> Minecraft.getInstance().setScreen(
                        new com.razlom.client.screen.SummaryScreen(new com.razlom.net.Messages.Summary(true, 412, 6, 37, 120, 14, 2)))); return 1; }))
                .then(net.minecraft.commands.Commands.literal("defeat").executes(c -> { Minecraft.getInstance().tell(() -> Minecraft.getInstance().setScreen(
                        new com.razlom.client.screen.SummaryScreen(new com.razlom.net.Messages.Summary(false, 158, 2, 11, 35, 3, 0)))); return 1; }))
                .then(net.minecraft.commands.Commands.literal("hud").executes(c -> {
                    ClientState.inRun = !ClientState.inRun;
                    ClientState.hud = new com.razlom.net.Messages.Hud(2, 30, 60, false, 2, 3, 5, 120, java.util.List.of(
                            new com.razlom.net.Messages.BoonIcon("razlom:thunder_strike", (byte) 2, (byte) 0, "minecraft:lightning_rod"),
                            new com.razlom.net.Messages.BoonIcon("razlom:ash_step", (byte) 0, (byte) 2, "minecraft:campfire", 2, 1.2),
                            new com.razlom.net.Messages.BoonIcon("razlom:crucible", (byte) 1, (byte) 4, "minecraft:prismarine_crystals")), "", 2, com.razlom.run.Run.FLOOR_ROOMS);
                    ClientState.dashCharges = 1; ClientState.hudReceivedAt = ClientState.clientTicks;
                    return 1; })));
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("razlompanorama").executes(c -> {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> mc.player.displayClientMessage(mc.grabPanoramixScreenshot(mc.gameDirectory, 1024, 1024), false));
            return 1;
        }));
    }

    private void keys(RegisterKeyMappingsEvent e) {
        e.register(DASH);
        e.register(SKIP_INTRO);
        e.register(BOONS);
    }

    private void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(ModRegistry.FURNACE_HOUND.get(), com.razlom.client.render.NewEnemyRenderer::new);
        e.registerEntityRenderer(ModRegistry.URN_BEARER.get(), com.razlom.client.render.NewEnemyRenderer::new);
        e.registerEntityRenderer(ModRegistry.NICHE_KEEPER.get(), com.razlom.client.render.NewEnemyRenderer::new);
        e.registerEntityRenderer(ModRegistry.SLAG_DROPLET.get(), com.razlom.client.render.NewEnemyRenderer::new);
        e.registerEntityRenderer(ModRegistry.SLAG_SPLINTER.get(), com.razlom.client.render.NewEnemyRenderer::new);
        e.registerEntityRenderer(ModRegistry.BONE_SHARD.get(), com.razlom.client.render.NewEnemyRenderer::new);
        e.registerEntityRenderer(ModRegistry.SOUL_ARCHER.get(), com.razlom.client.render.SoulArcherRenderer::new);
        e.registerEntityRenderer(ModRegistry.HEALING_ORB.get(), com.razlom.client.render.HealingOrbRenderer::new);
        e.registerEntityRenderer(ModRegistry.SLAG_GRABBER.get(), com.razlom.client.render.SlagGrabberRenderer::new);
        e.registerEntityRenderer(ModRegistry.COAL_IMP.get(), com.razlom.client.render.LostSoulRenderer::new);
        e.registerEntityRenderer(ModRegistry.GRAVE_WARDEN.get(), FounderRenderer::new);
        e.registerEntityRenderer(ModRegistry.GRAVE_RINGER.get(), MageRenderer::new);
        e.registerEntityRenderer(ModRegistry.NAME_KEEPER.get(), MageRenderer::new);
        e.registerEntityRenderer(ModRegistry.FROST_ARCHER.get(), com.razlom.client.render.SoulArcherRenderer::new);
        e.registerEntityRenderer(ModRegistry.CHAIN_HUNTER.get(), com.razlom.client.render.SoulArcherRenderer::new);
        e.registerEntityRenderer(ModRegistry.ELITE_CHAIN_HUNTER.get(), com.razlom.client.render.SoulArcherRenderer::new);
        e.registerEntityRenderer(ModRegistry.EMBER_ACOLYTE.get(), MageRenderer::new);
        e.registerEntityRenderer(ModRegistry.FOUNDER.get(), FounderRenderer::new);
        e.registerEntityRenderer(ModRegistry.ELITE_FOUNDER.get(), FounderRenderer::new);
        e.registerEntityRenderer(ModRegistry.VOLLEY_ARCHER.get(), com.razlom.client.render.SoulArcherRenderer::new);
        e.registerEntityRenderer(ModRegistry.SPARK_MAGE.get(), MageRenderer::new);
        e.registerEntityRenderer(ModRegistry.THROWN_HAMMER.get(), ThrownHammerRenderer::new);
        e.registerEntityRenderer(ModRegistry.BOON_ORB.get(), BoonOrbRenderer::new);
        e.registerBlockEntityRenderer(ModRegistry.MASK_BE.get(), com.razlom.client.render.MaskRenderer::new);
        e.registerBlockEntityRenderer(ModRegistry.DECOR_BE.get(), com.razlom.client.render.DecorRenderer::new);
    }

    private void layers(EntityRenderersEvent.RegisterLayerDefinitions e) {
        // используем ванильные слои моделей (чешуйница, зомби, заклинатель) — свои не нужны
    }

    private void gui(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "hud"), new HudLayer());
    }

    private void extensions(RegisterClientExtensionsEvent e) {
        e.registerItem(HammerClientExtensions.INSTANCE, ModRegistry.HAMMER.get(), ModRegistry.LIGHT_HAMMER.get());
        e.registerItem(com.razlom.client.anim.GuardClientExtensions.INSTANCE, net.minecraft.world.item.Items.SHIELD);
    }

    private void tryShowIntro(ClientTickEvent.Post event) {
        if (pendingIntro == null) return;
        Minecraft mc = Minecraft.getInstance();
        // Пакет может прийти ещё на экране загрузки мира.
        if (mc.level == null || mc.player == null || mc.screen != null
                || !mc.level.hasChunkAt(NecropolisHub.MASK_PORTAL)) return;

        var intro = pendingIntro;
        pendingIntro = null;
        if (ClientState.inRun || !mc.player.isAlive() || mc.player.isSpectator()
                || mc.player.position().distanceToSqr(Vec3.atBottomCenterOf(NecropolisHub.SPAWN)) > 9
                || !mc.level.getBlockState(NecropolisHub.MASK_PORTAL).is(ModRegistry.RIFT_PORTAL.get())) return;

        String mode = RazlomClientConfig.INTRO.get();
        if ("never".equals(mode) || ("once".equals(mode) && introShownThisSession)) return;
        introShownThisSession = true;
        mc.setScreen(new IntroScreen(new Vec3(intro.cx(), intro.cy(), intro.cz())));
    }

    @Override
    public void handle(Object message) {
        Minecraft mc = Minecraft.getInstance();
        switch (message) {
            case Messages.ClassChoice m -> {
                int count = m.runId() == 0 ? com.razlom.run.RiftClass.rackOptionCount() : com.razlom.run.RiftClass.values().length;
                if (m.classIndex() >= 0 && m.classIndex() < count) {
                    mc.setScreen(new com.razlom.client.screen.ClassChoiceScreen(m));
                }
            }
            case Messages.RunState m -> {
                boolean was = ClientState.inRun;
                ClientState.tuning = m.tuning();
                if (!m.inRun()) {
                    ClientState.reset();
                    FxRenderer.clear();
                    if (mc.screen instanceof com.razlom.client.screen.ClassChoiceScreen || mc.screen instanceof BoonChoiceScreen || mc.screen instanceof com.razlom.client.screen.BoonsScreen
                            || mc.screen instanceof com.razlom.client.screen.LootChoiceScreen) mc.setScreen(null);
                } else {
                    if (!was) ClientState.reset();
                    ClientState.inRun = true;
                    pendingIntro = null;
                    if (mc.screen instanceof IntroScreen
                            || was && mc.screen instanceof com.razlom.client.screen.LootChoiceScreen) mc.setScreen(null);
                }
            }
            case Messages.Hud m -> {
                ClientState.hud = m;
                ClientState.hudReceivedAt = ClientState.clientTicks;
                if (ClientState.dashTicksLeft <= 0) ClientState.dashCharges = m.dashCharges();
                if (!m.hammerFlying() && ClientState.localHammerFlying
                        && ClientState.clientTicks - ClientState.lastStrikeTick > 2) {
                    ClientState.localHammerFlying = false;
                }
            }
            case Messages.Strike m -> ClientCombat.onServerStrike(m);
            case Messages.Telegraph m -> FxRenderer.addTelegraph(m);
            case Messages.Fx m -> FxRenderer.onFx(m);
            case Messages.BoonOffer m -> {
                if (m.entries().isEmpty()) {
                    if (mc.screen instanceof BoonChoiceScreen) mc.setScreen(null);
                    return;
                }
                // не заменяем чужое открытое меню (инвентарь, пауза, чат): выбор откроется при следующем подходе к сфере
                if (mc.screen == null || mc.screen instanceof BoonChoiceScreen) mc.setScreen(new BoonChoiceScreen(m));
            }
            case Messages.LootOffer m -> {
                if (ClientState.inRun && mc.screen == null) {
                    mc.setScreen(new com.razlom.client.screen.LootChoiceScreen(m));
                }
            }
            case Messages.Summary m -> mc.setScreen(new SummaryScreen(m));
            case Messages.Intro m -> pendingIntro = m;
            case Messages.DashReject m -> {
                ClientState.dashTicksLeft = 0;
                ClientState.dashCharges = m.charges();
            }
            default -> {}
        }
    }
}
