package com.awa.simurailderail.mixin;

import com.awa.simurailderail.SimurailDerailToggle;
import com.crystaelix.simurail.api.track.TrackTypeEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.DoubleSupplier;

@Mixin(value = TrackTypeEntry.class, remap = false)
public abstract class TrackTypeEntryMixin {

    @Unique
    private static final DoubleSupplier SIMURAIL_DERAIL_NO_LIMIT = () -> Double.POSITIVE_INFINITY;

    @Inject(method = "lateralMaxSpeedFactor", at = @At("RETURN"), cancellable = true)
    private void simurailDerailToggle$lateral(CallbackInfoReturnable<DoubleSupplier> cir) {
        if (!SimurailDerailToggle.speedDerailmentEnabled) {
            cir.setReturnValue(SIMURAIL_DERAIL_NO_LIMIT);
        }
    }

    @Inject(method = "verticalMaxSpeedFactor", at = @At("RETURN"), cancellable = true)
    private void simurailDerailToggle$vertical(CallbackInfoReturnable<DoubleSupplier> cir) {
        if (!SimurailDerailToggle.speedDerailmentEnabled) {
            cir.setReturnValue(SIMURAIL_DERAIL_NO_LIMIT);
        }
    }
}
