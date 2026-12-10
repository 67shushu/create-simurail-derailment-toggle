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

    private static final int[] TOLERANCE_PRESETS = {0, 200, 300, 500};
    private static final double WARNING_RANGE_SQ = 48.0 * 48.0;
    private static final long BOGEY_SAMPLE_TTL_MS = 600L;

    /**
     * Thread-safe cached flags read by Sable physics threads.
     * Defaults to false (speed derailment disabled) and 0 (infinite tolerance).
     */
    public static volatile boolean speedDerailmentEnabled = false;
    public static volatile int derailTolerancePercent = 0;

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
        PacketDistributor.sendToAllPlayers(new SyncDerailPayload(speedDerailmentEnabled, derailTolerancePercent));
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("2");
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
        speedDerailmentEnabled = server.getGameRules().getBoolean(RULE_SPEED_DERAILMENT);
        derailTolerancePercent = Math.max(0, server.getGameRules().getInt(RULE_DERAIL_TOLERANCE));
        ACTIVE_WARNINGS.clear();
        LAST_SENT_WARNINGS.clear();
    }

    private void onServerStopping(ServerStoppingEvent event) {
        ACTIVE_WARNINGS.clear();
        LAST_SENT_WARNINGS.clear();
    }

    private void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MinecraftServer server = player.server;
            speedDerailmentEnabled = server.getGameRules().getBoolean(RULE_SPEED_DERAILMENT);
            derailTolerancePercent = Math.max(0, server.getGameRules().getInt(RULE_DERAIL_TOLERANCE));
            PacketDistributor.sendToPlayer(player, new SyncDerailPayload(speedDerailmentEnabled, derailTolerancePercent));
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
            boolean actionBar = payload.action() == 1;
            if (!server.isSingleplayer() && !player.hasPermissions(2)) {
                player.displayClientMessage(Component.translatable("message.simurail_derail_toggle.no_perm"), actionBar);
                return;
            }

            GameRules.BooleanValue boolRule = server.getGameRules().getRule(RULE_SPEED_DERAILMENT);
            GameRules.IntegerValue tolRule = server.getGameRules().getRule(RULE_DERAIL_TOLERANCE);

            if (payload.action() == 2) {
                // Shift + Click: cycle tolerance presets (0=∞ -> 200 -> 300 -> 500 -> 0)
                if (boolRule.get()) {
                    boolRule.set(false, server);
                    speedDerailmentEnabled = false;
                    tolRule.set(200, server);
                    derailTolerancePercent = 200;
                } else {
                    int current = Math.max(0, tolRule.get());
                    int nextTol = nextTolerancePreset(current);
                    tolRule.set(nextTol, server);
                    derailTolerancePercent = nextTol;
                }
                syncToAll();
                if (derailTolerancePercent <= 0) {
                    player.displayClientMessage(Component.translatable("message.simurail_derail_toggle.tolerance_inf"), false);
                } else {
                    String multStr = formatMultiplier(derailTolerancePercent);
                    player.displayClientMessage(Component.translatable("message.simurail_derail_toggle.tolerance_scale", multStr), false);
                }
                return;
            }

            boolean next = !boolRule.get();
            boolRule.set(next, server);
            speedDerailmentEnabled = next;
            derailTolerancePercent = Math.max(0, tolRule.get());
            syncToAll();
            player.displayClientMessage(Component.translatable(
                    next ? "message.simurail_derail_toggle.on" : "message.simurail_derail_toggle.off"
            ), actionBar);
        });
    }

    private static int nextTolerancePreset(int current) {
        for (int i = 0; i < TOLERANCE_PRESETS.length; i++) {
            if (current <= TOLERANCE_PRESETS[i]) {
                if (current == TOLERANCE_PRESETS[i]) {
                    return TOLERANCE_PRESETS[(i + 1) % TOLERANCE_PRESETS.length];
                }
                return TOLERANCE_PRESETS[i];
            }
        }
        return TOLERANCE_PRESETS[0];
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

    public record SyncDerailPayload(boolean enabled, int tolerancePercent) implements CustomPacketPayload {
        public static final Type<SyncDerailPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MOD_ID, "sync_derail"));
        public static final StreamCodec<ByteBuf, SyncDerailPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.BOOL, SyncDerailPayload::enabled,
                        ByteBufCodecs.VAR_INT, SyncDerailPayload::tolerancePercent,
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
