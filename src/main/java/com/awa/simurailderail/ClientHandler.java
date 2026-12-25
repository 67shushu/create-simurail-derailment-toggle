package com.awa.simurailderail;

import com.awa.simurailderail.block.AutopilotConsoleBlockEntity.Phase;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ryanhcode.sable.Sable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Mod(value = SimurailDerailToggle.MOD_ID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = SimurailDerailToggle.MOD_ID, value = Dist.CLIENT)
public class ClientHandler {
    private record HudLine(Component text, int accentColor) {}

    private static ModContainer modContainerRef;

    private static boolean clientDerailEnabled = false;
    private static int clientTolerancePercent = 0;
    private static int clientAdhesionPercent = 100;
    private static boolean clientAutopilotEnabled = true;
    private static int clientAutopilotCruiseKmh = 120;
    private static boolean clientAutopilotForceLoad = true;

    private static Button activePauseButton = null;

    private static boolean telemetryActive = false;
    private static int warningRatioPercent = 0;
    private static boolean warningProtected = false;
    private static float telemetrySpeedMps = 0.0f;
    private static float telemetryAheadLimitMps = -1.0f;
    private static float telemetryAheadCurveDist = -1.0f;
    private static float telemetryWorldDist = 999.0f;
    private static float telemetryDiscontinuityDist = -1.0f;
    private static float telemetryRedSignalDist = -1.0f;
    private static float telemetryStationDist = -1.0f;
    private static String telemetryStationName = "";
    private static boolean telemetryApActive = false;
    private static int telemetryApPhase = 0;
    private static String telemetryApStation = "";
    private static float telemetryApDist = -1.0f;
    private static int telemetryApWaitSec = 0;
    private static boolean telemetryApOverheat = false;
    private static long telemetryUpdatedMs = 0L;

    private static float hudAlpha = 0.0f;
    private static long lastRenderFrameMs = 0L;
    private static List<HudLine> lastRenderedLines = List.of();

    private static final SystemToast.SystemToastId OVERHEAT_TOAST_ID = new SystemToast.SystemToastId(4500L);
    private static long overheatPopupUntilMs = 0L;
    private static boolean overheatPopupDerailed = false;
    private static int overheatPopupSpeedKmh = 0;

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

    public static boolean isClientAutopilotEnabled() {
        return clientAutopilotEnabled;
    }

    public static int getClientAutopilotCruiseKmh() {
        return clientAutopilotCruiseKmh;
    }

    public static boolean isClientAutopilotForceLoad() {
        return clientAutopilotForceLoad;
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_KEY);
    }

    public static void handleSyncOnClient(SimurailDerailToggle.SyncDerailPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            clientDerailEnabled = payload.enabled();
            clientTolerancePercent = payload.tolerancePercent();
            clientAdhesionPercent = payload.adhesionPercent();
            clientAutopilotEnabled = payload.autopilotEnabled();
            clientAutopilotCruiseKmh = payload.autopilotCruiseKmh();
            clientAutopilotForceLoad = payload.autopilotForceLoad();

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
            telemetryAheadCurveDist = payload.aheadCurveDist();
            telemetryWorldDist = payload.worldDistMeters();
            telemetryDiscontinuityDist = payload.discontinuityDist();
            telemetryRedSignalDist = payload.redSignalDist();
            telemetryStationDist = payload.stationDist();
            telemetryStationName = payload.stationName() != null ? payload.stationName() : "";
            telemetryApActive = payload.apActive();
            telemetryApPhase = payload.apPhase();
            telemetryApStation = payload.apStation() != null ? payload.apStation() : "";
            telemetryApDist = payload.apDist();
            telemetryApWaitSec = payload.apWaitSec();
            telemetryApOverheat = payload.apOverheat();
            telemetryUpdatedMs = payload.active() ? System.currentTimeMillis() : 0L;
        });
    }

    public static void handleOverheatOnClient(SimurailDerailToggle.OverheatAlertPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Minecraft mc = Minecraft.getInstance();
            overheatPopupDerailed = payload.derailed();
            overheatPopupSpeedKmh = payload.speedKmh();
            overheatPopupUntilMs = System.currentTimeMillis() + (payload.derailed() ? 5000L : 3500L);

            Component title = Component.translatable(
                    payload.derailed()
                            ? "toast.simurail_derail_toggle.overheat_derail.title"
                            : "toast.simurail_derail_toggle.overheat_warn.title"
            ).withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
            Component desc = Component.translatable(
                    payload.derailed()
                            ? "toast.simurail_derail_toggle.overheat_derail.desc"
                            : "toast.simurail_derail_toggle.overheat_warn.desc",
                    payload.speedKmh()
            ).withStyle(ChatFormatting.YELLOW);

            SystemToast.addOrUpdate(mc.getToasts(), OVERHEAT_TOAST_ID, title, desc);

            if (mc.player != null) {
                mc.player.playSound(
                        payload.derailed() ? SoundEvents.ANVIL_LAND : SoundEvents.FIRE_EXTINGUISH,
                        0.75f,
                        payload.derailed() ? 0.7f : 1.15f
                );
            }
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
            telemetryApActive = false;
            warningRatioPercent = 0;
        }
    }

    private static boolean startupBetaNoticeShown = false;

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (!startupBetaNoticeShown && event.getNewScreen() instanceof TitleScreen titleScreen) {
            startupBetaNoticeShown = true;
            event.setNewScreen(new BetaWelcomeScreen(titleScreen));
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
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) {
            lastRenderFrameMs = System.currentTimeMillis();
            return;
        }

        long now = System.currentTimeMillis();
        if (now < overheatPopupUntilMs) {
            renderOverheatPopupBanner(event.getGuiGraphics(), mc, now);
        }
        float dt = lastRenderFrameMs == 0L ? 0.016f : Math.min(0.1f, Math.max(0.0f, (now - lastRenderFrameMs) / 1000.0f));
        lastRenderFrameMs = now;

        if (telemetryActive && now - telemetryUpdatedMs > 1200L) {
            telemetryActive = false;
            telemetryApActive = false;
            warningRatioPercent = 0;
        }

        boolean riding = mc.player.isPassenger();
        boolean onSubLevel = Sable.HELPER.getTrackingOrVehicleSubLevel(mc.player) != null;
        boolean withinRange = riding || onSubLevel || telemetryWorldDist <= ClientConfig.DASHBOARD_PROXIMITY_RANGE.get();
        boolean movingOrRiding = riding || (!ClientConfig.DASHBOARD_ONLY_WHEN_RIDING.get() && (telemetrySpeedMps >= 0.45f || telemetryApActive));
        boolean activeVisible = telemetryActive && withinRange && movingOrRiding;

        List<HudLine> currentLines = List.of();
        if (activeVisible) {
            List<HudLine> built = new ArrayList<>(5);
            if (ClientConfig.DASHBOARD_HUD_ENABLED.get()) {
                built.add(buildDashboardLine(telemetrySpeedMps, telemetryAheadLimitMps, telemetryAheadCurveDist));
                if (telemetryApActive) {
                    built.add(buildAutopilotLine(telemetryApPhase, telemetryApStation, telemetryApDist, telemetryApWaitSec, telemetryApOverheat));
                }
            }
            if (ClientConfig.PROBE_HUD_ENABLED.get()) {
                int maxDist = computeClientProbeMaxDist(telemetrySpeedMps);
                HudLine dangerProbe = buildDangerProbeLine(maxDist, telemetryDiscontinuityDist, telemetryRedSignalDist);
                if (dangerProbe != null) {
                    built.add(dangerProbe);
                }
                HudLine stationProbe = buildStationProbeLine(maxDist, telemetryStationDist, telemetryStationName);
                if (stationProbe != null) {
                    built.add(stationProbe);
                }
            }
            if (ClientConfig.CURVE_WARNING_ENABLED.get() && warningRatioPercent > 0) {
                HudLine curveLine = buildCurveWarningLine(warningRatioPercent, warningProtected);
                if (curveLine != null) {
                    built.add(curveLine);
                }
            }
            currentLines = built;
        }

        if (!currentLines.isEmpty()) {
            lastRenderedLines = currentLines;
            hudAlpha = Math.min(1.0f, hudAlpha + dt * 6.5f);
        } else {
            hudAlpha = Math.max(0.0f, hudAlpha - dt * 2.4f);
            if (hudAlpha < 0.05f) {
                hudAlpha = 0.0f;
                lastRenderedLines = List.of();
                return;
            }
        }

        if (!lastRenderedLines.isEmpty() && hudAlpha >= 0.05f) {
            GuiGraphics graphics = event.getGuiGraphics();
            renderHudStack(graphics, mc, graphics.guiWidth(), graphics.guiHeight(), lastRenderedLines, hudAlpha);
        }
    }

    private static int computeClientProbeMaxDist(float speedMps) {
        int base = ClientConfig.PROBE_DISTANCE_LIMIT.get();
        if (!ClientConfig.PROBE_SPEED_SCALING.get()) {
            return base;
        }
        return (int) Math.max(base, SimurailDerailToggle.computeDynamicScanRange(speedMps));
    }

    public static void renderPreviewHud(GuiGraphics graphics, int sw, int sh) {
        Minecraft mc = Minecraft.getInstance();
        List<HudLine> sample = new ArrayList<>(4);
        sample.add(buildDashboardLine(45.0f, 20.0f, 185.0f));
        sample.add(buildAutopilotLine(Phase.CRUISING.id, "Central", 185.0f, 0, false));
        sample.add(new HudLine(
                Component.translatable("hud.simurail_derail_toggle.station", "Central", 380)
                        .withStyle(ChatFormatting.AQUA),
                0xAA38BDF8
        ));
        sample.add(new HudLine(
                Component.translatable("hud.simurail_derail_toggle.caution", 86)
                        .withStyle(ChatFormatting.GOLD),
                0xCCF59E0B
        ));
        renderHudStack(graphics, mc, sw, sh, sample, 1.0f);
    }

    private static HudLine buildAutopilotLine(int phaseId, String station, float distMeters, int waitSec, boolean overheated) {
        Phase phase = Phase.byId(phaseId);
        ChatFormatting phaseStyle;
        int accentColor;
        Component statusComp;

        if (overheated || phase == Phase.OVERHEAT) {
            phaseStyle = ChatFormatting.GOLD;
            accentColor = 0xCCF97316;
            statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.overheat")
                    .withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
        } else {
            switch (phase) {
                case CURVE_SLOW -> {
                    phaseStyle = ChatFormatting.GOLD;
                    accentColor = 0xCCF59E0B;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.curve").withStyle(phaseStyle);
                }
                case APPROACHING -> {
                    phaseStyle = ChatFormatting.AQUA;
                    accentColor = 0xAA38BDF8;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.approaching").withStyle(phaseStyle);
                }
                case RED_SIGNAL -> {
                    phaseStyle = ChatFormatting.RED;
                    accentColor = 0xCCEF4444;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.red_signal").withStyle(phaseStyle);
                }
                case DOCKED -> {
                    phaseStyle = ChatFormatting.GREEN;
                    accentColor = 0xAA22C55E;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.docked", Math.max(0, waitSec)).withStyle(phaseStyle);
                }
                case EMERGENCY_BRAKE -> {
                    phaseStyle = ChatFormatting.RED;
                    accentColor = 0xCCEF4444;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.emergency").withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
                }
                case PAUSED_MANUAL -> {
                    phaseStyle = ChatFormatting.GRAY;
                    accentColor = 0x9994A3B8;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.paused").withStyle(phaseStyle);
                }
                case NO_DRIVER -> {
                    phaseStyle = ChatFormatting.YELLOW;
                    accentColor = 0xCCF59E0B;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.no_driver").withStyle(phaseStyle);
                }
                case NO_PATH -> {
                    phaseStyle = ChatFormatting.LIGHT_PURPLE;
                    accentColor = 0xAAC084FC;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.no_path").withStyle(phaseStyle);
                }
                case DISABLED -> {
                    phaseStyle = ChatFormatting.DARK_GRAY;
                    accentColor = 0x8864748B;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.disabled").withStyle(phaseStyle);
                }
                case NO_POWER -> {
                    phaseStyle = ChatFormatting.YELLOW;
                    accentColor = 0xCCF59E0B;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.no_power").withStyle(phaseStyle);
                }
                case OBSTACLE -> {
                    phaseStyle = ChatFormatting.GOLD;
                    accentColor = 0xCCF97316;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.obstacle").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
                }
                default -> {
                    phaseStyle = ChatFormatting.GREEN;
                    accentColor = 0xAA10B981;
                    statusComp = Component.translatable("hud.simurail_derail_toggle.ap_phase.cruising").withStyle(phaseStyle);
                }
            }
        }

        String stLabel = (station != null && !station.isEmpty()) ? station : "?";
        MutableComponent line = Component.translatable("hud.simurail_derail_toggle.ap_prefix")
                .withStyle(ChatFormatting.AQUA);
        if (distMeters >= 0.0f) {
            line.append(Component.literal(" -> [" + stLabel + "] (" + Math.round(distMeters) + "m) · ").withStyle(ChatFormatting.WHITE));
        } else if (!stLabel.equals("?")) {
            line.append(Component.literal(" -> [" + stLabel + "] · ").withStyle(ChatFormatting.WHITE));
        } else {
            line.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY));
        }
        line.append(statusComp);
        return new HudLine(line, accentColor);
    }

    private static HudLine buildDashboardLine(float speedMps, float aheadLimitMps, float aheadCurveDist) {
        boolean kmh = ClientConfig.SPEED_UNIT.get() == ClientConfig.SpeedUnit.KM_H;
        String speedStr = formatSpeed(speedMps, kmh);

        boolean protectedInf = !clientDerailEnabled && clientTolerancePercent <= 0;
        Component limitPart;
        int accentColor;
        boolean hasDist = aheadCurveDist >= 6.0f;
        int curveMeters = Math.max(0, Math.round(aheadCurveDist));

        if (aheadLimitMps <= 0.0f) {
            limitPart = Component.translatable("hud.simurail_derail_toggle.dash_straight")
                    .withStyle(ChatFormatting.GREEN);
            accentColor = 0xAA22C55E;
        } else if (protectedInf) {
            String rawStr = formatSpeed(aheadLimitMps, kmh);
            limitPart = (hasDist
                    ? Component.translatable("hud.simurail_derail_toggle.dash_limit_protected_dist", rawStr, curveMeters)
                    : Component.translatable("hud.simurail_derail_toggle.dash_limit_protected", rawStr))
                    .withStyle(ChatFormatting.AQUA);
            accentColor = 0xAA38BDF8;
        } else {
            double scale = clientDerailEnabled ? 1.0 : (clientTolerancePercent / 100.0);
            double effectiveLimit = aheadLimitMps * scale;
            String limStr = formatSpeed((float) effectiveLimit, kmh);
            double ratio = effectiveLimit > 0.01 ? (speedMps / effectiveLimit) : 0.0;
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
            limitPart = (hasDist
                    ? Component.translatable("hud.simurail_derail_toggle.dash_limit_dist", limStr, curveMeters)
                    : Component.translatable("hud.simurail_derail_toggle.dash_limit", limStr))
                    .withStyle(color);
        }

        MutableComponent line = Component.translatable("hud.simurail_derail_toggle.dash_speed", speedStr)
                .withStyle(ChatFormatting.WHITE)
                .append(Component.literal("  │  ").withStyle(ChatFormatting.DARK_GRAY))
                .append(limitPart);
        return new HudLine(line, accentColor);
    }

    private static HudLine buildDangerProbeLine(int maxDist, float discontinuityDist, float redSignalDist) {
        boolean hasDisc = discontinuityDist >= 0.0f && discontinuityDist <= maxDist;
        boolean hasRed = redSignalDist >= 0.0f && redSignalDist <= maxDist;
        if (!hasDisc && !hasRed) {
            return null;
        }
        if (hasDisc && (!hasRed || discontinuityDist <= redSignalDist)) {
            int m = Math.max(0, Math.round(discontinuityDist));
            return new HudLine(
                    Component.translatable("hud.simurail_derail_toggle.discontinuity", m)
                            .withStyle(ChatFormatting.RED, ChatFormatting.BOLD),
                    0xCCEF4444
            );
        }
        int m = Math.max(0, Math.round(redSignalDist));
        return new HudLine(
                Component.translatable("hud.simurail_derail_toggle.red_signal", m)
                        .withStyle(ChatFormatting.RED),
                0xCCEF4444
        );
    }

    private static HudLine buildStationProbeLine(int maxDist, float stationDist, String stationName) {
        if (stationDist < 0.0f || stationDist > maxDist) {
            return null;
        }
        int m = Math.max(0, Math.round(stationDist));
        if (stationName != null && !stationName.isEmpty()) {
            return new HudLine(
                    Component.translatable("hud.simurail_derail_toggle.station", stationName, m)
                            .withStyle(ChatFormatting.AQUA),
                    0xAA38BDF8
            );
        }
        return new HudLine(
                Component.translatable("hud.simurail_derail_toggle.station_unnamed", m)
                        .withStyle(ChatFormatting.AQUA),
                0xAA38BDF8
        );
    }

    private static HudLine buildCurveWarningLine(int ratio, boolean isProtected) {
        if (isProtected) {
            if (!ClientConfig.WARN_WHEN_PROTECTED.get() || ratio < 100) {
                return null;
            }
            return new HudLine(
                    Component.translatable("hud.simurail_derail_toggle.protected", ratio)
                            .withStyle(ChatFormatting.AQUA),
                    0xAA38BDF8
            );
        }
        int threshold = ClientConfig.WARNING_THRESHOLD_PERCENT.get();
        if (ratio < threshold) {
            return null;
        }
        if (ratio >= 95) {
            return new HudLine(
                    Component.translatable("hud.simurail_derail_toggle.danger", ratio)
                            .withStyle(ChatFormatting.RED, ChatFormatting.BOLD),
                    0xCCEF4444
            );
        }
        return new HudLine(
                Component.translatable("hud.simurail_derail_toggle.caution", ratio)
                        .withStyle(ChatFormatting.GOLD),
                0xCCF59E0B
        );
    }

    private static void renderHudStack(GuiGraphics graphics, Minecraft mc, int sw, int sh, List<HudLine> lines, float alpha) {
        ClientConfig.HudAnchor anchor = ClientConfig.DASHBOARD_ANCHOR.get();
        int offsetX = ClientConfig.DASHBOARD_OFFSET_X.get();
        int offsetY = ClientConfig.DASHBOARD_OFFSET_Y.get();
        int rowH = 14;
        int rowStep = 17;

        boolean stackDown = anchor == ClientConfig.HudAnchor.TOP_CENTER
                || anchor == ClientConfig.HudAnchor.TOP_LEFT
                || anchor == ClientConfig.HudAnchor.TOP_RIGHT;

        int baseY = switch (anchor) {
            case TOP_CENTER, TOP_LEFT, TOP_RIGHT -> 10;
            case BOTTOM_LEFT, BOTTOM_RIGHT -> sh - 24;
            case BOTTOM_CENTER -> sh - 54;
        };

        int maxBoxW = 0;
        for (HudLine hl : lines) {
            maxBoxW = Math.max(maxBoxW, mc.font.width(hl.text()) + 14);
        }

        int baseAnchorX = switch (anchor) {
            case TOP_LEFT, BOTTOM_LEFT -> 10;
            case TOP_RIGHT, BOTTOM_RIGHT -> Math.max(10, sw - maxBoxW - 10);
            case TOP_CENTER, BOTTOM_CENTER -> (sw - maxBoxW) / 2;
        };

        int groupX = Mth.clamp(baseAnchorX + offsetX, 4, Math.max(4, sw - maxBoxW - 4));
        int minY = stackDown ? 4 : 4 + (lines.size() - 1) * rowStep;
        int maxY = stackDown ? Math.max(minY, sh - rowH - 4 - (lines.size() - 1) * rowStep) : Math.max(minY, sh - rowH - 4);
        int anchorY = Mth.clamp(baseY + offsetY, minY, maxY);

        int bgColor = applyAlpha(0x99000000, alpha);
        int textAlphaBits = Math.max(8, Math.min(255, Math.round(alpha * 255.0f))) << 24;
        int textColor = textAlphaBits | 0x00FFFFFF;

        for (int i = 0; i < lines.size(); i++) {
            HudLine hl = lines.get(i);
            int textW = mc.font.width(hl.text());
            int boxW = textW + 14;
            int x = switch (anchor) {
                case TOP_LEFT, BOTTOM_LEFT -> groupX;
                case TOP_RIGHT, BOTTOM_RIGHT -> groupX + (maxBoxW - boxW);
                case TOP_CENTER, BOTTOM_CENTER -> groupX + (maxBoxW - boxW) / 2;
            };
            int y = stackDown ? (anchorY + i * rowStep) : (anchorY - i * rowStep);

            int accent = applyAlpha(hl.accentColor(), alpha);
            graphics.fill(x, y, x + boxW, y + rowH, bgColor);
            graphics.fill(x, y, x + 2, y + rowH, accent);
            graphics.fill(x + boxW - 2, y, x + boxW, y + rowH, accent);
            graphics.drawString(mc.font, hl.text(), x + 7, y + 3, textColor, true);
        }
    }

    private static int applyAlpha(int argb, float alpha) {
        int a = (argb >>> 24) & 0xFF;
        int scaled = Math.max(0, Math.min(255, Math.round(a * alpha)));
        return (scaled << 24) | (argb & 0x00FFFFFF);
    }

    private static void renderOverheatPopupBanner(GuiGraphics graphics, Minecraft mc, long now) {
        long rem = overheatPopupUntilMs - now;
        float alpha = rem < 500L ? Math.max(0.05f, rem / 500.0f) : 1.0f;
        boolean pulse = ((now / 180L) & 1L) == 0L;

        Component title = Component.translatable(
                overheatPopupDerailed
                        ? "toast.simurail_derail_toggle.overheat_derail.title"
                        : "toast.simurail_derail_toggle.overheat_warn.title"
        ).withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
        Component sub = Component.translatable(
                overheatPopupDerailed
                        ? "toast.simurail_derail_toggle.overheat_derail.desc"
                        : "toast.simurail_derail_toggle.overheat_warn.desc",
                overheatPopupSpeedKmh
        ).withStyle(ChatFormatting.GOLD);

        int sw = graphics.guiWidth();
        int boxW = Math.max(210, Math.max(mc.font.width(title), mc.font.width(sub)) + 28);
        int boxH = 34;
        int x = (sw - boxW) / 2;
        int y = 26;

        int bg = applyAlpha(0xD0160606, alpha);
        int border = applyAlpha(pulse ? 0xFFEF4444 : 0xFFF97316, alpha);
        int titleCol = applyAlpha(0xFFFFFFFF, alpha);

        graphics.fill(x - 2, y - 2, x + boxW + 2, y + boxH + 2, border);
        graphics.fill(x, y, x + boxW, y + boxH, bg);
        graphics.drawCenteredString(mc.font, title, sw / 2, y + 6, titleCol);
        graphics.drawCenteredString(mc.font, sub, sw / 2, y + 19, titleCol);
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
