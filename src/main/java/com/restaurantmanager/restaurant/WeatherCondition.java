package com.restaurantmanager.restaurant;

import com.restaurantmanager.setup.RestaurantConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/** Local weather state affecting customer comfort, demand, and sheltered tips. */
public enum WeatherCondition {
    CLEAR("Clear"),
    RAIN("Rain"),
    SNOW("Snow"),
    STORM("Storm");

    private final String displayName;

    WeatherCondition(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public boolean isAdverse() {
        return this != CLEAR;
    }

    public static WeatherCondition resolve(boolean raining, boolean thundering, Biome.Precipitation precipitation) {
        if ((!raining && !thundering) || precipitation == null || precipitation == Biome.Precipitation.NONE) {
            return CLEAR;
        }
        if (thundering) {
            return STORM;
        }
        return precipitation == Biome.Precipitation.SNOW ? SNOW : RAIN;
    }

    public static WeatherCondition inspect(Level level, BlockPos pos) {
        if (level == null || pos == null || !level.dimensionType().hasSkyLight()) {
            return CLEAR;
        }
        if (!level.isRaining() && !level.isThundering()) {
            return CLEAR;
        }
        if (!level.isLoaded(pos)) {
            return level.isThundering() ? STORM : RAIN;
        }
        Biome biome = level.getBiome(pos).value();
        Biome.Precipitation precipitation = biome.getPrecipitationAt(pos);
        return resolve(level.isRaining(), level.isThundering(), precipitation);
    }

    public int shelteredTipBonusPercent() {
        return switch (this) {
            case RAIN, SNOW -> RestaurantConfig.getRainTipBonusPercent();
            case STORM -> RestaurantConfig.getStormTipBonusPercent();
            case CLEAR -> 0;
        };
    }

    /** Wait-timer increment per tick for a seated customer exposed to precipitation. */
    public int exposedPatienceTickRate() {
        return switch (this) {
            case STORM -> 3;
            case RAIN, SNOW -> 2;
            case CLEAR -> 1;
        };
    }

    public static WeatherCondition byName(String name) {
        if (name != null) {
            for (WeatherCondition weather : values()) {
                if (weather.name().equalsIgnoreCase(name)) {
                    return weather;
                }
            }
        }
        return CLEAR;
    }
}
