package com.awa.simurailderail.mixin;

import com.crystaelix.simurail.api.math.Frame3d;
import com.crystaelix.simurail.api.track.TrackSegment;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyAxle;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import net.createmod.catnip.data.Couple;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(value = PhysicsBogeyAxle.class, remap = false)
public interface PhysicsBogeyAxleAccessor {
    @Accessor("trackSegment")
    TrackSegment simurailDerailToggle$getTrackSegment();

    @Accessor("trackGraph")
    TrackGraph simurailDerailToggle$getTrackGraph();

    @Accessor("trackPoint")
    TravellingPoint simurailDerailToggle$getTrackPoint();

    @Accessor("speed")
    double simurailDerailToggle$getSpeed();

    @Accessor("bogeyForceFrame")
    Frame3d simurailDerailToggle$getBogeyForceFrame();

    @Accessor("trackAxleFrame")
    Frame3d simurailDerailToggle$getTrackAxleFrame();

    @Accessor("currentPath")
    List<Couple<TrackNode>> simurailDerailToggle$getCurrentPath();

    @Invoker("removeJoint")
    void simurailDerailToggle$invokeRemoveJoint();
}
