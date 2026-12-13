package com.restaurantmanager.restaurant;

import com.restaurantmanager.entity.CustomerServiceType;
import com.restaurantmanager.entity.CustomerSpawnEvents;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;

import java.util.UUID;

/** Direct Phase 4 capability selection and UUID-isolation integration checks. */
public final class ManualRegistrationPhaseFourTest {
    private ManualRegistrationPhaseFourTest() {
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        emptyManualRestaurantCannotOpen();
        dineInRequiresArrivalAndLinkedSeating();
        takeoutRequiresOnlyARegister();
        mixedCapabilitySelectionUsesOnlySupportedServices();
        targetsRemainIsolatedByRestaurantUuid();
        System.out.println("5 manual restaurant Phase 4 integration checks passed.");
    }

    private static void emptyManualRestaurantCannotOpen() {
        Restaurant restaurant = manual(new BlockPos(0, 64, 0));
        RestaurantCapabilities capabilities = RestaurantCapabilities.configured(restaurant);
        check(!capabilities.canOpen(), "empty restaurant readiness");
        check(capabilities.selectService(0).isEmpty(), "empty restaurant customer selection");
    }

    private static void dineInRequiresArrivalAndLinkedSeating() {
        Restaurant restaurant = manual(new BlockPos(0, 64, 0));
        restaurant.addServiceBinding(RestaurantServiceRole.DOOR_BELL, new BlockPos(1, 64, 0), true);
        check(!RestaurantCapabilities.configured(restaurant).dineIn(), "door bell alone is not dine-in ready");
        restaurant.addSeatTableLink(new BlockPos(2, 64, 0), new BlockPos(3, 64, 0));
        RestaurantCapabilities capabilities = RestaurantCapabilities.configured(restaurant);
        check(capabilities.dineIn() && !capabilities.takeout(), "dine-in-only readiness");
        check(capabilities.selectService(0).orElseThrow() == CustomerServiceType.DINE_IN,
                "dine-in-only selection ignores takeout roll");
    }

    private static void takeoutRequiresOnlyARegister() {
        Restaurant restaurant = manual(new BlockPos(10, 64, 0));
        restaurant.addServiceBinding(RestaurantServiceRole.CASH_REGISTER, new BlockPos(11, 64, 0), true);
        RestaurantCapabilities capabilities = RestaurantCapabilities.configured(restaurant);
        check(!capabilities.dineIn() && capabilities.takeout(), "register-only takeout readiness");
        check(CustomerSpawnEvents.selectService(capabilities, 99).orElseThrow() == CustomerServiceType.TAKEOUT,
                "takeout-only spawning");
    }

    private static void mixedCapabilitySelectionUsesOnlySupportedServices() {
        Restaurant restaurant = manual(new BlockPos(20, 64, 0));
        restaurant.addServiceBinding(RestaurantServiceRole.DOOR_BELL, new BlockPos(21, 64, 0), true);
        restaurant.addServiceBinding(RestaurantServiceRole.CASH_REGISTER, new BlockPos(22, 64, 0), true);
        restaurant.addSeatTableLink(new BlockPos(23, 64, 0), new BlockPos(24, 64, 0));
        RestaurantCapabilities capabilities = RestaurantCapabilities.configured(restaurant);
        check(CustomerSpawnEvents.selectService(capabilities, 29).orElseThrow() == CustomerServiceType.TAKEOUT,
                "mixed setup takeout selection");
        check(CustomerSpawnEvents.selectService(capabilities, 30).orElseThrow() == CustomerServiceType.DINE_IN,
                "mixed setup dine-in selection");
    }

    private static void targetsRemainIsolatedByRestaurantUuid() {
        Restaurant first = manual(new BlockPos(30, 64, 0));
        Restaurant second = manual(new BlockPos(35, 64, 0));
        RestaurantManager manager = new RestaurantManager();
        manager.addRestaurant(first);
        manager.addRestaurant(second);
        BlockPos firstRegister = new BlockPos(32, 64, 0);
        BlockPos firstChair = new BlockPos(31, 64, 1);
        BlockPos firstTable = new BlockPos(32, 64, 1);
        check(manager.bindServiceBlock(first.getId(), RestaurantServiceRole.CASH_REGISTER, firstRegister, true),
                "first restaurant register claim");
        check(!manager.bindServiceBlock(second.getId(), RestaurantServiceRole.CASH_REGISTER, firstRegister, true),
                "neighbor cannot borrow register");
        check(manager.linkSeatToTable(first.getId(), firstChair, firstTable).isPresent(),
                "first restaurant seating claim");
        check(manager.linkSeatToTable(second.getId(), firstChair, firstTable.south()).isEmpty(),
                "neighbor cannot borrow seating");
    }

    private static Restaurant manual(BlockPos sign) {
        return Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
    }

    private static void check(boolean condition, String scenario) {
        if (!condition) {
            throw new AssertionError("Phase 4 integration check failed: " + scenario);
        }
    }
}
