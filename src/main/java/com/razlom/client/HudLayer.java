package com.razlom.client;

import com.razlom.boon.BoonDef;
import com.razlom.client.fx.FxRenderer;
import com.razlom.client.ui.Ui;
import com.razlom.net.Messages;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** HUD забега: заряды рывка, перезарядка особой, иконки даров, волна, стрелки замахов вне обзора. */
public final class HudLayer implements LayeredDraw.Layer {

    @Override
    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientState.inRun || mc.player == null || mc.options.hideGui) return;
        Font font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight();
        Messages.Hud hud = ClientState.hud;
        float partial = delta.getGameTimeDeltaPartialTick(false);

        // --- заряды рывка: ромбы справа от хотбара ---
        int baseX = w / 2 + 98, baseY = h - 14;
        int max = Math.max(hud.dashCharges(), ClientState.tuning.dashCharges());
        int shown = Math.min(ClientState.dashCharges, hud.dashCharges());
        Ui.panel(g, baseX - 4, baseY - 18, max * 14 + 6, 26, 0, false);
        g.drawString(font, Component.translatable("razlom.hud.dash"), baseX, baseY - 14, Ui.MUTED, false);
        for (int i = 0; i < max; i++) {
            int cx = baseX + 5 + i * 14, cy = baseY + 1;
            Ui.diamond(g, cx, cy, 5, Ui.OUTL);
            Ui.diamond(g, cx, cy, 4, 0xFF0E1416);
            if (i < shown) {
                Ui.diamond(g, cx, cy, 4, Ui.TEAL);
                Ui.diamond(g, cx, cy, 1, Ui.PALE);
            } else if (i == shown) {
                float prog = Mth.clamp((hud.dashProgress() + (ClientState.clientTicks - ClientState.hudReceivedAt) + partial)
                        / Math.max(1f, ClientState.tuning.dashRecharge()), 0, 1);
                int fillH = Math.round(9 * prog);
                g.enableScissor(cx - 5, cy + 5 - fillH, cx + 6, cy + 5);
                Ui.diamond(g, cx, cy, 4, Ui.TEAL_D);
                g.disableScissor();
            }
        }

        // --- особая атака класса ---
        ItemStack held = mc.player.getMainHandItem();
        var type = com.razlom.run.RiftClass.fromWeapon(held);
        boolean hammer = type == com.razlom.run.RiftClass.HAMMER;
        int specialTicks = hammer ? ClientState.tuning.throwCooldown() : type.specialTicks();
        ItemStack icon = type == com.razlom.run.RiftClass.SWORD ? new ItemStack(net.minecraft.world.item.Items.SHIELD) : held;
        int sx = w / 2 - 98 - 26, sy = h - 24;
        boolean guarding = type == com.razlom.run.RiftClass.SWORD && ClientState.guarding(mc.player.getId());
        Ui.panel(g, sx - 3, sy - 3, 24, 24, guarding ? Ui.TEAL : 0, false);
        g.renderItem(icon, sx + 1, sy + 1);
        int ready = ClientState.specialReadyIn();
        if (!guarding && (ClientState.hammerFlying() || ready > 0)) {
            float frac = ClientState.hammerFlying() ? 1f : Mth.clamp(ready / (float) Math.max(1, specialTicks), 0, 1);
            int top = sy - 2 + Math.round(22 * (1 - frac));
            g.fill(sx - 2, top, sx + 20, sy + 20, 0xC0080B0C);
            g.fill(sx - 2, top, sx + 20, top + 1, Ui.TEAL_D);
            if (ready > 0) {
                String t = String.format("%.1f", ready / 20f);
                g.drawString(font, t, sx + 9 - font.width(t) / 2, sy + 5, Ui.PALE, true);
            }
        } else {
            g.fill(sx - 2, sy + 19, sx + 20, sy + 20, Ui.TEAL);
        }
        Component sp = guarding ? Component.translatable("razlom.hud.guard_active") : type.specialLabel();
        g.drawString(font, sp, sx + 9 - font.width(sp) / 2, sy - 13, guarding ? Ui.PALE : Ui.MUTED, true);

        // Leave the vanilla boss bar readable when the elite is present.
        int topOffset = mc.level != null && !mc.level.getEntitiesOfClass(com.razlom.entity.SlagGrabber.class,
                mc.player.getBoundingBox().inflate(48), e -> e.isAlive()).isEmpty() ? 24 : 0;
        if (topOffset == 0 && mc.level != null && !mc.level.getEntitiesOfClass(com.razlom.entity.NameKeeper.class,
                mc.player.getBoundingBox().inflate(40), e -> e.isAlive()).isEmpty()) topOffset = 24;
        // --- волна и враги: плита сверху по центру ---
        g.drawCenteredString(font, Component.translatable("razlom.hud.room", hud.room(), hud.totalRooms()), w / 2, 6 + topOffset, Ui.MUTED);
        if (hud.waves() > 0 && hud.wave() > 0) {
            Component wave = Component.translatable("razlom.hud.wave", hud.wave(), hud.waves(), hud.enemiesLeft());
            int ww = font.width(wave) + 24;
            Ui.panel(g, w / 2 - ww / 2, 22 + topOffset, ww, 18, Ui.RUST, false);
            g.drawString(font, wave, w / 2 - font.width(wave) / 2, 28 + topOffset, Ui.PALE, true);
            // полоса прогресса волн
            int seg = (ww - 8) / hud.waves();
            for (int i = 0; i < hud.waves(); i++) {
                g.fill(w / 2 - ww / 2 + 4 + i * seg, 40 + topOffset, w / 2 - ww / 2 + 3 + (i + 1) * seg, 42 + topOffset, i < hud.wave() ? Ui.TEAL : 0xFF1A2224);
            }
        }

        // --- золото: плита снизу слева ---
        if (hud.gold() > 0) {
            String gold = String.valueOf(hud.gold());
            Ui.panel(g, 4, h - 22, font.width(gold) + 26, 18, 0, false);
            g.renderItem(new ItemStack(Items.GOLD_NUGGET), 6, h - 21);
            g.drawString(font, gold, 24, h - 17, Ui.GOLD, true);
        }

        // Описания даров — в отдельном меню, бой не закрывает столбец иконок.
        Component boons = Component.translatable("razlom.hud.boons_menu", ClientProxy.BOONS.getTranslatedKeyMessage(), hud.boons().size());
        g.drawString(font, boons, w - font.width(boons) - 8, 8, Ui.MUTED, true);

        if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && mc.level != null) {
            var state = mc.level.getBlockState(hit.getBlockPos());
            if (state.is(com.razlom.registry.ModRegistry.ARENA_CONTROL.get())) {
                boolean relay = state.getValue(com.razlom.block.ArenaControlBlock.RELAY);
                boolean valve = state.getValue(com.razlom.block.ArenaControlBlock.VALVE);
                Component hint = state.getValue(com.razlom.block.ArenaControlBlock.LIT)
                        ? Component.translatable(relay ? "razlom.device.hint_relay"
                                : valve ? "razlom.device.hint_valve" : "razlom.device.hint_conduit",
                                (relay || valve ? mc.options.keyAttack : mc.options.keyUse).getTranslatedKeyMessage())
                        : Component.translatable("razlom.device.wait");
                g.drawCenteredString(font, hint, w / 2, h / 2 + 18, Ui.PALE);
            }
        }

        // --- стрелки у края экрана для замахов вне обзора ---
        if (RazlomClientConfig.OFFSCREEN_ARROWS.get()) drawArrows(g, mc, partial);
    }

    private static String slotLetter(byte slot) {
        BoonDef.Slot s = BoonDef.Slot.values()[Mth.clamp(slot, 0, BoonDef.Slot.values().length - 1)];
        return Component.translatable("razlom.slot." + s.name().toLowerCase()).getString();
    }

    public static ItemStack iconOf(String icon) {
        Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(icon)).orElse(Items.NETHER_STAR);
        return new ItemStack(item);
    }

    private static void drawArrows(GuiGraphics g, Minecraft mc, float partial) {
        Player p = mc.player;
        int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
        int radius = Math.min(g.guiWidth(), g.guiHeight()) / 2 - 24;
        double halfFov = mc.options.fov().get() * 0.5 * (g.guiWidth() / (double) g.guiHeight()) * 0.75;
        for (FxRenderer.ActiveTelegraph t : FxRenderer.telegraphs()) {
            Entity src = mc.level.getEntity(t.sourceId());
            double tx, tz;
            if (src != null) { tx = src.getX(); tz = src.getZ(); }
            else { var c = t.center(); tx = c.x; tz = c.z; }
            double dx = tx - p.getX(), dz = tz - p.getZ();
            float yawTo = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
            float rel = Mth.wrapDegrees(yawTo - p.getViewYRot(partial));
            if (Math.abs(rel) < halfFov) continue;
            float progress = t.progress(partial);
            int color = progress > 0.7f ? 0xFFFF4040 : 0xFFFFA040;
            g.pose().pushPose();
            g.pose().translate(cx, cy, 0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(rel));
            g.pose().translate(0, -radius, 0);
            // треугольник из полос
            for (int row = 0; row < 7; row++) {
                g.fill(-row, row, row + 1, row + 1, color);
            }
            g.pose().popPose();
        }
    }
}
