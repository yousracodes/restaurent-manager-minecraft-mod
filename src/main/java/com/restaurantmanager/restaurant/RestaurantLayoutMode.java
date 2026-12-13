package com.restaurantmanager.restaurant;

/** Defines how a restaurant's layout is associated with its sign. */
public enum RestaurantLayoutMode {
    /** Existing behavior: an enclosed room supplies the restaurant bounds. */
    ROOM,
    /** Service and seating points are registered explicitly without requiring a room. */
    MANUAL;

    public static RestaurantLayoutMode byName(String name) {
        if (name == null || name.isBlank()) {
            return ROOM;
        }
        try {
            return valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return ROOM;
        }
    }
}
