package com.awa.simurailderail.mixin;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerVisual;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = BlazeBurnerVisual.class, remap = false)
public abstract class BlazeBurnerVisualMixin {

    @Redirect(
        method = "animate(F)V",
        at = @At(
            value = "INVOKE",
            target = "Lcom/simibubi/create/content/processing/burner/BlazeBurnerBlockEntity;getHeatLevelForRender()Lcom/simibubi/create/content/processing/burner/BlazeBurnerBlock$HeatLevel;"
        )
    )
    private BlazeBurnerBlock.HeatLevel simurailDerailToggle$activateTrainConductorVisual(BlazeBurnerBlockEntity be) {
        BlazeBurnerBlock.HeatLevel lvl = be.getHeatLevelForRender();
        if (be.hat && lvl == BlazeBurnerBlock.HeatLevel.SMOULDERING) {
            return BlazeBurnerBlock.HeatLevel.KINDLED;
        }
        return lvl;
    }
}
