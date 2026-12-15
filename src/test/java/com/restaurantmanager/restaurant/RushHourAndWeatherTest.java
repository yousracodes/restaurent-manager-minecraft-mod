package com.restaurantmanager.restaurant;

import com.restaurantmanager.entity.CustomerServiceType;
import com.restaurantmanager.entity.CustomerSpawnEvents;
import com.restaurantmanager.network.packet.OpenRestaurantManagementPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.biome.Biome;

import java.util.Optional;

/** Run directly with Java 17; verifies rush-hour periods, weather/shelter modifiers, and packet sync. */
public final class RushHourAndWeatherTest {
    private static int checks;

    public static void main(String[] args) {
        servicePeriodWindows();
        weatherResolution();
        shelteredAndExposedConditions();
        dynamicServiceMix();
        rushTransitionMessages();
        managementPacketConditionsRoundTrip();
        System.out.println(checks + " rush-hour and weather regression checks passed.");
    }

    private static void servicePeriodWindows() {
        check(ServicePeriod.fromDayTime(1000L, true) == ServicePeriod.REGULAR, "morning is regular hours");
        check(ServicePeriod.fromDayTime(6000L, true) == ServicePeriod.LUNCH_RUSH, "noon is lunch rush");
        check(ServicePeriod.fromDayTime(24000L + 4500L, true) == ServicePeriod.LUNCH_RUSH, "day wrap lunch rush start");
        check(ServicePeriod.fromDayTime(9000L, true) == ServicePeriod.REGULAR, "afternoon is regular hours");
        check(ServicePeriod.fromDayTime(12500L, true) == ServicePeriod.DINNER_RUSH, "dusk is dinner rush");
        check(ServicePeriod.fromDayTime(18000L, true) == ServicePeriod.LATE_NIGHT, "midnight is late night");
        check(ServicePeriod.fromDayTime(6000L, false) == ServicePeriod.REGULAR, "non-natural dimension stays regular");
        check(ServicePeriod.LUNCH_RUSH.isRushHour() && ServicePeriod.DINNER_RUSH.isRushHour(), "rush flag on lunch/dinner");
        check(!ServicePeriod.REGULAR.isRushHour() && !ServicePeriod.LATE_NIGHT.isRushHour(), "non-rush flag on regular/late night");
    }

    private static void weatherResolution() {
        check(WeatherCondition.resolve(false, false, Biome.Precipitation.RAIN) == WeatherCondition.CLEAR, "dry sky is clear");
        check(WeatherCondition.resolve(true, false, Biome.Precipitation.RAIN) == WeatherCondition.RAIN, "rain in rainy biome");
        check(WeatherCondition.resolve(true, false, Biome.Precipitation.SNOW) == WeatherCondition.SNOW, "snow in cold biome");
        check(WeatherCondition.resolve(true, true, Biome.Precipitation.RAIN) == WeatherCondition.STORM, "thunderstorm in rainy biome");
        check(WeatherCondition.resolve(true, true, Biome.Precipitation.NONE) == WeatherCondition.CLEAR, "desert stays clear during storm");
        check(WeatherCondition.STORM.exposedPatienceTickRate() > WeatherCondition.RAIN.exposedPatienceTickRate(), "storm drains patience faster than rain");
        check(WeatherCondition.RAIN.exposedPatienceTickRate() > WeatherCondition.CLEAR.exposedPatienceTickRate(), "rain drains patience faster than clear");
    }

    private static void shelteredAndExposedConditions() {
        RestaurantServiceConditions lunchClear = RestaurantServiceConditions.compute(
                ServicePeriod.LUNCH_RUSH, WeatherCondition.CLEAR, 4, 4, true, 3, true, true);
        check(lunchClear.tipBonusPercent() == 25, "lunch rush tip bonus");
        check(lunchClear.capBonus() == 1, "lunch rush 3-star cap bonus");
        check(lunchClear.takeoutChancePercent() == 45, "lunch rush takeout share");
        check(!lunchClear.hasOutdoorWeatherWarning(), "clear weather has no outdoor warning");

        RestaurantServiceConditions lunchFourStar = RestaurantServiceConditions.compute(
                ServicePeriod.LUNCH_RUSH, WeatherCondition.CLEAR, 4, 4, true, 4, true, true);
        check(lunchFourStar.capBonus() == 2, "lunch rush 4-star cap bonus");

        RestaurantServiceConditions dinnerRainSheltered = RestaurantServiceConditions.compute(
                ServicePeriod.DINNER_RUSH, WeatherCondition.RAIN, 4, 4, true, 3, true, true);
        check(dinnerRainSheltered.tipBonusPercent() == 50, "dinner rush + sheltered rain tips stack");
        check(dinnerRainSheltered.capBonus() == 2, "dinner rush 3-star cap bonus");
        check(dinnerRainSheltered.takeoutChancePercent() == 10, "dinner rush + sheltered rain favors dine-in");
        check(dinnerRainSheltered.spawnChanceMultiplier() > 1.7F, "dinner rush + sheltered rain boosts traffic");

        RestaurantServiceConditions exposedRain = RestaurantServiceConditions.compute(
                ServicePeriod.REGULAR, WeatherCondition.RAIN, 0, 4, false, 2, true, true);
        check(exposedRain.tipBonusPercent() == 0, "exposed outdoor rain gets no sheltered weather tip");
        check(exposedRain.spawnChanceMultiplier() < 0.7F, "exposed outdoor rain slows customer spawn");
        check(exposedRain.takeoutChancePercent() == 65, "exposed outdoor rain shifts toward takeout");
        check(exposedRain.allSeatsExposed(), "all seats exposed flag");
        check(exposedRain.hasOutdoorWeatherWarning(), "exposed outdoor rain shows warning");

        RestaurantServiceConditions exposedStorm = RestaurantServiceConditions.compute(
                ServicePeriod.REGULAR, WeatherCondition.STORM, 0, 4, false, 2, true, true);
        check(exposedStorm.spawnChanceMultiplier() < exposedRain.spawnChanceMultiplier(), "exposed storm reduces spawn more than rain");
        check(exposedStorm.takeoutChancePercent() == 75, "exposed storm shifts strongly toward takeout");

        RestaurantServiceConditions mixedShelter = RestaurantServiceConditions.compute(
                ServicePeriod.REGULAR, WeatherCondition.RAIN, 2, 4, false, 2, true, true);
        check(mixedShelter.tipBonusPercent() == 15, "mixed shelter still awards sheltered weather tip");
        check(mixedShelter.hasMixedShelter(), "mixed shelter flag");
        check(mixedShelter.hasOutdoorWeatherWarning(), "mixed shelter still warns about uncovered seats");

        RestaurantServiceConditions disabled = RestaurantServiceConditions.compute(
                ServicePeriod.DINNER_RUSH, WeatherCondition.STORM, 0, 4, false, 5, false, false);
        check(disabled.period() == ServicePeriod.REGULAR, "disabled rush hours stays regular");
        check(disabled.weather() == WeatherCondition.CLEAR, "disabled weather stays clear");
        check(disabled.tipBonusPercent() == 0 && disabled.capBonus() == 0, "disabled features grant zero bonus");
        check(disabled.takeoutChancePercent() == 30, "disabled features preserve default 30% takeout mix");
    }

    private static void dynamicServiceMix() {
        RestaurantCapabilities both = new RestaurantCapabilities(true, true);
        check(CustomerSpawnEvents.selectService(both, 40, 45).equals(Optional.of(CustomerServiceType.TAKEOUT)),
                "roll 40 is takeout during 45% lunch threshold");
        check(CustomerSpawnEvents.selectService(both, 40, 20).equals(Optional.of(CustomerServiceType.DINE_IN)),
                "roll 40 is dine-in during 20% dinner threshold");
        check(CustomerSpawnEvents.selectService(new RestaurantCapabilities(true, false), 5, 80)
                        .equals(Optional.of(CustomerServiceType.DINE_IN)),
                "dine-in only restaurant ignores takeout threshold");
    }

    private static void rushTransitionMessages() {
        RestaurantServiceConditions lunch = RestaurantServiceConditions.compute(
                ServicePeriod.LUNCH_RUSH, WeatherCondition.CLEAR, 2, 2, true, 2, true, true);
        String startMsg = CustomerSpawnEvents.buildPeriodTransitionMessage(
                "Sunny Bistro", ServicePeriod.REGULAR, ServicePeriod.LUNCH_RUSH, lunch);
        check(startMsg != null && startMsg.contains("Lunch Rush") && startMsg.contains("+25%"),
                "rush start announcement includes period and tip bonus");

        String endMsg = CustomerSpawnEvents.buildPeriodTransitionMessage(
                "Sunny Bistro", ServicePeriod.LUNCH_RUSH, ServicePeriod.REGULAR, RestaurantServiceConditions.normal());
        check(endMsg != null && endMsg.contains("ended"), "rush end announcement");

        String quietMsg = CustomerSpawnEvents.buildPeriodTransitionMessage(
                "Sunny Bistro", ServicePeriod.REGULAR, ServicePeriod.LATE_NIGHT, RestaurantServiceConditions.normal());
        check(quietMsg == null, "regular to late night stays silent");
    }

    private static void managementPacketConditionsRoundTrip() {
        BlockPos sign = new BlockPos(12, 65, -4);
        RestaurantServiceConditions conditions = new RestaurantServiceConditions(
                ServicePeriod.DINNER_RUSH,
                WeatherCondition.RAIN,
                3,
                4,
                50,
                2,
                1.74F,
                10
        );
        OpenRestaurantManagementPacket original = new OpenRestaurantManagementPacket(
                sign,
                true,
                "Harbor Kitchen",
                "Yousra",
                420,
                4,
                31,
                70,
                1,
                0,
                180,
                "2 menu(s)",
                10,
                new String[MenuCategory.values().length],
                new int[MenuCategory.values().length],
                true,
                false,
                "",
                true,
                RestaurantSetupStatus.empty(),
                conditions
        );

        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            OpenRestaurantManagementPacket.encode(original, buffer);
            OpenRestaurantManagementPacket decoded = OpenRestaurantManagementPacket.decode(buffer);
            check(buffer.readableBytes() == 0, "packet consumed all bytes");
            check(decoded.getServiceConditions().equals(conditions), "service conditions round-trip equality");
        } finally {
            buffer.release();
        }
    }

    private static void check(boolean condition, String description) {
        if (!condition) {
            throw new AssertionError("Failed check: " + description);
        }
        checks++;
    }
}
