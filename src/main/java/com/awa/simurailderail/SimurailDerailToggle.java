package com.awa.simurailderail;

import com.awa.simurailderail.mixin.PhysicsBogeyBlockEntityAccessor;
import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import dev.ryanhcode.sable.Sable;
import io.netty.buffer.ByteBuf;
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
    public static final int ACTION_CYCLE_BOGEY_ANGLE = 4;

    private static final int[] TOLERANCE_PRESETS = {0, 200, 300, 500};
    private static final int[] ADHESION_PRESETS = {100, 200, 300, 500, 0};
    private static final int[] ANGLE_PRESETS = {100, 150, 200, 0};

    private static final double WARNING_RANGE_SQ = 48.0 * 48.0;
    private static final long BOGEY_SAMPLE_TTL_MS = 600L;

    /**
     * Thread-safe cached flags read by Sable physics threads.
     */
    public static volatile boolean speedDerailmentEnabled = false;
    public static volatile int derailTolerancePercent = 0;
    public static volatile int adhesionPercent = 100;
    public static volatile int bogeyAngleLimit = 100;

    private record BogeyWarningSample(int ratioPercent, boolean protectedInfinite, long timestampMs) {}
    private record SentWarning(int ratioPercent, boolean protectedInfinite, long timestampMs) {}

    private static final Map<PhysicsBogeyBlockEntity, BogeyWarningSample> ACTIVE_WARNINGS = new ConcurrentHashMap<>();
    private static final Map<UUID, SentWarning> LAST_SENT_WARNINGS = new ConcurrentHashMap<>();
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

    public static final GameRules.Key<GameRules.IntegerValue> RULE_BOGEY_ANGLE_LIMIT =
            GameRules.register(
                    "simurailBogeyAngleLimit",
                    GameRules.Category.MISC,
                    GameRules.IntegerValue.create(100, (server, value) -> {
                        bogeyAngleLimit = Math.max(0, value.get());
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

    public static void recordBogeyWarning(PhysicsBogeyBlockEntity bogey, int ratioPercent, boolean protectedInfinite) {
        ACTIVE_WARNINGS.put(bogey, new BogeyWarningSample(ratioPercent, protectedInfinite, System.currentTimeMillis()));
    }

    private static void syncToAll() {
        PacketDistributor.sendToAllPlayers(new SyncDerailPayload(
                speedDerailmentEnabled,
                derailTolerancePercent,
                adhesionPercent,
                bogeyAngleLimit
        ));
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("3");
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
                CurveWarningPayload.TYPE,
                CurveWarningPayload.STREAM_CODEC,
                ClientHandler::handleWarningOnClient
        );
    }

    private void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        GameRules rules = server.getGameRules();
        speedDerailmentEnabled = rules.getBoolean(RULE_SPEED_DERAILMENT);
        derailTolerancePercent = Math.max(0, rules.getInt(RULE_DERAIL_TOLERANCE));
        adhesionPercent = Math.max(0, rules.getInt(RULE_ADHESION_PERCENT));
        bogeyAngleLimit = Math.max(0, rules.getInt(RULE_BOGEY_ANGLE_LIMIT));
        ACTIVE_WARNINGS.clear();
        LAST_SENT_WARNINGS.clear();
    }

    private void onServerStopping(ServerStoppingEvent event) {
        ACTIVE_WARNINGS.clear();
        LAST_SENT_WARNINGS.clear();
    }

    private void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            GameRules rules = player.server.getGameRules();
            speedDerailmentEnabled = rules.getBoolean(RULE_SPEED_DERAILMENT);
            derailTolerancePercent = Math.max(0, rules.getInt(RULE_DERAIL_TOLERANCE));
            adhesionPercent = Math.max(0, rules.getInt(RULE_ADHESION_PERCENT));
            bogeyAngleLimit = Math.max(0, rules.getInt(RULE_BOGEY_ANGLE_LIMIT));
            PacketDistributor.sendToPlayer(player, new SyncDerailPayload(
                    speedDerailmentEnabled,
                    derailTolerancePercent,
                    adhesionPercent,
                    bogeyAngleLimit
            ));
        }
    }

    private void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_SENT_WARNINGS.remove(event.getEntity().getUUID());
    }

    private void onServerTick(ServerTickEvent.Post event) {
        if (++serverTickCounter % 5 != 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!ACTIVE_WARNINGS.isEmpty()) {
            Iterator<Map.Entry<PhysicsBogeyBlockEntity, BogeyWarningSample>> it = ACTIVE_WARNINGS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<PhysicsBogeyBlockEntity, BogeyWarningSample> entry = it.next();
                BlockEntity be = (BlockEntity) (Object) entry.getKey();
                if (be.isRemoved() || now - entry.getValue().timestampMs() > BOGEY_SAMPLE_TTL_MS) {
                    it.remove();
                }
            }
        }

        MinecraftServer server = event.getServer();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            int bestRatio = 0;
            boolean bestProtected = false;
            if (!ACTIVE_WARNINGS.isEmpty()) {
                for (Map.Entry<PhysicsBogeyBlockEntity, BogeyWarningSample> entry : ACTIVE_WARNINGS.entrySet()) {
                    PhysicsBogeyBlockEntity bogey = entry.getKey();
                    Level bogeyLevel = ((BlockEntity) (Object) bogey).getLevel();
                    if (bogeyLevel == null || !bogeyLevel.dimension().equals(player.level().dimension())) {
                        continue;
                    }
                    Vector3dc center = ((PhysicsBogeyBlockEntityAccessor) (Object) bogey).simurailDerailToggle$getLocalCenter();
                    double distSq = Sable.HELPER.distanceSquaredWithSubLevels(
                            bogeyLevel, center, player.getX(), player.getEyeY(), player.getZ()
                    );
                    if (distSq <= WARNING_RANGE_SQ) {
                        BogeyWarningSample sample = entry.getValue();
                        if (sample.ratioPercent() > bestRatio) {
                            bestRatio = sample.ratioPercent();
                            bestProtected = sample.protectedInfinite();
                        }
                    }
                }
            }

            UUID uuid = player.getUUID();
            SentWarning prev = LAST_SENT_WARNINGS.get(uuid);
            if (bestRatio > 0) {
                if (prev == null || prev.ratioPercent() != bestRatio || prev.protectedInfinite() != bestProtected
                        || now - prev.timestampMs() >= 400L) {
                    PacketDistributor.sendToPlayer(player, new CurveWarningPayload(bestRatio, bestProtected));
                    LAST_SENT_WARNINGS.put(uuid, new SentWarning(bestRatio, bestProtected, now));
                }
            } else if (prev != null && prev.ratioPercent() > 0) {
                PacketDistributor.sendToPlayer(player, new CurveWarningPayload(0, false));
                LAST_SENT_WARNINGS.remove(uuid);
            }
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
            GameRules.IntegerValue angleRule = rules.getRule(RULE_BOGEY_ANGLE_LIMIT);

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
                case ACTION_CYCLE_BOGEY_ANGLE -> {
                    int nextAngle = nextPreset(Math.max(0, angleRule.get()), ANGLE_PRESETS);
                    angleRule.set(nextAngle, server);
                    bogeyAngleLimit = nextAngle;
                    syncToAll();
                    if (nextAngle <= 0) {
                        player.displayClientMessage(Component.translatable("message.simurail_derail_toggle.angle_unlimited"), false);
                    } else if (nextAngle == 100) {
                        player.displayClientMessage(Component.translatable("message.simurail_derail_toggle.angle_vanilla"), false);
                    } else {
                        player.displayClientMessage(Component.translatable(
                                "message.simurail_derail_toggle.angle_scale",
                                formatMultiplier(nextAngle)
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

    public record SyncDerailPayload(boolean enabled, int tolerancePercent, int adhesionPercent, int bogeyAngleLimit) implements CustomPacketPayload {
        public static final Type<SyncDerailPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MOD_ID, "sync_derail"));
        public static final StreamCodec<ByteBuf, SyncDerailPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.BOOL, SyncDerailPayload::enabled,
                        ByteBufCodecs.VAR_INT, SyncDerailPayload::tolerancePercent,
                        ByteBufCodecs.VAR_INT, SyncDerailPayload::adhesionPercent,
                        ByteBufCodecs.VAR_INT, SyncDerailPayload::bogeyAngleLimit,
                        SyncDerailPayload::new
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record CurveWarningPayload(int ratioPercent, boolean protectedInfinite) implements CustomPacketPayload {
        public static final Type<CurveWarningPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MOD_ID, "curve_warning"));
        public static final StreamCodec<ByteBuf, CurveWarningPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.VAR_INT, CurveWarningPayload::ratioPercent,
                        ByteBufCodecs.BOOL, CurveWarningPayload::protectedInfinite,
                        CurveWarningPayload::new
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
