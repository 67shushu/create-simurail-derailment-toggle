package com.awa.simurailderail.mixin;

import com.awa.simurailderail.SimurailDerailToggle;
import com.crystaelix.simurail.api.track.TrackSegment;
import com.crystaelix.simurail.api.track.TrackTypeEntries;
import com.crystaelix.simurail.api.track.TrackTypeEntry;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyAxle;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PhysicsBogeyAxle.class, remap = false)
public abstract class PhysicsBogeyAxleMixin {

    @Shadow
    @Final
    protected PhysicsBogeyBlockEntity bogey;

    @Shadow
    protected TrackSegment trackSegment;

    @Shadow
    protected GenericConstraintHandle trackJoint;

    @Shadow
    protected double speed;

    @Shadow
    protected double kLateral;

    @Shadow
    protected double kVertical;

    @Unique
    private int simurailDerailToggle$lastAppliedAngle = 100;

    @Inject(method = "updateJoint", at = @At("TAIL"))
    private void simurailDerailToggle$applyTrackJointAngleLimit(CallbackInfo ci) {
        if (this.trackJoint == null || !this.trackJoint.isValid()) {
            this.simurailDerailToggle$lastAppliedAngle = 100;
            return;
        }
        int mode = SimurailDerailToggle.bogeyAngleLimit;
        if (mode == 100 && this.simurailDerailToggle$lastAppliedAngle == 100) {
            return;
        }
        double limit = mode <= 0
                ? Math.PI
                : Math.min(Math.PI, (Math.PI / 3.0) * (mode / 100.0));
        this.trackJoint.setLimit(ConstraintJointAxis.ANGULAR_Y, -limit, limit);
        this.trackJoint.setLimit(ConstraintJointAxis.ANGULAR_Z, -limit, limit);
        this.simurailDerailToggle$lastAppliedAngle = mode;
    }

    @Inject(method = "updateLimits", at = @At("TAIL"))
    private void simurailDerailToggle$recordWarningRatio(CallbackInfo ci) {
        if (this.bogey == null || this.trackSegment == null) {
            return;
        }
        double latK = this.kLateral;
        double verK = Math.abs(this.kVertical);
        if (latK <= 1.0E-6 && verK <= 1.0E-6) {
            return;
        }

        double speedSq = Mth.square(this.speed);
        if (speedSq <= 1.0E-4) {
            return;
        }

        double latFactor;
        double verFactor;
        TrackTypeEntryMixin.SIMURAIL_DERAIL_BYPASS.set(Boolean.TRUE);
        try {
            TrackTypeEntry entry = TrackTypeEntries.getEntry(this.trackSegment.material());
            latFactor = entry.lateralMaxSpeedFactor().getAsDouble();
            verFactor = entry.verticalMaxSpeedFactor().getAsDouble();
        } finally {
            TrackTypeEntryMixin.SIMURAIL_DERAIL_BYPASS.remove();
        }

        double maxRatioSq = 0.0;
        if (latK > 1.0E-6 && latFactor > 0.0 && Double.isFinite(latFactor)) {
            maxRatioSq = Math.max(maxRatioSq, speedSq / (latFactor / latK));
        }
        if (verK > 1.0E-6 && verFactor > 0.0 && Double.isFinite(verFactor)) {
            maxRatioSq = Math.max(maxRatioSq, speedSq / (verFactor / verK));
        }
        if (maxRatioSq <= 0.0) {
            return;
        }

        boolean protectedInfinite = !SimurailDerailToggle.speedDerailmentEnabled
                && SimurailDerailToggle.derailTolerancePercent <= 0;
        double effectiveScale = (!SimurailDerailToggle.speedDerailmentEnabled && SimurailDerailToggle.derailTolerancePercent > 0)
                ? (SimurailDerailToggle.derailTolerancePercent / 100.0)
                : 1.0;

        int ratioPercent = (int) Math.round((Math.sqrt(maxRatioSq) / effectiveScale) * 100.0);
        if (ratioPercent >= 45) {
            SimurailDerailToggle.recordBogeyWarning(this.bogey, ratioPercent, protectedInfinite);
        }
    }
}
