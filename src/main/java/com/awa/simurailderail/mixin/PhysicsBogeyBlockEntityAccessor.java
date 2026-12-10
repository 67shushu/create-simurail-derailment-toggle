package com.awa.simurailderail.mixin;

import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = PhysicsBogeyBlockEntity.class, remap = false)
public interface PhysicsBogeyBlockEntityAccessor {
    @Accessor("localCenter")
    Vector3dc simurailDerailToggle$getLocalCenter();
}
