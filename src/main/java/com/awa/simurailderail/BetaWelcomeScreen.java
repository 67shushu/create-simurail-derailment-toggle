package com.awa.simurailderail;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModContainer;

import java.net.URI;
import java.util.List;

/**
 * Startup notice screen shown once on client launch for beta builds.
 */
public class BetaWelcomeScreen extends Screen {
    public static final String MODRINTH_CHANGELOG_URL = "https://modrinth.com/mod/90e00fDC/versions";
    public static final String GITHUB_RELEASES_URL = "https://github.com/67shushu/create-simurail-derailment-toggle/releases";
    private static final String FALLBACK_VERSION = "2.0.0-beta-17";

    private final Screen parent;
    private final String displayVersion;
    private boolean openedWebsite;

    private int cardX;
    private int cardY;
    private int cardW;
    private int cardH;
    private int warningBoxY;
    private int warningBoxH;
    private int highlightsY;
    private int urlHintY;
    private int buttonsTopY;
    private List<FormattedCharSequence> warningLines = List.of();
    private List<FormattedCharSequence> highlightLines = List.of();

    public BetaWelcomeScreen(Screen parent) {
        super(Component.translatable("gui.simurail_derail_toggle.beta_notice.screen_title"));
        this.parent = parent;
        this.displayVersion = resolveDisplayVersion();
    }

    private static String resolveDisplayVersion() {
        ModContainer container = ClientHandler.getModContainer();
        String raw = container != null ? container.getModInfo().getVersion().toString() : FALLBACK_VERSION;
        if (raw == null || raw.isBlank()) {
            raw = FALLBACK_VERSION;
        }
        return raw.startsWith("v") || raw.startsWith("V") ? raw : "v" + raw;
    }

    @Override
    protected void init() {
        int lineH = this.font.lineHeight + 1;
        Component warnBody = Component.translatable("gui.simurail_derail_toggle.beta_notice.warning_body");
        Component highlights = Component.translatable("gui.simurail_derail_toggle.beta_notice.highlights");

        this.cardW = Math.min(404, Math.max(256, this.width - 24));
        int innerW = this.cardW - 28;
        this.warningLines = this.font.split(warnBody, innerW - 14);
        this.highlightLines = this.font.split(highlights, innerW);

        this.warningBoxH = 19 + this.warningLines.size() * lineH + 5;
        int highlightsH = Math.max(lineH, this.highlightLines.size() * lineH);
        int desiredH = 42 + this.warningBoxH + 5 + highlightsH + 4 + 13 + 48 + 8;

        // Widen card slightly on short screens so wrapped lines become fewer
        if (desiredH > this.height - 12 && this.width > this.cardW + 40) {
            this.cardW = Math.min(480, this.width - 16);
            innerW = this.cardW - 28;
            this.warningLines = this.font.split(warnBody, innerW - 14);
            this.highlightLines = this.font.split(highlights, innerW);
            this.warningBoxH = 19 + this.warningLines.size() * lineH + 5;
            highlightsH = Math.max(lineH, this.highlightLines.size() * lineH);
            desiredH = 42 + this.warningBoxH + 5 + highlightsH + 4 + 13 + 48 + 8;
        }

        this.cardH = Math.min(Math.max(150, desiredH), Math.max(150, this.height - 12));
        this.cardX = (this.width - this.cardW) / 2;
        this.cardY = Math.max(6, (this.height - this.cardH) / 2);

        this.warningBoxY = this.cardY + 42;
        this.highlightsY = this.warningBoxY + this.warningBoxH + 5;
        this.urlHintY = this.highlightsY + highlightsH + 4;

        int row2Y = this.cardY + this.cardH - 28;
        int row1Y = row2Y - 23;
        this.buttonsTopY = row1Y - 4;

        int btnGap = 8;
        int halfW = (innerW - btnGap) / 2;
        int leftX = this.cardX + 14;
        int rightX = leftX + halfW + btnGap;

        Button changelogBtn = Button.builder(
                        Component.translatable("gui.simurail_derail_toggle.beta_notice.changelog")
                                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                        b -> openExternalUrl(MODRINTH_CHANGELOG_URL)
                )
                .bounds(leftX, row1Y, halfW, 20)
                .tooltip(Tooltip.create(Component.translatable(
                        "gui.simurail_derail_toggle.beta_notice.changelog.tooltip",
                        MODRINTH_CHANGELOG_URL
                )))
                .build();
        this.addRenderableWidget(changelogBtn);

        Button githubBtn = Button.builder(
                        Component.translatable("gui.simurail_derail_toggle.beta_notice.website")
                                .withStyle(ChatFormatting.AQUA),
                        b -> openExternalUrl(GITHUB_RELEASES_URL)
                )
                .bounds(rightX, row1Y, halfW, 20)
                .tooltip(Tooltip.create(Component.translatable(
                        "gui.simurail_derail_toggle.beta_notice.website.tooltip",
                        GITHUB_RELEASES_URL
                )))
                .build();
        this.addRenderableWidget(githubBtn);

        Button continueBtn = Button.builder(
                        Component.translatable("gui.simurail_derail_toggle.beta_notice.continue")
                                .withStyle(ChatFormatting.GREEN),
                        b -> this.onClose()
                )
                .bounds(leftX, row2Y, innerW, 20)
                .build();
        this.addRenderableWidget(continueBtn);
    }

    private void openExternalUrl(String url) {
        try {
            Util.getPlatform().openUri(URI.create(url));
            this.openedWebsite = true;
        } catch (Exception e) {
            SimurailDerailToggle.LOGGER.warn("Failed to open mod website URL {}", url, e);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);

        graphics.fill(this.cardX - 3, this.cardY - 3, this.cardX + this.cardW + 3, this.cardY + this.cardH + 3, 0x77000000);
        graphics.fill(this.cardX, this.cardY, this.cardX + this.cardW, this.cardY + this.cardH, 0xE2131720);
        graphics.fill(this.cardX, this.cardY, this.cardX + this.cardW, this.cardY + 2, 0xFFFFAA22);
        graphics.renderOutline(this.cardX, this.cardY, this.cardW, this.cardH, 0xAA6A748A);

        int boxX = this.cardX + 14;
        int boxW = this.cardW - 28;
        int clampedBoxBottom = Math.min(this.buttonsTopY, this.warningBoxY + this.warningBoxH);
        if (clampedBoxBottom > this.warningBoxY + 12) {
            int drawH = clampedBoxBottom - this.warningBoxY;
            graphics.fill(boxX, this.warningBoxY, boxX + boxW, clampedBoxBottom, 0x992D1418);
            graphics.fill(boxX, this.warningBoxY, boxX + 3, clampedBoxBottom, 0xFFFF5533);
            graphics.renderOutline(boxX, this.warningBoxY, boxW, drawH, 0x88CC5533);
        }

        Component badge = Component.translatable("gui.simurail_derail_toggle.beta_notice.badge", this.displayVersion);
        int badgeW = Math.min(boxW, this.font.width(badge) + 14);
        int badgeX = (this.width - badgeW) / 2;
        int badgeY = this.cardY + 25;
        graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 13, 0xCC4B2A08);
        graphics.renderOutline(badgeX, badgeY, badgeW, 13, 0xDDFFAA22);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        Component modTitle = Component.literal("Create Simurail: Derailment Toggle")
                .withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD);
        int titleW = this.font.width(modTitle);
        int iconW = 18;
        int totalHeaderW = Math.min(this.cardW - 20, iconW + 4 + titleW);
        int headerStartX = this.cardX + (this.cardW - totalHeaderW) / 2;
        graphics.renderFakeItem(new ItemStack(Items.POWERED_RAIL), headerStartX, this.cardY + 6);
        graphics.drawString(this.font, modTitle, headerStartX + iconW + 4, this.cardY + 10, 0xFFFFFF, true);

        Component badge = Component.translatable("gui.simurail_derail_toggle.beta_notice.badge", this.displayVersion)
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        graphics.drawCenteredString(this.font, badge, this.width / 2, this.cardY + 27, 0xFFCC44);

        int lineH = this.font.lineHeight + 1;
        int boxTextX = this.cardX + 21;
        Component warnTitle = Component.translatable(
                "gui.simurail_derail_toggle.beta_notice.warning_title",
                this.displayVersion
        ).withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
        graphics.drawString(this.font, warnTitle, boxTextX, this.warningBoxY + 5, 0xFF6655, true);

        int y = this.warningBoxY + 17;
        for (FormattedCharSequence line : this.warningLines) {
            if (y + this.font.lineHeight > this.buttonsTopY) {
                break;
            }
            graphics.drawString(this.font, line, boxTextX, y, 0xFFE6E6, false);
            y += lineH;
        }

        int hy = this.highlightsY;
        for (FormattedCharSequence line : this.highlightLines) {
            if (hy + this.font.lineHeight > this.buttonsTopY) {
                break;
            }
            graphics.drawString(this.font, line, this.cardX + 14, hy, 0xB8C7D9, false);
            hy += lineH;
        }

        if (this.urlHintY + this.font.lineHeight <= this.buttonsTopY) {
            Component urlStatus = this.openedWebsite
                    ? Component.translatable("gui.simurail_derail_toggle.beta_notice.opened").withStyle(ChatFormatting.GREEN)
                    : Component.translatable("gui.simurail_derail_toggle.beta_notice.url_hint").withStyle(ChatFormatting.GRAY);
            graphics.drawCenteredString(this.font, urlStatus, this.width / 2, this.urlHintY, 0x99AABB);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }
}
