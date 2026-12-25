package com.awa.simurailderail.mixin;

import com.crystaelix.simurail.content.bogey.PhysicsBogeyAxle;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyGroup;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyOptions;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = PhysicsBogeyBlockEntity.class, remap = false)
public interface PhysicsBogeyBlockEntityAccessor {
    @Accessor("localCenter")
    Vector3dc simurailDerailToggle$getLocalCenter();

    @Accessor("group")
    PhysicsBogeyGroup simurailDerailToggle$getGroup();

    @Accessor("options")
    PhysicsBogeyOptions simurailDerailToggle$getOptions();

    @Invoker("isInverted")
    boolean simurailDerailToggle$isInverted();

    @Invoker("getAxle")
    PhysicsBogeyAxle simurailDerailToggle$getAxle(boolean front);

    @Invoker("updateForceLoad")
    void simurailDerailToggle$invokeUpdateForceLoad(ServerSubLevel subLevel);
}
