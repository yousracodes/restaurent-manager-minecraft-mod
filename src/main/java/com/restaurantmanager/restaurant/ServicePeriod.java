package com.restaurantmanager.restaurant;

import com.restaurantmanager.setup.RestaurantConfig;

/** Time-of-day service periods that drive rush hours, demand mix, and tip bonuses. */
public enum ServicePeriod {
    REGULAR("Regular Hours"),
    LUNCH_RUSH("Lunch Rush"),
    DINNER_RUSH("Dinner Rush"),
    LATE_NIGHT("Late Night");

    public static final long TICKS_PER_DAY = 24000L;
    public static final long LUNCH_RUSH_START = 4500L;
    public static final long LUNCH_RUSH_END = 7500L;
    public static final long DINNER_RUSH_START = 11500L;
    public static final long DINNER_RUSH_END = 14500L;
    public static final long LATE_NIGHT_START = 15500L;
    public static final long LATE_NIGHT_END = 22500L;

    public static final int REGULAR_SPAWN_INTERVAL_TICKS = 20 * 15;
    public static final int RUSH_SPAWN_INTERVAL_TICKS = 20 * 10;
    public static final int LATE_NIGHT_SPAWN_INTERVAL_TICKS = 20 * 20;

    private final String displayName;

    ServicePeriod(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public boolean isRushHour() {
        return this == LUNCH_RUSH || this == DINNER_RUSH;
    }

    public static ServicePeriod fromDayTime(long dayTime, boolean hasNaturalSkyCycle) {
        if (!hasNaturalSkyCycle) {
            return REGULAR;
        }
        long timeOfDay = Math.floorMod(dayTime, TICKS_PER_DAY);
        if (timeOfDay >= LUNCH_RUSH_START && timeOfDay < LUNCH_RUSH_END) {
            return LUNCH_RUSH;
        }
        if (timeOfDay >= DINNER_RUSH_START && timeOfDay < DINNER_RUSH_END) {
            return DINNER_RUSH;
        }
        if (timeOfDay >= LATE_NIGHT_START && timeOfDay < LATE_NIGHT_END) {
            return LATE_NIGHT;
        }
        return REGULAR;
    }

    public int tipBonusPercent() {
        return switch (this) {
            case LUNCH_RUSH -> RestaurantConfig.getLunchRushTipBonusPercent();
            case DINNER_RUSH -> RestaurantConfig.getDinnerRushTipBonusPercent();
            case LATE_NIGHT -> RestaurantConfig.getLateNightTipBonusPercent();
            case REGULAR -> 0;
        };
    }

    public int customerCapBonus(int starRating) {
        return switch (this) {
            case LUNCH_RUSH -> starRating >= 4 ? 2 : 1;
            case DINNER_RUSH -> starRating >= 3 ? 2 : 1;
            case REGULAR, LATE_NIGHT -> 0;
        };
    }

    public float spawnChanceMultiplier() {
        return switch (this) {
            case LUNCH_RUSH -> 1.35F;
            case DINNER_RUSH -> 1.45F;
            case LATE_NIGHT -> 0.65F;
            case REGULAR -> 1.00F;
        };
    }

    public int spawnIntervalTicks() {
        return switch (this) {
            case LUNCH_RUSH, DINNER_RUSH -> RUSH_SPAWN_INTERVAL_TICKS;
            case LATE_NIGHT -> LATE_NIGHT_SPAWN_INTERVAL_TICKS;
            case REGULAR -> REGULAR_SPAWN_INTERVAL_TICKS;
        };
    }

    /** Base percentage chance that a dual-service restaurant spawns a takeout customer. */
    public int baseTakeoutChancePercent() {
        return switch (this) {
            case LUNCH_RUSH -> 45;
            case DINNER_RUSH -> 20;
            case LATE_NIGHT -> 50;
            case REGULAR -> 30;
        };
    }

    public static ServicePeriod byName(String name) {
        if (name != null) {
            for (ServicePeriod period : values()) {
                if (period.name().equalsIgnoreCase(name)) {
                    return period;
                }
            }
        }
        return REGULAR;
    }
}
