package com.restaurantmanager.restaurant;

import com.restaurantmanager.currency.CurrencyService;
import com.restaurantmanager.entity.CustomerServiceType;
import com.restaurantmanager.setup.RestaurantConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Combined live rush-hour, weather, and seat-shelter snapshot for a restaurant. */
public record RestaurantServiceConditions(
        ServicePeriod period,
        WeatherCondition weather,
        int shelteredSeats,
        int totalSeats,
        int tipBonusPercent,
        int capBonus,
        float spawnChanceMultiplier,
        int takeoutChancePercent
) {
    public static final int DEFAULT_TAKEOUT_CHANCE_PERCENT = 30;
    private static final int MIN_TAKEOUT_CHANCE_PERCENT = 10;
    private static final int MAX_TAKEOUT_CHANCE_PERCENT = 85;

    public RestaurantServiceConditions {
        period = period == null ? ServicePeriod.REGULAR : period;
        weather = weather == null ? WeatherCondition.CLEAR : weather;
        totalSeats = Math.max(0, totalSeats);
        shelteredSeats = Math.max(0, Math.min(shelteredSeats, totalSeats));
        tipBonusPercent = Math.max(0, tipBonusPercent);
        capBonus = Math.max(0, capBonus);
        spawnChanceMultiplier = Math.max(0.1F, spawnChanceMultiplier);
        takeoutChancePercent = clampTakeoutChance(takeoutChancePercent);
    }

    public static RestaurantServiceConditions normal() {
        return new RestaurantServiceConditions(
                ServicePeriod.REGULAR,
                WeatherCondition.CLEAR,
                0,
                0,
                0,
                0,
                1.0F,
                DEFAULT_TAKEOUT_CHANCE_PERCENT
        );
    }

    public static RestaurantServiceConditions inspect(@Nullable Restaurant restaurant, @Nullable ServerLevel level) {
        if (restaurant == null || level == null) {
            return normal();
        }

        boolean rushEnabled = RestaurantConfig.isRushHoursEnabled();
        boolean weatherEnabled = RestaurantConfig.isWeatherEffectsEnabled();

        ServicePeriod period = rushEnabled
                ? ServicePeriod.fromDayTime(level.getDayTime(), level.dimensionType().natural())
                : ServicePeriod.REGULAR;

        BlockPos weatherPos = restaurant.getDoorBellPos().orElse(restaurant.getSignPos());
        WeatherCondition weather = weatherEnabled
                ? WeatherCondition.inspect(level, weatherPos)
                : WeatherCondition.CLEAR;

        int totalSeats = restaurant.getSeatTableLinks().size();
        int shelteredSeats = 0;
        for (SeatTableLink link : restaurant.getSeatTableLinks()) {
            if (isSeatSheltered(level, link.getChairPos())) {
                shelteredSeats++;
            }
        }

        return compute(
                period,
                weather,
                shelteredSeats,
                totalSeats,
                restaurant.getLayoutMode() == RestaurantLayoutMode.ROOM,
                restaurant.getStarRating(),
                rushEnabled,
                weatherEnabled
        );
    }

    public static RestaurantServiceConditions compute(ServicePeriod rawPeriod,
                                                      WeatherCondition rawWeather,
                                                      int shelteredSeats,
                                                      int totalSeats,
                                                      boolean roomLayout,
                                                      int starRating,
                                                      boolean rushEnabled,
                                                      boolean weatherEnabled) {
        ServicePeriod period = rushEnabled && rawPeriod != null ? rawPeriod : ServicePeriod.REGULAR;
        WeatherCondition weather = weatherEnabled && rawWeather != null ? rawWeather : WeatherCondition.CLEAR;

        int normalizedTotal = Math.max(0, totalSeats);
        int normalizedSheltered = Math.max(0, Math.min(shelteredSeats, normalizedTotal));

        int tipBonus = rushEnabled ? period.tipBonusPercent() : 0;
        int capBonus = rushEnabled ? period.customerCapBonus(starRating) : 0;
        float spawnMultiplier = rushEnabled ? period.spawnChanceMultiplier() : 1.0F;
        int takeoutChance = rushEnabled ? period.baseTakeoutChancePercent() : DEFAULT_TAKEOUT_CHANCE_PERCENT;

        if (weatherEnabled && weather.isAdverse()) {
            boolean hasShelteredCapacity = normalizedTotal > 0 ? normalizedSheltered > 0 : roomLayout;
            boolean fullyExposedOutdoor = normalizedTotal > 0 && normalizedSheltered == 0;

            if (hasShelteredCapacity) {
                tipBonus += weather.shelteredTipBonusPercent();
                switch (weather) {
                    case RAIN -> {
                        spawnMultiplier *= 1.20F;
                        takeoutChance -= 10;
                    }
                    case SNOW -> {
                        spawnMultiplier *= 1.15F;
                        takeoutChance -= 10;
                    }
                    case STORM -> {
                        spawnMultiplier *= 0.85F;
                        takeoutChance -= 15;
                    }
                    case CLEAR -> {
                    }
                }
            } else if (fullyExposedOutdoor) {
                switch (weather) {
                    case RAIN -> {
                        spawnMultiplier *= 0.65F;
                        takeoutChance += 35;
                    }
                    case SNOW -> {
                        spawnMultiplier *= 0.75F;
                        takeoutChance += 25;
                    }
                    case STORM -> {
                        spawnMultiplier *= 0.40F;
                        takeoutChance += 45;
                    }
                    case CLEAR -> {
                    }
                }
            } else {
                // Takeout-only or unseated manual layout in adverse weather still gets a modest weather tip.
                tipBonus += Math.max(0, weather.shelteredTipBonusPercent() / 2);
                if (weather == WeatherCondition.STORM) {
                    spawnMultiplier *= 0.75F;
                }
            }
        }

        return new RestaurantServiceConditions(
                period,
                weather,
                normalizedSheltered,
                normalizedTotal,
                tipBonus,
                capBonus,
                spawnMultiplier,
                clampTakeoutChance(takeoutChance)
        );
    }

    public static boolean isSeatSheltered(@Nullable Level level, @Nullable BlockPos seatPos) {
        if (level == null || seatPos == null) {
            return true;
        }
        if (!level.dimensionType().hasSkyLight()) {
            return true;
        }
        if (!level.isLoaded(seatPos)) {
            return true;
        }
        return !level.canSeeSky(seatPos.above());
    }

    public static int tipBonusForCustomer(@Nullable Level level,
                                          @Nullable Restaurant restaurant,
                                          @Nullable BlockPos seatPos,
                                          CustomerServiceType serviceType) {
        if (level == null || restaurant == null) {
            return 0;
        }
        boolean rushEnabled = RestaurantConfig.isRushHoursEnabled();
        boolean weatherEnabled = RestaurantConfig.isWeatherEffectsEnabled();
        int bonus = 0;
        if (rushEnabled) {
            ServicePeriod period = ServicePeriod.fromDayTime(level.getDayTime(), level.dimensionType().natural());
            bonus += period.tipBonusPercent();
        }
        if (weatherEnabled) {
            BlockPos samplePos = seatPos != null
                    ? seatPos
                    : restaurant.getDoorBellPos().orElse(restaurant.getSignPos());
            WeatherCondition weather = WeatherCondition.inspect(level, samplePos);
            if (weather.isAdverse()) {
                if (serviceType == CustomerServiceType.DINE_IN && seatPos != null) {
                    if (isSeatSheltered(level, seatPos)) {
                        bonus += weather.shelteredTipBonusPercent();
                    }
                } else if (level instanceof ServerLevel serverLevel) {
                    RestaurantServiceConditions conditions = inspect(restaurant, serverLevel);
                    int rushPart = rushEnabled ? conditions.period().tipBonusPercent() : 0;
                    bonus += Math.max(0, conditions.tipBonusPercent() - rushPart);
                } else {
                    bonus += weather.shelteredTipBonusPercent();
                }
            }
        }
        return Math.max(0, bonus);
    }

    public static WeatherCondition getExposedWeather(@Nullable Level level, @Nullable BlockPos seatPos) {
        if (!RestaurantConfig.isWeatherEffectsEnabled() || !RestaurantConfig.isOutdoorRainDiscomfortEnabled()) {
            return WeatherCondition.CLEAR;
        }
        if (level == null || seatPos == null || isSeatSheltered(level, seatPos)) {
            return WeatherCondition.CLEAR;
        }
        return WeatherCondition.inspect(level, seatPos);
    }

    public static int getExposedPatienceTickRate(@Nullable Level level, @Nullable BlockPos seatPos) {
        return getExposedWeather(level, seatPos).exposedPatienceTickRate();
    }

    public int spawnIntervalTicks() {
        return RestaurantConfig.isRushHoursEnabled()
                ? period.spawnIntervalTicks()
                : ServicePeriod.REGULAR_SPAWN_INTERVAL_TICKS;
    }

    public int effectiveCustomerCap(int baseCap) {
        return Math.max(1, baseCap + capBonus);
    }

    public float effectiveSpawnChance(float baseChance) {
        return Math.max(0.05F, Math.min(0.98F, baseChance * spawnChanceMultiplier));
    }

    public boolean allSeatsExposed() {
        return totalSeats > 0 && shelteredSeats == 0;
    }

    public boolean hasMixedShelter() {
        return totalSeats > 0 && shelteredSeats > 0 && shelteredSeats < totalSeats;
    }

    public boolean hasActiveBonus() {
        return period.isRushHour() || tipBonusPercent > 0;
    }

    public boolean hasOutdoorWeatherWarning() {
        return weather.isAdverse() && totalSeats > 0 && shelteredSeats < totalSeats;
    }

    public String shortStatusLabel() {
        StringBuilder label = new StringBuilder();
        label.append(period.displayName()).append(" | ").append(weather.displayName());
        if (weather.isAdverse() && allSeatsExposed()) {
            label.append(" (Exposed)");
        }
        return label.toString();
    }

    public List<String> detailLines() {
        List<String> lines = new ArrayList<>();
        lines.add("Service Period: " + period.displayName());
        lines.add("Weather: " + weather.displayName());
        if (tipBonusPercent > 0) {
            lines.add("Active Tip Bonus: +" + tipBonusPercent + "% " + CurrencyService.getCurrencyLabel());
        } else {
            lines.add("Active Tip Bonus: None");
        }
        if (capBonus > 0) {
            lines.add("Rush Capacity: +" + capBonus + " max customers");
        }
        lines.add("Demand Mix: " + (100 - takeoutChancePercent) + "% Dine-in / " + takeoutChancePercent + "% Takeout");
        if (totalSeats > 0) {
            lines.add("Seat Shelter: " + shelteredSeats + "/" + totalSeats + " seats covered");
            if (weather.isAdverse() && shelteredSeats < totalSeats) {
                lines.add("Tip: Add a roof or awning over outdoor seats during " + weather.displayName().toLowerCase() + ".");
            }
        }
        return lines;
    }

    private static int clampTakeoutChance(int value) {
        return Math.max(MIN_TAKEOUT_CHANCE_PERCENT, Math.min(MAX_TAKEOUT_CHANCE_PERCENT, value));
    }
}
