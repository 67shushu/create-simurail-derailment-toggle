package com.awa.simurailderail;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

import java.util.List;
import java.util.Locale;

@Mod(value = SimurailDerailToggle.MOD_ID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = SimurailDerailToggle.MOD_ID, value = Dist.CLIENT)
public class ClientHandler {
    private static ModContainer modContainerRef;

    private static boolean clientDerailEnabled = false;
    private static int clientTolerancePercent = 0;
    private static int clientAdhesionPercent = 100;

    private static Button activePauseButton = null;

    private static boolean telemetryActive = false;
    private static int warningRatioPercent = 0;
    private static boolean warningProtected = false;
    private static float telemetrySpeedMps = 0.0f;
    private static float telemetryAheadLimitMps = -1.0f;
    private static long telemetryUpdatedMs = 0L;

    public static final KeyMapping TOGGLE_KEY = new KeyMapping(
            "key.simurail_derail_toggle.toggle",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            "key.categories.simurail_derail_toggle"
    );

    public ClientHandler(IEventBus modEventBus, ModContainer modContainer) {
        modContainerRef = modContainer;
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modEventBus.addListener(ClientHandler::onRegisterKeyMappings);
    }

    public static ModContainer getModContainer() {
        return modContainerRef;
    }

    public static boolean isClientDerailEnabled() {
        return clientDerailEnabled;
    }

    public static int getClientTolerancePercent() {
        return clientTolerancePercent;
    }

    public static int getClientAdhesionPercent() {
        return clientAdhesionPercent;
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_KEY);
    }

    public static void handleSyncOnClient(SimurailDerailToggle.SyncDerailPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            clientDerailEnabled = payload.enabled();
            clientTolerancePercent = payload.tolerancePercent();
            clientAdhesionPercent = payload.adhesionPercent();

            if (activePauseButton != null) {
                applyTooltip(activePauseButton);
            }
            if (Minecraft.getInstance().screen instanceof DerailConfigMenuScreen menuScreen) {
                menuScreen.refreshButtons();
            }
        });
    }

    public static void handleTelemetryOnClient(SimurailDerailToggle.TrainTelemetryPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            telemetryActive = payload.active();
            warningRatioPercent = payload.ratioPercent();
            warningProtected = payload.protectedInfinite();
            telemetrySpeedMps = payload.speedMps();
            telemetryAheadLimitMps = payload.aheadLimitMps();
            telemetryUpdatedMs = payload.active() ? System.currentTimeMillis() : 0L;
        });
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getConnection() != null) {
            while (TOGGLE_KEY.consumeClick()) {
                PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(SimurailDerailToggle.ACTION_HOTKEY_TOGGLE_DERAIL));
            }
        }
        if (telemetryActive && System.currentTimeMillis() - telemetryUpdatedMs > 1200L) {
            telemetryActive = false;
            warningRatioPercent = 0;
        }
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen screen)) {
            activePauseButton = null;
            return;
        }
        if (ClientConfig.BUTTON_ANCHOR.get() == ClientConfig.ButtonAnchor.HIDDEN) {
            activePauseButton = null;
            return;
        }

        int[] pos = computeIconPosition(screen, event.getListenersList());
        IconMenuButton btn = new IconMenuButton(pos[0], pos[1], screen);
        applyTooltip(btn);
        activePauseButton = btn;
        event.addListener(btn);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (!telemetryActive) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) {
            return;
        }
        if (System.currentTimeMillis() - telemetryUpdatedMs > 1200L) {
            telemetryActive = false;
            warningRatioPercent = 0;
            return;
        }

        GuiGraphics graphics = event.getGuiGraphics();
        int sw = graphics.guiWidth();
        int sh = graphics.guiHeight();

        // 1. 极简驾驶 HUD 仪表（实时车速 + 前方弯道限速）
        if (ClientConfig.DASHBOARD_HUD_ENABLED.get()) {
            boolean riding = mc.player.isPassenger();
            boolean shouldShow = riding || (!ClientConfig.DASHBOARD_ONLY_WHEN_RIDING.get() && telemetrySpeedMps >= 0.25f);
            if (shouldShow) {
                renderDashboardHud(graphics, mc, sw, sh);
            }
        }

        // 2. 弯道超速预警条
        if (ClientConfig.CURVE_WARNING_ENABLED.get() && warningRatioPercent > 0) {
            renderCurveWarningHud(graphics, mc, sw, sh);
        }
    }

    private static void renderDashboardHud(GuiGraphics graphics, Minecraft mc, int sw, int sh) {
        boolean kmh = ClientConfig.SPEED_UNIT.get() == ClientConfig.SpeedUnit.KM_H;
        String speedStr = formatSpeed(telemetrySpeedMps, kmh);

        boolean protectedInf = !clientDerailEnabled && clientTolerancePercent <= 0;
        Component limitPart;
        int accentColor;

        if (telemetryAheadLimitMps <= 0.0f) {
            limitPart = Component.translatable("hud.simurail_derail_toggle.dash_straight")
                    .withStyle(ChatFormatting.GREEN);
            accentColor = 0xAA22C55E;
        } else if (protectedInf) {
            String rawStr = formatSpeed(telemetryAheadLimitMps, kmh);
            limitPart = Component.translatable("hud.simurail_derail_toggle.dash_limit_protected", rawStr)
                    .withStyle(ChatFormatting.AQUA);
            accentColor = 0xAA38BDF8;
        } else {
            double scale = clientDerailEnabled ? 1.0 : (clientTolerancePercent / 100.0);
            double effectiveLimit = telemetryAheadLimitMps * scale;
            String limStr = formatSpeed((float) effectiveLimit, kmh);
            double ratio = effectiveLimit > 0.01 ? (telemetrySpeedMps / effectiveLimit) : 0.0;
            ChatFormatting color;
            if (ratio >= 0.95) {
                color = ChatFormatting.RED;
                accentColor = 0xCCEF4444;
            } else if (ratio >= 0.80) {
                color = ChatFormatting.GOLD;
                accentColor = 0xCCF59E0B;
            } else {
                color = ChatFormatting.GREEN;
                accentColor = 0xAA22C55E;
            }
            limitPart = Component.translatable("hud.simurail_derail_toggle.dash_limit", limStr)
                    .withStyle(color);
        }

        MutableComponent line = Component.translatable("hud.simurail_derail_toggle.dash_speed", speedStr)
                .withStyle(ChatFormatting.WHITE)
                .append(Component.literal("  │  ").withStyle(ChatFormatting.DARK_GRAY))
                .append(limitPart);

        int textW = mc.font.width(line);
        int boxW = textW + 14;
        int x = (sw - boxW) / 2;
        int y = sh - 54;

        graphics.fill(x, y, x + boxW, y + 14, 0x99000000);
        graphics.fill(x, y, x + 2, y + 14, accentColor);
        graphics.fill(x + boxW - 2, y, x + boxW, y + 14, accentColor);
        graphics.drawString(mc.font, line, x + 7, y + 3, 0xFFFFFF, true);
    }

    private static void renderCurveWarningHud(GuiGraphics graphics, Minecraft mc, int sw, int sh) {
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

        int textW = mc.font.width(text);
        int boxW = textW + 14;
        int x = (sw - boxW) / 2;
        int y = sh - 72;

        graphics.fill(x, y, x + boxW, y + 14, 0x99000000);
        graphics.fill(x, y, x + 2, y + 14, borderColor);
        graphics.fill(x + boxW - 2, y, x + boxW, y + 14, borderColor);
        graphics.drawString(mc.font, text, x + 7, y + 3, 0xFFFFFF, true);
    }

    private static String formatSpeed(float mps, boolean kmh) {
        if (kmh) {
            int val = Math.round(mps * 3.6f);
            return val + " km/h";
        }
        return String.format(Locale.ROOT, "%.1f m/s", mps);
    }

    private static int[] computeIconPosition(PauseScreen screen, List<GuiEventListener> listeners) {
        ClientConfig.ButtonAnchor anchor = ClientConfig.BUTTON_ANCHOR.get();
        int offsetX = ClientConfig.BUTTON_OFFSET_X.get();
        int offsetY = ClientConfig.BUTTON_OFFSET_Y.get();
        int size = 20;

        int baseX = 8;
        int baseY = screen.height - 28;
        boolean resolved = false;

        String targetKey = switch (anchor) {
            case OPTIONS_LEFT, OPTIONS_RIGHT -> "menu.options";
            case RETURN_TO_GAME_LEFT, RETURN_TO_GAME_RIGHT -> "menu.returnToGame";
            case ADVANCEMENTS_LEFT -> "gui.advancements";
            case RETURN_TO_MENU_LEFT -> "menu.returnToMenu";
            default -> null;
        };

        if (targetKey != null) {
            String targetText = I18n.get(targetKey);
            AbstractWidget targetWidget = null;
            for (GuiEventListener listener : listeners) {
                if (listener instanceof AbstractWidget widget && targetText.equals(widget.getMessage().getString())) {
                    targetWidget = widget;
                    break;
                }
            }
            if (targetWidget != null) {
                boolean placeRight = anchor == ClientConfig.ButtonAnchor.OPTIONS_RIGHT
                        || anchor == ClientConfig.ButtonAnchor.RETURN_TO_GAME_RIGHT;
                baseY = targetWidget.getY();
                if (placeRight) {
                    baseX = targetWidget.getX() + targetWidget.getWidth() + 4;
                    baseX = avoidCollisions(baseX, baseY, size, true, listeners);
                } else {
                    baseX = targetWidget.getX() - size - 4;
                    baseX = avoidCollisions(baseX, baseY, size, false, listeners);
                }
                resolved = true;
            }
        }

        if (!resolved) {
            switch (anchor) {
                case BOTTOM_RIGHT -> {
                    baseX = screen.width - size - 8;
                    baseY = screen.height - size - 8;
                }
                case TOP_LEFT -> {
                    baseX = 8;
                    baseY = 8;
                }
                case TOP_RIGHT -> {
                    baseX = screen.width - size - 8;
                    baseY = 8;
                }
                default -> {
                    baseX = 8;
                    baseY = screen.height - size - 8;
                }
            }
        }

        int finalX = Mth.clamp(baseX + offsetX, 2, Math.max(2, screen.width - size - 2));
        int finalY = Mth.clamp(baseY + offsetY, 2, Math.max(2, screen.height - size - 2));
        return new int[]{finalX, finalY};
    }

    private static int avoidCollisions(int x, int y, int size, boolean moveRight, List<GuiEventListener> listeners) {
        for (int pass = 0; pass < 6; pass++) {
            boolean collided = false;
            for (GuiEventListener listener : listeners) {
                if (listener instanceof AbstractWidget widget) {
                    boolean yOverlap = widget.getY() < y + size && widget.getY() + widget.getHeight() > y;
                    boolean xOverlap = widget.getX() < x + size && widget.getX() + widget.getWidth() > x;
                    if (yOverlap && xOverlap) {
                        x = moveRight ? widget.getX() + widget.getWidth() + 4 : widget.getX() - size - 4;
                        collided = true;
                        break;
                    }
                }
            }
            if (!collided) {
                break;
            }
        }
        return x;
    }

    private static void applyTooltip(Button btn) {
        if (!ClientConfig.SHOW_BUTTON_TOOLTIP.get()) {
            btn.setTooltip(null);
            return;
        }
        Component derailState = clientDerailEnabled
                ? Component.translatable("gui.simurail_derail_toggle.button.on").withStyle(ChatFormatting.GOLD)
                : (clientTolerancePercent > 0
                        ? Component.translatable("gui.simurail_derail_toggle.button.tolerance", SimurailDerailToggle.formatMultiplier(clientTolerancePercent)).withStyle(ChatFormatting.YELLOW)
                        : Component.translatable("gui.simurail_derail_toggle.button.off").withStyle(ChatFormatting.GREEN));
        btn.setTooltip(Tooltip.create(
                Component.translatable("gui.simurail_derail_toggle.icon.tooltip", derailState, TOGGLE_KEY.getTranslatedKeyMessage())
        ));
    }

    private static class IconMenuButton extends Button {
        private static final ItemStack ICON_STACK = new ItemStack(Items.POWERED_RAIL);

        public IconMenuButton(int x, int y, PauseScreen parent) {
            super(x, y, 20, 20, CommonComponents.EMPTY,
                    b -> Minecraft.getInstance().setScreen(new DerailConfigMenuScreen(parent)),
                    DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(guiGraphics, mouseX, mouseY, partialTick);
            guiGraphics.renderItem(ICON_STACK, this.getX() + 2, this.getY() + 2);
        }
    }
}
