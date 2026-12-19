package com.restaurantmanager.entity;

import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantAreaValidation;
import com.restaurantmanager.restaurant.RestaurantCapabilities;
import com.restaurantmanager.restaurant.RestaurantCustomerAccess;
import com.restaurantmanager.restaurant.RestaurantManager;
import com.restaurantmanager.restaurant.RestaurantPricing;
import com.restaurantmanager.restaurant.RestaurantServiceConditions;
import com.restaurantmanager.restaurant.ServicePeriod;
import com.restaurantmanager.setup.ModEntities;
import com.restaurantmanager.setup.RestaurantConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public class CustomerSpawnEvents {
    private static final Random RANDOM = new Random();
    private static final int TICK_POLL_INTERVAL = 20 * 5;
    private static final double ACTIVE_PLAYER_RADIUS = 128.0;
    private static final double ANNOUNCEMENT_RADIUS_SQR = 64.0 * 64.0;

    private final Map<UUID, Long> lastSpawnCheckTimes = new HashMap<>();
    private final Map<UUID, ServicePeriod> lastKnownPeriods = new HashMap<>();

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % TICK_POLL_INTERVAL != 0) {
            return;
        }

        Set<UUID> seenActiveOpen = new HashSet<>();
        for (ServerLevel level : event.getServer().getAllLevels()) {
            RestaurantManager manager = RestaurantManager.get(level);
            Map<UUID, Integer> customerCounts = countCustomersByRestaurant(level);
            for (Restaurant restaurant : manager.getRestaurants()) {
                if (restaurant.isActive() && restaurant.isOpen()) {
                    seenActiveOpen.add(restaurant.getId());
                }
                tickRestaurant(level, restaurant, customerCounts);
            }
        }
        lastSpawnCheckTimes.keySet().retainAll(seenActiveOpen);
        lastKnownPeriods.keySet().retainAll(seenActiveOpen);
    }

    private void tickRestaurant(ServerLevel level, Restaurant restaurant, Map<UUID, Integer> customerCounts) {
        if (!restaurant.isActive() || !restaurant.isOpen()) {
            return;
        }
        BlockPos signPos = restaurant.getSignPos();
        if (!level.hasNearbyAlivePlayer(signPos.getX() + 0.5, signPos.getY() + 0.5, signPos.getZ() + 0.5, ACTIVE_PLAYER_RADIUS)) {
            return;
        }

        RestaurantServiceConditions conditions = RestaurantServiceConditions.inspect(restaurant, level);
        handleRushHourAnnouncement(level, restaurant, conditions);

        long now = level.getGameTime();
        Long lastCheck = lastSpawnCheckTimes.get(restaurant.getId());
        if (lastCheck != null && now - lastCheck < conditions.spawnIntervalTicks()) {
            return;
        }
        lastSpawnCheckTimes.put(restaurant.getId(), now);

        trySpawnCustomer(level, restaurant, customerCounts, conditions);
    }

    private void handleRushHourAnnouncement(ServerLevel level, Restaurant restaurant, RestaurantServiceConditions conditions) {
        ServicePeriod current = conditions.period();
        ServicePeriod previous = lastKnownPeriods.put(restaurant.getId(), current);
        if (previous == null || previous == current) {
            return;
        }
        if (!RestaurantConfig.isRushHoursEnabled() || !RestaurantConfig.isRushHourAnnouncementsEnabled()) {
            return;
        }

        String message = buildPeriodTransitionMessage(restaurant.getName(), previous, current, conditions);
        if (message == null) {
            return;
        }

        BlockPos signPos = restaurant.getSignPos();
        boolean notifiedAnyone = false;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) {
                continue;
            }
            if (player.distanceToSqr(signPos.getX() + 0.5, signPos.getY() + 0.5, signPos.getZ() + 0.5) <= ANNOUNCEMENT_RADIUS_SQR) {
                player.displayClientMessage(Component.literal(message), true);
                notifiedAnyone = true;
            }
        }
        if (notifiedAnyone && current.isRushHour()) {
            float pitch = current == ServicePeriod.DINNER_RUSH ? 1.15F : 1.0F;
            level.playSound(null, signPos, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.7F, pitch);
        }
    }

    public static String buildPeriodTransitionMessage(String restaurantName,
                                                      ServicePeriod previous,
                                                      ServicePeriod current,
                                                      RestaurantServiceConditions conditions) {
        String name = restaurantName == null || restaurantName.isBlank() ? "your restaurant" : restaurantName;
        if (current.isRushHour()) {
            int bonus = conditions == null ? current.tipBonusPercent() : conditions.tipBonusPercent();
            String tipText = bonus > 0 ? " (+" + bonus + "% tips!)" : "!";
            return current.displayName() + " started at " + name + tipText;
        }
        if (previous != null && previous.isRushHour()) {
            return previous.displayName() + " ended at " + name + ".";
        }
        return null;
    }

    private void trySpawnCustomer(ServerLevel level,
                                  Restaurant restaurant,
                                  Map<UUID, Integer> customerCounts,
                                  RestaurantServiceConditions conditions) {
        BlockPos signPos = restaurant.getSignPos();
        int stars = restaurant.getStarRating();
        float priceSpawnMultiplier = RestaurantPricing.calculateRestaurantSpawnMultiplier(restaurant);
        int effectiveCap = conditions.effectiveCustomerCap(getCustomerCap(stars));
        if (priceSpawnMultiplier < 0.60F) {
            effectiveCap = Math.max(1, (int) Math.ceil(effectiveCap * priceSpawnMultiplier));
        }
        if (customerCounts.getOrDefault(restaurant.getId(), 0) >= effectiveCap) {
            return;
        }
        float effectiveSpawnChance = Math.min(1.0F, conditions.effectiveSpawnChance(getSpawnChance(stars)) * priceSpawnMultiplier);
        if (RANDOM.nextFloat() > effectiveSpawnChance) {
            return;
        }

        RestaurantCustomerAccess access = RestaurantCustomerAccess.inspect(restaurant, level);
        Optional<CustomerServiceType> serviceType = selectService(
                access.capabilities(),
                RANDOM.nextInt(100),
                conditions.takeoutChancePercent()
        );
        if (serviceType.isEmpty()) {
            return;
        }
        BlockPos arrivalAnchor = access.arrivalAnchor(restaurant, serviceType.get()).orElse(signPos);
        Optional<BlockPos> spawnPos = access.pickApproachPos(RANDOM)
                .filter(pos -> RestaurantAreaValidation.isValidSpawnPos(level, restaurant, pos))
                .or(() -> findSpawnPos(level, restaurant, arrivalAnchor));
        if (spawnPos.isEmpty()) {
            return;
        }
        EntityType<? extends CustomerEntity> customerType = serviceType.get() == CustomerServiceType.TAKEOUT
                ? ModEntities.TAKEOUT_CUSTOMER.get()
                : ModEntities.DINE_IN_CUSTOMER.get();
        CustomerEntity customer = customerType.spawn(level, spawnPos.get(), MobSpawnType.TRIGGERED);
        if (customer != null) {
            customer.assignRestaurant(restaurant);
            customerCounts.merge(restaurant.getId(), 1, Integer::sum);
        }
    }

    public static Optional<CustomerServiceType> selectService(RestaurantCapabilities capabilities, int takeoutRollPercent) {
        return selectService(capabilities, takeoutRollPercent, RestaurantServiceConditions.DEFAULT_TAKEOUT_CHANCE_PERCENT);
    }

    public static Optional<CustomerServiceType> selectService(RestaurantCapabilities capabilities,
                                                              int takeoutRollPercent,
                                                              int takeoutThresholdPercent) {
        return capabilities == null ? Optional.empty() : capabilities.selectService(takeoutRollPercent, takeoutThresholdPercent);
    }

    private Optional<BlockPos> findSpawnPos(ServerLevel level, Restaurant restaurant, BlockPos anchorPos) {
        return RestaurantAreaValidation.findValidSpawnCandidates(level, restaurant, anchorPos).stream().findFirst();
    }

    private Map<UUID, Integer> countCustomersByRestaurant(ServerLevel level) {
        Map<UUID, Integer> counts = new HashMap<>();
        for (Entity entity : level.getEntities().getAll()) {
            if (entity instanceof CustomerEntity customer && customer.getRestaurantId() != null) {
                counts.merge(customer.getRestaurantId(), 1, Integer::sum);
            }
        }
        return counts;
    }

    private int getCustomerCap(int stars) {
        return switch (stars) {
            case 1 -> 1;
            case 2 -> 2;
            case 3 -> 3;
            case 4 -> 4;
            default -> 6;
        };
    }

    private float getSpawnChance(int stars) {
        return switch (stars) {
            case 1 -> 0.50F;
            case 2 -> 0.60F;
            case 3 -> 0.70F;
            case 4 -> 0.80F;
            default -> 0.90F;
        };
    }
}
