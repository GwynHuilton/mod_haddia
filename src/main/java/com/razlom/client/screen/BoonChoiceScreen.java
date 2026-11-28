package com.razlom.client.screen;

import com.razlom.boon.BoonRarity;
import com.razlom.client.HudLayer;
import com.razlom.client.ui.Ui;
import com.razlom.net.Messages;
import com.razlom.net.Net;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/** Выбор дара 1 из 3. Если дар займёт занятый слот — карточка пишет, что он заменит. Esc — выбрать позже (сфера останется). */
public class BoonChoiceScreen extends Screen {
    private static final String[] SLOT = {"strike", "special", "dash", "cast", "passive"};
    private static final com.razlom.boon.BoonDef.School[] SCHOOLS = com.razlom.boon.BoonDef.School.values();
    private final List<Messages.OfferEntry> entries;
    private final int revision, rerolls, skipGold;
    private double scroll;

    public BoonChoiceScreen(List<Messages.OfferEntry> entries) {
        this(new Messages.BoonOffer(entries, 0, 1, 20));
    }

    public BoonChoiceScreen(Messages.BoonOffer offer) {
        super(Component.translatable("razlom.screen.boon"));
        this.entries = offer.entries();
        this.revision = offer.revision();
        this.rerolls = offer.rerolls();
        this.skipGold = offer.skipGold();
    }

    private int cardW() { return Math.min(150, (width - 40) / Math.max(1, entries.size()) - 12); }
    private int cardH() { return Math.max(120, Math.min(230, height - 74)); }
    private int cardX(int i) {
        int total = entries.size() * (cardW() + 12) - 12;
        return width / 2 - total / 2 + i * (cardW() + 12);
    }
    private int cardY() { return Math.max(42, (height - cardH() - 52) / 2); }

    @Override
    protected void init() {
        notifyTelemetry(true);
        for (int i = 0; i < entries.size(); i++) {
            final int idx = i;
            addRenderableWidget(Button.builder(Component.translatable(entries.get(i).upgrade() ? "razlom.screen.upgrade" : "razlom.screen.take"), b -> pick(idx))
                    .bounds(cardX(i) + 10, cardY() + cardH() - 28, cardW() - 20, 20).build());
        }
        int y = cardY() + cardH() + 6, bw = Math.min(145, (width - 28) / 3);
        Button reroll = Button.builder(Component.translatable("razlom.screen.reroll", rerolls), b -> {
            b.active = false;
            Net.toServer(new Messages.BoonAction(0, revision));
        }).bounds(width / 2 - bw * 3 / 2 - 4, y, bw, 20).build();
        reroll.active = rerolls > 0;
        reroll.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("razlom.screen.reroll_room_hint")));
        addRenderableWidget(reroll);
        addRenderableWidget(Button.builder(Component.translatable("razlom.screen.boon_gold", skipGold), b -> action(1))
                .bounds(width / 2 - bw / 2, y, bw, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("razlom.screen.boon_decline"), b -> action(2))
                .bounds(width / 2 + bw / 2 + 4, y, bw, 20).build());
    }

    @Override
    public void removed() {
        notifyTelemetry(false);
        super.removed();
    }

    private void notifyTelemetry(boolean open) {
        if (revision > 0 && minecraft != null && minecraft.getConnection() != null) {
            Net.toServer(new Messages.BoonMenu(revision, open));
        }
    }

    private void action(int action) {
        Net.toServer(new Messages.BoonAction(action, revision));
        onClose();
    }

    private void pick(int idx) {
        Net.toServer(new Messages.PickBoon(idx, revision));
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key >= 49 && key < 49 + entries.size()) { // клавиши 1..3
            pick(key - 49);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    /** Карточки — часть фона: так кнопки «Взять» рисуются поверх них. */
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        g.fillGradient(0, 0, width, height, 0x90060A0C, 0xD0060A0C);
        drawCards(g, mx, my);
    }

    private void drawCards(GuiGraphics g, int mx, int my) {
        int top = cardY() - 40;
        Ui.text(g, font, title, width / 2, top, 1.6f, Ui.PALE, true);
        Ui.divider(g, width / 2 - 90, width / 2 + 90, top + 18);
        g.drawCenteredString(font, Component.translatable("razlom.screen.boon_hint"), width / 2, top + 24, Ui.MUTED);
        for (int i = 0; i < entries.size(); i++) {
            Messages.OfferEntry e = entries.get(i);
            int x = cardX(i), y = cardY(), w = cardW(), h = cardH();
            int color = 0xFF000000 | BoonRarity.byId(e.rarity()).color();
            boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
            Ui.panel(g, x, y, w, h, color, hover);
            // номер-клавиша
            g.fill(x + 5, y + 7, x + 15, y + 17, Ui.OUTL);
            g.drawCenteredString(font, String.valueOf(i + 1), x + 10, y + 8, hover ? Ui.PALE : Ui.MUTED);
            // медальон с иконкой
            int cx = x + w / 2, cy = y + 18;
            Ui.diamond(g, cx, cy, 11, color);
            Ui.diamond(g, cx, cy, 10, Ui.OUTL);
            Ui.diamond(g, cx, cy, 9, 0xFF101618);
            g.renderItem(HudLayer.iconOf(e.icon()), cx - 8, cy - 8);
            String key = "boon." + e.id().replace(':', '.');
            int nameY = y + 32;
            for (FormattedCharSequence line : font.split(Component.translatable(key), w - 12)) {
                if (nameY >= y + 52) break;
                g.drawCenteredString(font, line, cx, nameY, color);
                nameY += 10;
            }
            // Метаданные и полное описание доступны также в подсказке при наведении.
            if (e.weaponTitleKey().isEmpty()) {
                g.drawCenteredString(font, e.upgrade()
                        ? Component.translatable("razlom.screen.upgrade_level", e.level())
                        : Component.translatable("razlom.rarity." + e.rarity()), cx, y + 54, e.upgrade() ? Ui.TEAL : Ui.MUTED);
            } else {
                Component weapon = Component.translatable(e.weaponTitleKey());
                Ui.text(g, font, weapon, cx, y + 54, Math.min(1f, (w - 14f) / Math.max(1, font.width(weapon))), Ui.TEAL, true);
            }
            Ui.divider(g, x + 12, x + w - 12, y + 66);
            if (!e.replaces().isEmpty()) {
                Component warning = replacement(e);
                Ui.text(g, font, warning, cx, y + 71, Math.min(1f, (w - 14f) / Math.max(1, font.width(warning))), 0xFFFFBD78, true);
            }
            int descriptionY = y + descriptionOffset(e);
            if (descriptionY >= y + h - 34) continue;
            g.enableScissor(x + 5, descriptionY, x + w - 5, y + h - 34);
            int ty = descriptionY - (int) scroll;
            for (FormattedCharSequence line : font.split(Component.translatable(key + ".desc"), w - 14)) {
                g.drawString(font, line, x + 7, ty, Ui.TEXT, false);
                ty += 10;
            }
            g.disableScissor();
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int max = entries.stream().mapToInt(e -> font.split(Component.translatable("boon." + e.id().replace(':', '.') + ".desc"), cardW() - 14).size() * 10
                        - Math.max(0, cardH() - 34 - descriptionOffset(e))).max().orElse(0);
        scroll = net.minecraft.util.Mth.clamp(scroll - dy * 10, 0, Math.max(0, max));
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        for (int i = 0; i < entries.size(); i++) {
            if (mx < cardX(i) || mx >= cardX(i) + cardW() || my < cardY() || my >= cardY() + cardH() - 30) continue;
            var e = entries.get(i);
            Component detail = Component.translatable("razlom.school." + SCHOOLS[net.minecraft.util.Mth.clamp(e.school(), 0, SCHOOLS.length - 1)].name().toLowerCase(java.util.Locale.ROOT))
                    .append(" · ").append(Component.translatable("razlom.slot_full." + SLOT[net.minecraft.util.Mth.clamp(e.slot(), 0, SLOT.length - 1)]))
                    .append("\n").append(Component.translatable("razlom.screen.boon_level_power", e.level(), 5, String.format(java.util.Locale.ROOT, "%.2f", e.multiplier())))
                    .append("\n").append(Component.translatable("boon." + e.id().replace(':', '.') + ".desc"));
            if (!e.weaponTitleKey().isEmpty()) {
                detail = detail.copy().append("\n").append(Component.translatable(e.weaponTitleKey()))
                        .append(" · ").append(Component.translatable("razlom.rarity." + e.rarity()));
            }
            if (!e.replaces().isEmpty()) detail = detail.copy().append("\n").append(replacement(e));
            g.renderTooltip(font, font.split(detail, Math.min(280, width - 24)), mx, my);
        }
    }

    private static int descriptionOffset(Messages.OfferEntry entry) {
        return entry.replaces().isEmpty() ? 72 : 85;
    }

    private static Component replacement(Messages.OfferEntry entry) {
        return Component.translatable("razlom.screen.replaces",
                Component.translatable("boon." + entry.replaces().replace(':', '.')));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
