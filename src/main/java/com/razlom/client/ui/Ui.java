package com.razlom.client.ui;

import com.razlom.Razlom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Общий стиль интерфейса некрополя: тёмный сланец, рант патины, бирюзовые акценты. */
public final class Ui {
    public static final int OUTL = 0xFF070A0B, PLATE = 0xEE141B1D, PLATE_HI = 0xF01A2427, RIM = 0xFF2C5C55;
    public static final int TEAL = 0xFF3FE0C8, TEAL_D = 0xFF2A9C8C, PALE = 0xFFC8FFF4;
    public static final int TEXT = 0xFFD8DEDC, MUTED = 0xFF8FA6A2, DIM = 0xFF5C6E6B, RUST = 0xFFD9774A, GOLD = 0xFFE8C77A, BLOOD = 0xFFE0584A;
    public static final ResourceLocation LOGO = ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "textures/gui/logo.png");
    public static final int LOGO_W = 564, LOGO_H = 132;

    private Ui() {}

    /** Плита: контур, тёмная заливка, светлая кромка сверху, акцентная полоса и светлые уголки. */
    public static void panel(GuiGraphics g, int x, int y, int w, int h, int accent, boolean hover) {
        g.fill(x, y, x + w, y + h, OUTL);
        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, hover ? PLATE_HI : PLATE, 0xF00E1314);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x30FFFFFF);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x60000000);
        if (accent != 0) {
            g.fill(x + 1, y + 1, x + w - 1, y + 3, accent);
            g.fillGradient(x + 1, y + 3, x + w - 1, y + 14, (accent & 0xFFFFFF) | 0x30000000, 0);
        }
        int c = hover ? PALE : (accent != 0 ? accent : RIM);
        g.fill(x, y, x + 2, y + 1, c); g.fill(x, y, x + 1, y + 2, c);
        g.fill(x + w - 2, y, x + w, y + 1, c); g.fill(x + w - 1, y, x + w, y + 2, c);
        g.fill(x, y + h - 1, x + 2, y + h, c); g.fill(x, y + h - 2, x + 1, y + h, c);
        g.fill(x + w - 2, y + h - 1, x + w, y + h, c); g.fill(x + w - 1, y + h - 2, x + w, y + h, c);
        if (hover) {
            g.fill(x, y + 2, x + 1, y + h - 2, TEAL); g.fill(x + w - 1, y + 2, x + w, y + h - 2, TEAL);
            g.fill(x + 2, y, x + w - 2, y + 1, TEAL); g.fill(x + 2, y + h - 1, x + w - 2, y + h, TEAL);
        }
    }

    /** Ромб-гнездо (заряды, маркеры). */
    public static void diamond(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int i = -r; i <= r; i++) {
            int half = r - Math.abs(i);
            g.fill(cx - half, cy + i, cx + half + 1, cy + i + 1, color);
        }
    }

    /** Тонкий разделитель с бирюзовой серединой. */
    public static void divider(GuiGraphics g, int x0, int x1, int y) {
        int mid = (x0 + x1) / 2, half = (x1 - x0) / 2;
        for (int i = 0; i < half; i += 2) {
            int a = (int) (0xC0 * (1 - (float) i / half));
            g.fill(mid + i, y, mid + i + 2, y + 1, a << 24 | (TEAL_D & 0xFFFFFF));
            g.fill(mid - i - 2, y, mid - i, y + 1, a << 24 | (TEAL_D & 0xFFFFFF));
        }
        diamond(g, mid, y, 2, TEAL);
    }

    public static void text(GuiGraphics g, Font f, Component c, int x, int y, float scale, int color, boolean centered) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        int dx = centered ? -f.width(c) / 2 : 0;
        g.drawString(f, c, dx, 0, color, true);
        g.pose().popPose();
    }

    public static void logo(GuiGraphics g, int x, int y, int w, float alpha) {
        int h = w * LOGO_H / LOGO_W;
        g.setColor(1, 1, 1, alpha);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(LOGO, x, y, w, h, 0, 0, LOGO_W, LOGO_H, LOGO_W, LOGO_H);
        g.setColor(1, 1, 1, 1);
    }

    /** Левая затемнённая полоса под меню-строки. */
    public static void leftShade(GuiGraphics g, int width, int height, int alpha) {
        int band = Math.max(220, width * 2 / 5);
        for (int i = 0; i < band; i += 4) {
            int a = (int) (alpha * (1 - (float) i / band));
            g.fill(i, 0, i + 4, height, a << 24 | 0x060A0C);
        }
    }

    /** Строка меню без плашки: при наведении — бирюзовая черта слева, подсветка и сдвиг текста. */
    public static class RowButton extends AbstractButton {
        private final Runnable action;
        private float hover;

        public RowButton(int x, int y, Component text, Runnable action) {
            super(x, y, 170, 18, text);
            this.action = action;
        }

        @Override public void onPress() { action.run(); }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            Font font = Minecraft.getInstance().font;
            boolean on = active && isHoveredOrFocused();
            hover = Mth.lerp(0.35f, hover, on ? 1f : 0f);
            int x = getX(), y = getY();
            if (hover > 0.02f) {
                int w = (int) (6 + 160 * hover);
                for (int i = 0; i < w; i += 2) {
                    int al = (int) (0x50 * hover * (1 - (float) i / w));
                    g.fill(x + i, y, x + i + 2, y + height, al << 24 | 0x1F6F64);
                }
                g.fill(x, y, x + 2, y + height, ((int) (255 * hover) << 24) | 0x3FE0C8);
            }
            int color = !active ? 0xFF4F5C5A : on ? PALE : TEXT;
            g.pose().pushPose();
            g.pose().translate(x + 10 + 6 * hover, y + 5, 0);
            g.pose().scale(1.25f, 1.25f, 1);
            g.drawString(font, getMessage(), 0, -1, color, true);
            g.pose().popPose();
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }
}
