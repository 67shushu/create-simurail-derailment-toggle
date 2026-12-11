package com.awa.simurailderail;

import net.neoforged.neoforge.common.ModConfigSpec;

public class ClientConfig {
    public enum ButtonAnchor {
        OPTIONS_LEFT,
        OPTIONS_RIGHT,
        RETURN_TO_GAME_LEFT,
        RETURN_TO_GAME_RIGHT,
        ADVANCEMENTS_LEFT,
        RETURN_TO_MENU_LEFT,
        BOTTOM_LEFT,
        BOTTOM_RIGHT,
        TOP_LEFT,
        TOP_RIGHT,
        HIDDEN
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<ButtonAnchor> BUTTON_ANCHOR;
    public static final ModConfigSpec.IntValue BUTTON_OFFSET_X;
    public static final ModConfigSpec.IntValue BUTTON_OFFSET_Y;
    public static final ModConfigSpec.BooleanValue SHOW_BUTTON_TOOLTIP;
    public static final ModConfigSpec.BooleanValue CURVE_WARNING_ENABLED;
    public static final ModConfigSpec.IntValue WARNING_THRESHOLD_PERCENT;
    public static final ModConfigSpec.BooleanValue WARN_WHEN_PROTECTED;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("pause_menu");
        BUTTON_ANCHOR = builder
                .comment("Where to place the 20x20 Simurail menu icon button in the ESC pause screen (HIDDEN to disable).")
                .translation("config.simurail_derail_toggle.button_anchor")
                .defineEnum("buttonAnchor", ButtonAnchor.OPTIONS_LEFT);
        BUTTON_OFFSET_X = builder
                .comment("Horizontal pixel offset applied after anchor placement (-200 to 200).")
                .translation("config.simurail_derail_toggle.button_offset_x")
                .defineInRange("buttonOffsetX", 0, -200, 200);
        BUTTON_OFFSET_Y = builder
                .comment("Vertical pixel offset applied after anchor placement (-200 to 200).")
                .translation("config.simurail_derail_toggle.button_offset_y")
                .defineInRange("buttonOffsetY", 0, -200, 200);
        SHOW_BUTTON_TOOLTIP = builder
                .comment("Show status and usage tooltip when hovering over the pause menu icon button.")
                .translation("config.simurail_derail_toggle.show_button_tooltip")
                .define("showButtonTooltip", true);
        builder.pop();

        builder.push("curve_warning");
        CURVE_WARNING_ENABLED = builder
                .comment("Show a compact HUD warning when approaching or exceeding curve/slope derailment speed.")
                .translation("config.simurail_derail_toggle.curve_warning_enabled")
                .define("curveWarningEnabled", true);
        WARNING_THRESHOLD_PERCENT = builder
                .comment("Percentage of the effective curve/slope speed limit at which the warning appears (50-99).")
                .translation("config.simurail_derail_toggle.warning_threshold_percent")
                .defineInRange("warningThresholdPercent", 80, 50, 99);
        WARN_WHEN_PROTECTED = builder
                .comment("Show a subtle HUD indicator when exceeding vanilla derailment speed while protected by infinite tolerance.")
                .translation("config.simurail_derail_toggle.warn_when_protected")
                .define("warnWhenProtected", true);
        builder.pop();

        SPEC = builder.build();
    }
}
