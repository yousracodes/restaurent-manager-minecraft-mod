package com.restaurantmanager.setup;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/** Server/common configuration for restaurant setup limits, rush hours, weather effects, and currency. */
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
    public static final boolean DEFAULT_ENABLE_CUSTOM_CURRENCY = false;
    public static final String DEFAULT_CURRENCY_NAME = "emeralds";
    public static final double DEFAULT_UNITS_PER_EMERALD = 1.0;
    public static final List<String> DEFAULT_CURRENCY_DENOMINATIONS = List.of("minecraft:emerald=1");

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
    public static final ForgeConfigSpec.BooleanValue ENABLE_CUSTOM_CURRENCY;
    public static final ForgeConfigSpec.ConfigValue<String> CURRENCY_NAME;
    public static final ForgeConfigSpec.DoubleValue UNITS_PER_EMERALD;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> CURRENCY_DENOMINATIONS;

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

        builder.push("currency");
        ENABLE_CUSTOM_CURRENCY = builder
                .comment("Enable custom currency conversion instead of vanilla emeralds.",
                        "When false (default), customers always pay in vanilla emeralds.")
                .define("enableCustomCurrency", DEFAULT_ENABLE_CUSTOM_CURRENCY);
        CURRENCY_NAME = builder
                .comment("Display name for the custom currency shown in customer orders and restaurant stats (e.g., \"spurs\", \"coins\").")
                .define("currencyName", DEFAULT_CURRENCY_NAME);
        UNITS_PER_EMERALD = builder
                .comment("Conversion rate: how many base currency units equal 1 vanilla emerald reward.",
                        "Example: 64.0 means 1 emerald = 64 base units (e.g., 1 Cog = 64 Spurs in Create: Numismatics).")
                .defineInRange("unitsPerEmerald", DEFAULT_UNITS_PER_EMERALD, 0.01, 100000.0);
        CURRENCY_DENOMINATIONS = builder
                .comment("Item denominations in the format \"modid:item_id=value\" (value in base currency units).",
                        "Payouts are automatically broken down into the largest denominations first.",
                        "Missing or invalid item IDs are ignored; if none are valid, payouts safely fall back to vanilla emeralds.",
                        "Example (Create: Numismatics): [\"numismatics:sun=4096\", \"numismatics:crown=512\", \"numismatics:cog=64\", \"numismatics:sprocket=16\", \"numismatics:bevel=8\", \"numismatics:spur=1\"]")
                .defineListAllowEmpty(
                        List.of("denominations"),
                        () -> DEFAULT_CURRENCY_DENOMINATIONS,
                        entry -> entry instanceof String s && !s.isBlank());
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

    public static boolean isCustomCurrencyEnabled() {
        return readBoolean(ENABLE_CUSTOM_CURRENCY, DEFAULT_ENABLE_CUSTOM_CURRENCY);
    }

    public static String getCurrencyName() {
        try {
            if (SPEC.isLoaded()) {
                String value = CURRENCY_NAME.get();
                if (value != null && !value.isBlank()) {
                    return value.trim();
                }
            }
        } catch (IllegalStateException ignored) {
        }
        return DEFAULT_CURRENCY_NAME;
    }

    public static double getUnitsPerEmerald() {
        try {
            return SPEC.isLoaded() ? UNITS_PER_EMERALD.get() : DEFAULT_UNITS_PER_EMERALD;
        } catch (IllegalStateException ignored) {
            return DEFAULT_UNITS_PER_EMERALD;
        }
    }

    public static List<? extends String> getCurrencyDenominations() {
        try {
            if (SPEC.isLoaded()) {
                List<? extends String> list = CURRENCY_DENOMINATIONS.get();
                if (list != null) {
                    return list;
                }
            }
        } catch (IllegalStateException ignored) {
        }
        return DEFAULT_CURRENCY_DENOMINATIONS;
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
