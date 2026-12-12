package com.awa.simurailderail;

import com.awa.simurailderail.mixin.PhysicsBogeyBlockEntityAccessor;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyAxle;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyGroup;
import com.crystaelix.simurail.extension.SignalEdgeGroupExtension;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.signal.SignalBoundary;
import com.simibubi.create.content.trains.signal.SignalEdgeGroup;
import com.simibubi.create.content.trains.signal.TrackEdgePoint;
import com.simibubi.create.content.trains.station.GlobalStation;
import dev.ryanhcode.sable.Sable;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Vector3dc;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Mod(SimurailDerailToggle.MOD_ID)
public class SimurailDerailToggle {
    public static final String MOD_ID = "simurail_derail_toggle";

    public static final int ACTION_TOGGLE_DERAIL = 0;
    public static final int ACTION_HOTKEY_TOGGLE_DERAIL = 1;
    public static final int ACTION_CYCLE_TOLERANCE = 2;
    public static final int ACTION_CYCLE_ADHESION = 3;

    private static final int[] TOLERANCE_PRESETS = {0, 200, 300, 500};
    private static final int[] ADHESION_PRESETS = {100, 200, 300, 500, 0};

    private static final double RIDING_SEARCH_RANGE_SQ = 48.0 * 48.0;
    private static final double WALKING_NEAR_RANGE_SQ = 18.0 * 18.0;
    private static final long BOGEY_SAMPLE_TTL_MS = 600L;

    /**
     * Thread-safe cached flags read by Sable physics threads.
     */
    public static final ThreadLocal<Boolean> DERAIL_BYPASS = ThreadLocal.withInitial(() -> Boolean.FALSE);
    public static volatile boolean speedDerailmentEnabled = false;
    public static volatile int derailTolerancePercent = 0;
    public static volatile int adhesionPercent = 100;

    private record BogeyTelemetrySample(int ratioPercent, boolean protectedInfinite, float speedMps,
                                        float aheadLimitMps, float aheadCurveDist, long timestampMs) {}
    private record AheadProbeResult(float discontinuityDist, float redSignalDist, float stationDist, String stationName) {
        static final AheadProbeResult EMPTY = new AheadProbeResult(-1.0f, -1.0f, -1.0f, "");
    }
    private record SentTelemetry(int ratioPercent, boolean protectedInfinite, float speedMps,
                                 float aheadLimitMps, float aheadCurveDist, float worldDistMeters,
                                 float discontinuityDist, float redSignalDist, float stationDist,
                                 String stationName, long timestampMs) {}

    private static final Map<PhysicsBogeyBlockEntity, BogeyTelemetrySample> ACTIVE_TELEMETRY = new ConcurrentHashMap<>();
    private static final Map<UUID, SentTelemetry> LAST_SENT_TELEMETRY = new ConcurrentHashMap<>();
    private static int serverTickCounter = 0;

    public static final GameRules.Key<GameRules.BooleanValue> RULE_SPEED_DERAILMENT =
            GameRules.register(
                    "simurailSpeedDerailment",
                    GameRules.Category.MISC,
                    GameRules.BooleanValue.create(false, (server, value) -> {
                        speedDerailmentEnabled = value.get();
                        syncToAll();
                    })
            );

    public static final GameRules.Key<GameRules.IntegerValue> RULE_DERAIL_TOLERANCE =
            GameRules.register(
                    "simurailDerailTolerance",
                    GameRules.Category.MISC,
                    GameRules.IntegerValue.create(0, (server, value) -> {
                        derailTolerancePercent = Math.max(0, value.get());
                        syncToAll();
                    })
            );

    public static final GameRules.Key<GameRules.IntegerValue> RULE_ADHESION_PERCENT =
            GameRules.register(
                    "simurailAdhesionPercent",
                    GameRules.Category.MISC,
                    GameRules.IntegerValue.create(100, (server, value) -> {
                        adhesionPercent = Math.max(0, value.get());
                        syncToAll();
                    })
            );

    public SimurailDerailToggle(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        modEventBus.addListener(this::registerPayloads);
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLogin);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLogout);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
    }

    /**
     * 速度阶梯前瞻距离（同时驱动前方弯道限速、车站距离、红灯与断轨探测）：
     * 确保哪怕 300+ km/h 高速也有约 8~12 秒的充裕提示时间。
     */
    public static double computeDynamicScanRange(double speedMps) {
        if (speedMps >= 85.0) {
            return 900.0;
        }
        if (speedMps >= 55.0) {
            return 640.0;
        }
        if (speedMps >= 30.0) {
            return 420.0;
        }
        if (speedMps >= 15.0) {
            return 240.0;
        }
        return 120.0;
    }

    public static void recordBogeyTelemetry(PhysicsBogeyBlockEntity bogey, int ratioPercent, boolean protectedInfinite,
                                            float speedMps, float aheadLimitMps, float aheadCurveDist) {
        ACTIVE_TELEMETRY.put(bogey, new BogeyTelemetrySample(
                ratioPercent, protectedInfinite, speedMps, aheadLimitMps, aheadCurveDist, System.currentTimeMillis()
        ));
    }

    private static void syncToAll() {
        PacketDistributor.sendToAllPlayers(new SyncDerailPayload(
                speedDerailmentEnabled,
                derailTolerancePercent,
                adhesionPercent
        ));
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("6");
        registrar.playToServer(
                ToggleDerailPayload.TYPE,
                ToggleDerailPayload.STREAM_CODEC,
                this::handleToggleOnServer
        );
        registrar.playToClient(
                SyncDerailPayload.TYPE,
                SyncDerailPayload.STREAM_CODEC,
                ClientHandler::handleSyncOnClient
        );
        registrar.playToClient(
                TrainTelemetryPayload.TYPE,
                TrainTelemetryPayload.STREAM_CODEC,
                ClientHandler::handleTelemetryOnClient
        );
    }

    private void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        GameRules rules = server.getGameRules();
        speedDerailmentEnabled = rules.getBoolean(RULE_SPEED_DERAILMENT);
        derailTolerancePercent = Math.max(0, rules.getInt(RULE_DERAIL_TOLERANCE));
        adhesionPercent = Math.max(0, rules.getInt(RULE_ADHESION_PERCENT));
        ACTIVE_TELEMETRY.clear();
        LAST_SENT_TELEMETRY.clear();
    }

    private void onServerStopping(ServerStoppingEvent event) {
        ACTIVE_TELEMETRY.clear();
        LAST_SENT_TELEMETRY.clear();
    }

    private void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            GameRules rules = player.server.getGameRules();
            speedDerailmentEnabled = rules.getBoolean(RULE_SPEED_DERAILMENT);
            derailTolerancePercent = Math.max(0, rules.getInt(RULE_DERAIL_TOLERANCE));
            adhesionPercent = Math.max(0, rules.getInt(RULE_ADHESION_PERCENT));
            PacketDistributor.sendToPlayer(player, new SyncDerailPayload(
                    speedDerailmentEnabled,
                    derailTolerancePercent,
                    adhesionPercent
            ));
        }
    }

    private void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_SENT_TELEMETRY.remove(event.getEntity().getUUID());
    }

    private void onServerTick(ServerTickEvent.Post event) {
        if (++serverTickCounter % 4 != 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!ACTIVE_TELEMETRY.isEmpty()) {
            Iterator<Map.Entry<PhysicsBogeyBlockEntity, BogeyTelemetrySample>> it = ACTIVE_TELEMETRY.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<PhysicsBogeyBlockEntity, BogeyTelemetrySample> entry = it.next();
                BlockEntity be = (BlockEntity) (Object) entry.getKey();
                if (be.isRemoved() || now - entry.getValue().timestampMs() > BOGEY_SAMPLE_TTL_MS) {
                    it.remove();
                }
            }
        }

        MinecraftServer server = event.getServer();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean passenger = player.isPassenger();
            double maxRangeSq = passenger ? RIDING_SEARCH_RANGE_SQ : WALKING_NEAR_RANGE_SQ;

            PhysicsBogeyBlockEntity bestBogey = null;
            int bestRatio = 0;
            boolean bestProtected = false;
            float bestSpeed = 0.0f;
            float bestAheadLimit = -1.0f;
            float bestAheadCurveDist = -1.0f;
            double bestDistSq = Double.MAX_VALUE;

            if (!ACTIVE_TELEMETRY.isEmpty()) {
                Vec3 playerPos = player.position();
                for (Map.Entry<PhysicsBogeyBlockEntity, BogeyTelemetrySample> entry : ACTIVE_TELEMETRY.entrySet()) {
                    PhysicsBogeyBlockEntity bogey = entry.getKey();
                    Level bogeyLevel = ((BlockEntity) (Object) bogey).getLevel();
                    if (bogeyLevel == null || !bogeyLevel.dimension().equals(player.level().dimension())) {
                        continue;
                    }
                    Vector3dc localCenter = ((PhysicsBogeyBlockEntityAccessor) (Object) bogey).simurailDerailToggle$getLocalCenter();
                    Vec3 worldCenter = Sable.HELPER.projectOutOfSubLevel(
                            bogeyLevel,
                            new Vec3(localCenter.x(), localCenter.y(), localCenter.z())
                    );
                    double distSq = worldCenter.distanceToSqr(playerPos);
                    if (distSq <= maxRangeSq) {
                        BogeyTelemetrySample s = entry.getValue();
                        boolean better = bestBogey == null
                                || s.ratioPercent() > bestRatio
                                || (s.ratioPercent() == bestRatio && s.speedMps() > bestSpeed + 0.1f)
                                || (s.ratioPercent() == bestRatio && Math.abs(s.speedMps() - bestSpeed) <= 0.1f && distSq < bestDistSq);
                        if (better) {
                            bestBogey = bogey;
                            bestRatio = s.ratioPercent();
                            bestProtected = s.protectedInfinite();
                            bestSpeed = s.speedMps();
                            bestAheadLimit = s.aheadLimitMps();
                            bestAheadCurveDist = s.aheadCurveDist();
                            bestDistSq = distSq;
                        }
                    }
                }
            }

            UUID uuid = player.getUUID();
            SentTelemetry prev = LAST_SENT_TELEMETRY.get(uuid);
            if (bestBogey != null) {
                float worldDist = (float) Math.sqrt(bestDistSq);
                double scanDist = computeDynamicScanRange(bestSpeed);
                AheadProbeResult ahead = scanAheadTrack(bestBogey, scanDist);
                boolean changed = prev == null
                        || prev.ratioPercent() != bestRatio
                        || prev.protectedInfinite() != bestProtected
                        || Math.abs(prev.speedMps() - bestSpeed) >= 0.05f
                        || Math.abs(prev.aheadLimitMps() - bestAheadLimit) >= 0.05f
                        || Math.abs(prev.aheadCurveDist() - bestAheadCurveDist) >= 1.0f
                        || Math.abs(prev.worldDistMeters() - worldDist) >= 0.5f
                        || Math.abs(prev.discontinuityDist() - ahead.discontinuityDist()) >= 0.5f
                        || Math.abs(prev.redSignalDist() - ahead.redSignalDist()) >= 0.5f
                        || Math.abs(prev.stationDist() - ahead.stationDist()) >= 0.5f
                        || !prev.stationName().equals(ahead.stationName())
                        || now - prev.timestampMs() >= 400L;
                if (changed) {
                    PacketDistributor.sendToPlayer(player, new TrainTelemetryPayload(
                            true, bestRatio, bestProtected, bestSpeed, bestAheadLimit, bestAheadCurveDist, worldDist,
                            ahead.discontinuityDist(), ahead.redSignalDist(), ahead.stationDist(), ahead.stationName()
                    ));
                    LAST_SENT_TELEMETRY.put(uuid, new SentTelemetry(
                            bestRatio, bestProtected, bestSpeed, bestAheadLimit, bestAheadCurveDist, worldDist,
                            ahead.discontinuityDist(), ahead.redSignalDist(), ahead.stationDist(), ahead.stationName(), now
                    ));
                }
            } else if (prev != null) {
                PacketDistributor.sendToPlayer(player, new TrainTelemetryPayload(
                        false, 0, false, 0.0f, -1.0f, -1.0f, 999.0f, -1.0f, -1.0f, -1.0f, ""
                ));
                LAST_SENT_TELEMETRY.remove(uuid);
            }
        }
    }

    private static AheadProbeResult scanAheadTrack(PhysicsBogeyBlockEntity bogey, double scanDistance) {
        try {
            PhysicsBogeyBlockEntityAccessor accessor = (PhysicsBogeyBlockEntityAccessor) (Object) bogey;
            PhysicsBogeyAxle front = accessor.simurailDerailToggle$getAxle(true);
            PhysicsBogeyAxle back = accessor.simurailDerailToggle$getAxle(false);
            if (front == null) {
                return AheadProbeResult.EMPTY;
            }
            PhysicsBogeyAxle lead = (back != null && back.isCurrentFront()) ? back : front;
            TrackGraph graph = lead.getTrackGraph();
            TravellingPoint tp = lead.getTrackPoint();
            if (graph == null || tp == null || tp.node1 == null || tp.node2 == null || tp.edge == null) {
                return AheadProbeResult.EMPTY;
            }

            TravellingPoint probe = new TravellingPoint(tp.node1, tp.node2, tp.edge, tp.position, tp.upsideDown);
            PhysicsBogeyGroup group = accessor.simurailDerailToggle$getGroup();
            double signedDist = (lead == front) ? scanDistance : -scanDistance;
            TravellingPoint.ITrackSelector selector = lead.isCurrentFront() ? lead.control(probe) : lead.steer(probe);

            final float[] redDist = {-1.0f};
            final float[] stationDist = {-1.0f};
            final float[] bufferDist = {-1.0f};
            final String[] stationName = {""};

            TravellingPoint.IEdgePointListener listener = (dist, pair) -> {
                TrackEdgePoint point = pair.getFirst();
                TrackNode secondNode = pair.getSecond().getSecond();
                TrackEdge edge = graph.getConnection(pair.getSecond());
                if (edge == null || secondNode == null) {
                    return true;
                }
                double d = Math.abs(dist);
                if (point instanceof GlobalStation st) {
                    if (stationDist[0] < 0.0f && st.isPrimary(secondNode)) {
                        stationDist[0] = (float) d;
                        stationName[0] = st.name != null ? st.name : "";
                    }
                } else if (point instanceof SignalBoundary sb) {
                    if (redDist[0] < 0.0f && sb.canNavigateVia(secondNode)) {
                        UUID groupId = sb.getGroup(secondNode);
                        SignalEdgeGroup edgeGroup = groupId != null ? Create.RAILWAYS.signalEdgeGroups.get(groupId) : null;
                        boolean occupied = sb.isForcedRed(secondNode);
                        if (!occupied && edgeGroup instanceof SignalEdgeGroupExtension ext) {
                            occupied = group != null ? ext.simurail$isOccupiedUnless(group) : ext.simurail$isOccupiedUnless(bogey);
                        }
                        if (occupied) {
                            redDist[0] = (float) d;
                        }
                    }
                } else if (point != null && "railways:buffer".equals(point.getType().getId().toString())) {
                    if (bufferDist[0] < 0.0f) {
                        bufferDist[0] = (float) d;
                    }
                    return true;
                }
                return false;
            };

            double traveled = probe.travel(graph, signedDist, selector, listener, probe.ignoreTurns(), c -> true);
            float discDist = bufferDist[0];
            if (probe.blocked) {
                float blockedDist = (float) Math.abs(traveled);
                discDist = discDist < 0.0f ? blockedDist : Math.min(discDist, blockedDist);
            }
            return new AheadProbeResult(discDist, redDist[0], stationDist[0], stationName[0]);
        } catch (Throwable ignored) {
            return AheadProbeResult.EMPTY;
        }
    }

    private void handleToggleOnServer(ToggleDerailPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            MinecraftServer server = player.server;
            boolean actionBar = payload.action() == ACTION_HOTKEY_TOGGLE_DERAIL;
            if (!server.isSingleplayer() && !player.hasPermissions(2)) {
                player.displayClientMessage(Component.translatable("message.simurail_derail_toggle.no_perm"), actionBar);
                return;
            }

            GameRules rules = server.getGameRules();
            GameRules.BooleanValue boolRule = rules.getRule(RULE_SPEED_DERAILMENT);
            GameRules.IntegerValue tolRule = rules.getRule(RULE_DERAIL_TOLERANCE);
            GameRules.IntegerValue adhesionRule = rules.getRule(RULE_ADHESION_PERCENT);

            switch (payload.action()) {
                case ACTION_CYCLE_TOLERANCE -> {
                    if (boolRule.get()) {
                        boolRule.set(false, server);
                        speedDerailmentEnabled = false;
                        tolRule.set(200, server);
                        derailTolerancePercent = 200;
                    } else {
                        int nextTol = nextPreset(Math.max(0, tolRule.get()), TOLERANCE_PRESETS);
                        tolRule.set(nextTol, server);
                        derailTolerancePercent = nextTol;
                    }
                    syncToAll();
                    if (derailTolerancePercent <= 0) {
                        player.displayClientMessage(Component.translatable("message.simurail_derail_toggle.tolerance_inf"), false);
                    } else {
                        player.displayClientMessage(Component.translatable(
                                "message.simurail_derail_toggle.tolerance_scale",
                                formatMultiplier(derailTolerancePercent)
                        ), false);
                    }
                }
                case ACTION_CYCLE_ADHESION -> {
                    int nextAdhesion = nextPreset(Math.max(0, adhesionRule.get()), ADHESION_PRESETS);
                    adhesionRule.set(nextAdhesion, server);
                    adhesionPercent = nextAdhesion;
                    syncToAll();
                    if (nextAdhesion <= 0) {
                        player.displayClientMessage(Component.translatable("message.simurail_derail_toggle.adhesion_antislip"), false);
                    } else if (nextAdhesion == 100) {
                        player.displayClientMessage(Component.translatable("message.simurail_derail_toggle.adhesion_vanilla"), false);
                    } else {
                        player.displayClientMessage(Component.translatable(
                                "message.simurail_derail_toggle.adhesion_scale",
                                formatMultiplier(nextAdhesion)
                        ), false);
                    }
                }
                default -> {
                    boolean next = !boolRule.get();
                    boolRule.set(next, server);
                    speedDerailmentEnabled = next;
                    derailTolerancePercent = Math.max(0, tolRule.get());
                    syncToAll();
                    player.displayClientMessage(Component.translatable(
                            next ? "message.simurail_derail_toggle.on" : "message.simurail_derail_toggle.off"
                    ), actionBar);
                }
            }
        });
    }

    private static int nextPreset(int current, int[] presets) {
        for (int i = 0; i < presets.length; i++) {
            if (current == presets[i]) {
                return presets[(i + 1) % presets.length];
            }
        }
        return presets[0];
    }

    public static String formatMultiplier(int percent) {
        if (percent % 100 == 0) {
            return (percent / 100) + "x";
        }
        return String.format(java.util.Locale.ROOT, "%.1fx", percent / 100.0);
    }

    public record ToggleDerailPayload(int action) implements CustomPacketPayload {
        public static final Type<ToggleDerailPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MOD_ID, "toggle_derail"));
        public static final StreamCodec<ByteBuf, ToggleDerailPayload> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, ToggleDerailPayload::action, ToggleDerailPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SyncDerailPayload(boolean enabled, int tolerancePercent, int adhesionPercent) implements CustomPacketPayload {
        public static final Type<SyncDerailPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MOD_ID, "sync_derail"));
        public static final StreamCodec<ByteBuf, SyncDerailPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.BOOL, SyncDerailPayload::enabled,
                        ByteBufCodecs.VAR_INT, SyncDerailPayload::tolerancePercent,
                        ByteBufCodecs.VAR_INT, SyncDerailPayload::adhesionPercent,
                        SyncDerailPayload::new
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record TrainTelemetryPayload(boolean active, int ratioPercent, boolean protectedInfinite,
                                        float speedMps, float aheadLimitMps, float aheadCurveDist, float worldDistMeters,
                                        float discontinuityDist, float redSignalDist,
                                        float stationDist, String stationName) implements CustomPacketPayload {
        public static final Type<TrainTelemetryPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MOD_ID, "train_telemetry"));
        public static final StreamCodec<FriendlyByteBuf, TrainTelemetryPayload> STREAM_CODEC = StreamCodec.of(
                (buf, val) -> {
                    buf.writeBoolean(val.active());
                    buf.writeVarInt(val.ratioPercent());
                    buf.writeBoolean(val.protectedInfinite());
                    buf.writeFloat(val.speedMps());
                    buf.writeFloat(val.aheadLimitMps());
                    buf.writeFloat(val.aheadCurveDist());
                    buf.writeFloat(val.worldDistMeters());
                    buf.writeFloat(val.discontinuityDist());
                    buf.writeFloat(val.redSignalDist());
                    buf.writeFloat(val.stationDist());
                    buf.writeUtf(val.stationName() != null ? val.stationName() : "", 128);
                },
                buf -> new TrainTelemetryPayload(
                        buf.readBoolean(),
                        buf.readVarInt(),
                        buf.readBoolean(),
                        buf.readFloat(),
                        buf.readFloat(),
                        buf.readFloat(),
                        buf.readFloat(),
                        buf.readFloat(),
                        buf.readFloat(),
                        buf.readFloat(),
                        buf.readUtf(128)
                )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
