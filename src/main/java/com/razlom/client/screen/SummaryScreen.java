package com.razlom.client.screen;

import com.razlom.client.ui.Ui;
import com.razlom.net.Messages;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Итог забега: плита с заголовком, две колонки «что — сколько», валюты своими цветами. */
public class SummaryScreen extends Screen {
    private static final int W = 230, H = 196;
    private final Messages.Summary s;

    public SummaryScreen(Messages.Summary s) {
        super(Component.translatable(s.victory() ? "razlom.screen.victory" : "razlom.screen.defeat"));
        this.s = s;
    }

    private int px() { return width / 2 - W / 2; }
    private int py() { return height / 2 - H / 2; }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.translatable("razlom.screen.to_hub"), b -> onClose())
                .bounds(width / 2 - 60, py() + H - 30, 120, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0xA0060A0C, 0xE0060A0C);
        int accent = s.victory() ? Ui.TEAL : Ui.BLOOD;
        Ui.panel(g, px(), py(), W, H, accent, false);
        int cx = width / 2, y = py() + 14;
        Ui.text(g, font, title, cx, y, 2f, accent, true);
        y += 24;
        g.drawCenteredString(font, Component.translatable(s.victory() ? "razlom.summary.sub_victory" : "razlom.summary.sub_defeat"), cx, y, Ui.MUTED);
        y += 14;
        Ui.divider(g, px() + 16, px() + W - 16, y);
        y += 10;
        String time = String.format("%d:%02d", s.seconds() / 60, s.seconds() % 60);
        y = row(g, Component.translatable("razlom.summary.time", time), Ui.TEXT, y);
        y = row(g, Component.translatable("razlom.summary.rooms", s.rooms()), Ui.TEXT, y);
        y = row(g, Component.translatable("razlom.summary.kills", s.kills()), Ui.TEXT, y);
        y += 4;
        Ui.divider(g, px() + 40, px() + W - 40, y);
        y += 8;
        y = row(g, Component.translatable("razlom.summary.gold", s.gold()), Ui.GOLD, y);
        y = row(g, Component.translatable("razlom.summary.embers", s.embers()), Ui.RUST, y);
        row(g, Component.translatable("razlom.summary.ingots", s.ingots()), Ui.PALE, y);
    }

    /** «Подпись: значение» из строки перевода → подпись слева приглушённо, значение справа своим цветом. */
    private int row(GuiGraphics g, Component c, int valueColor, int y) {
        String str = c.getString();
        int cut = str.lastIndexOf(": ");
        String label = cut > 0 ? str.substring(0, cut) : str, value = cut > 0 ? str.substring(cut + 2) : "";
        int x0 = px() + 20, x1 = px() + W - 20;
        g.drawString(font, label, x0, y, Ui.MUTED, false);
        for (int x = x0 + font.width(label) + 4; x < x1 - font.width(value) - 4; x += 3) g.fill(x, y + 7, x + 1, y + 8, 0x40FFFFFF);
        g.drawString(font, value, x1 - font.width(value), y, valueColor, true);
        return y + 13;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
