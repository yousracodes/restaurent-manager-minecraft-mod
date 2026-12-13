package com.restaurantmanager.restaurant;

import com.restaurantmanager.seating.SeatingMarkerPersistenceTest;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/** Direct Phase 1 integration checks that do not require Minecraft runtime assets. */
public final class ManualRegistrationPhaseOneTest {
    private ManualRegistrationPhaseOneTest() {
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        manualBindingsSurviveRoundTrip();
        legacySingleServicePositionsMigrate();
        serviceBlockCannotBelongToTwoRestaurants();
        SeatingMarkerPersistenceTest.run();
        System.out.println("4 manual restaurant Phase 1 integration checks passed.");
    }

    private static void manualBindingsSurviveRoundTrip() {
        BlockPos sign = new BlockPos(10, 64, 10);
        BlockPos bell = sign.east(2);
        BlockPos primaryRegister = sign.south(2);
        BlockPos secondRegister = sign.south(3);
        Restaurant restaurant = restaurant(sign);
        restaurant.setLayoutMode(RestaurantLayoutMode.MANUAL);
        restaurant.addServiceBinding(RestaurantServiceRole.DOOR_BELL, bell, true);
        restaurant.addServiceBinding(RestaurantServiceRole.CASH_REGISTER, primaryRegister, true);
        restaurant.addServiceBinding(RestaurantServiceRole.CASH_REGISTER, secondRegister, false);

        RestaurantManager manager = new RestaurantManager();
        manager.addRestaurant(restaurant);
        CompoundTag saved = manager.save(new CompoundTag());
        RestaurantManager loaded = RestaurantManager.load(saved);
        Restaurant restored = loaded.findById(restaurant.getId()).orElseThrow();

        check(saved.getInt("dataVersion") == RestaurantManager.CURRENT_DATA_VERSION,
                "save data version");
        check(restored.getLayoutMode() == RestaurantLayoutMode.MANUAL, "manual mode round trip");
        check(restored.getServiceBindings(RestaurantServiceRole.CASH_REGISTER).size() == 2,
                "multiple cash-register round trip");
        check(restored.getCounterPos().filter(primaryRegister::equals).isPresent(),
                "primary cash-register round trip");
        check(loaded.findServiceBlockOwner(secondRegister)
                        .filter(owner -> owner.getId().equals(restaurant.getId())).isPresent(),
                "service ownership index rebuild");
    }

    private static void legacySingleServicePositionsMigrate() {
        BlockPos sign = new BlockPos(20, 64, 20);
        BlockPos bell = sign.east(2);
        BlockPos register = sign.south(2);
        Restaurant restaurant = restaurant(sign);
        restaurant.setDoorBellPos(bell);
        restaurant.setCounterPos(register);
        RestaurantManager manager = new RestaurantManager();
        manager.addRestaurant(restaurant);

        CompoundTag legacySave = manager.save(new CompoundTag());
        legacySave.remove("dataVersion");
        ListTag restaurants = legacySave.getList("restaurants", Tag.TAG_COMPOUND);
        CompoundTag legacyTag = restaurants.getCompound(0);
        legacyTag.remove("layoutMode");
        legacyTag.remove("serviceBindings");

        RestaurantManager loaded = RestaurantManager.load(legacySave);
        Restaurant migrated = loaded.findById(restaurant.getId()).orElseThrow();
        check(migrated.getLayoutMode() == RestaurantLayoutMode.ROOM, "legacy default room mode");
        check(migrated.hasDoorBell(bell), "legacy door bell migration");
        check(migrated.hasCounter(register), "legacy cash register migration");
        check(loaded.findServiceBlockOwner(register)
                        .filter(owner -> owner.getId().equals(restaurant.getId())).isPresent(),
                "migrated ownership index");
    }

    private static void serviceBlockCannotBelongToTwoRestaurants() {
        Restaurant first = restaurant(new BlockPos(0, 64, 0));
        Restaurant second = restaurant(new BlockPos(30, 64, 30));
        BlockPos register = new BlockPos(15, 64, 15);
        RestaurantManager manager = new RestaurantManager();
        manager.addRestaurant(first);
        manager.addRestaurant(second);

        check(manager.bindServiceBlock(first.getId(), RestaurantServiceRole.CASH_REGISTER, register, true),
                "first service claim");
        check(!manager.bindServiceBlock(second.getId(), RestaurantServiceRole.CASH_REGISTER, register, true),
                "duplicate service claim rejection");
        check(manager.findServiceBlockOwner(register)
                        .filter(owner -> owner.getId().equals(first.getId())).isPresent(),
                "original service owner retained");
    }

    private static Restaurant restaurant(BlockPos sign) {
        return new Restaurant(
                UUID.randomUUID(),
                sign,
                new AABB(sign, sign.offset(6, 4, 6)),
                37,
                4,
                true,
                new RestaurantMenu()
        );
    }

    private static void check(boolean condition, String scenario) {
        if (!condition) {
            throw new AssertionError("Phase 1 integration check failed: " + scenario);
        }
    }
}
