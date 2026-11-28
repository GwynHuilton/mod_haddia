package com.razlom.client.screen;

import com.razlom.boon.BoonRarity;
import com.razlom.client.ClientProxy;
import com.razlom.client.ClientState;
import com.razlom.client.HudLayer;
import com.razlom.client.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** B — дары, Shift+B — эффекты комнаты и персонажа. Оба списка прокручиваются. */
public final class BoonsScreen extends Screen {
    private final Screen parent;
    private int tab;
    private double scroll;
    private int contentHeight;
    private Button boonsButton, effectsButton;
    private record Entry(Component name, Component meta, Component description, ItemStack icon, int color) {}

    public BoonsScreen(Screen parent) { this(parent, 0); }
    public BoonsScreen(Screen parent, int tab) {
        super(Component.translatable("razlom.screen.boons_effects"));
        this.parent = parent;
        this.tab = tab == 1 ? 1 : 0;
    }

    @Override protected void init() {
        int bw = Math.min(150, (width - 32) / 2);
        boonsButton = addRenderableWidget(Button.builder(Component.translatable("razlom.screen.my_boons"), b -> selectTab(0))
                .bounds(width / 2 - bw - 2, 32, bw, 20).build());
        effectsButton = addRenderableWidget(Button.builder(Component.translatable("razlom.screen.effects_tab"), b -> selectTab(1))
                .bounds(width / 2 + 2, 32, bw, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"), b -> onClose())
                .bounds(width / 2 - 60, height - 28, 120, 20).build());
        selectTab(tab);
    }

    private void selectTab(int next) {
        tab = next;
        scroll = 0;
        boonsButton.active = tab != 0;
        effectsButton.active = tab != 1;
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return true; }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (ClientProxy.BOONS.matches(key, scan)) {
            if (hasShiftDown()) selectTab(1); else onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll = Mth.clamp(scroll - dy * 24, 0, Math.max(0, contentHeight - (height - 96)));
        return true;
    }

    private List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        if (tab == 0) {
            for (var boon : ClientState.hud.boons()) {
                String key = "boon." + boon.id().replace(':', '.');
                out.add(new Entry(Component.translatable(key), Component.translatable("razlom.rarity." + boon.rarity()).append("\n").append(Component.translatable("razlom.screen.boon_level_power", boon.level(), 5, String.format(Locale.ROOT, "%.2f", boon.multiplier()))),
                        Component.translatable(key + ".desc"), HudLayer.iconOf(boon.icon()),
                        0xFF000000 | BoonRarity.byId(boon.rarity()).color()));
            }
            return out;
        }
        String mod = ClientState.hud.modifier();
        Component roomDescription = mod.isEmpty() ? Component.translatable("razlom.screen.no_room_effects")
                : Component.translatable("razlom.mod." + mod).append("\n").append(Component.translatable("razlom.mod." + mod + ".desc"))
                .append("\n").append(Component.translatable("razlom.screen.room_effect_duration"));
        if (ClientState.hud.room() > 0) roomDescription = roomDescription.copy().append("\n").append(Component.translatable("razlom.screen.room_growth",
                Math.round((com.razlom.run.Run.healthForRoom(ClientState.hud.room()) - 1) * 100) + "%",
                Math.round((com.razlom.run.Run.damageForRoom(ClientState.hud.room()) - 1) * 100) + "%"));
        out.add(new Entry(Component.translatable("razlom.screen.room_effects"),
                Component.translatable("razlom.hud.room", ClientState.hud.room(), ClientState.hud.totalRooms())
                        .append(" · ").append(Component.translatable("razlom.screen.room_rerolls", ClientState.hud.roomRerolls())),
                roomDescription, HudLayer.iconOf(mod.isEmpty() ? "minecraft:lantern" : "minecraft:nether_star"),
                mod.isEmpty() && ClientState.hud.room() <= 2 ? Ui.TEAL : Ui.RUST));
        if (minecraft.player == null) return out;
        float shield = minecraft.player.getAbsorptionAmount();
        if (shield > 0) out.add(new Entry(Component.translatable("razlom.screen.temp_shield"),
                Component.translatable("razlom.screen.shield_amount", String.format(Locale.ROOT, "%.1f", shield),
                        String.format(Locale.ROOT, "%.1f", shield / 2)), Component.translatable("razlom.screen.shield_desc"),
                HudLayer.iconOf("minecraft:golden_apple"), Ui.GOLD));
        for (var effect : minecraft.player.getActiveEffects()) {
            var def = effect.getEffect().value();
            int seconds = Math.max(0, (effect.getDuration() + 19) / 20);
            Component duration = effect.isInfiniteDuration() ? Component.literal("∞") : Component.literal(String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60));
            out.add(new Entry(def.getDisplayName(), Component.translatable("razlom.screen.effect_level_time", effect.getAmplifier() + 1, duration),
                    Component.translatable(def.isBeneficial() ? "razlom.screen.beneficial_effect" : "razlom.screen.other_effect"),
                    HudLayer.iconOf("minecraft:potion"), def.isBeneficial() ? Ui.TEAL : Ui.RUST));
        }
        if (shield <= 0 && minecraft.player.getActiveEffects().isEmpty())
            out.add(new Entry(Component.translatable("razlom.screen.character_effects"), Component.empty(),
                    Component.translatable("razlom.screen.no_character_effects"), HudLayer.iconOf("minecraft:glass_bottle"), Ui.MUTED));
        return out;
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0xED060A0C, 0xF0060A0C);
        g.drawCenteredString(font, title, width / 2, 12, Ui.PALE);
        int w = Math.min(480, width - 24), x = (width - w) / 2;
        var rows = entries();
        if (rows.isEmpty()) g.drawCenteredString(font, Component.translatable("razlom.screen.no_boons"), width / 2, 70, Ui.MUTED);
        g.enableScissor(x, 58, x + w, height - 38);
        int offset = 0;
        for (var row : rows) {
            var names = font.split(row.name(), w - 48);
            var meta = row.meta().getString().isEmpty() ? List.<net.minecraft.util.FormattedCharSequence>of() : font.split(row.meta(), w - 48);
            var lines = font.split(row.description(), w - 48);
            int rowH = 24 + (names.size() + meta.size() + lines.size()) * 10;
            int y = 58 + offset - (int) scroll;
            if (y + rowH >= 58 && y < height - 38) {
                Ui.panel(g, x, y, w, rowH - 5, row.color(), false);
                g.renderItem(row.icon(), x + 8, y + 10);
                int ty = y + 8;
                for (var line : names) { g.drawString(font, line, x + 34, ty, row.color(), false); ty += 10; }
                for (var line : meta) { g.drawString(font, line, x + 34, ty, Ui.MUTED, false); ty += 10; }
                ty += 5;
                for (var line : lines) { g.drawString(font, line, x + 34, ty, Ui.TEXT, false); ty += 10; }
            }
            offset += rowH;
        }
        contentHeight = offset;
        scroll = Mth.clamp(scroll, 0, Math.max(0, contentHeight - (height - 96)));
        g.disableScissor();
    }
}
