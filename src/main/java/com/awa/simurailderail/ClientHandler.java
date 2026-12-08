package com.awa.simurailderail;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

@EventBusSubscriber(modid = SimurailDerailToggle.MOD_ID, value = Dist.CLIENT)
public class ClientHandler {
    private static boolean clientDerailEnabled = false;
    private static Button activePauseButton = null;

    public static void handleSyncOnClient(SimurailDerailToggle.SyncDerailPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            clientDerailEnabled = payload.enabled();
            if (activePauseButton != null) {
                Component msg = buildButtonText();
                activePauseButton.setMessage(msg);
                activePauseButton.setWidth(computeButtonWidth(msg));
            }
        });
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen screen)) {
            activePauseButton = null;
            return;
        }
        Component msg = buildButtonText();
        Button btn = Button.builder(msg, b -> {
                    PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload());
                })
                .bounds(8, screen.height - 28, computeButtonWidth(msg), 20)
                .build();
        activePauseButton = btn;
        event.addListener(btn);
    }

    private static int computeButtonWidth(Component text) {
        int textWidth = Minecraft.getInstance().font.width(text);
        return Math.max(126, Math.min(220, textWidth + 16));
    }

    private static Component buildButtonText() {
        return Component.translatable(
                clientDerailEnabled
                        ? "gui.simurail_derail_toggle.button.on"
                        : "gui.simurail_derail_toggle.button.off"
        ).withStyle(clientDerailEnabled ? ChatFormatting.GOLD : ChatFormatting.GREEN);
    }
}
