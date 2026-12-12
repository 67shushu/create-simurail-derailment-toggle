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

    public DerailConfigMenuScreen(Screen parent) {
        super(Component.translatable("gui.simurail_derail_toggle.menu.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int btnWidth = 260;
        int startY = Math.max(40, (this.height - 210) / 2);
        int leftX = (this.width - btnWidth) / 2;
        int stepY = 24;

        this.derailButton = Button.builder(Component.empty(), b ->
                        PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(SimurailDerailToggle.ACTION_TOGGLE_DERAIL)))
                .bounds(leftX, startY, btnWidth, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.derail.tooltip")))
                .build();
        this.addRenderableWidget(this.derailButton);

        this.toleranceButton = Button.builder(Component.empty(), b ->
                        PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(SimurailDerailToggle.ACTION_CYCLE_TOLERANCE)))
                .bounds(leftX, startY + stepY, btnWidth, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.tolerance.tooltip")))
                .build();
        this.addRenderableWidget(this.toleranceButton);

        this.adhesionButton = Button.builder(Component.empty(), b ->
                        PacketDistributor.sendToServer(new SimurailDerailToggle.ToggleDerailPayload(SimurailDerailToggle.ACTION_CYCLE_ADHESION)))
                .bounds(leftX, startY + stepY * 2, btnWidth, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.adhesion.tooltip")))
                .build();
        this.addRenderableWidget(this.adhesionButton);

        this.hudButton = Button.builder(Component.empty(), b -> {
                    cycleDashboardHudMode();
                    refreshButtons();
                })
                .bounds(leftX, startY + stepY * 3, btnWidth, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.hud.tooltip")))
                .build();
        this.addRenderableWidget(this.hudButton);

        this.probeButton = Button.builder(Component.empty(), b -> {
                    ClientConfig.PROBE_HUD_ENABLED.set(!ClientConfig.PROBE_HUD_ENABLED.get());
                    ClientConfig.SPEC.save();
                    refreshButtons();
                })
                .bounds(leftX, startY + stepY * 4, btnWidth, 20)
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
                .bounds(leftX, startY + stepY * 5, btnWidth, 20)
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
                .bounds(leftX, startY + stepY * 6, btnWidth, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.simurail_derail_toggle.menu.client_config.tooltip")))
                .build();
        this.addRenderableWidget(clientCfgButton);

        Button doneButton = Button.builder(CommonComponents.GUI_DONE, b -> this.onClose())
                .bounds((this.width - 140) / 2, Math.min(this.height - 26, startY + stepY * 7 + 8), 140, 20)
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
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int titleY = Math.max(12, (this.height - 210) / 2 - 24);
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
