package com.restaurantmanager.restaurant;

import com.restaurantmanager.item.RestaurantServiceBlockItem;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.UUID;

/** Direct Phase 2 draft and service-selection checks that do not require client assets. */
public final class ManualRegistrationPhaseTwoTest {
    private ManualRegistrationPhaseTwoTest() {
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        manualDraftStartsSafeAndOwned();
        serviceItemSelectionRoundTrip();
        System.out.println("2 manual restaurant Phase 2 integration checks passed.");
    }

    private static void manualDraftStartsSafeAndOwned() {
        BlockPos sign = new BlockPos(42, 70, -12);
        UUID ownerId = UUID.randomUUID();
        Restaurant restaurant = Restaurant.createManual(sign, ownerId, "Builder");

        check(restaurant.getLayoutMode() == RestaurantLayoutMode.MANUAL, "manual draft mode");
        check(restaurant.isActive(), "manual draft active state");
        check(!restaurant.isOpen(), "manual draft closed state");
        check(restaurant.isOwner(ownerId), "manual draft owner");
        check(restaurant.getSignPos().equals(sign), "manual draft sign anchor");
        check(restaurant.getBounds().contains(sign.getX() + 0.5, sign.getY() + 0.5, sign.getZ() + 0.5),
                "manual draft compatibility bounds");
    }

    private static void serviceItemSelectionRoundTrip() {
        BlockPos sign = new BlockPos(-8, 64, 19);
        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        ItemStack stack = new ItemStack(Items.BELL);

        RestaurantServiceBlockItem.selectRestaurant(stack, restaurant, Level.OVERWORLD);
        check(RestaurantServiceBlockItem.hasRestaurantSelection(stack), "service item selected state");
        check(RestaurantServiceBlockItem.getSelectedRestaurantId(stack)
                        .filter(restaurant.getId()::equals).isPresent(),
                "selected restaurant UUID");
        check(RestaurantServiceBlockItem.getSelectedDimension(stack)
                        .filter(Level.OVERWORLD.location()::equals).isPresent(),
                "selected restaurant dimension");
        check(RestaurantServiceBlockItem.getSelectedSignPos(stack).filter(sign::equals).isPresent(),
                "selected restaurant sign position");

        RestaurantServiceBlockItem.clearRestaurantSelection(stack);
        check(!RestaurantServiceBlockItem.hasRestaurantSelection(stack), "service item selection clear");
    }

    private static void check(boolean condition, String scenario) {
        if (!condition) {
            throw new AssertionError("Phase 2 integration check failed: " + scenario);
        }
    }
}
