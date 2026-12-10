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
    public static final ThreadLocal<Boolean> SIMURAIL_DERAIL_BYPASS = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Unique
    private static final DoubleSupplier SIMURAIL_DERAIL_NO_LIMIT = () -> Double.POSITIVE_INFINITY;

    @Inject(method = "lateralMaxSpeedFactor", at = @At("RETURN"), cancellable = true)
    private void simurailDerailToggle$lateral(CallbackInfoReturnable<DoubleSupplier> cir) {
        simurailDerailToggle$applyFactor(cir);
    }

    @Inject(method = "verticalMaxSpeedFactor", at = @At("RETURN"), cancellable = true)
    private void simurailDerailToggle$vertical(CallbackInfoReturnable<DoubleSupplier> cir) {
        simurailDerailToggle$applyFactor(cir);
    }

    @Unique
    private static void simurailDerailToggle$applyFactor(CallbackInfoReturnable<DoubleSupplier> cir) {
        if (SIMURAIL_DERAIL_BYPASS.get() || SimurailDerailToggle.speedDerailmentEnabled) {
            return;
        }
        int percent = SimurailDerailToggle.derailTolerancePercent;
        if (percent <= 0) {
            cir.setReturnValue(SIMURAIL_DERAIL_NO_LIMIT);
            return;
        }
        DoubleSupplier original = cir.getReturnValue();
        double mult = percent / 100.0;
        double multSq = mult * mult;
        cir.setReturnValue(() -> original.getAsDouble() * multSq);
    }
}
