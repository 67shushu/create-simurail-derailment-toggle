package com.awa.simurailderail.mixin;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = BlazeBurnerRenderer.class, remap = false)
public abstract class BlazeBurnerRendererMixin {

    @Redirect(
        method = "renderSafe(Lcom/simibubi/create/content/processing/burner/BlazeBurnerBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
        at = @At(
            value = "INVOKE",
            target = "Lcom/simibubi/create/content/processing/burner/BlazeBurnerBlockEntity;getHeatLevelFromBlock()Lcom/simibubi/create/content/processing/burner/BlazeBurnerBlock$HeatLevel;"
        )
    )
    private BlazeBurnerBlock.HeatLevel simurailDerailToggle$activateTrainConductorVisual(BlazeBurnerBlockEntity be) {
        BlazeBurnerBlock.HeatLevel lvl = be.getHeatLevelFromBlock();
        if (be.hat && lvl == BlazeBurnerBlock.HeatLevel.SMOULDERING) {
            return BlazeBurnerBlock.HeatLevel.KINDLED;
        }
        return lvl;
    }
}
