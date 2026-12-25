package com.awa.simurailderail.mixin;

import com.awa.simurailderail.autopilot.AutopilotController;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PhysicsBogeyBlockEntity.class, remap = false)
public abstract class PhysicsBogeyBlockEntityMixin {

    @Inject(method = "setLevel", at = @At("TAIL"))
    private void simurailDerailToggle$onSetLevel(Level level, CallbackInfo ci) {
        if (level != null && !level.isClientSide()) {
            AutopilotController.registerBogey((PhysicsBogeyBlockEntity) (Object) this);
        }
    }

    @Inject(method = "getBrakeStrength", at = @At("RETURN"), cancellable = true)
    private void simurailDerailToggle$overrideBrakeStrength(CallbackInfoReturnable<Float> cir) {
        PhysicsBogeyBlockEntity self = (PhysicsBogeyBlockEntity) (Object) this;
        float out = AutopilotController.resolveBogeyBrake(self, cir.getReturnValueF());
        if (out != cir.getReturnValueF()) {
            cir.setReturnValue(out);
        }
    }
}
