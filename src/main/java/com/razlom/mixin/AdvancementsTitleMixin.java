package com.razlom.mixin;

import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Окно достижений перекрашено в сланец — заголовок светлый. */
@Mixin(AdvancementsScreen.class)
public abstract class AdvancementsTitleMixin {
    @ModifyConstant(method = "renderWindow", constant = @Constant(intValue = 4210752), require = 0)
    private int razlom$titleColor(int original) {
        return 0xB9CCC7;
    }
}
