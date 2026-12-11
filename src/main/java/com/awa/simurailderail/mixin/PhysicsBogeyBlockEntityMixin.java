package com.awa.simurailderail.mixin;

import com.awa.simurailderail.SimurailDerailToggle;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyOptions;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PhysicsBogeyBlockEntity.class, remap = false)
public abstract class PhysicsBogeyBlockEntityMixin {

    @Shadow
    public PhysicsBogeyOptions options;

    @Shadow
    protected GenericConstraintHandle pivotJoint;

    @Shadow
    public abstract boolean hasTrack();

    @Shadow
    public abstract boolean isDerailed();

    @Inject(method = "updatePivotLimits", at = @At("TAIL"))
    private void simurailDerailToggle$expandPivotAngularLimits(CallbackInfo ci) {
        int mode = SimurailDerailToggle.bogeyAngleLimit;
        if (mode == 100 || this.pivotJoint == null || !this.pivotJoint.isValid() || this.options == null || !this.options.enabled) {
            return;
        }
        double limit = mode <= 0
                ? Math.PI
                : Math.min(Math.PI, (Math.PI / 4.0) * (mode / 100.0));
        if (this.options.allowYawOffset && this.hasTrack()) {
            this.pivotJoint.setLimit(ConstraintJointAxis.ANGULAR_Y, -limit, limit);
        }
        if (this.options.allowPitchOffset && !this.isDerailed()) {
            this.pivotJoint.setLimit(ConstraintJointAxis.ANGULAR_Z, -limit, limit);
        }
    }
}
