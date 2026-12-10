package com.awa.simurailderail;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

@Mod(value = SimurailDerailToggle.MOD_ID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = SimurailDerailToggle.MOD_ID, value = Dist.CLIENT)
public class ClientHandler {
    private static boolean clientDerailEnabled = false;
    private static int clientTolerancePercent = 0;
    private static Button activePauseButton = null;
    private static PauseScreen activePauseScreen = null;

    private static int warningRatioPercent = 0;
    private static boolean warningProtected = false;
    private static long warningUpdatedMs = 0L;

    public static final KeyMapping TOGGLE_KEY = new KeyMapping(
            "key.simurail_derail_toggle.toggle",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            "key.categories.simurail_derail_toggle"
    );

    public ClientHandler(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modEventBus.addListener(ClientHandler::onRegisterKeyMappings);
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_KEY);
    }

    public static void handleSyncOnClient(SimurailDerailToggle.SyncDerailPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            clientDerailEnabled = payload.enabled();
            clientTolerancePercent = payload.tolerancePercent();
            if (activePauseButton != null && activePauseScreen != null) {
                Component msg = buildButtonText();
                int width = computeButtonWidth(msg);
                activePauseButton.setMessage(msg);
                activePauseButton.setWidth(width);
                positionButton(activePauseButton, activePauseScreen, width);
                applyTooltip(activePauseButton);
            }
        });
    }

    public static void handleWarningOnClient(SimurailDerailToggle.CurveWarningPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            warningRatioPercent = payload.ratioPercent();
            warningProtected = payload.protectedInfinite();
            warningUpdatedMs = warningRatioPercent > 0 ? System.currentTimeMillis() : 0L;
        });
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getConnection() != null) {
            while (TOGGLE_KEY.consumeClick()) {
                PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(1));
            }
        }
        if (warningRatioPercent > 0 && System.currentTimeMillis() - warningUpdatedMs > 1200L) {
            warningRatioPercent = 0;
        }
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen screen)) {
            activePauseButton = null;
            activePauseScreen = null;
            return;
        }
        if (ClientConfig.BUTTON_POSITION.get() == ClientConfig.ButtonPosition.HIDDEN) {
            activePauseButton = null;
            activePauseScreen = null;
            return;
        }

        Component msg = buildButtonText();
        int width = computeButtonWidth(msg);
        Button btn = Button.builder(msg, b -> {
                    int action = Screen.hasShiftDown() ? 2 : 0;
                    PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(action));
                })
                .bounds(8, screen.height - 28, width, 20)
                .build();
        positionButton(btn, screen, width);
        applyTooltip(btn);
        activePauseButton = btn;
        activePauseScreen = screen;
        event.addListener(btn);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (!ClientConfig.CURVE_WARNING_ENABLED.get() || warningRatioPercent <= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) {
            return;
        }
        if (System.currentTimeMillis() - warningUpdatedMs > 1200L) {
            warningRatioPercent = 0;
            return;
        }

        Component text;
        int borderColor;
        if (warningProtected) {
            if (!ClientConfig.WARN_WHEN_PROTECTED.get() || warningRatioPercent < 100) {
                return;
            }
            text = Component.translatable("hud.simurail_derail_toggle.protected", warningRatioPercent)
                    .withStyle(ChatFormatting.AQUA);
            borderColor = 0xAA38BDF8;
        } else {
            int threshold = ClientConfig.WARNING_THRESHOLD_PERCENT.get();
            if (warningRatioPercent < threshold) {
                return;
            }
            if (warningRatioPercent >= 95) {
                text = Component.translatable("hud.simurail_derail_toggle.danger", warningRatioPercent)
                        .withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
                borderColor = 0xCCEF4444;
            } else {
                text = Component.translatable("hud.simurail_derail_toggle.caution", warningRatioPercent)
                        .withStyle(ChatFormatting.GOLD);
                borderColor = 0xCCF59E0B;
            }
        }

        GuiGraphics graphics = event.getGuiGraphics();
        int sw = graphics.guiWidth();
        int sh = graphics.guiHeight();
        int textW = mc.font.width(text);
        int boxW = textW + 14;
        int x = (sw - boxW) / 2;
        int y = sh - 70;

        graphics.fill(x, y, x + boxW, y + 14, 0x99000000);
        graphics.fill(x, y, x + 2, y + 14, borderColor);
        graphics.fill(x + boxW - 2, y, x + boxW, y + 14, borderColor);
        graphics.drawString(mc.font, text, x + 7, y + 3, 0xFFFFFF, true);
    }

    private static void positionButton(Button btn, PauseScreen screen, int width) {
        ClientConfig.ButtonPosition pos = ClientConfig.BUTTON_POSITION.get();
        int x = 8;
        int y = screen.height - 28;
        switch (pos) {
            case BOTTOM_LEFT -> {
                x = 8;
                y = screen.height - 28;
            }
            case BOTTOM_RIGHT -> {
                x = Math.max(8, screen.width - width - 8);
                y = screen.height - 28;
            }
            case TOP_LEFT -> {
                x = 8;
                y = 8;
            }
            case TOP_RIGHT -> {
                x = Math.max(8, screen.width - width - 8);
                y = 8;
            }
            case HIDDEN -> {
                return;
            }
        }
        btn.setPosition(x, y);
    }

    private static void applyTooltip(Button btn) {
        if (ClientConfig.SHOW_BUTTON_TOOLTIP.get()) {
            btn.setTooltip(Tooltip.create(Component.translatable(
                    "gui.simurail_derail_toggle.button.tooltip",
                    TOGGLE_KEY.getTranslatedKeyMessage()
            )));
        } else {
            btn.setTooltip(null);
        }
    }

    private static Component buildButtonText() {
        if (clientDerailEnabled) {
            return Component.translatable("gui.simurail_derail_toggle.button.on")
                    .withStyle(ChatFormatting.GOLD);
        }
        if (clientTolerancePercent > 0) {
            return Component.translatable(
                    "gui.simurail_derail_toggle.button.tolerance",
                    SimurailDerailToggle.formatMultiplier(clientTolerancePercent)
            ).withStyle(ChatFormatting.YELLOW);
        }
        return Component.translatable("gui.simurail_derail_toggle.button.off")
                .withStyle(ChatFormatting.GREEN);
    }

    private static int computeButtonWidth(Component text) {
        int textWidth = Minecraft.getInstance().font.width(text);
        return Math.max(126, Math.min(220, textWidth + 16));
    }
}
