package com.razlom.client.screen;

import com.razlom.net.Messages;
import com.razlom.net.Net;
import com.razlom.run.RiftClass;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ClassChoiceScreen extends Screen {
    private final Messages.ClassChoice choice;
    private final RiftClass type;
    private Component detail = Component.empty();

    public ClassChoiceScreen(Messages.ClassChoice choice) {
        super(Component.translatable(choice.runId() == 0 ? "razlom.class.title" : "razlom.branch.title"));
        this.choice = choice;
        type = choice.runId() == 0 ? null : RiftClass.values()[choice.classIndex()];
        if (choice.runId() == 0) detail = RiftClass.rackDescription(choice.classIndex());
    }

    @Override protected void init() {
        boolean hub = choice.runId() == 0;
        int count = hub ? RiftClass.rackOptionCount() : type.branches().size();
        int top = Math.max(36, height / 2 - 48);
        int buttonWidth = Math.min(166, (width - 28) / 2);
        for (int index = 0; index < count; index++) {
            int option = index;
            Component name = hub ? RiftClass.rackTitle(index) : type.branches().get(index).title();
            Button button = addRenderableWidget(Button.builder(name, ignored -> {
                Net.toServer(new Messages.ClassPick(choice.rack(), choice.runId(), option));
                minecraft.setScreen(null);
            }).bounds(width / 2 + (index % 2 == 0 ? -buttonWidth - 4 : 4), top + 24 * (index / 2), buttonWidth, 20).build());
            if (hub && index == choice.classIndex()) button.setFocused(true);
        }
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int top = Math.max(36, height / 2 - 48);
        graphics.drawCenteredString(font, title, width / 2, top - 19, 0xffe4c489);
        int i = 0;
        for (var child : children()) {
            if (child instanceof Button button && button.isMouseOver(mouseX, mouseY)) {
                detail = choice.runId() == 0 ? RiftClass.rackDescription(i) : type.branches().get(i).description();
                break;
            }
            i++;
        }
        int count = choice.runId() == 0 ? RiftClass.rackOptionCount() : type.branches().size();
        int textY = top + ((count + 1) / 2) * 24 + 6;
        for (var line : font.split(detail, Math.min(width - 36, 330))) {
            graphics.drawCenteredString(font, line, width / 2, textY, 0xffc3d6d0);
            textY += 11;
        }
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean shouldCloseOnEsc() { return choice.runId() == 0; }
}
