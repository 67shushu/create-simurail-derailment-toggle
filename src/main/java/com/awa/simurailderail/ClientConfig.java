package com.awa.simurailderail;

import net.neoforged.neoforge.common.ModConfigSpec;

public class ClientConfig {
    public enum ButtonPosition {
        BOTTOM_LEFT,
        BOTTOM_RIGHT,
        TOP_LEFT,
        TOP_RIGHT,
        HIDDEN
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<ButtonPosition> BUTTON_POSITION;
    public static final ModConfigSpec.BooleanValue SHOW_BUTTON_TOOLTIP;
    public static final ModConfigSpec.BooleanValue CURVE_WARNING_ENABLED;
    public static final ModConfigSpec.IntValue WARNING_THRESHOLD_PERCENT;
    public static final ModConfigSpec.BooleanValue WARN_WHEN_PROTECTED;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("pause_menu");
        BUTTON_POSITION = builder
                .comment("Where to place the derailment toggle button in the pause menu (HIDDEN to disable).")
                .translation("config.simurail_derail_toggle.button_position")
                .defineEnum("buttonPosition", ButtonPosition.BOTTOM_LEFT);
        SHOW_BUTTON_TOOLTIP = builder
                .comment("Show usage tooltip when hovering over the pause menu toggle button.")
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
