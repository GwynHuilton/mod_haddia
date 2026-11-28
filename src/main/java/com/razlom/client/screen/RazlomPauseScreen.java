package com.razlom.client.screen;

import com.razlom.client.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ShareToLanScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.achievement.StatsScreen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Пауза в стиле главного меню: мир виден сзади, слева строки. Отключение — как в ванильной паузе. */
public class RazlomPauseScreen extends Screen {
    public RazlomPauseScreen() {
        super(Component.translatable("menu.game"));
    }

    private int menuY() {
        boolean share = minecraft.hasSingleplayerServer() && !minecraft.getSingleplayerServer().isPublished();
        int rows = 6 + (com.razlom.client.ClientState.inRun ? 1 : 0) + (share ? 1 : 0);
        return Math.min(height / 2 - 34, height - ((rows - 1) * 20 + 28) - 8);
    }

    @Override
    protected void init() {
        int x = Math.max(24, width / 14), y = menuY(), step = 20;
        int i = 0;
        addRenderableWidget(new Ui.RowButton(x, y + step * i++, Component.translatable("menu.returnToGame"), () -> minecraft.setScreen(null)));
        if (com.razlom.client.ClientState.inRun)
            addRenderableWidget(new Ui.RowButton(x, y + step * i++, Component.translatable("razlom.screen.boons_effects"),
                    () -> minecraft.setScreen(new BoonsScreen(this))));
        addRenderableWidget(new Ui.RowButton(x, y + step * i++, Component.translatable("gui.advancements"),
                () -> minecraft.setScreen(new AdvancementsScreen(minecraft.player.connection.getAdvancements(), this))));
        addRenderableWidget(new Ui.RowButton(x, y + step * i++, Component.translatable("gui.stats"),
                () -> minecraft.setScreen(new StatsScreen(this, minecraft.player.getStats()))));
        addRenderableWidget(new Ui.RowButton(x, y + step * i++, Component.translatable("menu.options"),
                () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
        if (minecraft.hasSingleplayerServer() && !minecraft.getSingleplayerServer().isPublished()) {
            addRenderableWidget(new Ui.RowButton(x, y + step * i++, Component.translatable("menu.shareToLan"),
                    () -> minecraft.setScreen(new ShareToLanScreen(this))));
        }
        addRenderableWidget(new Ui.RowButton(x, y + step * i++, Component.translatable("fml.menu.mods"),
                () -> minecraft.setScreen(new net.neoforged.neoforge.client.gui.ModListScreen(this))));
        Component quit = minecraft.isLocalServer() ? Component.translatable("menu.returnToMenu") : CommonComponents.GUI_DISCONNECT;
        addRenderableWidget(new Ui.RowButton(x, y + step * i + 10, quit, this::disconnect));
    }

    private void disconnect() {
        boolean local = minecraft.isLocalServer();
        ServerData server = minecraft.getCurrentServer();
        minecraft.level.disconnect();
        if (local) minecraft.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
        else minecraft.disconnect();
        TitleScreen title = new TitleScreen();
        if (local) minecraft.setScreen(title);
        else if (server != null && server.isRealm()) minecraft.setScreen(new com.mojang.realmsclient.RealmsMainScreen(title));
        else minecraft.setScreen(new JoinMultiplayerScreen(title));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0x60060A0C, 0xA0060A0C);
        Ui.leftShade(g, width, height, 0xC8);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        int x = Math.max(24, width / 14) - 4;
        int lw = Math.min(170, width / 3);
        int ly = menuY() - 22 - lw * Ui.LOGO_H / Ui.LOGO_W;
        Ui.logo(g, x, ly, lw, 1f);
        int ty = ly + lw * Ui.LOGO_H / Ui.LOGO_W + 2;
        g.drawString(font, Component.translatable("razlom.menu.paused"), x + 6, ty, Ui.MUTED, false);
        g.fill(x + 6, ty + 12, x + 46, ty + 13, Ui.TEAL);
    }
}
