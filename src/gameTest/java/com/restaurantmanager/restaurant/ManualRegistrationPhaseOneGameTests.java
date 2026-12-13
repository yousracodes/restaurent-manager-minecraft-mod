package com.restaurantmanager.restaurant;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("restaurantmanager")
@PrefixGameTestTemplate(false)
public final class ManualRegistrationPhaseOneGameTests {
    private ManualRegistrationPhaseOneGameTests() {
    }

    @GameTest(template = "seat_room")
    public static void manualBindingsSurviveRoundTrip(GameTestHelper helper) {
        BlockPos sign = helper.absolutePos(new BlockPos(2, 1, 2));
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

        helper.assertTrue(saved.getInt("dataVersion") == RestaurantManager.CURRENT_DATA_VERSION,
                "The restaurant save must contain the current data version");
        helper.assertTrue(restored.getLayoutMode() == RestaurantLayoutMode.MANUAL,
                "Manual layout mode must survive save/load");
        helper.assertTrue(restored.getServiceBindings(RestaurantServiceRole.CASH_REGISTER).size() == 2,
                "All explicitly registered cash registers must survive save/load");
        helper.assertTrue(restored.getCounterPos().filter(primaryRegister::equals).isPresent(),
                "The primary cash register must survive save/load");
        helper.assertTrue(loaded.findServiceBlockOwner(secondRegister)
                        .filter(owner -> owner.getId().equals(restaurant.getId())).isPresent(),
                "The service ownership index must be rebuilt after loading");
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void legacySingleServicePositionsMigrate(GameTestHelper helper) {
        BlockPos sign = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos bell = sign.east(2);
        BlockPos register = sign.south(2);
        Restaurant legacyRestaurant = restaurant(sign);
        legacyRestaurant.setDoorBellPos(bell);
        legacyRestaurant.setCounterPos(register);
        RestaurantManager manager = new RestaurantManager();
        manager.addRestaurant(legacyRestaurant);

        CompoundTag legacySave = manager.save(new CompoundTag());
        legacySave.remove("dataVersion");
        ListTag restaurants = legacySave.getList("restaurants", Tag.TAG_COMPOUND);
        CompoundTag legacyTag = restaurants.getCompound(0);
        legacyTag.remove("layoutMode");
        legacyTag.remove("serviceBindings");

        RestaurantManager loaded = RestaurantManager.load(legacySave);
        Restaurant migrated = loaded.findById(legacyRestaurant.getId()).orElseThrow();

        helper.assertTrue(migrated.getLayoutMode() == RestaurantLayoutMode.ROOM,
                "A pre-versioned restaurant must migrate to ROOM mode");
        helper.assertTrue(migrated.hasDoorBell(bell),
                "The legacy doorBellPos must migrate to a door-bell binding");
        helper.assertTrue(migrated.hasCounter(register),
                "The legacy counterPos must migrate to a cash-register binding");
        helper.assertTrue(loaded.findServiceBlockOwner(register)
                        .filter(owner -> owner.getId().equals(legacyRestaurant.getId())).isPresent(),
                "Migrated service positions must be present in the ownership index");
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void serviceBlockCannotBelongToTwoRestaurants(GameTestHelper helper) {
        BlockPos firstSign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos secondSign = helper.absolutePos(new BlockPos(8, 1, 8));
        BlockPos sharedRegister = helper.absolutePos(new BlockPos(5, 1, 5));
        Restaurant first = restaurant(firstSign);
        Restaurant second = restaurant(secondSign);
        RestaurantManager manager = new RestaurantManager();
        manager.addRestaurant(first);
        manager.addRestaurant(second);

        boolean firstBound = manager.bindServiceBlock(
                first.getId(), RestaurantServiceRole.CASH_REGISTER, sharedRegister, true);
        boolean secondBound = manager.bindServiceBlock(
                second.getId(), RestaurantServiceRole.CASH_REGISTER, sharedRegister, true);

        helper.assertTrue(firstBound, "The first restaurant must be able to claim an unowned service block");
        helper.assertTrue(!secondBound, "A second restaurant must not steal an already owned service block");
        helper.assertTrue(manager.findServiceBlockOwner(sharedRegister)
                        .filter(owner -> owner.getId().equals(first.getId())).isPresent(),
                "The original service-block owner must remain unchanged");
        helper.succeed();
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
}
