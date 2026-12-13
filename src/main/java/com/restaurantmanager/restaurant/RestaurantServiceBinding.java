package com.restaurantmanager.restaurant;

import net.minecraft.core.BlockPos;

/** A persisted, restaurant-owned service block. */
public record RestaurantServiceBinding(RestaurantServiceRole role, BlockPos pos, boolean primary) {
    public RestaurantServiceBinding {
        if (role == null) {
            throw new IllegalArgumentException("Service binding role cannot be null");
        }
        if (pos == null) {
            throw new IllegalArgumentException("Service binding position cannot be null");
        }
        pos = pos.immutable();
    }
}
