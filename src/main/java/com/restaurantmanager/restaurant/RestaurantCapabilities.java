package com.restaurantmanager.restaurant;

import com.restaurantmanager.entity.CustomerServiceType;

import java.util.Optional;

/** Customer services advertised by a restaurant's registered configuration. */
public record RestaurantCapabilities(boolean dineIn, boolean takeout) {
    public static RestaurantCapabilities configured(Restaurant restaurant) {
        if (restaurant == null) {
            return new RestaurantCapabilities(false, false);
        }
        boolean hasArrival = !restaurant.getServiceBindings(RestaurantServiceRole.DOOR_BELL).isEmpty();
        boolean hasSeating = !restaurant.getSeatTableLinks().isEmpty();
        boolean hasRegister = !restaurant.getServiceBindings(RestaurantServiceRole.CASH_REGISTER).isEmpty();
        return new RestaurantCapabilities(hasArrival && hasSeating, hasRegister);
    }

    public boolean canOpen() {
        return dineIn || takeout;
    }

    public boolean supports(CustomerServiceType serviceType) {
        return serviceType == CustomerServiceType.DINE_IN ? dineIn : takeout;
    }

    /**
     * Selects a supported service. The roll is only consulted when both services
     * are available, preserving the default 30 percent takeout mix.
     */
    public Optional<CustomerServiceType> selectService(int takeoutRollPercent) {
        return selectService(takeoutRollPercent, RestaurantServiceConditions.DEFAULT_TAKEOUT_CHANCE_PERCENT);
    }

    /**
     * Selects a supported service using a dynamic takeout percentage (for rush hours and weather).
     */
    public Optional<CustomerServiceType> selectService(int takeoutRollPercent, int takeoutThresholdPercent) {
        if (dineIn && takeout) {
            int threshold = Math.max(0, Math.min(100, takeoutThresholdPercent));
            return Optional.of(takeoutRollPercent < threshold
                    ? CustomerServiceType.TAKEOUT
                    : CustomerServiceType.DINE_IN);
        }
        if (dineIn) {
            return Optional.of(CustomerServiceType.DINE_IN);
        }
        if (takeout) {
            return Optional.of(CustomerServiceType.TAKEOUT);
        }
        return Optional.empty();
    }
}
