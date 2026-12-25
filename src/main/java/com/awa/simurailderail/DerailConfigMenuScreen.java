package com.awa.simurailderail;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.network.PacketDistributor;

public class DerailConfigMenuScreen extends Screen {
    private final Screen parent;

    private Button derailButton;
    private Button toleranceButton;
    private Button adhesionButton;
    private Button hudButton;
    private Button probeButton;
    private Button autopilotButton;
    private Button autopilotSpeedButton;
    private Button autopilotForceLoadButton;

    public DerailConfigMenuScreen(Screen parent) {
        super(Component.translatable("gui.simurail_derail_toggle.menu.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int gap = 8;
        int colW = Math.min(182, Math.max(130, (this.width - 32 - gap) / 2));
        int leftColX = (this.width - (colW * 2 + gap)) / 2;
        int rightColX = leftColX + colW + gap;
        int startY = Math.max(42, (this.height - 180) / 2);
        int stepY = 24;

        this.derailButton = Button.builder(Component.empty(), b ->
                        PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(SimurailDerailToggle.ACTION_TOGGLE_DERAIL)))
                .bounds(leftColX, startY, colW, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.derail.tooltip")))
                .build();
        this.addRenderableWidget(this.derailButton);

        this.autopilotButton = Button.builder(Component.empty(), b ->
                        PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(SimurailDerailToggle.ACTION_TOGGLE_AUTOPILOT)))
                .bounds(rightColX, startY, colW, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.autopilot.tooltip")))
                .build();
        this.addRenderableWidget(this.autopilotButton);

        this.toleranceButton = Button.builder(Component.empty(), b ->
                        PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(SimurailDerailToggle.ACTION_CYCLE_TOLERANCE)))
                .bounds(leftColX, startY + stepY, colW, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.tolerance.tooltip")))
                .build();
        this.addRenderableWidget(this.toleranceButton);

        this.autopilotSpeedButton = Button.builder(Component.empty(), b ->
                        PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(SimurailDerailToggle.ACTION_CYCLE_AUTOPILOT_SPEED)))
                .bounds(rightColX, startY + stepY, colW, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.autopilot_speed.tooltip")))
                .build();
        this.addRenderableWidget(this.autopilotSpeedButton);

        this.adhesionButton = Button.builder(Component.empty(), b ->
                        PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(SimurailDerailToggle.ACTION_CYCLE_ADHESION)))
                .bounds(leftColX, startY + stepY * 2, colW, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.adhesion.tooltip")))
                .build();
        this.addRenderableWidget(this.adhesionButton);

        this.autopilotForceLoadButton = Button.builder(Component.empty(), b ->
                        PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(SimurailDerailToggle.ACTION_TOGGLE_AUTOPILOT_FORCELOAD)))
                .bounds(rightColX, startY + stepY * 2, colW, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.autopilot_forceload.tooltip")))
                .build();
        this.addRenderableWidget(this.autopilotForceLoadButton);

        this.hudButton = Button.builder(Component.empty(), b -> {
                    cycleDashboardHudMode();
                    refreshButtons();
                })
                .bounds(leftColX, startY + stepY * 3, colW, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.hud.tooltip")))
                .build();
        this.addRenderableWidget(this.hudButton);

        this.probeButton = Button.builder(Component.empty(), b -> {
                    ClientConfig.PROBE_HUD_ENABLED.set(!ClientConfig.PROBE_HUD_ENABLED.get());
                    ClientConfig.SPEC.save();
                    refreshButtons();
                })
                .bounds(rightColX, startY + stepY * 3, colW, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.probe.tooltip")))
                .build();
        this.addRenderableWidget(this.probeButton);

        Button hudPosButton = Button.builder(
                        Component.translatable("gui.simurail_derail_toggle.menu.hud_pos"),
                        b -> {
                            if (this.minecraft != null) {
                                this.minecraft.setScreen(new HudPositionScreen(this));
                            }
                        })
                .bounds(leftColX, startY + stepY * 4, colW, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.hud_pos.tooltip")))
                .build();
        this.addRenderableWidget(hudPosButton);

        Button clientCfgButton = Button.builder(
                        Component.translatable("gui.simurail_derail_toggle.menu.client_config"),
                        b -> {
                            if (this.minecraft != null && ClientHandler.getModContainer() != null) {
                                this.minecraft.setScreen(new ConfigurationScreen(ClientHandler.getModContainer(), this));
                            }
                        })
                .bounds(rightColX, startY + stepY * 4, colW, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.client_config.tooltip")))
                .build();
        this.addRenderableWidget(clientCfgButton);

        Button doneButton = Button.builder(CommonComponents.GUI_DONE, b -> this.onClose())
                .bounds((this.width - 140) / 2, Math.min(this.height - 26, startY + stepY * 5 + 8), 140, 20)
                .build();
        this.addRenderableWidget(doneButton);

        refreshButtons();
    }

    private static void cycleDashboardHudMode() {
        boolean enabled = ClientConfig.DASHBOARD_HUD_ENABLED.get();
        ClientConfig.SpeedUnit unit = ClientConfig.SPEED_UNIT.get();
        if (!enabled) {
            ClientConfig.DASHBOARD_HUD_ENABLED.set(true);
            ClientConfig.SPEED_UNIT.set(ClientConfig.SpeedUnit.KM_H);
        } else if (unit == ClientConfig.SpeedUnit.KM_H) {
            ClientConfig.SPEED_UNIT.set(ClientConfig.SpeedUnit.M_S);
        } else {
            ClientConfig.DASHBOARD_HUD_ENABLED.set(false);
        }
        ClientConfig.SPEC.save();
    }

    public void refreshButtons() {
        if (this.derailButton == null) {
            return;
        }
        boolean derailOn = ClientHandler.isClientDerailEnabled();
        this.derailButton.setMessage(Component.translatable(
                derailOn ? "gui.simurail_derail_toggle.button.on" : "gui.simurail_derail_toggle.button.off"
        ).withStyle(derailOn ? ChatFormatting.GOLD : ChatFormatting.GREEN));

        int tol = ClientHandler.getClientTolerancePercent();
        if (derailOn) {
            this.toleranceButton.setMessage(Component.translatable("gui.simurail_derail_toggle.menu.tolerance_disabled")
                    .withStyle(ChatFormatting.GRAY));
        } else if (tol <= 0) {
            this.toleranceButton.setMessage(Component.translatable("gui.simurail_derail_toggle.menu.tolerance_inf")
                    .withStyle(ChatFormatting.GREEN));
        } else {
            this.toleranceButton.setMessage(Component.translatable(
                    "gui.simurail_derail_toggle.menu.tolerance_scale",
                    SimurailDerailToggle.formatMultiplier(tol)
            ).withStyle(ChatFormatting.YELLOW));
        }

        int adhesion = ClientHandler.getClientAdhesionPercent();
        if (adhesion <= 0) {
            this.adhesionButton.setMessage(Component.translatable("gui.simurail_derail_toggle.menu.adhesion_antislip")
                    .withStyle(ChatFormatting.AQUA));
        } else if (adhesion == 100) {
            this.adhesionButton.setMessage(Component.translatable("gui.simurail_derail_toggle.menu.adhesion_vanilla")
                    .withStyle(ChatFormatting.WHITE));
        } else {
            this.adhesionButton.setMessage(Component.translatable(
                    "gui.simurail_derail_toggle.menu.adhesion_scale",
                    SimurailDerailToggle.formatMultiplier(adhesion)
            ).withStyle(ChatFormatting.GREEN));
        }

        if (!ClientConfig.DASHBOARD_HUD_ENABLED.get()) {
            this.hudButton.setMessage(Component.translatable("gui.simurail_derail_toggle.menu.hud_off")
                    .withStyle(ChatFormatting.GRAY));
        } else if (ClientConfig.SPEED_UNIT.get() == ClientConfig.SpeedUnit.KM_H) {
            this.hudButton.setMessage(Component.translatable("gui.simurail_derail_toggle.menu.hud_kmh")
                    .withStyle(ChatFormatting.AQUA));
        } else {
            this.hudButton.setMessage(Component.translatable("gui.simurail_derail_toggle.menu.hud_ms")
                    .withStyle(ChatFormatting.AQUA));
        }

        boolean probeOn = ClientConfig.PROBE_HUD_ENABLED.get();
        this.probeButton.setMessage(Component.translatable(
                probeOn ? "gui.simurail_derail_toggle.menu.probe_on" : "gui.simurail_derail_toggle.menu.probe_off"
        ).withStyle(probeOn ? ChatFormatting.GREEN : ChatFormatting.GRAY));

        boolean apOn = ClientHandler.isClientAutopilotEnabled();
        this.autopilotButton.setMessage(Component.translatable(
                apOn ? "gui.simurail_derail_toggle.menu.autopilot_on" : "gui.simurail_derail_toggle.menu.autopilot_off"
        ).withStyle(apOn ? ChatFormatting.GREEN : ChatFormatting.RED));

        int apKmh = ClientHandler.getClientAutopilotCruiseKmh();
        if (apKmh <= 0) {
            this.autopilotSpeedButton.setMessage(Component.translatable("gui.simurail_derail_toggle.menu.autopilot_speed_full")
                    .withStyle(ChatFormatting.GOLD));
        } else {
            this.autopilotSpeedButton.setMessage(Component.translatable("gui.simurail_derail_toggle.menu.autopilot_speed_limit", apKmh)
                    .withStyle(ChatFormatting.AQUA));
        }

        boolean flOn = ClientHandler.isClientAutopilotForceLoad();
        this.autopilotForceLoadButton.setMessage(Component.translatable(
                flOn ? "gui.simurail_derail_toggle.menu.autopilot_forceload_on" : "gui.simurail_derail_toggle.menu.autopilot_forceload_off"
        ).withStyle(flOn ? ChatFormatting.GREEN : ChatFormatting.GRAY));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int titleY = Math.max(10, (this.height - 180) / 2 - 26);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, titleY, 0xFFFFFF);
        Component hint = Component.translatable(
                "gui.simurail_derail_toggle.menu.hotkey_hint",
                ClientHandler.TOGGLE_KEY.getTranslatedKeyMessage()
        ).withStyle(ChatFormatting.GRAY);
        graphics.drawCenteredString(this.font, hint, this.width / 2, titleY + 11, 0xAAAAAA);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }
}
