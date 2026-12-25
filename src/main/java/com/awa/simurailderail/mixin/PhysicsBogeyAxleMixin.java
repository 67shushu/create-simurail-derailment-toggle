package com.awa.simurailderail.mixin;

import com.awa.simurailderail.SimurailDerailToggle;
import com.awa.simurailderail.autopilot.AutopilotController;
import com.crystaelix.simurail.api.math.Frame3d;
import com.crystaelix.simurail.api.track.TrackSegment;
import com.crystaelix.simurail.api.track.TrackTypeEntries;
import com.crystaelix.simurail.api.track.TrackTypeEntry;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyAxle;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackNode;
import net.createmod.catnip.data.Couple;
import net.minecraft.util.Mth;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Map;

@Mixin(value = PhysicsBogeyAxle.class, remap = false)
public abstract class PhysicsBogeyAxleMixin {

    @Shadow
    @Final
    protected PhysicsBogeyBlockEntity bogey;

    @Shadow
    protected TrackSegment trackSegment;

    @Shadow
    @Final
    protected Frame3d trackAxleFrame;

    @Shadow
    protected double speed;

    @Shadow
    protected double kLateral;

    @Shadow
    protected double kVertical;

    @Shadow
    protected abstract void removeJoint();

    @Shadow
    public abstract TravellingPoint.ITrackSelector steer(TravellingPoint tp);

    @Inject(method = "navigate", at = @At("HEAD"), cancellable = true)
    private void simurailDerailToggle$exactNavigate(
            TravellingPoint tp,
            List<Couple<TrackNode>> path,
            CallbackInfoReturnable<TravellingPoint.ITrackSelector> cir
    ) {
        if (path == null || path.isEmpty()) {
            cir.setReturnValue(this.steer(tp));
            return;
        }
        cir.setReturnValue((graph, pair) -> {
            boolean forward = pair.getFirst();
            List<Map.Entry<TrackNode, TrackEdge>> exits = pair.getSecond();
            if (exits.isEmpty()) {
                return null;
            }
            if (exits.size() == 1) {
                return exits.get(0);
            }
            TrackNode currentAt = forward ? tp.node2 : tp.node1;
            TrackNode prevAt = forward ? tp.node1 : tp.node2;
            // 1. Prefer exact sequential match: (prevAt -> currentAt) followed by (currentAt -> candidate)
            for (int i = 0; i + 1 < path.size(); i++) {
                Couple<TrackNode> curStep = path.get(i);
                Couple<TrackNode> nxtStep = path.get(i + 1);
                if (curStep.getFirst() == prevAt && curStep.getSecond() == currentAt && nxtStep.getFirst() == currentAt) {
                    for (Map.Entry<TrackNode, TrackEdge> candidate : exits) {
                        if (candidate.getKey() == nxtStep.getSecond()) {
                            return candidate;
                        }
                    }
                }
            }
            // 2. Match exact directed step starting at currentAt -> candidate (requires BOTH nodes to match, fixing Simurail's || bug)
            for (Couple<TrackNode> step : path) {
                if (step.getFirst() == currentAt) {
                    for (Map.Entry<TrackNode, TrackEdge> candidate : exits) {
                        if (candidate.getKey() == step.getSecond()) {
                            return candidate;
                        }
                    }
                }
            }
            // 3. Fallback: exact unordered endpoint pair (still requires both endpoints to match)
            for (Couple<TrackNode> step : path) {
                for (Map.Entry<TrackNode, TrackEdge> candidate : exits) {
                    TrackEdge edge = candidate.getValue();
                    if (edge != null && ((edge.node1 == step.getFirst() && edge.node2 == step.getSecond())
                            || (edge.node1 == step.getSecond() && edge.node2 == step.getFirst()))) {
                        return candidate;
                    }
                }
            }
            return this.steer(tp).apply(graph, pair);
        });
    }

    @Unique
    private int simurailDerailToggle$aheadScanCounter = 0;

    @Unique
    private double simurailDerailToggle$cachedAheadLimit = -1.0;

    @Unique
    private double simurailDerailToggle$cachedAheadCurveDist = -1.0;

    @Inject(method = "updateTrackForces", at = @At("HEAD"), cancellable = true)
    private void simurailDerailToggle$onUpdateTrackForcesHead(CallbackInfo ci) {
        if (this.bogey != null && AutopilotController.isOverheatDerailing(this.bogey)) {
            this.removeJoint();
            ci.cancel();
        }
    }

    @Redirect(
        method = "updateTrackForces",
        at = @At(
            value = "INVOKE",
            target = "Lcom/crystaelix/simurail/content/bogey/PhysicsBogeyBlockEntity;getSpeed()F"
        )
    )
    private float simurailDerailToggle$redirectBogeySpeed(PhysicsBogeyBlockEntity instance) {
        return AutopilotController.resolveBogeyRpm(instance, instance.getSpeed());
    }

    @Inject(method = "updateLimits", at = @At("HEAD"), cancellable = true)
    private void simurailDerailToggle$onUpdateLimitsHead(CallbackInfo ci) {
        if (this.bogey != null && AutopilotController.isOverheatDerailing(this.bogey)) {
            this.removeJoint();
            ci.cancel();
        }
    }

    @Inject(method = "updateLimits", at = @At("TAIL"))
    private void simurailDerailToggle$recordTelemetry(CallbackInfo ci) {
        if (this.bogey == null || this.trackSegment == null) {
            return;
        }

        double speedAbs = Math.abs(this.speed);
        double speedSq = Mth.square(this.speed);
        double latK = this.kLateral;
        double verK = Math.abs(this.kVertical);

        int ratioPercent = 0;
        boolean protectedInfinite = !SimurailDerailToggle.speedDerailmentEnabled
                && SimurailDerailToggle.derailTolerancePercent <= 0;

        SimurailDerailToggle.DERAIL_BYPASS.set(Boolean.TRUE);
        try {
            if ((latK > 1.0E-6 || verK > 1.0E-6) && speedSq > 1.0E-4) {
                TrackTypeEntry entry = TrackTypeEntries.getEntry(this.trackSegment.material());
                double latFactor = entry.lateralMaxSpeedFactor().getAsDouble();
                double verFactor = entry.verticalMaxSpeedFactor().getAsDouble();

                double maxRatioSq = 0.0;
                if (latK > 1.0E-6 && latFactor > 0.0 && Double.isFinite(latFactor)) {
                    maxRatioSq = Math.max(maxRatioSq, speedSq / (latFactor / latK));
                }
                if (verK > 1.0E-6 && verFactor > 0.0 && Double.isFinite(verFactor)) {
                    maxRatioSq = Math.max(maxRatioSq, speedSq / (verFactor / verK));
                }
                if (maxRatioSq > 0.0) {
                    double effectiveScale = (!SimurailDerailToggle.speedDerailmentEnabled && SimurailDerailToggle.derailTolerancePercent > 0)
                            ? (SimurailDerailToggle.derailTolerancePercent / 100.0)
                            : 1.0;
                    ratioPercent = (int) Math.round((Math.sqrt(maxRatioSq) / effectiveScale) * 100.0);
                    if (ratioPercent < 45) {
                        ratioPercent = 0;
                    }
                }
            }

            if (this.simurailDerailToggle$aheadScanCounter++ % 4 == 0) {
                double scanDist = SimurailDerailToggle.computeDynamicScanRange(speedAbs);
                double[] res = simurailDerailToggle$scanAheadLimit(scanDist);
                this.simurailDerailToggle$cachedAheadLimit = res[0];
                this.simurailDerailToggle$cachedAheadCurveDist = res[1];
            }
        } finally {
            SimurailDerailToggle.DERAIL_BYPASS.remove();
        }

        SimurailDerailToggle.recordBogeyTelemetry(
                this.bogey,
                ratioPercent,
                protectedInfinite,
                (float) speedAbs,
                (float) this.simurailDerailToggle$cachedAheadLimit,
                (float) this.simurailDerailToggle$cachedAheadCurveDist
        );
    }

    @Unique
    private double[] simurailDerailToggle$scanAheadLimit(double scanDistance) {
        TrackSegment seg = this.trackSegment;
        if (seg == null) {
            return new double[]{-1.0, -1.0};
        }
        Frame3d tmpFrame = new Frame3d();
        Vector3d tmpCurv = new Vector3d();
        Vector3d travelDir = new Vector3d(this.trackAxleFrame.direction);
        if (this.speed < -0.05) {
            travelDir.negate();
        }

        double t = Mth.clamp(seg.projectT(this.trackAxleFrame.position), 0.0, 1.0);
        seg.frame(t, tmpFrame);
        boolean movingTowardStart = travelDir.dot(tmpFrame.direction) < 0.0;

        double remaining = scanDistance;
        double traveledSoFar = 0.0;
        double step = Math.max(4.0, scanDistance / 50.0);
        double minLimitSq = Double.POSITIVE_INFINITY;
        double minLimitDist = -1.0;
        boolean inverted = ((PhysicsBogeyBlockEntityAccessor) (Object) this.bogey).simurailDerailToggle$isInverted();

        for (int segStep = 0; segStep < 16 && seg != null && remaining > 0.0; segStep++) {
            double segLen = Math.max(1.0, seg.length());
            TrackTypeEntry entry = TrackTypeEntries.getEntry(seg.material());
            double latFactor = entry.lateralMaxSpeedFactor().getAsDouble();
            double verFactor = entry.verticalMaxSpeedFactor().getAsDouble();

            double dt = step / segLen;
            double distInSeg = movingTowardStart ? t * segLen : (1.0 - t) * segLen;
            double scanDist = Math.min(remaining, Math.max(0.0, distInSeg));
            int samples = Math.max(1, (int) Math.ceil(scanDist / step));

            for (int i = 0; i <= samples; i++) {
                double sampleOffset = Math.min(scanDist, i * step);
                double sampleT = movingTowardStart
                        ? Math.max(0.0, t - i * dt)
                        : Math.min(1.0, t + i * dt);
                seg.frame(sampleT, tmpFrame);
                seg.curvature(sampleT, tmpCurv);

                double kLat = Math.abs(tmpCurv.dot(tmpFrame.lateral));
                if (kLat > 1.0E-6 && latFactor > 0.0 && Double.isFinite(latFactor)) {
                    double limSq = latFactor / kLat;
                    if (limSq < minLimitSq) {
                        minLimitSq = limSq;
                        minLimitDist = traveledSoFar + sampleOffset;
                    }
                }

                double kVerSigned = tmpCurv.dot(tmpFrame.vertical);
                boolean verticalRisk = inverted ? (kVerSigned > 1.0E-6) : (kVerSigned < -1.0E-6);
                if (verticalRisk && verFactor > 0.0 && Double.isFinite(verFactor)) {
                    double limSq = verFactor / Math.abs(kVerSigned);
                    if (limSq < minLimitSq) {
                        minLimitSq = limSq;
                        minLimitDist = traveledSoFar + sampleOffset;
                    }
                }
            }

            remaining -= scanDist;
            traveledSoFar += scanDist;
            if (remaining <= 0.0) {
                break;
            }

            double endT = movingTowardStart ? 0.0 : 1.0;
            seg.frame(endT, tmpFrame);
            Vector3d endPos = new Vector3d(tmpFrame.position);

            TrackSegment nextSeg = seg.next(movingTowardStart);
            if (nextSeg == null || nextSeg == seg) {
                break;
            }
            nextSeg.frame(0.0, tmpFrame);
            double d0 = tmpFrame.position.distanceSquared(endPos);
            nextSeg.frame(1.0, tmpFrame);
            double d1 = tmpFrame.position.distanceSquared(endPos);

            seg = nextSeg;
            if (d0 <= d1) {
                t = 0.0;
                movingTowardStart = false;
            } else {
                t = 1.0;
                movingTowardStart = true;
            }
        }

        if (!Double.isFinite(minLimitSq)) {
            return new double[]{-1.0, -1.0};
        }
        return new double[]{Math.sqrt(minLimitSq), minLimitDist};
    }
}
