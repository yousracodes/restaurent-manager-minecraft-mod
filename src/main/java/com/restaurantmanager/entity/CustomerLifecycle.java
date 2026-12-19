package com.restaurantmanager.entity;

import com.restaurantmanager.restaurant.RestaurantCustomerAccess;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

/** Restaurant-UUID lifecycle operations that do not depend on room bounds. */
public final class CustomerLifecycle {
    private CustomerLifecycle() {
    }

    public static int makeRestaurantCustomersLeave(ServerLevel level, UUID restaurantId) {
        if (level == null || restaurantId == null) {
            return 0;
        }
        int count = 0;
        for (var entity : level.getEntities().getAll()) {
            if (entity instanceof CustomerEntity customer && restaurantId.equals(customer.getRestaurantId())) {
                customer.leaveBecauseRestaurantClosed();
                count++;
            }
        }
        return count;
    }

    public static int invalidateRestaurantCustomerPaths(ServerLevel level, UUID restaurantId) {
        if (level == null || restaurantId == null) {
            return 0;
        }
        RestaurantCustomerAccess.invalidate(restaurantId);
        int count = 0;
        for (var entity : level.getEntities().getAll()) {
            if (entity instanceof CustomerEntity customer && restaurantId.equals(customer.getRestaurantId())) {
                customer.invalidatePathForRestrictedAreas();
                count++;
            }
        }
        return count;
    }
}
