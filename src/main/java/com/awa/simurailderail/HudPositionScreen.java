package com.awa.simurailderail;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public class HudPositionScreen extends Screen {
    private final Screen parent;
    private boolean draggingHud = false;
    private int dragLastMouseX = 0;
    private int dragLastMouseY = 0;

    public HudPositionScreen(Screen parent) {
        super(Component.translatable("gui.simurail_derail_toggle.hud_pos.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cy = this.height / 2;
        int btnW = 86;
        int gap = 4;
        int row1Start = this.width / 2 - (btnW * 3 + gap * 2) / 2;

        addDockButton(row1Start, cy - 18, btnW, "gui.simurail_derail_toggle.hud_pos.top_left", ClientConfig.HudAnchor.TOP_LEFT);
        addDockButton(row1Start + btnW + gap, cy - 18, btnW, "gui.simurail_derail_toggle.hud_pos.top_center", ClientConfig.HudAnchor.TOP_CENTER);
        addDockButton(row1Start + (btnW + gap) * 2, cy - 18, btnW, "gui.simurail_derail_toggle.hud_pos.top_right", ClientConfig.HudAnchor.TOP_RIGHT);

        addDockButton(row1Start, cy + 6, btnW, "gui.simurail_derail_toggle.hud_pos.bottom_left", ClientConfig.HudAnchor.BOTTOM_LEFT);
        addDockButton(row1Start + btnW + gap, cy + 6, btnW, "gui.simurail_derail_toggle.hud_pos.bottom_center", ClientConfig.HudAnchor.BOTTOM_CENTER);
        addDockButton(row1Start + (btnW + gap) * 2, cy + 6, btnW, "gui.simurail_derail_toggle.hud_pos.bottom_right", ClientConfig.HudAnchor.BOTTOM_RIGHT);

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.simurail_derail_toggle.hud_pos.reset"),
                        b -> {
                            ClientConfig.DASHBOARD_OFFSET_X.set(0);
                            ClientConfig.DASHBOARD_OFFSET_Y.set(0);
                            ClientConfig.SPEC.save();
                        })
                .bounds(this.width / 2 - 94, cy + 34, 90, 20)
                .build());

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose())
                .bounds(this.width / 2 + 4, cy + 34, 90, 20)
                .build());
    }

    private void addDockButton(int x, int y, int width, String key, ClientConfig.HudAnchor anchor) {
        this.addRenderableWidget(Button.builder(Component.translatable(key), b -> {
                    ClientConfig.DASHBOARD_ANCHOR.set(anchor);
                    ClientConfig.DASHBOARD_OFFSET_X.set(0);
                    ClientConfig.DASHBOARD_OFFSET_Y.set(0);
                    ClientConfig.SPEC.save();
                })
                .bounds(x, y, width, 20)
                .build());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0) {
            this.draggingHud = true;
            this.dragLastMouseX = (int) mouseX;
            this.dragLastMouseY = (int) mouseY;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.draggingHud && button == 0) {
            int dx = (int) mouseX - this.dragLastMouseX;
            int dy = (int) mouseY - this.dragLastMouseY;
            this.dragLastMouseX = (int) mouseX;
            this.dragLastMouseY = (int) mouseY;
            int newX = Mth.clamp(ClientConfig.DASHBOARD_OFFSET_X.get() + dx, -600, 600);
            int newY = Mth.clamp(ClientConfig.DASHBOARD_OFFSET_Y.get() + dy, -600, 600);
            ClientConfig.DASHBOARD_OFFSET_X.set(newX);
            ClientConfig.DASHBOARD_OFFSET_Y.set(newY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.draggingHud && button == 0) {
            this.draggingHud = false;
            ClientConfig.SPEC.save();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int cy = this.height / 2;
        graphics.drawCenteredString(this.font, this.title, this.width / 2, cy - 48, 0xFFFFFF);
        Component hint = Component.translatable(
                "gui.simurail_derail_toggle.hud_pos.hint",
                ClientConfig.DASHBOARD_ANCHOR.get().name(),
                ClientConfig.DASHBOARD_OFFSET_X.get(),
                ClientConfig.DASHBOARD_OFFSET_Y.get()
        ).withStyle(ChatFormatting.GRAY);
        graphics.drawCenteredString(this.font, hint, this.width / 2, cy - 34, 0xCCCCCC);

        ClientHandler.renderPreviewHud(graphics, this.width, this.height);
    }

    @Override
    public void onClose() {
        ClientConfig.SPEC.save();
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }
}
