package com.razlom.client.screen;

import com.razlom.client.ClientState;
import com.razlom.client.ui.Ui;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.run.RiftClass;
import com.razlom.run.WeaponLoot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public final class LootChoiceScreen extends Screen {
    private final Messages.LootOffer offer;

    public LootChoiceScreen(Messages.LootOffer offer) {
        super(Component.translatable("razlom.loot.compare"));
        this.offer = offer;
    }

    private int panelWidth() { return Math.min(190, (width - 26) / 2); }
    private int top() { return Math.max(4, (height - 181) / 2); }

    @Override protected void init() {
        int w = panelWidth(), y = top() + 157;
        addRenderableWidget(Button.builder(Component.translatable(offer.twoBoons() ? "razlom.crypt.two_boons" : "razlom.loot.keep"), button -> choose(false))
                .bounds(width / 2 - w - 4, y, w, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("razlom.loot.equip"), button -> choose(true))
                .bounds(width / 2 + 4, y, w, 20).build());
    }

    private void choose(boolean equip) {
        if (equip) ClientState.attackBuffered = false;
        Net.toServer(new Messages.ChooseLoot(offer.runId(), offer.room(), equip));
        minecraft.setScreen(null);
    }

    @Override public void onClose() { choose(false); }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fillGradient(0, 0, width, height, 0xA0060A0C, 0xE0060A0C);
        int w = panelWidth(), y = top();
        graphics.drawCenteredString(font, title, width / 2, y, Ui.PALE);
        int left = width / 2 - w - 4, right = width / 2 + 4;
        drawGear(graphics, offer.current(), left, y + 15, w, "razlom.loot.current", false);
        drawGear(graphics, offer.found(), right, y + 15, w, "razlom.loot.found", true);
        if (!offer.dormantBoonKeys().isEmpty()) {
            var boons = Component.empty();
            for (String key : offer.dormantBoonKeys()) {
                if (!boons.getSiblings().isEmpty()) boons.append(", ");
                boons.append(Component.translatable(key));
            }
            var warning = Component.translatable("razlom.loot.dormant", boons);
            int lineY = y + 131;
            for (var line : font.split(warning, Math.min(390, width - 26))) {
                graphics.drawCenteredString(font, line, width / 2, lineY, 0xFFFFBD78);
                lineY += 10;
            }
        }
    }

    private void drawGear(GuiGraphics g, WeaponLoot.View view, int x, int y, int w, String label, boolean found) {
        var gear = view.gear();
        int rarity = 0xFF000000 | gear.tier().color();
        Ui.panel(g, x, y, w, 112, rarity, false);
        int cx = x + w / 2;
        drawLine(g, Component.translatable(label), cx, y + 5, w, Ui.MUTED);
        drawLine(g, gear.title(), cx, y + 16, w, rarity);
        drawLine(g, Component.translatable(gear.tier().key()), cx, y + 27, w, rarity);
        var stats = view.stats();
        var current = offer.current().stats();
        int damageColor = found ? delta(stats.hit(), current.hit()) : Ui.TEXT;
        int intervalColor = found ? delta(current.interval(), stats.interval()) : Ui.TEXT;
        int reachColor = found ? delta(stats.reach(), current.reach()) : Ui.TEXT;
        drawLine(g, Component.translatable("razlom.loot.damage", number(stats.hit()), number(stats.finisher())), cx, y + 41, w, damageColor);
        drawLine(g, Component.translatable("razlom.loot.interval", stats.interval()), cx, y + 51, w, intervalColor);
        boolean isMage = gear.weapon().type() == RiftClass.MAGE;
        boolean isHammer = gear.weapon().type() == RiftClass.HAMMER;
        var reach = isMage || isHammer
                ? Component.translatable(isMage ? "razlom.loot.radius" : "razlom.loot.hammer_reach",
                        number(stats.reach()), number(stats.finisherReach()))
                : Component.translatable("razlom.loot.reach", number(stats.reach()));
        drawLine(g, reach, cx, y + 61, w, reachColor);
        if (stats.angle() > 0) {
            drawLine(g, Component.translatable("razlom.loot.angle", number(stats.angle())), cx, y + 71, w,
                    found ? delta(stats.angle(), current.angle()) : Ui.TEXT);
        }
        if (gear.legend() != null) {
            int lineY = y + 81;
            for (var line : font.split(gear.affixDescription(), w - 14)) {
                if (lineY >= y + 110) break;
                g.drawCenteredString(font, line, cx, lineY, rarity);
                lineY += 10;
            }
        } else {
            drawLine(g, gear.affixDescription(), cx, y + 85, w, gear.affix() == WeaponLoot.Affix.NONE ? Ui.MUTED : Ui.TEAL);
        }
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int w = panelWidth();
        if (mouseY < top() + 15 || mouseY >= top() + 127) return;
        var gear = mouseX >= width / 2 + 4 && mouseX < width / 2 + 4 + w ? offer.found().gear()
                : mouseX >= width / 2 - w - 4 && mouseX < width / 2 - 4 ? offer.current().gear() : null;
        if (gear != null && gear.legend() != null) {
            g.renderTooltip(font, font.split(gear.affixDescription(), Math.min(250, width - 24)), mouseX, mouseY);
        }
    }

    private void drawLine(GuiGraphics g, Component text, int x, int y, int width, int color) {
        Ui.text(g, font, text, x, y, Math.min(1f, (width - 12f) / Math.max(1, font.width(text))), color, true);
    }

    private static String number(float value) { return String.format(Locale.ROOT, "%.2f", value); }

    private static int delta(float value, float current) {
        if (Math.abs(value - current) < .001f) return Ui.TEXT;
        return value > current ? Ui.TEAL : 0xFFFFBD78;
    }
}
