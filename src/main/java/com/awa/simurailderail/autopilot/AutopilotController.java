package com.awa.simurailderail.autopilot;

import com.awa.simurailderail.SimurailDerailToggle;
import com.awa.simurailderail.block.AutopilotConsoleBlock;
import com.awa.simurailderail.block.AutopilotConsoleBlockEntity;
import com.awa.simurailderail.block.AutopilotConsoleBlockEntity.Phase;
import com.awa.simurailderail.mixin.PhysicsBogeyAxleAccessor;
import com.awa.simurailderail.mixin.PhysicsBogeyBlockEntityAccessor;
import com.crystaelix.simurail.api.math.Frame3d;
import com.crystaelix.simurail.api.track.TrackTypeEntries;
import com.crystaelix.simurail.api.track.TrackTypeEntry;
import com.crystaelix.simurail.config.SimurailConfig;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyAxle;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyGroup;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyOptions;
import com.crystaelix.simurail.extension.SignalEdgeGroupExtension;
import com.simibubi.create.Create;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.simibubi.create.content.processing.burner.LitBlazeBurnerBlock;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.EdgeData;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.condition.ScheduleWaitCondition;
import com.simibubi.create.content.trains.schedule.condition.TimedWaitCondition;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.signal.SignalBlock;
import com.simibubi.create.content.trains.signal.SignalBlockEntity.SignalState;
import com.simibubi.create.content.trains.signal.SignalBoundary;
import com.simibubi.create.content.trains.signal.SignalEdgeGroup;
import com.simibubi.create.content.trains.signal.TrackEdgePoint;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackMaterial;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.createmod.catnip.data.Couple;
import net.createmod.catnip.data.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Physics train schedule autopilot controller.
 * - Strictly respects the train's actual onboard kinetic power & drive direction (never creates phantom power or reverses past stations).
 * - Uses Create + Simurail native TravellingPoint.travel + SignalEdgeGroupExtension for red/occupied signals.
 * - Tracks departed stations to prevent dock-wait infinite loops.
 */
public final class AutopilotController {
    private static final double COMFORT_DECEL = 2.8;
    private static final double SERVICE_DECEL = 3.2;
    private static final double STATION_DECEL = 1.85;
    private static final double OBSTACLE_DECEL = 1.6;
    private static final double EMERGENCY_DECEL = 6.0;
    private static final double GRAPH_SCAN_RANGE = 1200.0;
    private static final double OVERHEAT_SPEED_THRESHOLD_MPS = 19.5; // ~70 km/h
    private static final double DEPART_CLEAR_DISTANCE = 8.0;
    private static final double STATION_OVERSHOOT_CAPTURE = 8.0;
    private static final double BLOCKED_EDGE_PENALTY = 5000.0;
    private static final Random RANDOM = new Random();

    /**
     * Autopilot command only throttles (downward RPM cap) and applies brake strength.
     * It NEVER fabricates stress or flips the bogey's powered drive direction.
     */
    public record BogeyCommand(boolean active, float maxAllowedRpm, boolean cutThrottle, float minBrake) {}

    public record AutopilotHudState(
        boolean active,
        int phaseId,
        String targetStation,
        float distanceMeters,
        int waitSeconds,
        boolean overheated
    ) {
        public static final AutopilotHudState INACTIVE = new AutopilotHudState(false, 0, "", -1f, 0, false);
    }

    private static final Set<AutopilotConsoleBlockEntity> CONSOLES =
        Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private static final Set<PhysicsBogeyBlockEntity> BOGEYS =
        Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));

    private static volatile Map<PhysicsBogeyBlockEntity, BogeyCommand> BOGEY_COMMANDS = Collections.emptyMap();
    private static volatile Map<PhysicsBogeyBlockEntity, AutopilotHudState> GROUP_HUD_STATE = Collections.emptyMap();
    private static final Map<PhysicsBogeyBlockEntity, Integer> OVERHEAT_DERAIL_UNTIL = new ConcurrentHashMap<>();

    private static final Map<AutopilotConsoleBlockEntity, Set<PhysicsBogeyBlockEntity>> FORCELOAD_MANAGED =
        new IdentityHashMap<>();
    private static final Map<AutopilotConsoleBlockEntity, BlockPos> BLAZE_CACHE = new IdentityHashMap<>();
    private static final Map<AutopilotConsoleBlockEntity, Integer> BLAZE_NEXT_SCAN_TICK = new IdentityHashMap<>();
    private static final Map<AutopilotConsoleBlockEntity, Integer> OVERHEAT_WARN_UNTIL = new IdentityHashMap<>();
    private static final Map<AutopilotConsoleBlockEntity, CachedScan> SCAN_CACHE = new IdentityHashMap<>();
    private static final Map<AutopilotConsoleBlockEntity, List<Couple<TrackNode>>> ACTIVE_PATHS = new IdentityHashMap<>();
    private record ObstacleState(double lastStopDist, int lastSeenTick) {}

    private static final Map<AutopilotConsoleBlockEntity, GlobalStation> TARGET_STATIONS = new IdentityHashMap<>();
    private static final Map<AutopilotConsoleBlockEntity, UUID> ARMED_APPROACH_STATION = new IdentityHashMap<>();
    private static final Map<AutopilotConsoleBlockEntity, ObstacleState> OBSTACLE_STATES = new IdentityHashMap<>();
    private static final Map<AutopilotConsoleBlockEntity, Map<Couple<TrackNode>, Integer>> AVOIDED_EDGES = new IdentityHashMap<>();
    private static final Map<AutopilotConsoleBlockEntity, Integer> LAST_BYPASS_CHECK_TICK = new IdentityHashMap<>();
    private static final Map<UUID, Set<PhysicsBogeyGroup>> CACHED_SIGNAL_OCCUPANCY = new HashMap<>();
    private static int lastOccupancyTick = -100;

    private record CachedScan(int tick, AheadScan scan) {}

    private static int serverTickCounter = 0;

    private AutopilotController() {}

    public static void registerConsole(AutopilotConsoleBlockEntity console) {
        CONSOLES.add(console);
    }

    public static void unregisterConsole(AutopilotConsoleBlockEntity console) {
        CONSOLES.remove(console);
        BLAZE_CACHE.remove(console);
        BLAZE_NEXT_SCAN_TICK.remove(console);
        OVERHEAT_WARN_UNTIL.remove(console);
        resetConsoleRoute(console);
        releaseForceLoad(console);
    }

    /**
     * Clears cached route, station locks, and bogey path so turning around or toggling manually replans cleanly.
     */
    public static void resetConsoleRoute(AutopilotConsoleBlockEntity console) {
        if (console == null) return;
        SCAN_CACHE.remove(console);
        ACTIVE_PATHS.remove(console);
        TARGET_STATIONS.remove(console);
        ARMED_APPROACH_STATION.remove(console);
        OBSTACLE_STATES.remove(console);
        AVOIDED_EDGES.remove(console);
        LAST_BYPASS_CHECK_TICK.remove(console);
        console.setDepartedStationId(null);
        console.setTargetDistanceMeters(-1f);
        console.setOverheatHeat(0);
        PhysicsBogeyGroup group = findGroupForConsole(console);
        if (group != null) {
            clearPathOnGroup(group);
        }
    }

    private static void clearPathOnGroup(@Nullable PhysicsBogeyGroup group) {
        if (group == null) return;
        for (PhysicsBogeyBlockEntity bogey : group.bogeys) {
            for (boolean front : new boolean[]{true, false}) {
                PhysicsBogeyAxle axle = ((PhysicsBogeyBlockEntityAccessor) bogey).simurailDerailToggle$getAxle(front);
                if (axle != null) {
                    axle.setCurrentPath(Collections.emptyList());
                }
            }
        }
    }

    public static void registerBogey(PhysicsBogeyBlockEntity bogey) {
        BOGEYS.add(bogey);
    }

    public static boolean isOverheatDerailing(PhysicsBogeyBlockEntity bogey) {
        Integer until = OVERHEAT_DERAIL_UNTIL.get(bogey);
        return until != null && serverTickCounter < until;
    }

    /**
     * Throttles bogey RPM strictly downward (or cuts throttle to 0 when braking/stopped).
     * If the bogey has zero onboard kinetic speed (originalRpm == 0), this returns 0.0f — never creates phantom power.
     */
    public static float resolveBogeyRpm(PhysicsBogeyBlockEntity bogey, float originalRpm) {
        BogeyCommand cmd = BOGEY_COMMANDS.get(bogey);
        if (cmd == null || !cmd.active()) {
            return originalRpm;
        }
        if (cmd.cutThrottle() || Math.abs(originalRpm) < 1.0E-4f) {
            return 0.0f;
        }
        float capped = Math.min(Math.abs(originalRpm), Math.max(0.0f, cmd.maxAllowedRpm()));
        return Math.copySign(capped, originalRpm);
    }

    public static float resolveBogeyBrake(PhysicsBogeyBlockEntity bogey, float originalBrake) {
        BogeyCommand cmd = BOGEY_COMMANDS.get(bogey);
        if (cmd != null && cmd.active()) {
            return Math.max(originalBrake, cmd.minBrake());
        }
        return originalBrake;
    }

    public static AutopilotHudState getHudStateForBogey(PhysicsBogeyBlockEntity bogey) {
        if (bogey == null) return AutopilotHudState.INACTIVE;
        AutopilotHudState st = GROUP_HUD_STATE.get(bogey);
        return st != null ? st : AutopilotHudState.INACTIVE;
    }

    public static boolean tryBindScheduleViaBlaze(Player player, Level level, BlockPos burnerPos, ItemStack stack) {
        if (level.isClientSide) return false;
        if (!isBlazeBurner(level.getBlockState(burnerPos))) return false;

        SubLevelAccess burnerSub = Sable.HELPER.getContaining(level, burnerPos);
        AutopilotConsoleBlockEntity nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        synchronized (CONSOLES) {
            for (AutopilotConsoleBlockEntity c : CONSOLES) {
                if (c.isRemoved() || c.getLevel() != level) continue;
                SubLevelAccess consoleSub = Sable.HELPER.getContaining(c);
                if (burnerSub != null && consoleSub == burnerSub) {
                    nearest = c;
                    break;
                }
                double d = c.getBlockPos().distSqr(burnerPos);
                if (d < bestDistSq && d <= 36.0 * 36.0) {
                    bestDistSq = d;
                    nearest = c;
                }
            }
        }
        if (nearest == null) {
            return false;
        }
        BLAZE_CACHE.put(nearest, burnerPos);
        equipBlazeConductorHat(level, burnerPos);
        return nearest.bindSchedule(stack, player);
    }

    public static boolean hasBlazeDriver(Level level, BlockPos center) {
        if (level == null) return false;
        return findBlazeNear(level, center, 12, 5) != null;
    }

    @Nullable
    private static BlockPos findBlazeNear(Level level, BlockPos center, int horizRadius, int vertRadius) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();
        for (int dy = -vertRadius; dy <= vertRadius; dy++) {
            for (int dx = -horizRadius; dx <= horizRadius; dx++) {
                for (int dz = -horizRadius; dz <= horizRadius; dz++) {
                    cursor.set(cx + dx, cy + dy, cz + dz);
                    if (isBlazeBurner(level.getBlockState(cursor))) {
                        return cursor.immutable();
                    }
                }
            }
        }
        return null;
    }

    private static boolean isBlazeBurner(BlockState state) {
        return state.getBlock() instanceof BlazeBurnerBlock || state.getBlock() instanceof LitBlazeBurnerBlock;
    }

    private static void equipBlazeConductorHat(@Nullable Level lvl, @Nullable BlockPos pos) {
        if (lvl == null || pos == null || lvl.isClientSide()) return;
        if (lvl.getBlockEntity(pos) instanceof BlazeBurnerBlockEntity bb && !bb.hat) {
            bb.hat = true;
            bb.notifyUpdate();
        }
    }

    private static boolean checkConsoleHasBlazeDriver(AutopilotConsoleBlockEntity console, @Nullable PhysicsBogeyGroup group) {
        Level lvl = console.getLevel();
        if (lvl == null) return false;
        BlockPos cached = BLAZE_CACHE.get(console);
        if (cached != null && isBlazeBurner(lvl.getBlockState(cached))) {
            equipBlazeConductorHat(lvl, cached);
            return true;
        }
        Integer nextScan = BLAZE_NEXT_SCAN_TICK.get(console);
        if (nextScan != null && serverTickCounter < nextScan) {
            return false;
        }
        BLAZE_NEXT_SCAN_TICK.put(console, serverTickCounter + 40);

        BlockPos found = findBlazeNear(lvl, console.getBlockPos(), 10, 4);
        if (found != null) {
            BLAZE_CACHE.put(console, found);
            equipBlazeConductorHat(lvl, found);
            return true;
        }
        if (group != null) {
            for (PhysicsBogeyBlockEntity bogey : group.bogeys) {
                Level bLvl = bogey.getLevel();
                if (bLvl == null) continue;
                BlockPos onCar = findBlazeNear(bLvl, bogey.getBlockPos(), 6, 4);
                if (onCar != null) {
                    if (bLvl == lvl) BLAZE_CACHE.put(console, onCar);
                    equipBlazeConductorHat(bLvl, onCar);
                    return true;
                }
            }
        }
        BLAZE_CACHE.remove(console);
        return false;
    }

    public static void tick(MinecraftServer server) {
        serverTickCounter++;

        synchronized (BOGEYS) {
            BOGEYS.removeIf(PhysicsBogeyBlockEntity::isRemoved);
        }
        OVERHEAT_DERAIL_UNTIL.entrySet().removeIf(e -> serverTickCounter >= e.getValue() || e.getKey().isRemoved());

        List<AutopilotConsoleBlockEntity> snapshot;
        synchronized (CONSOLES) {
            if (CONSOLES.isEmpty()) {
                BOGEY_COMMANDS = Collections.emptyMap();
                GROUP_HUD_STATE = Collections.emptyMap();
                return;
            }
            CONSOLES.removeIf(AutopilotConsoleBlockEntity::isRemoved);
            if (CONSOLES.isEmpty()) {
                BOGEY_COMMANDS = Collections.emptyMap();
                GROUP_HUD_STATE = Collections.emptyMap();
                return;
            }
            snapshot = new ArrayList<>(CONSOLES);
        }

        if (serverTickCounter - lastOccupancyTick >= 4) {
            lastOccupancyTick = serverTickCounter;
            collectPhysicsSignalOccupancy(CACHED_SIGNAL_OCCUPANCY);
        }

        Map<PhysicsBogeyBlockEntity, BogeyCommand> nextCommands = new IdentityHashMap<>();
        Map<PhysicsBogeyBlockEntity, AutopilotHudState> nextHudStates = new IdentityHashMap<>();
        for (AutopilotConsoleBlockEntity console : snapshot) {
            tickConsole(console, CACHED_SIGNAL_OCCUPANCY, nextCommands, nextHudStates);
        }
        BOGEY_COMMANDS = Collections.unmodifiableMap(nextCommands);
        GROUP_HUD_STATE = Collections.unmodifiableMap(nextHudStates);
    }

    private static void collectPhysicsSignalOccupancy(Map<UUID, Set<PhysicsBogeyGroup>> occupied) {
        occupied.clear();
        synchronized (BOGEYS) {
            for (PhysicsBogeyBlockEntity bogey : BOGEYS) {
                if (bogey.isRemoved()) continue;
                PhysicsBogeyGroup group = ((PhysicsBogeyBlockEntityAccessor) bogey).simurailDerailToggle$getGroup();
                if (group == null) continue;
                for (boolean front : new boolean[]{true, false}) {
                    PhysicsBogeyAxle axle = ((PhysicsBogeyBlockEntityAccessor) bogey).simurailDerailToggle$getAxle(front);
                    if (axle == null) continue;
                    TravellingPoint tp = ((PhysicsBogeyAxleAccessor) axle).simurailDerailToggle$getTrackPoint();
                    TrackGraph graph = ((PhysicsBogeyAxleAccessor) axle).simurailDerailToggle$getTrackGraph();
                    if (tp == null || tp.edge == null || graph == null) continue;
                    EdgeData data = tp.edge.getEdgeData();
                    if (data != null) {
                        UUID gid = data.getEffectiveEdgeGroupId(graph);
                        if (gid != null) {
                            occupied.computeIfAbsent(gid, k -> Collections.newSetFromMap(new IdentityHashMap<>())).add(group);
                        }
                    }
                }
            }
        }
    }

    @Nullable
    private static PhysicsBogeyGroup findGroupForConsole(AutopilotConsoleBlockEntity console) {
        Level lvl = console.getLevel();
        if (lvl == null) return null;
        SubLevelAccess consoleSub = Sable.HELPER.getContaining(console);
        PhysicsBogeyBlockEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        synchronized (BOGEYS) {
            for (PhysicsBogeyBlockEntity bogey : BOGEYS) {
                if (bogey.isRemoved() || bogey.getLevel() != lvl) continue;
                SubLevelAccess bogeySub = Sable.HELPER.getContaining(bogey);
                if (consoleSub != null && bogeySub == consoleSub) {
                    best = bogey;
                    break;
                }
                if (consoleSub == null && bogeySub == null) {
                    double dSq = bogey.getBlockPos().distSqr(console.getBlockPos());
                    if (dSq < bestDistSq && dSq <= 48.0 * 48.0) {
                        bestDistSq = dSq;
                        best = bogey;
                    }
                }
            }
        }
        if (best == null) return null;
        return ((PhysicsBogeyBlockEntityAccessor) best).simurailDerailToggle$getGroup();
    }

    private static void ensureForceLoad(AutopilotConsoleBlockEntity console, PhysicsBogeyGroup group, boolean active) {
        if (!active) {
            releaseForceLoad(console);
            return;
        }
        Set<PhysicsBogeyBlockEntity> managed = FORCELOAD_MANAGED.computeIfAbsent(
            console, k -> Collections.newSetFromMap(new IdentityHashMap<>())
        );
        for (PhysicsBogeyBlockEntity be : group.bogeys) {
            if (be.isRemoved()) continue;
            PhysicsBogeyBlockEntityAccessor acc = (PhysicsBogeyBlockEntityAccessor) be;
            PhysicsBogeyOptions opts = acc.simurailDerailToggle$getOptions();
            if (!opts.forceLoad) {
                opts.forceLoad = true;
                managed.add(be);
                if (Sable.HELPER.getContaining(be) instanceof ServerSubLevel sub) {
                    acc.simurailDerailToggle$invokeUpdateForceLoad(sub);
                }
                be.setChanged();
            }
        }
    }

    private static void releaseForceLoad(AutopilotConsoleBlockEntity console) {
        Set<PhysicsBogeyBlockEntity> managed = FORCELOAD_MANAGED.remove(console);
        if (managed == null || managed.isEmpty()) return;
        for (PhysicsBogeyBlockEntity be : managed) {
            if (be.isRemoved()) continue;
            PhysicsBogeyBlockEntityAccessor acc = (PhysicsBogeyBlockEntityAccessor) be;
            PhysicsBogeyOptions opts = acc.simurailDerailToggle$getOptions();
            if (opts.forceLoad) {
                opts.forceLoad = false;
                if (Sable.HELPER.getContaining(be) instanceof ServerSubLevel sub) {
                    acc.simurailDerailToggle$invokeUpdateForceLoad(sub);
                }
                be.setChanged();
            }
        }
    }

    /**
     * Determines the train's travel direction strictly from its actual powered bogey physics
     * (falling back to console facing / train forward orientation only when engines are idle).
     */
    private record DriveOrientation(boolean hasKineticDrive, Vec3 worldForwardDir) {}

    private static DriveOrientation resolveDriveOrientation(AutopilotConsoleBlockEntity console, PhysicsBogeyGroup group) {
        double sumX = 0.0, sumY = 0.0, sumZ = 0.0;
        boolean hasDrive = false;

        for (PhysicsBogeyBlockEntity bogey : group.bogeys) {
            if (bogey.isRemoved() || bogey.isUnpowered()) continue;
            float rpm = bogey.getSpeed();
            float stress = bogey.calculateStressApplied();
            if (Math.abs(rpm) > 0.01f && stress > 0.01f) {
                float sign = bogey.getStressSign();
                double velSign = rpm * bogey.getFacing().getAxisDirection().getStep() * sign;
                if (Math.abs(velSign) > 1.0E-4) {
                    PhysicsBogeyAxle frontAxle = ((PhysicsBogeyBlockEntityAccessor) bogey).simurailDerailToggle$getAxle(true);
                    if (frontAxle != null) {
                        Frame3d ff = ((PhysicsBogeyAxleAccessor) frontAxle).simurailDerailToggle$getBogeyForceFrame();
                        Vector3d worldDir = new Vector3d(ff.direction);
                        if (Sable.HELPER.getContaining(bogey) instanceof ServerSubLevel sub) {
                            sub.logicalPose().transformNormal(worldDir);
                        }
                        double s = velSign >= 0.0 ? 1.0 : -1.0;
                        sumX += worldDir.x * s;
                        sumY += worldDir.y * s;
                        sumZ += worldDir.z * s;
                        hasDrive = true;
                    }
                }
            }
        }

        if (hasDrive) {
            Vec3 v = new Vec3(sumX, sumY, sumZ);
            if (v.lengthSqr() > 1.0E-4) {
                return new DriveOrientation(true, v.normalize());
            }
        }

        // Idle fallback: align to console block FACING in world space (or first bogey forward)
        if (console.getLevel() != null && console.getBlockState().hasProperty(AutopilotConsoleBlock.FACING)) {
            Direction facing = console.getBlockState().getValue(AutopilotConsoleBlock.FACING);
            Vec3 local = Vec3.atLowerCornerOf(facing.getNormal());
            if (Sable.HELPER.getContaining(console) instanceof ServerSubLevel sub) {
                Vector3d w = sub.logicalPose().transformNormal(new Vector3d(local.x, local.y, local.z), new Vector3d());
                if (w.lengthSquared() > 1.0E-4) {
                    return new DriveOrientation(false, new Vec3(w.x, w.y, w.z).normalize());
                }
            }
            return new DriveOrientation(false, local.normalize());
        }

        PhysicsBogeyAxle lead = group.getLeadingAxle();
        if (lead != null) {
            Vector3d d = ((PhysicsBogeyAxleAccessor) lead).simurailDerailToggle$getTrackAxleFrame().direction;
            Vec3 v = new Vec3(d.x, d.y, d.z);
            if (v.lengthSqr() > 1.0E-4) {
                return new DriveOrientation(false, v.normalize());
            }
        }
        return new DriveOrientation(false, new Vec3(0, 0, 1));
    }

    private static void tickConsole(
        AutopilotConsoleBlockEntity console,
        Map<UUID, Set<PhysicsBogeyGroup>> occupiedSignalGroups,
        Map<PhysicsBogeyBlockEntity, BogeyCommand> outCommands,
        Map<PhysicsBogeyBlockEntity, AutopilotHudState> outHud
    ) {
        Level lvl = console.getLevel();
        if (!(lvl instanceof ServerLevel rootLevel)) {
            return;
        }

        if (!console.hasSchedule()) {
            console.setPhase(Phase.IDLE);
            console.setTargetStation("");
            console.setTargetDistanceMeters(-1f);
            console.updateBlockActiveState(false);
            OBSTACLE_STATES.remove(console);
            AVOIDED_EDGES.remove(console);
            LAST_BYPASS_CHECK_TICK.remove(console);
            releaseForceLoad(console);
            return;
        }

        PhysicsBogeyGroup group = findGroupForConsole(console);
        boolean masterEnabled = SimurailDerailToggle.isAutopilotEnabled(rootLevel);

        if (!masterEnabled) {
            console.setPhase(Phase.DISABLED);
            console.updateBlockActiveState(false);
            ACTIVE_PATHS.remove(console);
            TARGET_STATIONS.remove(console);
            SCAN_CACHE.remove(console);
            OBSTACLE_STATES.remove(console);
            AVOIDED_EDGES.remove(console);
            LAST_BYPASS_CHECK_TICK.remove(console);
            clearPathOnGroup(group);
            releaseForceLoad(console);
            publishHud(outHud, group, new AutopilotHudState(true, Phase.DISABLED.id, console.getTargetStation(), -1f, 0, false));
            return;
        }

        if (console.isManualPaused()) {
            console.setPhase(Phase.PAUSED_MANUAL);
            console.updateBlockActiveState(false);
            ACTIVE_PATHS.remove(console);
            TARGET_STATIONS.remove(console);
            SCAN_CACHE.remove(console);
            OBSTACLE_STATES.remove(console);
            AVOIDED_EDGES.remove(console);
            LAST_BYPASS_CHECK_TICK.remove(console);
            clearPathOnGroup(group);
            releaseForceLoad(console);
            publishHud(outHud, group, new AutopilotHudState(true, Phase.PAUSED_MANUAL.id, console.getTargetStation(), console.getTargetDistanceMeters(), 0, false));
            return;
        }

        if (group == null || group.bogeys.isEmpty()) {
            console.setPhase(Phase.IDLE);
            console.updateBlockActiveState(false);
            return;
        }

        if (console.getOverheatCooldownTicks() > 0) {
            console.setOverheatCooldownTicks(console.getOverheatCooldownTicks() - 1);
            console.setPhase(Phase.OVERHEAT);
            console.updateBlockActiveState(false);
            releaseForceLoad(console);
            publishHud(outHud, group, new AutopilotHudState(true, Phase.OVERHEAT.id, console.getTargetStation(), console.getTargetDistanceMeters(), 0, true));
            return;
        }

        boolean hasDriver = checkConsoleHasBlazeDriver(console, group);
        if (!hasDriver) {
            console.setPhase(Phase.NO_DRIVER);
            console.updateBlockActiveState(false);
            releaseForceLoad(console);
            publishHud(outHud, group, new AutopilotHudState(true, Phase.NO_DRIVER.id, "", -1f, 0, false));
            applyGroupHoldBrake(outCommands, group, 1.0f);
            return;
        }

        Schedule schedule = console.getParsedSchedule(rootLevel.registryAccess());
        ScheduleEntry entry = console.getCurrentEntry(schedule);
        if (schedule == null || entry == null) {
            console.setPhase(Phase.IDLE);
            console.updateBlockActiveState(false);
            releaseForceLoad(console);
            return;
        }

        ensureForceLoad(console, group, SimurailDerailToggle.autopilotForceLoad);

        if (console.isScheduleCompleted()) {
            console.setPhase(Phase.PAUSED_MANUAL);
            console.updateBlockActiveState(false);
            applyGroupHoldBrake(outCommands, group, 1.0f);
            publishHud(outHud, group, new AutopilotHudState(true, Phase.PAUSED_MANUAL.id, console.getTargetStation(), 0f, 0, false));
            return;
        }

        // Station dock countdown handling
        if (console.getPhase() == Phase.DOCKED) {
            console.updateBlockActiveState(true);
            applyGroupHoldBrake(outCommands, group, 1.0f);
            int remaining = console.getWaitTicks();
            if (remaining > 0) {
                console.setWaitTicks(remaining - 1);
                publishHud(outHud, group, new AutopilotHudState(true, Phase.DOCKED.id, console.getTargetStation(), 0f, (remaining + 19) / 20, false));
                return;
            }
            // Wait finished -> mark this station as just departed so we never re-trigger 5s wait while sitting on top of it!
            GlobalStation dockedSt = TARGET_STATIONS.get(console);
            if (dockedSt != null) {
                console.setDepartedStationId(dockedSt.id);
            }
            SCAN_CACHE.remove(console);

            int nextIdx = console.getEntryIndex() + 1;
            if (nextIdx >= schedule.entries.size()) {
                if (schedule.cyclic) {
                    nextIdx = 0;
                } else {
                    console.setScheduleCompleted(true);
                    console.setManualPaused(true);
                    console.setPhase(Phase.PAUSED_MANUAL);
                    notifyNearbyPlayers(rootLevel, console, Component.translatable("simurail_derail_toggle.autopilot.msg.schedule_finished"));
                    return;
                }
            }
            console.setEntryIndex(nextIdx);
            console.setPhase(Phase.CRUISING);
            ACTIVE_PATHS.remove(console);
            TARGET_STATIONS.remove(console);
            ARMED_APPROACH_STATION.remove(console);
            OBSTACLE_STATES.remove(console);
            AVOIDED_EDGES.remove(console);
            LAST_BYPASS_CHECK_TICK.remove(console);
            entry = console.getCurrentEntry(schedule);
            if (entry == null) return;
        }

        TrackGraph graph = group.getTrackGraph();
        if (graph == null) {
            console.setPhase(Phase.NO_PATH);
            console.updateBlockActiveState(false);
            applyGroupHoldBrake(outCommands, group, 1.0f);
            publishHud(outHud, group, new AutopilotHudState(true, Phase.NO_PATH.id, console.getTargetStation(), -1f, 0, false));
            return;
        }

        if (!(entry.instruction instanceof DestinationInstruction destInst)) {
            console.setEntryIndex((console.getEntryIndex() + 1) % schedule.entries.size());
            return;
        }

        // Resolve strict forward drive orientation from actual onboard power
        DriveOrientation driveOri = resolveDriveOrientation(console, group);
        DirectedStart start = resolveForwardStart(graph, group, driveOri.worldForwardDir());
        if (start == null) {
            console.setPhase(Phase.NO_PATH);
            applyGroupHoldBrake(outCommands, group, 1.0f);
            publishHud(outHud, group, new AutopilotHudState(true, Phase.NO_PATH.id, console.getTargetStation(), -1f, 0, false));
            return;
        }

        String filterRegex = destInst.getFilterForRegex();
        String rawFilter = destInst.getFilter();

        // Check whether current path still matches the station and contains the train's active edge
        List<Couple<TrackNode>> path = ACTIVE_PATHS.get(console);
        GlobalStation targetStation = TARGET_STATIONS.get(console);

        // If departedStationId differs from what we are now targeting, clear the departed lock immediately
        if (console.getDepartedStationId() != null && targetStation != null
            && !console.getDepartedStationId().equals(targetStation.id)
            && !matchesStation(targetStation, filterRegex, rawFilter)) {
            console.setDepartedStationId(null);
        }

        double overshootCapturedDist = -1.0;
        boolean targetArmedForDock = targetStation != null && targetStation.id.equals(ARMED_APPROACH_STATION.get(console));
        if (targetArmedForDock && (console.getDepartedStationId() == null || !console.getDepartedStationId().equals(targetStation.id))) {
            overshootCapturedDist = checkStationBehindAxle(graph, start, targetStation, STATION_OVERSHOOT_CAPTURE);
        }

        boolean needReplan = (overshootCapturedDist < 0.0)
            && (path == null || targetStation == null || !matchesStation(targetStation, filterRegex, rawFilter));
        if (!needReplan && overshootCapturedDist < 0.0 && !isPathStillConnected(graph, path, start)) {
            needReplan = true;
        }

        Map<Couple<TrackNode>, Integer> avoidedEdges = AVOIDED_EDGES.get(console);
        if (avoidedEdges != null) {
            avoidedEdges.entrySet().removeIf(e -> serverTickCounter >= e.getValue());
            if (avoidedEdges.isEmpty()) {
                AVOIDED_EDGES.remove(console);
                avoidedEdges = null;
            }
        }
        Set<Couple<TrackNode>> otherTrainEdges = collectOtherTrainEdges(group);

        if (needReplan) {
            PathResult res = planForwardRoute(
                graph, start, console.getDepartedStationId(), filterRegex, rawFilter,
                group, occupiedSignalGroups, otherTrainEdges, avoidedEdges
            );
            if (res == null && schedule.entries.size() > 1) {
                int total = schedule.entries.size();
                int curIdx = console.getEntryIndex();
                for (int off = 1; off < total; off++) {
                    int altIdx = (curIdx + off) % total;
                    ScheduleEntry altEntry = schedule.entries.get(altIdx);
                    if (altEntry != null && altEntry.instruction instanceof DestinationInstruction altDest) {
                        PathResult altRes = planForwardRoute(
                            graph, start, console.getDepartedStationId(), altDest.getFilterForRegex(), altDest.getFilter(),
                            group, occupiedSignalGroups, otherTrainEdges, avoidedEdges
                        );
                        if (altRes != null) {
                            res = altRes;
                            entry = altEntry;
                            console.setEntryIndex(altIdx);
                            console.setDepartedStationId(null);
                            notifyNearbyPlayers(rootLevel, console, Component.translatable("simurail_derail_toggle.autopilot.msg.rerouted_station", altRes.station.name));
                            break;
                        }
                    }
                }
            }
            if (res == null) {
                console.setPhase(Phase.NO_PATH);
                console.setTargetStation(rawFilter == null ? "" : rawFilter);
                console.setTargetDistanceMeters(-1f);
                console.updateBlockActiveState(true);
                ACTIVE_PATHS.remove(console);
                TARGET_STATIONS.remove(console);
                ARMED_APPROACH_STATION.remove(console);
                OBSTACLE_STATES.remove(console);
                AVOIDED_EDGES.remove(console);
                LAST_BYPASS_CHECK_TICK.remove(console);
                clearPathOnGroup(group);
                applyGroupHoldBrake(outCommands, group, 1.0f);
                publishHud(outHud, group, new AutopilotHudState(true, Phase.NO_PATH.id, console.getTargetStation(), -1f, 0, false));
                return;
            }
            path = res.path;
            targetStation = res.station;
            ACTIVE_PATHS.put(console, path);
            TARGET_STATIONS.put(console, targetStation);
            if (console.getDepartedStationId() != null && !console.getDepartedStationId().equals(targetStation.id)) {
                console.setDepartedStationId(null);
            }
            applyPathToGroup(group, path);
        } else if (path != null && serverTickCounter % 20 == 0) {
            applyPathToGroup(group, path);
        }

        console.setTargetStation(targetStation.name);

        double signedSpeedMps = computeSignedGroupSpeedMps(group, driveOri.worldForwardDir());
        double maxAxleSpeedMps = computeMaxGroupAxleSpeedMps(group);
        double absSpeedMps = Math.max(Math.abs(signedSpeedMps), maxAxleSpeedMps);
        double forwardSpeedMps = absSpeedMps;

        CachedScan cachedScan = SCAN_CACHE.get(console);
        boolean urgentRefresh = cachedScan == null
            || needReplan
            || overshootCapturedDist >= 0.0
            || console.getOverheatHeat() > 0
            || (cachedScan.scan.stationDist >= 0 && cachedScan.scan.stationDist < 65.0)
            || (cachedScan.scan.redSignalDist >= 0 && cachedScan.scan.redSignalDist < 65.0)
            || (cachedScan.scan.endOfTrackDist >= 0 && cachedScan.scan.endOfTrackDist < 65.0)
            || (cachedScan.scan.obstacleDist >= 0)
            || OBSTACLE_STATES.containsKey(console)
            || (serverTickCounter - cachedScan.tick >= (absSpeedMps > 20.0 ? 2 : 4));

        AheadScan scan;
        if (urgentRefresh) {
            scan = scanAheadViaTravellingPoint(
                rootLevel,
                graph,
                start,
                path != null ? path : Collections.emptyList(),
                targetStation,
                console.getDepartedStationId(),
                group,
                occupiedSignalGroups,
                GRAPH_SCAN_RANGE
            );
            SCAN_CACHE.put(console, new CachedScan(serverTickCounter, scan));
        } else {
            double stepDist = absSpeedMps * 0.05 * (serverTickCounter - cachedScan.tick);
            AheadScan prev = cachedScan.scan;
            scan = new AheadScan(
                prev.stationDist >= 0 ? Math.max(0.0, prev.stationDist - stepDist) : -1.0,
                prev.redSignalDist >= 0 ? Math.max(0.0, prev.redSignalDist - stepDist) : -1.0,
                prev.redSignalEdge,
                prev.endOfTrackDist >= 0 ? Math.max(0.0, prev.endOfTrackDist - stepDist) : -1.0,
                prev.obstacleDist >= 0 ? Math.max(0.0, prev.obstacleDist - stepDist) : -1.0,
                prev.obstacleEdge,
                prev.minCurveLimitMps,
                prev.minCurveDist >= 0 ? Math.max(0.0, prev.minCurveDist - stepDist) : -1.0
            );
        }

        // Dynamic bypass re-routing: if an obstacle or red/occupied signal sits on a downstream branch edge,
        // try finding a clear bypass siding around it instead of stopping blindly on the blocked main track.
        boolean newAvoidAdded = false;
        if (scan.obstacleDist >= 0.0 && scan.obstacleEdge != null && !isSameEdgePair(scan.obstacleEdge, start.node1, start.node2)) {
            if (avoidedEdges == null) {
                avoidedEdges = new HashMap<>();
                AVOIDED_EDGES.put(console, avoidedEdges);
            }
            if (!avoidedEdges.containsKey(scan.obstacleEdge)) {
                newAvoidAdded = true;
            }
            avoidedEdges.put(scan.obstacleEdge, serverTickCounter + 300);
            avoidedEdges.put(Couple.create(scan.obstacleEdge.getSecond(), scan.obstacleEdge.getFirst()), serverTickCounter + 300);
        }
        if (scan.redSignalDist >= 0.0 && scan.redSignalEdge != null && !isSameEdgePair(scan.redSignalEdge, start.node1, start.node2)) {
            if (avoidedEdges == null) {
                avoidedEdges = new HashMap<>();
                AVOIDED_EDGES.put(console, avoidedEdges);
            }
            if (!avoidedEdges.containsKey(scan.redSignalEdge)) {
                newAvoidAdded = true;
            }
            avoidedEdges.put(scan.redSignalEdge, serverTickCounter + 140);
            avoidedEdges.put(Couple.create(scan.redSignalEdge.getSecond(), scan.redSignalEdge.getFirst()), serverTickCounter + 140);
        }

        boolean bypassCandidateAhead = (scan.obstacleDist >= 0.0 && !isSameEdgePair(scan.obstacleEdge, start.node1, start.node2))
            || (scan.redSignalDist >= 0.0 && !isSameEdgePair(scan.redSignalEdge, start.node1, start.node2));
        Integer lastBypassTick = LAST_BYPASS_CHECK_TICK.get(console);
        if (bypassCandidateAhead && overshootCapturedDist < 0.0 && (newAvoidAdded || lastBypassTick == null || serverTickCounter - lastBypassTick >= 5)) {
            LAST_BYPASS_CHECK_TICK.put(console, serverTickCounter);
            double curCost = computePenalizedPathCost(
                graph, path, start, targetStation, group, occupiedSignalGroups, otherTrainEdges, avoidedEdges
            );
            PathResult bypass = planForwardRoute(
                graph, start, console.getDepartedStationId(), filterRegex, rawFilter,
                group, occupiedSignalGroups, otherTrainEdges, avoidedEdges
            );
            if (bypass != null && bypass.station == targetStation && bypass.penalizedCost + 100.0 < curCost) {
                path = bypass.path;
                targetStation = bypass.station;
                ACTIVE_PATHS.put(console, path);
                TARGET_STATIONS.put(console, targetStation);
                applyPathToGroup(group, path);
                OBSTACLE_STATES.remove(console);
                scan = scanAheadViaTravellingPoint(
                    rootLevel,
                    graph,
                    start,
                    path,
                    targetStation,
                    console.getDepartedStationId(),
                    group,
                    occupiedSignalGroups,
                    GRAPH_SCAN_RANGE
                );
                SCAN_CACHE.put(console, new CachedScan(serverTickCounter, scan));
            }
        }

        // Clear departed station lock once train physically moves > 8m away from it
        if (console.getDepartedStationId() != null) {
            if (!isNearStation(start, targetStation, console.getDepartedStationId(), DEPART_CLEAR_DISTANCE)) {
                console.setDepartedStationId(null);
            }
        }

        // Combine 3D TrackSegment telemetry curve scan from SimurailDerailToggle
        double aheadCurveLimit = scan.minCurveLimitMps;
        double aheadCurveDist = scan.minCurveDist;
        for (PhysicsBogeyBlockEntity bogey : group.bogeys) {
            SimurailDerailToggle.TelemetrySnapshot snap = SimurailDerailToggle.getTelemetrySnapshot(bogey);
            if (snap != null && snap.aheadLimitMps() > 0f && snap.aheadCurveDist() >= 0f) {
                if (aheadCurveLimit < 0 || snap.aheadLimitMps() < aheadCurveLimit) {
                    aheadCurveLimit = snap.aheadLimitMps();
                    aheadCurveDist = snap.aheadCurveDist();
                }
            }
        }

        double distToStation = scan.stationDist;
        if (distToStation < 0.0 && overshootCapturedDist >= 0.0) {
            distToStation = 0.0;
        }
        console.setTargetDistanceMeters((float) distToStation);

        int cruiseKmh = SimurailDerailToggle.getAutopilotCruiseKmh(rootLevel);
        double cruiseLimitMps = (cruiseKmh <= 0) ? 1000.0 : (cruiseKmh / 3.6);
        double desiredSpeedMps = cruiseLimitMps;
        Phase activePhase = Phase.CRUISING;
        boolean cutThrottle = false;
        boolean emergencyBrake = false;
        boolean needParkHold = false;

        // 1. Curve slowdown envelope
        if (aheadCurveLimit > 0.0 && aheadCurveDist >= 0.0) {
            double curveTarget = aheadCurveLimit * 0.88;
            double approachLimit = Math.sqrt(Math.max(0.0, 2.0 * COMFORT_DECEL * Math.max(0.0, aheadCurveDist - 4.0) + curveTarget * curveTarget));
            if (approachLimit < desiredSpeedMps) {
                desiredSpeedMps = approachLimit;
                if (desiredSpeedMps < cruiseLimitMps - 0.5) {
                    activePhase = Phase.CURVE_SLOW;
                }
            }
        }

        // 2. Red / occupied signal stop envelope
        if (scan.redSignalDist >= 0.0) {
            double stopDist = Math.max(0.0, scan.redSignalDist - 6.5);
            double signalEnv = (stopDist <= 0.8) ? 0.0 : Math.sqrt(2.0 * SERVICE_DECEL * stopDist);
            if (signalEnv < desiredSpeedMps || scan.redSignalDist <= 55.0) {
                desiredSpeedMps = Math.min(desiredSpeedMps, signalEnv);
                activePhase = Phase.RED_SIGNAL;
                if (stopDist <= 0.8) {
                    cutThrottle = true;
                    if (absSpeedMps < 1.2) {
                        needParkHold = true;
                    }
                }
            }
        }

        // 3. Precision station docking (progressive early deceleration + strict stop hold; NEVER docks early at red signals/10+ blocks away)
        boolean canDockNow = (console.getDepartedStationId() == null || !console.getDepartedStationId().equals(targetStation.id));
        boolean blockedAhead = (scan.redSignalDist >= 0.0 && scan.redSignalDist < Math.max(12.0, distToStation + 4.0))
            || (scan.obstacleDist >= 0.0 && scan.obstacleDist < Math.max(12.0, distToStation + 4.0));
        if (canDockNow && scan.stationDist >= 0.0 && scan.stationDist <= 18.0 && !blockedAhead) {
            ARMED_APPROACH_STATION.put(console, targetStation.id);
        } else if (!canDockNow || (scan.stationDist > 28.0 && overshootCapturedDist < 0.0)) {
            if (targetStation.id.equals(ARMED_APPROACH_STATION.get(console))) {
                ARMED_APPROACH_STATION.remove(console);
            }
        }
        boolean inStationStop = false;
        if (canDockNow && distToStation >= 0.0) {
            double triggerDist = Math.max(70.0, (forwardSpeedMps * forwardSpeedMps) / (2.0 * STATION_DECEL) + 32.0);
            boolean armedThisStation = targetStation.id.equals(ARMED_APPROACH_STATION.get(console));
            boolean withinStopZone = (scan.stationDist >= 0.0 && scan.stationDist <= 1.25)
                || (armedThisStation && scan.stationDist < 0.0 && overshootCapturedDist >= 0.0 && overshootCapturedDist <= STATION_OVERSHOOT_CAPTURE);
            if (withinStopZone && !blockedAhead) {
                inStationStop = true;
                desiredSpeedMps = 0.0;
                cutThrottle = true;
                needParkHold = true;
                if (absSpeedMps <= 0.35) {
                    ARMED_APPROACH_STATION.remove(console);
                    console.setPhase(Phase.DOCKED);
                    console.setWaitTicks(computeWaitTicks(entry));
                    console.updateBlockActiveState(true);
                    applyGroupHoldBrake(outCommands, group, 1.0f);
                    publishHud(outHud, group, new AutopilotHudState(true, Phase.DOCKED.id, targetStation.name, 0f, (console.getWaitTicks() + 19) / 20, false));
                    return;
                }
                activePhase = Phase.APPROACHING;
            } else if (distToStation <= triggerDist) {
                inStationStop = true;
                double stationEnv = Math.sqrt(2.0 * STATION_DECEL * Math.max(0.0, distToStation - 0.6));
                if (distToStation <= 450.0) stationEnv = Math.min(stationEnv, 42.0);
                if (distToStation <= 260.0) stationEnv = Math.min(stationEnv, 30.0);
                if (distToStation <= 130.0) stationEnv = Math.min(stationEnv, 18.0);
                if (distToStation <= 60.0)  stationEnv = Math.min(stationEnv, 10.0);
                if (distToStation <= 24.0) {
                    stationEnv = Math.min(stationEnv, 5.0);
                    if (distToStation > 1.8 && !blockedAhead) {
                        // Keep smoothly creeping toward platform mark so we never stall 10+ blocks short
                        double minCreep = (distToStation <= 4.5) ? 1.15 : 1.75;
                        stationEnv = Math.max(stationEnv, minCreep);
                    }
                }
                if (distToStation <= 2.4 && !blockedAhead) {
                    cutThrottle = true; // coast cleanly into platform without engine push fighting brakes
                }
                if (stationEnv < desiredSpeedMps) {
                    desiredSpeedMps = stationEnv;
                    if (activePhase != Phase.RED_SIGNAL) {
                        activePhase = Phase.APPROACHING;
                    }
                }
            }
        }

        // 4. Physical obstacle on tracks (blocks or other trains) -> smooth single-curve deceleration with flicker memory (no yo-yo)
        double effectiveObstacleStopDist = -1.0;
        if (scan.obstacleDist >= 0.0) {
            double frontOverhang = computeTrainFrontOverhang(group, start, driveOri.worldForwardDir());
            effectiveObstacleStopDist = Math.max(0.0, scan.obstacleDist - frontOverhang - 6.0);
            OBSTACLE_STATES.put(console, new ObstacleState(effectiveObstacleStopDist, serverTickCounter));
        } else {
            ObstacleState mem = OBSTACLE_STATES.get(console);
            if (mem != null) {
                int ageTicks = serverTickCounter - mem.lastSeenTick;
                if (ageTicks <= 16) {
                    effectiveObstacleStopDist = Math.max(0.0, mem.lastStopDist - absSpeedMps * 0.05 * ageTicks);
                } else {
                    OBSTACLE_STATES.remove(console);
                }
            }
        }

        if (effectiveObstacleStopDist >= 0.0) {
            double rawEnv = (effectiveObstacleStopDist <= 1.2)
                ? 0.0
                : Math.sqrt(2.0 * OBSTACLE_DECEL * Math.max(0.0, effectiveObstacleStopDist - 1.2));
            double obsEnv = Math.min(16.0, rawEnv); // cap at ~58 km/h toward any known obstacle (never accelerates to 200)
            double emergencyStopDist = (absSpeedMps * absSpeedMps) / (2.0 * 6.5) + 12.0;

            activePhase = Phase.OBSTACLE;
            if (effectiveObstacleStopDist <= 1.2 || (effectiveObstacleStopDist <= 10.0 && absSpeedMps <= 1.6)) {
                emergencyBrake = true;
                cutThrottle = true;
                needParkHold = true;
                desiredSpeedMps = 0.0;
            } else if (effectiveObstacleStopDist <= emergencyStopDist && absSpeedMps > obsEnv + 1.5) {
                emergencyBrake = true;
                cutThrottle = true;
                desiredSpeedMps = 0.0;
            } else {
                desiredSpeedMps = Math.min(desiredSpeedMps, obsEnv);
                if (absSpeedMps > obsEnv + 0.15) {
                    cutThrottle = true;
                }
            }
        }

        // 5. Track discontinuity / buffer stop -> immediate emergency braking & brake overheat derailment (never during normal station docking)
        boolean trackEndEmergency = false;
        if (!inStationStop && scan.endOfTrackDist >= 0.0) {
            double emergencyTrigger = Math.max(24.0, (forwardSpeedMps * forwardSpeedMps) / (2.0 * EMERGENCY_DECEL) + 12.0);
            if (scan.endOfTrackDist <= emergencyTrigger) {
                trackEndEmergency = true;
                emergencyBrake = true;
                cutThrottle = true;
                desiredSpeedMps = 0.0;
                activePhase = Phase.EMERGENCY_BRAKE;
            }
        }

        if (trackEndEmergency && !inStationStop) {
            if (absSpeedMps > OVERHEAT_SPEED_THRESHOLD_MPS) {
                    int heatAdd = (int) Math.max(1, Math.round((absSpeedMps - OVERHEAT_SPEED_THRESHOLD_MPS) * 1.45 + 2.0));
                    int newHeat = console.getOverheatHeat() + heatAdd;
                    console.setOverheatHeat(newHeat);

                    spawnOverheatParticles(rootLevel, group);

                    int speedKmh = (int) Math.round(absSpeedMps * 3.6);
                    if (newHeat >= 8) {
                        Integer warnUntil = OVERHEAT_WARN_UNTIL.get(console);
                        if (warnUntil == null || serverTickCounter >= warnUntil) {
                            OVERHEAT_WARN_UNTIL.put(console, serverTickCounter + 70);
                            sendOverheatPopup(rootLevel, console, false, speedKmh);
                        }
                    }

                    if (newHeat >= 18) {
                        double derailProb = Math.min(0.45, 0.07 + (absSpeedMps - OVERHEAT_SPEED_THRESHOLD_MPS) * 0.015);
                        if (RANDOM.nextDouble() < derailProb) {
                            triggerBrakeOverheatDerailment(rootLevel, console, group, driveOri.worldForwardDir(), speedKmh);
                            publishHud(outHud, group, new AutopilotHudState(true, Phase.OVERHEAT.id, targetStation.name, (float) distToStation, 0, true));
                            return;
                        }
                    }
            } else {
                console.setOverheatHeat(Math.max(0, console.getOverheatHeat() - 1));
            }
        } else {
            console.setOverheatHeat(Math.max(0, console.getOverheatHeat() - 1));
        }

        // If train has no onboard kinetic drive power at all and is standing still without red signal/obstacle/emergency stop
        if (!driveOri.hasKineticDrive() && !emergencyBrake && activePhase != Phase.RED_SIGNAL && activePhase != Phase.OBSTACLE && absSpeedMps < 0.25) {
            activePhase = Phase.NO_POWER;
        }

        console.setPhase(activePhase);
        console.updateBlockActiveState(true);

        applyDriveControl(outCommands, group, forwardSpeedMps, desiredSpeedMps, cutThrottle, emergencyBrake, needParkHold);

        publishHud(outHud, group, new AutopilotHudState(
            true,
            activePhase.id,
            targetStation.name,
            (float) distToStation,
            0,
            activePhase == Phase.EMERGENCY_BRAKE && console.getOverheatHeat() > 10
        ));
    }

    private static boolean isPathStillConnected(TrackGraph graph, @Nullable List<Couple<TrackNode>> path, DirectedStart start) {
        if (path == null || path.isEmpty()) return false;
        int idx = -1;
        for (int i = 0; i < path.size(); i++) {
            Couple<TrackNode> step = path.get(i);
            if (step.getFirst() == start.node1 && step.getSecond() == start.node2) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return false;
        for (int i = idx; i < path.size(); i++) {
            if (graph.getConnection(path.get(i)) == null) {
                return false;
            }
        }
        return true;
    }

    private static boolean isNearStation(DirectedStart start, GlobalStation targetStation, UUID departedId, double radius) {
        EdgeData data = start.edge.getEdgeData();
        if (data != null && data.hasPoints()) {
            for (TrackEdgePoint pt : data.getPoints()) {
                if (pt instanceof GlobalStation st && departedId.equals(st.id)) {
                    double loc = st.getLocationOn(start.edge);
                    if (Math.abs(loc - start.posAlongEdge) <= radius) {
                        return true;
                    }
                }
            }
        }
        if (targetStation != null && departedId.equals(targetStation.id) && targetStation.edgeLocation != null && targetStation.edgeLocation.getFirst() != null) {
            Vec3 stPos = targetStation.edgeLocation.getFirst().getLocation();
            Vec3 curPos = start.edge.getPosition(null, Mth.clamp(start.posAlongEdge / Math.max(0.01, start.edge.getLength()), 0.0, 1.0));
            return curPos.distanceTo(stPos) <= radius;
        }
        return false;
    }

    private static void triggerBrakeOverheatDerailment(
        ServerLevel rootLevel,
        AutopilotConsoleBlockEntity console,
        PhysicsBogeyGroup group,
        Vec3 forwardDir,
        int speedKmh
    ) {
        console.setPhase(Phase.OVERHEAT);
        console.setOverheatHeat(0);
        console.setOverheatCooldownTicks(80);
        console.updateBlockActiveState(false);

        int untilTick = serverTickCounter + 80;
        Set<ServerSubLevel> kickedSubLevels = Collections.newSetFromMap(new IdentityHashMap<>());
        Vec3 lateral = new Vec3(-forwardDir.z, 0.12, forwardDir.x).normalize();

        for (PhysicsBogeyBlockEntity bogey : group.bogeys) {
            OVERHEAT_DERAIL_UNTIL.put(bogey, untilTick);
            for (boolean front : new boolean[]{true, false}) {
                PhysicsBogeyAxle axle = ((PhysicsBogeyBlockEntityAccessor) bogey).simurailDerailToggle$getAxle(front);
                if (axle != null) {
                    ((PhysicsBogeyAxleAccessor) axle).simurailDerailToggle$invokeRemoveJoint();
                }
            }
            if (Sable.HELPER.getContaining(bogey) instanceof ServerSubLevel sub && kickedSubLevels.add(sub)) {
                try {
                    RigidBodyHandle body = RigidBodyHandle.of(sub);
                    double dirFlip = RANDOM.nextBoolean() ? 1.0 : -1.0;
                    body.addLinearAndAngularVelocity(
                        new Vector3d(lateral.x * 3.8 * dirFlip, 1.4, lateral.z * 3.8 * dirFlip),
                        new Vector3d(0.2 * dirFlip, 0.35 * dirFlip, 0.25 * dirFlip)
                    );
                } catch (Throwable ignored) {}
            }
        }
        spawnOverheatParticles(rootLevel, group);
        sendOverheatPopup(rootLevel, console, true, speedKmh);
        notifyNearbyPlayers(rootLevel, console, Component.translatable("simurail_derail_toggle.autopilot.msg.brake_overheat_derail"));
    }

    private static void sendOverheatPopup(ServerLevel level, AutopilotConsoleBlockEntity console, boolean derailed, int speedKmh) {
        Vec3 worldPos = Vec3.atCenterOf(console.getBlockPos());
        if (console.getLevel() != null) {
            worldPos = Sable.HELPER.projectOutOfSubLevel(console.getLevel(), worldPos);
        }
        SimurailDerailToggle.OverheatAlertPayload payload = new SimurailDerailToggle.OverheatAlertPayload(derailed, speedKmh);
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(worldPos) <= 96.0 * 96.0) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    private static void spawnOverheatParticles(ServerLevel rootLevel, PhysicsBogeyGroup group) {
        for (PhysicsBogeyBlockEntity bogey : group.bogeys) {
            Vec3 pos = Vec3.atCenterOf(bogey.getBlockPos());
            if (bogey.getLevel() != null) {
                pos = Sable.HELPER.projectOutOfSubLevel(bogey.getLevel(), pos);
            }
            rootLevel.sendParticles(ParticleTypes.FLAME, pos.x, pos.y + 0.3, pos.z, 4, 0.4, 0.2, 0.4, 0.04);
            rootLevel.sendParticles(ParticleTypes.LARGE_SMOKE, pos.x, pos.y + 0.5, pos.z, 3, 0.35, 0.2, 0.35, 0.03);
        }
    }

    private static void notifyNearbyPlayers(ServerLevel level, AutopilotConsoleBlockEntity console, Component msg) {
        if (!console.canSendNotice(serverTickCounter, 40)) return;
        Vec3 worldPos = Vec3.atCenterOf(console.getBlockPos());
        if (console.getLevel() != null) {
            worldPos = Sable.HELPER.projectOutOfSubLevel(console.getLevel(), worldPos);
        }
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(worldPos) <= 96.0 * 96.0) {
                player.displayClientMessage(msg, true);
            }
        }
    }

    private static void publishHud(
        Map<PhysicsBogeyBlockEntity, AutopilotHudState> outHud,
        @Nullable PhysicsBogeyGroup group,
        AutopilotHudState state
    ) {
        if (group == null) return;
        for (PhysicsBogeyBlockEntity bogey : collectTrainBogeys(group)) {
            outHud.put(bogey, state);
        }
    }

    private static int computeWaitTicks(ScheduleEntry entry) {
        if (entry.conditions == null || entry.conditions.isEmpty()) {
            return 50; // brief 2.5s stop when no condition configured
        }
        for (List<ScheduleWaitCondition> orGroup : entry.conditions) {
            if (orGroup == null) continue;
            int maxAndTicks = 0;
            for (ScheduleWaitCondition cond : orGroup) {
                if (cond instanceof TimedWaitCondition timed) {
                    maxAndTicks = Math.max(maxAndTicks, timed.totalWaitTicks());
                }
            }
            if (maxAndTicks > 0) {
                return maxAndTicks;
            }
        }
        return 50;
    }

    private static void applyGroupHoldBrake(
        Map<PhysicsBogeyBlockEntity, BogeyCommand> outCommands,
        PhysicsBogeyGroup group,
        float brake
    ) {
        for (PhysicsBogeyBlockEntity bogey : collectTrainBogeys(group)) {
            outCommands.put(bogey, new BogeyCommand(true, 0f, true, brake));
        }
    }

    private static void applyDriveControl(
        Map<PhysicsBogeyBlockEntity, BogeyCommand> outCommands,
        PhysicsBogeyGroup group,
        double currentForwardMps,
        double desiredSpeedMps,
        boolean cutThrottle,
        boolean emergencyBrake,
        boolean holdBrake
    ) {
        double axleTargetSpeedFactor = SimurailConfig.server().physics.axleTargetSpeedFactor.get();
        if (axleTargetSpeedFactor <= 1.0E-5) {
            axleTargetSpeedFactor = 0.25;
        }

        double absSpeed = Math.abs(currentForwardMps);
        double speedError = desiredSpeedMps - absSpeed;
        float brake = 0.0f;
        float maxAllowedRpm = 0.0f;
        boolean cut = cutThrottle;

        if (emergencyBrake || holdBrake) {
            brake = 1.0f;
            cut = true;
        } else if (desiredSpeedMps <= 0.05) {
            brake = 1.0f;
            cut = true;
        } else if (speedError < -0.15) {
            double overspeed = -speedError;
            brake = (float) Mth.clamp(overspeed / 4.2, 0.08, 1.0);
            maxAllowedRpm = (float) (desiredSpeedMps / axleTargetSpeedFactor);
            cut = true;
        } else {
            maxAllowedRpm = (float) Math.min(1024.0, desiredSpeedMps / axleTargetSpeedFactor);
            brake = 0.0f;
        }

        for (PhysicsBogeyBlockEntity bogey : collectTrainBogeys(group)) {
            if (bogey.isRemoved()) continue;
            outCommands.put(bogey, new BogeyCommand(true, maxAllowedRpm, cut, brake));
        }
    }

    private static double computeSignedGroupSpeedMps(PhysicsBogeyGroup group, Vec3 forwardWorldDir) {
        double sum = 0.0;
        int count = 0;
        for (PhysicsBogeyBlockEntity bogey : group.bogeys) {
            PhysicsBogeyAxle frontAxle = ((PhysicsBogeyBlockEntityAccessor) bogey).simurailDerailToggle$getAxle(true);
            if (frontAxle == null) continue;
            PhysicsBogeyAxleAccessor acc = (PhysicsBogeyAxleAccessor) frontAxle;
            Frame3d axFrame = acc.simurailDerailToggle$getTrackAxleFrame();
            double s = acc.simurailDerailToggle$getSpeed();
            double dot = axFrame.direction.x * forwardWorldDir.x
                + axFrame.direction.y * forwardWorldDir.y
                + axFrame.direction.z * forwardWorldDir.z;
            sum += (dot >= 0.0 ? s : -s);
            count++;
        }
        return count > 0 ? (sum / count) : 0.0;
    }

    private static Collection<PhysicsBogeyBlockEntity> collectTrainBogeys(PhysicsBogeyGroup group) {
        Set<PhysicsBogeyBlockEntity> result = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<ServerSubLevel> subLevels = Collections.newSetFromMap(new IdentityHashMap<>());
        for (PhysicsBogeyBlockEntity bogey : group.bogeys) {
            if (bogey.isRemoved()) continue;
            result.add(bogey);
            if (Sable.HELPER.getContaining(bogey) instanceof ServerSubLevel sub) {
                subLevels.add(sub);
            }
        }
        if (!subLevels.isEmpty()) {
            synchronized (BOGEYS) {
                for (PhysicsBogeyBlockEntity other : BOGEYS) {
                    if (other.isRemoved()) continue;
                    if (Sable.HELPER.getContaining(other) instanceof ServerSubLevel sub && subLevels.contains(sub)) {
                        result.add(other);
                    }
                }
            }
        }
        return result;
    }

    private static double computeTrainFrontOverhang(PhysicsBogeyGroup group, DirectedStart start, Vec3 forwardWorldDir) {
        double len = forwardWorldDir.length();
        if (len <= 1.0E-5) {
            return 5.0;
        }
        double dirX = forwardWorldDir.x / len;
        double dirY = forwardWorldDir.y / len;
        double dirZ = forwardWorldDir.z / len;
        Vector3d axlePos = ((PhysicsBogeyAxleAccessor) start.axle).simurailDerailToggle$getTrackAxleFrame().position;
        Set<ServerSubLevel> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        double maxOverhang = Double.NEGATIVE_INFINITY;
        for (PhysicsBogeyBlockEntity bogey : collectTrainBogeys(group)) {
            if (Sable.HELPER.getContaining(bogey) instanceof ServerSubLevel sub && visited.add(sub)) {
                BoundingBox3dc box = sub.boundingBox();
                if (box == null) continue;
                double sx = dirX >= 0.0 ? box.maxX() : box.minX();
                double sy = dirY >= 0.0 ? box.maxY() : box.minY();
                double sz = dirZ >= 0.0 ? box.maxZ() : box.minZ();
                double proj = (sx - axlePos.x) * dirX + (sy - axlePos.y) * dirY + (sz - axlePos.z) * dirZ;
                if (Double.isFinite(proj) && proj > maxOverhang) {
                    maxOverhang = proj;
                }
            }
        }
        if (maxOverhang > 0.0 && Double.isFinite(maxOverhang)) {
            return Mth.clamp(maxOverhang, 3.5, 24.0);
        }
        return 5.0;
    }

    private static double computeMaxGroupAxleSpeedMps(PhysicsBogeyGroup group) {
        double maxSpeed = 0.0;
        for (PhysicsBogeyBlockEntity bogey : collectTrainBogeys(group)) {
            for (boolean front : new boolean[]{true, false}) {
                PhysicsBogeyAxle axle = ((PhysicsBogeyBlockEntityAccessor) bogey).simurailDerailToggle$getAxle(front);
                if (axle == null) continue;
                double s = Math.abs(((PhysicsBogeyAxleAccessor) axle).simurailDerailToggle$getSpeed());
                if (s > maxSpeed) {
                    maxSpeed = s;
                }
            }
        }
        return maxSpeed;
    }

    private static void applyPathToGroup(PhysicsBogeyGroup group, List<Couple<TrackNode>> path) {
        List<Couple<TrackNode>> copy = new ArrayList<>(path);
        for (PhysicsBogeyBlockEntity bogey : collectTrainBogeys(group)) {
            for (boolean front : new boolean[]{true, false}) {
                PhysicsBogeyAxle axle = ((PhysicsBogeyBlockEntityAccessor) bogey).simurailDerailToggle$getAxle(front);
                if (axle != null) {
                    axle.setCurrentPath(copy);
                }
            }
        }
    }

    private record DirectedStart(
        PhysicsBogeyAxle axle,
        TrackNode node1,
        TrackNode node2,
        TrackEdge edge,
        double posAlongEdge,
        double travelSign,
        Vec3 forwardWorldDir
    ) {}

    /**
     * Picks the physically foremost bogey axle along travelDir and resolves edge traversal direction.
     */
    @Nullable
    private static DirectedStart resolveForwardStart(TrackGraph graph, PhysicsBogeyGroup group, Vec3 travelDir) {
        PhysicsBogeyAxle bestAxle = null;
        double bestProj = Double.NEGATIVE_INFINITY;

        for (PhysicsBogeyBlockEntity bogey : group.bogeys) {
            for (boolean front : new boolean[]{true, false}) {
                PhysicsBogeyAxle axle = ((PhysicsBogeyBlockEntityAccessor) bogey).simurailDerailToggle$getAxle(front);
                if (axle == null) continue;
                PhysicsBogeyAxleAccessor acc = (PhysicsBogeyAxleAccessor) axle;
                TravellingPoint tp = acc.simurailDerailToggle$getTrackPoint();
                if (tp == null || tp.edge == null || tp.node1 == null || tp.node2 == null) continue;
                Vector3d pos = acc.simurailDerailToggle$getTrackAxleFrame().position;
                double proj = pos.x * travelDir.x + pos.y * travelDir.y + pos.z * travelDir.z;
                if (proj > bestProj) {
                    bestProj = proj;
                    bestAxle = axle;
                }
            }
        }

        if (bestAxle == null) return null;
        TravellingPoint tp = ((PhysicsBogeyAxleAccessor) bestAxle).simurailDerailToggle$getTrackPoint();
        Vec3 edgeDir = tp.edge.getDirectionAt(tp.position);
        if (edgeDir.dot(travelDir) >= 0.0) {
            return new DirectedStart(bestAxle, tp.node1, tp.node2, tp.edge, tp.position, 1.0, edgeDir.normalize());
        } else {
            TrackEdge revEdge = graph.getConnection(Couple.create(tp.node2, tp.node1));
            if (revEdge == null) {
                return new DirectedStart(bestAxle, tp.node1, tp.node2, tp.edge, tp.position, 1.0, edgeDir.normalize());
            }
            double revPos = Math.max(0.0, revEdge.getLength() - tp.position);
            return new DirectedStart(bestAxle, tp.node2, tp.node1, revEdge, revPos, -1.0, revEdge.getDirectionAt(revPos).normalize());
        }
    }

    private record PathResult(List<Couple<TrackNode>> path, GlobalStation station, double distance, double penalizedCost) {}

    private static boolean isSameEdgePair(@Nullable Couple<TrackNode> edgeKey, @Nullable TrackNode a, @Nullable TrackNode b) {
        if (edgeKey == null || a == null || b == null) return false;
        return (edgeKey.getFirst() == a && edgeKey.getSecond() == b)
            || (edgeKey.getFirst() == b && edgeKey.getSecond() == a);
    }

    private static Set<Couple<TrackNode>> collectOtherTrainEdges(PhysicsBogeyGroup selfGroup) {
        Set<Couple<TrackNode>> occupied = new HashSet<>();
        synchronized (BOGEYS) {
            for (PhysicsBogeyBlockEntity other : BOGEYS) {
                if (other.isRemoved()) continue;
                PhysicsBogeyGroup g = ((PhysicsBogeyBlockEntityAccessor) other).simurailDerailToggle$getGroup();
                if (g == null || g == selfGroup) continue;
                for (boolean front : new boolean[]{true, false}) {
                    PhysicsBogeyAxle axle = ((PhysicsBogeyBlockEntityAccessor) other).simurailDerailToggle$getAxle(front);
                    if (axle == null) continue;
                    TravellingPoint tp = ((PhysicsBogeyAxleAccessor) axle).simurailDerailToggle$getTrackPoint();
                    if (tp != null && tp.node1 != null && tp.node2 != null) {
                        occupied.add(Couple.create(tp.node1, tp.node2));
                        occupied.add(Couple.create(tp.node2, tp.node1));
                    }
                }
            }
        }
        return occupied;
    }

    private static boolean isSignalBoundaryBlocked(
        SignalBoundary sb,
        TrackNode secondNode,
        PhysicsBogeyGroup selfGroup,
        Map<UUID, Set<PhysicsBogeyGroup>> occupiedSignalGroups
    ) {
        boolean primary = sb.isPrimary(secondNode);
        SignalState sigState = sb.cachedStates.get(primary);
        boolean isCrossSignal = sb.types.get(primary) == SignalBlock.SignalType.CROSS_SIGNAL;
        if (sb.isForcedRed(secondNode)
            || sigState == SignalState.INVALID
            || (isCrossSignal && sigState == SignalState.RED)) {
            return true;
        }
        UUID groupId = sb.getGroup(secondNode);
        if (groupId != null) {
            SignalEdgeGroup edgeGroup = Create.RAILWAYS.signalEdgeGroups.get(groupId);
            if (edgeGroup instanceof SignalEdgeGroupExtension ext && ext.simurail$isOccupiedUnless(selfGroup)) {
                return true;
            }
            Set<PhysicsBogeyGroup> occ = occupiedSignalGroups.get(groupId);
            if (occ != null) {
                for (PhysicsBogeyGroup g : occ) {
                    if (g != selfGroup) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static double computeEdgePenalty(
        Couple<TrackNode> edgeKey,
        TrackNode secondNode,
        TrackEdge edge,
        PhysicsBogeyGroup selfGroup,
        Map<UUID, Set<PhysicsBogeyGroup>> occupiedSignalGroups,
        Set<Couple<TrackNode>> otherTrainEdges,
        @Nullable Map<Couple<TrackNode>, Integer> avoidedEdges
    ) {
        if ((avoidedEdges != null && avoidedEdges.containsKey(edgeKey))
            || otherTrainEdges.contains(edgeKey)) {
            return BLOCKED_EDGE_PENALTY;
        }
        EdgeData data = edge.getEdgeData();
        if (data != null && data.hasPoints()) {
            for (TrackEdgePoint pt : data.getPoints()) {
                if (pt instanceof SignalBoundary sb && sb.canNavigateVia(secondNode)) {
                    if (isSignalBoundaryBlocked(sb, secondNode, selfGroup, occupiedSignalGroups)) {
                        return BLOCKED_EDGE_PENALTY;
                    }
                }
            }
        }
        return 0.0;
    }

    private static double computePenalizedPathCost(
        TrackGraph graph,
        @Nullable List<Couple<TrackNode>> path,
        DirectedStart start,
        @Nullable GlobalStation targetStation,
        PhysicsBogeyGroup selfGroup,
        Map<UUID, Set<PhysicsBogeyGroup>> occupiedSignalGroups,
        Set<Couple<TrackNode>> otherTrainEdges,
        @Nullable Map<Couple<TrackNode>, Integer> avoidedEdges
    ) {
        if (path == null || path.isEmpty()) return Double.POSITIVE_INFINITY;
        int idx = -1;
        for (int i = 0; i < path.size(); i++) {
            Couple<TrackNode> step = path.get(i);
            if (step.getFirst() == start.node1 && step.getSecond() == start.node2) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return Double.POSITIVE_INFINITY;
        double cost = Math.max(0.0, start.edge.getLength() - start.posAlongEdge);
        for (int i = idx + 1; i < path.size(); i++) {
            Couple<TrackNode> step = path.get(i);
            TrackEdge e = graph.getConnection(step);
            if (e == null) return Double.POSITIVE_INFINITY;
            double len = e.getLength();
            if (i == path.size() - 1 && targetStation != null && targetStation.edgeLocation != null) {
                double stPos = targetStation.getLocationOn(e);
                if (stPos >= 0.0 && stPos <= len + 0.5) {
                    len = Math.max(0.0, stPos);
                }
            }
            cost += len + computeEdgePenalty(step, step.getSecond(), e, selfGroup, occupiedSignalGroups, otherTrainEdges, avoidedEdges);
        }
        return cost;
    }

    private static boolean matchesStation(GlobalStation station, @Nullable String regex, @Nullable String rawFilter) {
        if (station == null || station.name == null) return false;
        if (regex != null && !regex.isEmpty()) {
            try {
                if (Pattern.compile(regex).matcher(station.name).matches()) return true;
            } catch (Throwable ignored) {}
        }
        if (rawFilter != null && !rawFilter.isEmpty()) {
            return station.name.equalsIgnoreCase(rawFilter) || station.name.contains(rawFilter);
        }
        return false;
    }

    @Nullable
    private static PathResult planForwardRoute(
        TrackGraph graph,
        DirectedStart start,
        @Nullable UUID skipImmediateDepartedId,
        @Nullable String filterRegex,
        @Nullable String rawFilter,
        PhysicsBogeyGroup selfGroup,
        Map<UUID, Set<PhysicsBogeyGroup>> occupiedSignalGroups,
        Set<Couple<TrackNode>> otherTrainEdges,
        @Nullable Map<Couple<TrackNode>, Integer> avoidedEdges
    ) {
        Collection<GlobalStation> allStations = graph.getPoints(EdgePointType.STATION);
        List<GlobalStation> candidates = new ArrayList<>();
        for (GlobalStation st : allStations) {
            if (matchesStation(st, filterRegex, rawFilter)) {
                candidates.add(st);
            }
        }
        if (candidates.isEmpty()) return null;
        return findAStarPath(
            graph, start, candidates, skipImmediateDepartedId,
            selfGroup, occupiedSignalGroups, otherTrainEdges, avoidedEdges
        );
    }

    private static final class AStarNode {
        final TrackNode prev;
        final TrackNode curr;
        final TrackEdge edge;
        final double realG;
        final double penG;
        final double f;
        @Nullable
        final AStarNode parent;

        AStarNode(TrackNode prev, TrackNode curr, TrackEdge edge, double realG, double penG, double f, @Nullable AStarNode parent) {
            this.prev = prev;
            this.curr = curr;
            this.edge = edge;
            this.realG = realG;
            this.penG = penG;
            this.f = f;
            this.parent = parent;
        }
    }

    @Nullable
    private static PathResult findAStarPath(
        TrackGraph graph,
        DirectedStart start,
        List<GlobalStation> targets,
        @Nullable UUID skipImmediateDepartedId,
        PhysicsBogeyGroup selfGroup,
        Map<UUID, Set<PhysicsBogeyGroup>> occupiedSignalGroups,
        Set<Couple<TrackNode>> otherTrainEdges,
        @Nullable Map<Couple<TrackNode>, Integer> avoidedEdges
    ) {
        List<Vec3> targetPositions = new ArrayList<>(targets.size());
        for (GlobalStation st : targets) {
            if (st.edgeLocation != null && st.edgeLocation.getFirst() != null) {
                targetPositions.add(st.edgeLocation.getFirst().getLocation());
            }
        }
        if (targetPositions.isEmpty()) return null;

        PriorityQueue<AStarNode> open = new PriorityQueue<>(Comparator.comparingDouble(n -> n.f));
        Map<Couple<TrackNode>, Double> bestPenG = new HashMap<>();

        Couple<TrackNode> firstKey = Couple.create(start.node1, start.node2);
        double firstRemaining = Math.max(0.0, start.edge.getLength() - start.posAlongEdge);
        AStarNode root = new AStarNode(start.node1, start.node2, start.edge, firstRemaining, firstRemaining, firstRemaining + minHeuristic(start.node2, targetPositions), null);

        // If target is directly ahead on start edge (and NOT the station we just departed from within 8m!)
        GlobalStation immediate = checkStationOnEdge(
            start.node1, start.node2, start.edge, targets, start.posAlongEdge - 0.5, skipImmediateDepartedId, start.posAlongEdge, true
        );
        if (immediate != null) {
            double stLoc = immediate.getLocationOn(start.edge);
            double dist = Math.max(0.0, stLoc - start.posAlongEdge);
            return new PathResult(List.of(firstKey), immediate, dist, dist);
        }

        open.add(root);
        bestPenG.put(firstKey, firstRemaining);
        PathResult bestGoal = null;

        int expansions = 0;
        while (!open.isEmpty() && expansions++ < 4096) {
            AStarNode cur = open.poll();
            if (bestGoal != null && cur.f >= bestGoal.penalizedCost - 1.0E-4) {
                break;
            }
            Double known = bestPenG.get(Couple.create(cur.prev, cur.curr));
            if (known != null && cur.penG > known + 1.0E-4) continue;

            Map<TrackNode, TrackEdge> conns = graph.getConnectionsFrom(cur.curr);
            if (conns == null || conns.isEmpty()) continue;

            for (Map.Entry<TrackNode, TrackEdge> e : conns.entrySet()) {
                TrackNode nextNode = e.getKey();
                TrackEdge nextEdge = e.getValue();
                if (nextNode == null || nextEdge == null) continue;
                if (!cur.edge.canTravelTo(nextEdge)) continue;

                Couple<TrackNode> edgeKey = Couple.create(cur.curr, nextNode);
                double penalty = computeEdgePenalty(
                    edgeKey, nextNode, nextEdge, selfGroup, occupiedSignalGroups, otherTrainEdges, avoidedEdges
                );

                boolean isFirstHop = (cur.parent == null && cur.realG < DEPART_CLEAR_DISTANCE);
                GlobalStation hit = checkStationOnEdge(
                    cur.curr, nextNode, nextEdge, targets, -0.5,
                    isFirstHop ? skipImmediateDepartedId : null,
                    0.0, false
                );
                if (hit != null) {
                    double stPos = hit.getLocationOn(nextEdge);
                    double totalDist = cur.realG + Math.max(0.0, stPos);
                    if (skipImmediateDepartedId != null && skipImmediateDepartedId.equals(hit.id) && totalDist < DEPART_CLEAR_DISTANCE) {
                        // Ignore immediate departed station on loop exit; keep traversing forward
                    } else {
                        double goalPen = cur.penG + Math.max(0.0, stPos) + penalty;
                        if (bestGoal == null || goalPen < bestGoal.penalizedCost) {
                            List<Couple<TrackNode>> foundPath = reconstructPath(cur, edgeKey);
                            bestGoal = new PathResult(foundPath, hit, totalDist, goalPen);
                        }
                    }
                }

                double edgeLen = nextEdge.getLength();
                double nextRealG = cur.realG + edgeLen;
                double nextPenG = cur.penG + edgeLen + penalty;
                Double oldPenG = bestPenG.get(edgeKey);
                if (oldPenG == null || nextPenG < oldPenG - 1.0E-4) {
                    bestPenG.put(edgeKey, nextPenG);
                    double f = nextPenG + minHeuristic(nextNode, targetPositions);
                    open.add(new AStarNode(cur.curr, nextNode, nextEdge, nextRealG, nextPenG, f, cur));
                }
            }
        }
        return bestGoal;
    }

    private static double minHeuristic(TrackNode node, List<Vec3> targets) {
        Vec3 p = node.getLocation().getLocation();
        double min = Double.POSITIVE_INFINITY;
        for (Vec3 t : targets) {
            double d = p.distanceTo(t);
            if (d < min) min = d;
        }
        return min;
    }

    @Nullable
    private static GlobalStation checkStationOnEdge(
        TrackNode n1,
        TrackNode n2,
        TrackEdge edge,
        List<GlobalStation> targets,
        double minPosOnEdge,
        @Nullable UUID skipDepartedId,
        double refPos,
        boolean checkCloseSkip
    ) {
        EdgeData data = edge.getEdgeData();
        if (data == null || !data.hasPoints()) return null;
        for (TrackEdgePoint pt : data.getPoints()) {
            if (pt instanceof GlobalStation st && targets.contains(st)) {
                if (st.isPrimary(n2) && !st.assembling) {
                    double loc = st.getLocationOn(edge);
                    if (loc >= minPosOnEdge) {
                        if (checkCloseSkip && skipDepartedId != null && skipDepartedId.equals(st.id) && Math.abs(loc - refPos) < DEPART_CLEAR_DISTANCE) {
                            continue;
                        }
                        return st;
                    }
                }
            }
        }
        return null;
    }

    private static double checkStationBehindAxle(
        TrackGraph graph,
        DirectedStart start,
        GlobalStation targetStation,
        double maxBackDist
    ) {
        TravellingPoint axleTp = ((PhysicsBogeyAxleAccessor) start.axle).simurailDerailToggle$getTrackPoint();
        if (axleTp == null || axleTp.edge == null) return -1.0;

        // Walk backward cleanly along opposite direction of start (node2 -> node1)
        TrackEdge revEdge = graph.getConnection(Couple.create(start.node2, start.node1));
        TravellingPoint backProbe;
        double signedBack;
        if (revEdge != null) {
            double revPos = Math.max(0.0, revEdge.getLength() - start.posAlongEdge);
            backProbe = new TravellingPoint(start.node2, start.node1, revEdge, revPos, axleTp.upsideDown);
            signedBack = maxBackDist;
        } else {
            backProbe = new TravellingPoint(axleTp.node1, axleTp.node2, axleTp.edge, axleTp.position, axleTp.upsideDown);
            signedBack = -start.travelSign * maxBackDist;
        }

        final double[] hitDist = {-1.0};
        backProbe.travel(
            graph,
            signedBack,
            start.axle.steer(backProbe),
            (dist, pair) -> {
                TrackEdgePoint pt = pair.getFirst();
                if (pt == targetStation) {
                    hitDist[0] = Math.abs(dist);
                    return true;
                }
                return false;
            },
            backProbe.ignoreTurns(),
            c -> true
        );
        return hitDist[0];
    }

    private static List<Couple<TrackNode>> reconstructPath(AStarNode tail, Couple<TrackNode> finalEdge) {
        List<Couple<TrackNode>> reversed = new ArrayList<>();
        reversed.add(finalEdge);
        AStarNode c = tail;
        while (c != null) {
            reversed.add(Couple.create(c.prev, c.curr));
            c = c.parent;
        }
        Collections.reverse(reversed);
        return reversed;
    }

    private record AheadScan(
        double stationDist,
        double redSignalDist,
        @Nullable Couple<TrackNode> redSignalEdge,
        double endOfTrackDist,
        double obstacleDist,
        @Nullable Couple<TrackNode> obstacleEdge,
        double minCurveLimitMps,
        double minCurveDist
    ) {}

    private record ObstacleHit(double dist, @Nullable Couple<TrackNode> edge) {
        static final ObstacleHit NONE = new ObstacleHit(-1.0, null);
    }

    /**
     * Scans ahead using Create + Simurail's native TravellingPoint.travel() along the planned path.
     * Detects all signal red/occupied conditions identically to Create trains & Simurail probes.
     */
    private static AheadScan scanAheadViaTravellingPoint(
        ServerLevel callerLevel,
        TrackGraph graph,
        DirectedStart start,
        List<Couple<TrackNode>> path,
        @Nullable GlobalStation targetStation,
        @Nullable UUID departedStationId,
        PhysicsBogeyGroup selfGroup,
        Map<UUID, Set<PhysicsBogeyGroup>> occupiedSignalGroups,
        double maxDist
    ) {
        TravellingPoint axleTp = ((PhysicsBogeyAxleAccessor) start.axle).simurailDerailToggle$getTrackPoint();
        if (axleTp == null || axleTp.edge == null) {
            return new AheadScan(-1.0, -1.0, null, -1.0, -1.0, null, -1.0, -1.0);
        }

        // Always initialize TravellingPoint facing forward along (start.node1 -> start.node2, start.edge) with +maxDist
        // so forward == true is guaranteed at every node transition and switch along the A* route.
        TravellingPoint probe = new TravellingPoint(start.node1, start.node2, start.edge, start.posAlongEdge, axleTp.upsideDown);
        double signedScan = maxDist;

        TravellingPoint.ITrackSelector selector = createPathSelector(probe, path, start.axle.steer(probe));

        final double[] stationDist = {-1.0};
        final double[] redSignalDist = {-1.0};
        @SuppressWarnings("unchecked")
        final Couple<TrackNode>[] redSignalEdge = new Couple[1];
        final double[] bufferDist = {-1.0};
        final double[] minCurveLimit = {-1.0};
        final double[] minCurveDist = {-1.0};

        TravellingPoint.IEdgePointListener edgeListener = (dist, pair) -> {
            TrackEdgePoint pt = pair.getFirst();
            Couple<TrackNode> edgeNodes = pair.getSecond();
            TrackNode secondNode = edgeNodes.getSecond();
            double d = Math.abs(dist);

            if (pt instanceof GlobalStation st && targetStation != null && st == targetStation) {
                if (!st.isPrimary(secondNode) || st.assembling) {
                    return false;
                }
                if (departedStationId != null && departedStationId.equals(st.id) && d < DEPART_CLEAR_DISTANCE) {
                    return false;
                }
                if (stationDist[0] < 0.0 || d < stationDist[0]) {
                    stationDist[0] = d;
                }
            } else if (pt instanceof SignalBoundary sb && sb.canNavigateVia(secondNode)) {
                if (d < 0.25) {
                    return false;
                }
                if (isSignalBoundaryBlocked(sb, secondNode, selfGroup, occupiedSignalGroups)
                    && (redSignalDist[0] < 0.0 || d < redSignalDist[0])) {
                    redSignalDist[0] = d;
                    redSignalEdge[0] = edgeNodes;
                }
            } else if (pt != null && "railways:buffer".equals(pt.getType().getId().toString())) {
                if (bufferDist[0] < 0.0 || d < bufferDist[0]) {
                    bufferDist[0] = d;
                }
                return true;
            }
            return false;
        };

        TravellingPoint.ITurnListener turnListener = (dist, edge) -> {
            if (edge != null && edge.isTurn() && edge.getTurn() != null) {
                double lim = estimateBezierTurnSpeedLimit(edge.getTurn());
                double d = Math.abs(dist);
                if (lim > 0.0 && (minCurveLimit[0] < 0.0 || lim < minCurveLimit[0])) {
                    minCurveLimit[0] = lim;
                    minCurveDist[0] = d;
                }
            }
        };

        double traveled = probe.travel(graph, signedScan, selector, edgeListener, turnListener, c -> true);
        double endDist = bufferDist[0];
        if (stationDist[0] >= 0.0 && endDist >= stationDist[0] - 0.5) {
            endDist = -1.0;
        }
        if (probe.blocked) {
            double blockedDist = Math.abs(traveled);
            // Ignore discontinuity beyond destination station
            if (stationDist[0] < 0.0 || blockedDist < stationDist[0] - 0.5) {
                endDist = (endDist < 0.0) ? blockedDist : Math.min(endDist, blockedDist);
            }
        }

        double obstacleRange = Math.min(maxDist, 480.0);
        if (stationDist[0] >= 0.0) {
            obstacleRange = Math.min(obstacleRange, Math.max(16.0, stationDist[0] + 3.0));
        }
        ObstacleHit obstacleHit = scanPhysicalObstacleAhead(
            callerLevel, graph, start, path, selfGroup, obstacleRange
        );

        return new AheadScan(
            stationDist[0], redSignalDist[0], redSignalEdge[0],
            endDist, obstacleHit.dist(), obstacleHit.edge(),
            minCurveLimit[0], minCurveDist[0]
        );
    }

    private static TravellingPoint.ITrackSelector createPathSelector(
        TravellingPoint targetProbe,
        List<Couple<TrackNode>> path,
        TravellingPoint.ITrackSelector fallbackSelector
    ) {
        return (g, pair) -> {
            boolean forward = pair.getFirst();
            List<Map.Entry<TrackNode, TrackEdge>> exits = pair.getSecond();
            if (exits.isEmpty()) return null;
            if (exits.size() == 1) return exits.get(0);
            if (!path.isEmpty()) {
                TrackNode currentAt = forward ? targetProbe.node2 : targetProbe.node1;
                TrackNode prevAt = forward ? targetProbe.node1 : targetProbe.node2;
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
                // Secondary match: any path step starting from currentAt
                for (Couple<TrackNode> step : path) {
                    if (step.getFirst() == currentAt) {
                        for (Map.Entry<TrackNode, TrackEdge> candidate : exits) {
                            if (candidate.getKey() == step.getSecond()) {
                                return candidate;
                            }
                        }
                    }
                }
            }
            return fallbackSelector.apply(g, pair);
        };
    }

    private static ObstacleHit scanPhysicalObstacleAhead(
        ServerLevel callerLevel,
        TrackGraph graph,
        DirectedStart start,
        List<Couple<TrackNode>> path,
        PhysicsBogeyGroup selfGroup,
        double scanRange
    ) {
        MinecraftServer server = callerLevel.getServer();
        ServerLevel worldLevel = (server != null && start.node1 != null && start.node1.getLocation() != null)
            ? server.getLevel(start.node1.getLocation().getDimension())
            : null;
        if (worldLevel == null) return ObstacleHit.NONE;

        TravellingPoint axleTp = ((PhysicsBogeyAxleAccessor) start.axle).simurailDerailToggle$getTrackPoint();
        if (axleTp == null || start.edge == null) return ObstacleHit.NONE;

        List<Vec3> otherBogeyPositions = new ArrayList<>();
        synchronized (BOGEYS) {
            for (PhysicsBogeyBlockEntity other : BOGEYS) {
                if (other.isRemoved()) continue;
                PhysicsBogeyGroup g = ((PhysicsBogeyBlockEntityAccessor) other).simurailDerailToggle$getGroup();
                if (g == null || g == selfGroup) continue;
                Level bLvl = other.getLevel();
                if (bLvl == null || !bLvl.dimension().equals(worldLevel.dimension())) continue;
                otherBogeyPositions.add(Sable.HELPER.projectOutOfSubLevel(bLvl, Vec3.atCenterOf(other.getBlockPos())));
            }
        }

        TravellingPoint obsProbe = new TravellingPoint(start.node1, start.node2, start.edge, start.posAlongEdge, axleTp.upsideDown);
        TravellingPoint.ITrackSelector obsSelector = createPathSelector(obsProbe, path, start.axle.steer(obsProbe));
        double walked = 0.0;
        double[] latOffsets = {0.0, -0.95, 0.95};
        long[] lastLaneCols = {Long.MIN_VALUE, Long.MIN_VALUE, Long.MIN_VALUE};

        // Small nose offset (0.5m) so close obstacles inside 3.0m remain visible and never create a brake-release blind spot
        double initialAdvance = obsProbe.travel(graph, 0.5, obsSelector, (d, p) -> false, obsProbe.ignoreTurns(), c -> true);
        walked += Math.abs(initialAdvance);
        if (obsProbe.blocked || walked < 0.4) {
            return ObstacleHit.NONE;
        }

        while (walked <= scanRange) {
            if (obsProbe.edge != null) {
                double edgeLen = Math.max(0.01, obsProbe.edge.getLength());
                Vec3 trackPos = obsProbe.edge.getPosition(null, Mth.clamp(obsProbe.position / edgeLen, 0.0, 1.0));
                Couple<TrackNode> curEdgeKey = (obsProbe.node1 != null && obsProbe.node2 != null)
                    ? Couple.create(obsProbe.node1, obsProbe.node2)
                    : null;

                for (Vec3 otherPos : otherBogeyPositions) {
                    double dx = trackPos.x - otherPos.x;
                    double dz = trackPos.z - otherPos.z;
                    double dy = Math.abs(trackPos.y - otherPos.y);
                    if (dx * dx + dz * dz <= 3.0 * 3.0 && dy <= 2.8) {
                        return new ObstacleHit(walked, curEdgeKey);
                    }
                }

                Vec3 tangent = obsProbe.edge.getDirectionAt(obsProbe.position);
                double latX = -tangent.z;
                double latZ = tangent.x;
                double latLen = Math.hypot(latX, latZ);
                if (latLen > 1.0E-4) {
                    latX /= latLen;
                    latZ /= latLen;
                } else {
                    latX = 1.0;
                    latZ = 0.0;
                }

                boolean diagonal = Math.abs(latX) < 0.88 && Math.abs(latZ) < 0.88;
                double diagScale = diagonal ? 1.25 : 1.0;

                for (int lane = 0; lane < latOffsets.length; lane++) {
                    double off = latOffsets[lane] * diagScale;
                    double sampleX = trackPos.x + latX * off;
                    double sampleZ = trackPos.z + latZ * off;
                    BlockPos basePos = BlockPos.containing(sampleX, trackPos.y + 0.35, sampleZ);
                    long packed = basePos.asLong();
                    if (packed == lastLaneCols[lane]) {
                        continue;
                    }
                    lastLaneCols[lane] = packed;
                    if (isBlockingTrackBlock(worldLevel, basePos, trackPos.y)) {
                        return new ObstacleHit(walked, curEdgeKey);
                    }
                    BlockPos midPos = basePos.above();
                    if (isBlockingTrackBlock(worldLevel, midPos, trackPos.y)) {
                        return new ObstacleHit(walked, curEdgeKey);
                    }
                    BlockPos topPos = midPos.above();
                    if (isBlockingTrackBlock(worldLevel, topPos, trackPos.y)) {
                        return new ObstacleHit(walked, curEdgeKey);
                    }
                }
            }
            double step = (walked < 160.0) ? 0.85 : 1.15;
            double delta = obsProbe.travel(graph, step, obsSelector, (d, p) -> false, obsProbe.ignoreTurns(), c -> true);
            double adv = Math.abs(delta);
            if (adv < 0.05 || obsProbe.blocked) {
                break;
            }
            walked += adv;
        }
        return ObstacleHit.NONE;
    }

    private static boolean isBlockingTrackBlock(ServerLevel level, BlockPos pos, double trackY) {
        if (!level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || !state.blocksMotion()) return false;
        if (state.is(BlockTags.RAILS) || state.getBlock() instanceof ITrackBlock) return false;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (id != null) {
            String p = id.getPath();
            if (p.contains("track") || p.contains("rail") || p.contains("signal")
                || p.contains("station") || p.contains("bogey") || p.contains("buffer")
                || p.contains("catenary") || p.contains("wire") || p.contains("girder")
                || p.contains("pole") || p.contains("bracket") || p.contains("cantilever")
                || p.contains("insulator")) {
                return false;
            }
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) return false;
        double spanX = shape.max(Direction.Axis.X) - shape.min(Direction.Axis.X);
        double spanZ = shape.max(Direction.Axis.Z) - shape.min(Direction.Axis.Z);
        double spanY = shape.max(Direction.Axis.Y) - shape.min(Direction.Axis.Y);
        if (spanX < 0.55 || spanZ < 0.55 || spanY < 0.65) {
            return false;
        }
        double minY = pos.getY() + shape.min(Direction.Axis.Y);
        double maxY = pos.getY() + shape.max(Direction.Axis.Y);
        return maxY > trackY + 0.30 && minY < trackY + 2.85;
    }

    private static double estimateBezierTurnSpeedLimit(BezierConnection turn) {
        try {
            double radius = turn.getRadius();
            double k = (radius > 0.5 && Double.isFinite(radius)) ? (1.0 / radius) : 0.0;
            if (k < 1.0E-5) {
                double len = Math.max(1.0, turn.getLength());
                Vec3 p0 = turn.getPosition(0.15);
                Vec3 p1 = turn.getPosition(0.50);
                Vec3 p2 = turn.getPosition(0.85);
                Vec3 v1 = p1.subtract(p0);
                Vec3 v2 = p2.subtract(p1);
                Vec3 v3 = p2.subtract(p0);
                double d1 = v1.length();
                double d2 = v2.length();
                double d3 = v3.length();
                if (d1 < 0.1 || d2 < 0.1 || d3 < 0.1) return -1.0;

                double cross = v1.cross(v2).length();
                k = (2.0 * cross) / (d1 * d2 * d3);
                if (k < 1.0E-5 && len > 2.0) {
                    double cos = Mth.clamp(v1.normalize().dot(v2.normalize()), -1.0, 1.0);
                    double angle = Math.acos(cos);
                    k = angle / (len * 0.5);
                }
            }
            if (k < 1.0E-5) return -1.0;

            TrackMaterial mat = turn.getMaterial();
            TrackTypeEntry entry = TrackTypeEntries.getEntry(mat);
            double latFactor = entry.lateralMaxSpeedFactor().getAsDouble();
            if (latFactor > 0.0 && Double.isFinite(latFactor)) {
                return Math.sqrt(latFactor / k);
            }
        } catch (Throwable ignored) {}
        return -1.0;
    }
}
