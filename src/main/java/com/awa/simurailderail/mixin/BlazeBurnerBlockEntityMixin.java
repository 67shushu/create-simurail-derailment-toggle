package com.awa.simurailderail.mixin;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = BlazeBurnerBlockEntity.class, remap = false)
public abstract class BlazeBurnerBlockEntityMixin {

    @Redirect(
        method = "tickAnimation()V",
        at = @At(
            value = "INVOKE",
            target = "Lcom/simibubi/create/content/processing/burner/BlazeBurnerBlockEntity;getHeatLevelFromBlock()Lcom/simibubi/create/content/processing/burner/BlazeBurnerBlock$HeatLevel;"
        )
    )
    private BlazeBurnerBlock.HeatLevel simurailDerailToggle$activateConductorHeat(BlazeBurnerBlockEntity instance) {
        BlazeBurnerBlock.HeatLevel lvl = instance.getHeatLevelFromBlock();
        if (instance.hat && lvl == BlazeBurnerBlock.HeatLevel.SMOULDERING) {
            return BlazeBurnerBlock.HeatLevel.KINDLED;
        }
        return lvl;
    }

    @Redirect(
        method = "tickAnimation()V",
        at = @At(
            value = "INVOKE",
            target = "Lcom/simibubi/create/content/processing/burner/BlazeBurnerBlockEntity;isValidBlockAbove()Z"
        )
    )
    private boolean simurailDerailToggle$activateConductorPose(BlazeBurnerBlockEntity instance) {
        if (instance.hat && instance.getHeatLevelFromBlock() == BlazeBurnerBlock.HeatLevel.SMOULDERING) {
            return true;
        }
        return instance.isValidBlockAbove();
    }
}
