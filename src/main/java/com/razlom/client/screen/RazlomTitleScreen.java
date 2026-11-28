package com.razlom.client.screen;

import com.razlom.Razlom;
import com.razlom.client.ui.Ui;
import net.minecraft.Util;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.fml.ModList;

/**
 * Главное меню «Разлома»: кадр Двора Маски из игры с медленным наездом, медный логотип с бирюзовой трещиной,
 * кнопки-строки слева, пепел и бирюзовые искры. Ванильное меню включается в razlom-client.toml (titleMenu=false).
 */
public class RazlomTitleScreen extends Screen {
    private static final ResourceLocation LOGO = ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "textures/gui/logo.png");
    private static final ResourceLocation BG = ResourceLocation.fromNamespaceAndPath(Razlom.MODID, "textures/gui/menu_bg.png");
    private static final int LOGO_W = 564, LOGO_H = 132, BG_W = 1280, BG_H = 720;
    private static final int TEAL = 0xFF3FE0C8, PALE = 0xFFC8FFF4, MUTED = 0xFF8FA6A2;

    private final float[][] motes = new float[70][];
    private final RandomSource rnd = RandomSource.create();
    private long openedAt;

    public RazlomTitleScreen() {
        super(Component.translatable("razlom.menu.title"));
    }

    @Override
    protected void init() {
        openedAt = Util.getMillis();
        int x = Math.max(24, width / 14), y = height / 2 - 6, step = 22;
        addRenderableWidget(new Ui.RowButton(x, y, Component.translatable("razlom.menu.play"),
                () -> minecraft.setScreen(new SelectWorldScreen(this))));
        Ui.RowButton mp = addRenderableWidget(new Ui.RowButton(x, y + step, Component.translatable("menu.multiplayer"),
                () -> minecraft.setScreen(minecraft.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(this) : new SafetyScreen(this))));
        mp.active = minecraft.allowsMultiplayer();
        addRenderableWidget(new Ui.RowButton(x, y + step * 2, Component.translatable("fml.menu.mods"),
                () -> minecraft.setScreen(new net.neoforged.neoforge.client.gui.ModListScreen(this))));
        addRenderableWidget(new Ui.RowButton(x, y + step * 3, Component.translatable("menu.options"),
                () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
        addRenderableWidget(new Ui.RowButton(x, y + step * 4 + 8, Component.translatable("menu.quit"), () -> minecraft.stop()));
        for (int i = 0; i < motes.length; i++) motes[i] = newMote(true);
    }

    private float[] newMote(boolean anywhere) {
        // x, y, скорость, размер, бирюзовая ли искра
        return new float[]{rnd.nextFloat() * width, anywhere ? rnd.nextFloat() * height : height + 4,
                0.15f + rnd.nextFloat() * 0.45f, rnd.nextFloat() < 0.25f ? 2 : 1, rnd.nextFloat() < 0.3f ? 1 : 0};
    }

    @Override
    public void tick() {
        for (int i = 0; i < motes.length; i++) {
            float[] m = motes[i];
            m[1] -= m[2];
            m[0] += Mth.sin((m[1] + i * 13) * 0.05f) * 0.25f;
            if (m[1] < -4) motes[i] = newMote(false);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        // кадр Двора Маски из игры, медленный наезд и дрейф; маска чуть правее центра, слева место под меню
        float t = (Util.getMillis() - openedAt) / 1000f;
        float zoom = 1.12f + 0.03f * Mth.sin(t * 0.05f);
        float sc = Math.max((float) width / BG_W, (float) height / BG_H) * zoom;
        float dw = BG_W * sc, dh = BG_H * sc;
        float dx = Mth.clamp(width * 0.6f - dw * 0.5f + 6 * Mth.sin(t * 0.07f), width - dw, 0);
        float dy = Mth.clamp(height * 0.5f - dh * 0.5f + 4 * Mth.cos(t * 0.06f), height - dh, 0);
        g.pose().pushPose();
        g.pose().translate(dx, dy, 0);
        g.pose().scale(sc, sc, 1);
        g.blit(BG, 0, 0, 0, 0, BG_W, BG_H, BG_W, BG_H);
        g.pose().popPose();
        // затемнение: слева плотная дымка под меню, снизу тень, сверху лёгкая
        g.fillGradient(0, 0, width, height / 3, 0x80060A0C, 0x00060A0C);
        g.fillGradient(0, height * 2 / 3, width, height, 0x00060A0C, 0xC0060A0C);
        int band = Math.max(220, width * 2 / 5);
        for (int i = 0; i < band; i += 4) {
            int a = (int) (0xC8 * (1 - (float) i / band));
            g.fill(i, 0, i + 4, height, a << 24 | 0x060A0C);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        float fade = Mth.clamp((Util.getMillis() - openedAt) / 900f, 0, 1);
        int a = (int) (fade * 255) << 24;
        // пепел и искры
        for (float[] m : motes) {
            int c = m[4] > 0 ? 0x3FE0C8 : 0x9AA6A4;
            int alpha = (int) ((m[4] > 0 ? 200 : 110) * fade * Mth.clamp(m[1] / (height * 0.35f), 0, 1));
            g.fill((int) m[0], (int) m[1], (int) (m[0] + m[3]), (int) (m[1] + m[3]), alpha << 24 | c);
        }
        // логотип и подзаголовок
        int x = Math.max(24, width / 14) - 6;
        int lw = Math.min(300, width / 2 - x), lh = lw * LOGO_H / LOGO_W;
        int ly = height / 2 - 30 - lh;
        g.setColor(1, 1, 1, fade);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(LOGO, x, ly, lw, lh, 0, 0, LOGO_W, LOGO_H, LOGO_W, LOGO_H);
        g.setColor(1, 1, 1, 1);
        g.drawString(font, Component.translatable("razlom.menu.subtitle"), x + 8, ly + lh + 2, (a | (MUTED & 0xFFFFFF)), false);
        g.fill(x + 8, ly + lh + 14, x + 8 + 40, ly + lh + 15, a | (TEAL & 0xFFFFFF));
        // подвал
        String ver = "Разлом " + ModList.get().getModFileById(Razlom.MODID).versionString() + " · demo · Minecraft " + SharedConstants.getCurrentVersion().getName();
        g.drawString(font, ver, 6, height - 12, 0x80FFFFFF & (a | 0xFFFFFF), false);
        String copy = "Copyright Mojang AB. Do not distribute!";
        g.drawString(font, copy, width - font.width(copy) - 6, height - 12, 0x60FFFFFF & (a | 0xFFFFFF), false);
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }

}
