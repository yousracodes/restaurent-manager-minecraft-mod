package com.restaurantmanager.setup;

import net.minecraftforge.common.ForgeConfigSpec;

/** Server/common configuration for restaurant setup limits, rush hours, and weather effects. */
public final class RestaurantConfig {
    public static final int DEFAULT_MAX_RESTRICTED_AREA_VOLUME = 4096;
    public static final boolean DEFAULT_ENABLE_RUSH_HOURS = true;
    public static final boolean DEFAULT_ANNOUNCE_RUSH_HOURS = true;
    public static final int DEFAULT_LUNCH_RUSH_TIP_BONUS_PERCENT = 25;
    public static final int DEFAULT_DINNER_RUSH_TIP_BONUS_PERCENT = 35;
    public static final int DEFAULT_LATE_NIGHT_TIP_BONUS_PERCENT = 10;
    public static final boolean DEFAULT_ENABLE_WEATHER_EFFECTS = true;
    public static final int DEFAULT_RAIN_TIP_BONUS_PERCENT = 15;
    public static final int DEFAULT_STORM_TIP_BONUS_PERCENT = 25;
    public static final boolean DEFAULT_ENABLE_OUTDOOR_RAIN_DISCOMFORT = true;

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue MAX_RESTRICTED_AREA_VOLUME;
    public static final ForgeConfigSpec.BooleanValue ENABLE_RUSH_HOURS;
    public static final ForgeConfigSpec.BooleanValue ANNOUNCE_RUSH_HOURS;
    public static final ForgeConfigSpec.IntValue LUNCH_RUSH_TIP_BONUS_PERCENT;
    public static final ForgeConfigSpec.IntValue DINNER_RUSH_TIP_BONUS_PERCENT;
    public static final ForgeConfigSpec.IntValue LATE_NIGHT_TIP_BONUS_PERCENT;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WEATHER_EFFECTS;
    public static final ForgeConfigSpec.IntValue RAIN_TIP_BONUS_PERCENT;
    public static final ForgeConfigSpec.IntValue STORM_TIP_BONUS_PERCENT;
    public static final ForgeConfigSpec.BooleanValue ENABLE_OUTDOOR_RAIN_DISCOMFORT;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("restrictedAreas");
        MAX_RESTRICTED_AREA_VOLUME = builder
                .comment("Maximum block volume allowed for a single restricted customer area cuboid.")
                .defineInRange("maxRestrictedAreaVolume", DEFAULT_MAX_RESTRICTED_AREA_VOLUME, 1, 65536);
        builder.pop();

        builder.push("rushHours");
        ENABLE_RUSH_HOURS = builder
                .comment("Enable Lunch Rush, Dinner Rush, and Late Night customer demand and tip cycles.")
                .define("enableRushHours", DEFAULT_ENABLE_RUSH_HOURS);
        ANNOUNCE_RUSH_HOURS = builder
                .comment("Send an action-bar alert and soft chime to nearby players when a rush hour starts or ends.")
                .define("announceRushHours", DEFAULT_ANNOUNCE_RUSH_HOURS);
        LUNCH_RUSH_TIP_BONUS_PERCENT = builder
                .comment("Extra emerald reward percentage during Lunch Rush.")
                .defineInRange("lunchRushTipBonusPercent", DEFAULT_LUNCH_RUSH_TIP_BONUS_PERCENT, 0, 200);
        DINNER_RUSH_TIP_BONUS_PERCENT = builder
                .comment("Extra emerald reward percentage during Dinner Rush.")
                .defineInRange("dinnerRushTipBonusPercent", DEFAULT_DINNER_RUSH_TIP_BONUS_PERCENT, 0, 200);
        LATE_NIGHT_TIP_BONUS_PERCENT = builder
                .comment("Extra emerald reward percentage during Late Night service.")
                .defineInRange("lateNightTipBonusPercent", DEFAULT_LATE_NIGHT_TIP_BONUS_PERCENT, 0, 200);
        builder.pop();

        builder.push("weather");
        ENABLE_WEATHER_EFFECTS = builder
                .comment("Enable rain, snow, storm, and outdoor seat shelter effects on customer spawning and tips.")
                .define("enableWeatherEffects", DEFAULT_ENABLE_WEATHER_EFFECTS);
        RAIN_TIP_BONUS_PERCENT = builder
                .comment("Extra emerald reward percentage when serving sheltered guests during rain or snow.")
                .defineInRange("rainTipBonusPercent", DEFAULT_RAIN_TIP_BONUS_PERCENT, 0, 200);
        STORM_TIP_BONUS_PERCENT = builder
                .comment("Extra emerald reward percentage when serving sheltered guests during a thunderstorm.")
                .defineInRange("stormTipBonusPercent", DEFAULT_STORM_TIP_BONUS_PERCENT, 0, 200);
        ENABLE_OUTDOOR_RAIN_DISCOMFORT = builder
                .comment("Seated customers exposed to rain or storms lose patience faster unless covered by a roof.")
                .define("enableOutdoorRainDiscomfort", DEFAULT_ENABLE_OUTDOOR_RAIN_DISCOMFORT);
        builder.pop();

        SPEC = builder.build();
    }

    private RestaurantConfig() {
    }

    public static int getMaxRestrictedAreaVolume() {
        return readInt(MAX_RESTRICTED_AREA_VOLUME, DEFAULT_MAX_RESTRICTED_AREA_VOLUME);
    }

    public static boolean isRushHoursEnabled() {
        return readBoolean(ENABLE_RUSH_HOURS, DEFAULT_ENABLE_RUSH_HOURS);
    }

    public static boolean isRushHourAnnouncementsEnabled() {
        return readBoolean(ANNOUNCE_RUSH_HOURS, DEFAULT_ANNOUNCE_RUSH_HOURS);
    }

    public static int getLunchRushTipBonusPercent() {
        return readInt(LUNCH_RUSH_TIP_BONUS_PERCENT, DEFAULT_LUNCH_RUSH_TIP_BONUS_PERCENT);
    }

    public static int getDinnerRushTipBonusPercent() {
        return readInt(DINNER_RUSH_TIP_BONUS_PERCENT, DEFAULT_DINNER_RUSH_TIP_BONUS_PERCENT);
    }

    public static int getLateNightTipBonusPercent() {
        return readInt(LATE_NIGHT_TIP_BONUS_PERCENT, DEFAULT_LATE_NIGHT_TIP_BONUS_PERCENT);
    }

    public static boolean isWeatherEffectsEnabled() {
        return readBoolean(ENABLE_WEATHER_EFFECTS, DEFAULT_ENABLE_WEATHER_EFFECTS);
    }

    public static int getRainTipBonusPercent() {
        return readInt(RAIN_TIP_BONUS_PERCENT, DEFAULT_RAIN_TIP_BONUS_PERCENT);
    }

    public static int getStormTipBonusPercent() {
        return readInt(STORM_TIP_BONUS_PERCENT, DEFAULT_STORM_TIP_BONUS_PERCENT);
    }

    public static boolean isOutdoorRainDiscomfortEnabled() {
        return readBoolean(ENABLE_OUTDOOR_RAIN_DISCOMFORT, DEFAULT_ENABLE_OUTDOOR_RAIN_DISCOMFORT);
    }

    private static int readInt(ForgeConfigSpec.IntValue value, int fallback) {
        try {
            return SPEC.isLoaded() ? value.get() : fallback;
        } catch (IllegalStateException ignored) {
            return fallback;
        }
    }

    private static boolean readBoolean(ForgeConfigSpec.BooleanValue value, boolean fallback) {
        try {
            return SPEC.isLoaded() ? value.get() : fallback;
        } catch (IllegalStateException ignored) {
            return fallback;
        }
    }
}
