package com.awa.simurailderail;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

@Mod(SimurailDerailToggle.MOD_ID)
public class SimurailDerailToggle {
    public static final String MOD_ID = "simurail_derail_toggle";

    /**
     * Thread-safe cached flag read by Sable physics threads.
     * Defaults to false (speed derailment disabled).
     */
    public static volatile boolean speedDerailmentEnabled = false;

    public static final GameRules.Key<GameRules.BooleanValue> RULE_SPEED_DERAILMENT =
            GameRules.register(
                    "simurailSpeedDerailment",
                    GameRules.Category.MISC,
                    GameRules.BooleanValue.create(false, (server, value) -> {
                        boolean enabled = value.get();
                        speedDerailmentEnabled = enabled;
                        PacketDistributor.sendToAllPlayers(new SyncDerailPayload(enabled));
                    })
            );

    public SimurailDerailToggle(IEventBus modEventBus) {
        modEventBus.addListener(this::registerPayloads);
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLogin);
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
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
    }

    private void onServerStarted(ServerStartedEvent event) {
        speedDerailmentEnabled = event.getServer().getGameRules().getBoolean(RULE_SPEED_DERAILMENT);
    }

    private void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            boolean enabled = player.server.getGameRules().getBoolean(RULE_SPEED_DERAILMENT);
            speedDerailmentEnabled = enabled;
            PacketDistributor.sendToPlayer(player, new SyncDerailPayload(enabled));
        }
    }

    private void handleToggleOnServer(ToggleDerailPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            MinecraftServer server = player.server;
            if (!server.isSingleplayer() && !player.hasPermissions(2)) {
                player.sendSystemMessage(Component.translatable("message.simurail_derail_toggle.no_perm"));
                return;
            }
            GameRules.BooleanValue rule = server.getGameRules().getRule(RULE_SPEED_DERAILMENT);
            boolean next = !rule.get();
            rule.set(next, server);
            speedDerailmentEnabled = next;
            PacketDistributor.sendToAllPlayers(new SyncDerailPayload(next));
            player.sendSystemMessage(Component.translatable(
                    next ? "message.simurail_derail_toggle.on" : "message.simurail_derail_toggle.off"
            ));
        });
    }

    public record ToggleDerailPayload() implements CustomPacketPayload {
        public static final Type<ToggleDerailPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MOD_ID, "toggle_derail"));
        public static final StreamCodec<ByteBuf, ToggleDerailPayload> STREAM_CODEC =
                StreamCodec.unit(new ToggleDerailPayload());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SyncDerailPayload(boolean enabled) implements CustomPacketPayload {
        public static final Type<SyncDerailPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(MOD_ID, "sync_derail"));
        public static final StreamCodec<ByteBuf, SyncDerailPayload> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.BOOL, SyncDerailPayload::enabled, SyncDerailPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
