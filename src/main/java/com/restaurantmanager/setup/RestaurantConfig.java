package com.restaurantmanager.setup;

import net.minecraftforge.common.ForgeConfigSpec;

/** Server/common configuration for restaurant setup limits. */
public final class RestaurantConfig {
    public static final int DEFAULT_MAX_RESTRICTED_AREA_VOLUME = 4096;

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue MAX_RESTRICTED_AREA_VOLUME;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("restrictedAreas");
        MAX_RESTRICTED_AREA_VOLUME = builder
                .comment("Maximum block volume allowed for a single restricted customer area cuboid.")
                .defineInRange("maxRestrictedAreaVolume", DEFAULT_MAX_RESTRICTED_AREA_VOLUME, 1, 65536);
        builder.pop();
        SPEC = builder.build();
    }

    private RestaurantConfig() {
    }

    public static int getMaxRestrictedAreaVolume() {
        try {
            return SPEC.isLoaded() ? MAX_RESTRICTED_AREA_VOLUME.get() : DEFAULT_MAX_RESTRICTED_AREA_VOLUME;
        } catch (IllegalStateException ignored) {
            return DEFAULT_MAX_RESTRICTED_AREA_VOLUME;
        }
    }
}
