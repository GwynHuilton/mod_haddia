package com.razlom.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Контейнеры перекрашены в тёмный сланец — подписи («Инвентарь», название сундука) делаем светлыми. */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerLabelMixin {
    @ModifyConstant(method = "renderLabels", constant = @Constant(intValue = 4210752), require = 0)
    private int razlom$labelColor(int original) {
        return 0xB9CCC7;
    }
}
