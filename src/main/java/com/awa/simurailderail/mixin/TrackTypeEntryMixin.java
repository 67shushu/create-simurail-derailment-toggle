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

    @Unique
    private static final DoubleSupplier SIMURAIL_ADHESION_NO_SLIP = () -> 0.0;

    @Inject(method = "lateralMaxSpeedFactor", at = @At("RETURN"), cancellable = true)
    private void simurailDerailToggle$lateral(CallbackInfoReturnable<DoubleSupplier> cir) {
        simurailDerailToggle$applySpeedFactor(cir);
    }

    @Inject(method = "verticalMaxSpeedFactor", at = @At("RETURN"), cancellable = true)
    private void simurailDerailToggle$vertical(CallbackInfoReturnable<DoubleSupplier> cir) {
        simurailDerailToggle$applySpeedFactor(cir);
    }

    @Inject(method = "adhesionFactor", at = @At("RETURN"), cancellable = true)
    private void simurailDerailToggle$adhesion(CallbackInfoReturnable<DoubleSupplier> cir) {
        if (SIMURAIL_DERAIL_BYPASS.get()) {
            return;
        }
        int percent = SimurailDerailToggle.adhesionPercent;
        if (percent == 100) {
            return;
        }
        if (percent <= 0) {
            cir.setReturnValue(SIMURAIL_ADHESION_NO_SLIP);
            return;
        }
        DoubleSupplier original = cir.getReturnValue();
        double mult = percent / 100.0;
        cir.setReturnValue(() -> original.getAsDouble() * mult);
    }

    @Unique
    private static void simurailDerailToggle$applySpeedFactor(CallbackInfoReturnable<DoubleSupplier> cir) {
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
