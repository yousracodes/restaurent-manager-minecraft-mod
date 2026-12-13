package com.restaurantmanager.restaurant;

/** Service-block roles that can be explicitly assigned to a restaurant. */
public enum RestaurantServiceRole {
    DOOR_BELL,
    CASH_REGISTER;

    public static RestaurantServiceRole byName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
