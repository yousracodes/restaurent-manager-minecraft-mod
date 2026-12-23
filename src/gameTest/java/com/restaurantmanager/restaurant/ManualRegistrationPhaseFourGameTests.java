package com.restaurantmanager.restaurant;

import com.restaurantmanager.entity.CustomerLifecycle;
import com.restaurantmanager.entity.CustomerServiceType;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import com.restaurantmanager.setup.ModBlocks;
import com.restaurantmanager.setup.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("restaurantmanager")
@PrefixGameTestTemplate(false)
public final class ManualRegistrationPhaseFourGameTests {
    private ManualRegistrationPhaseFourGameTests() {
    }

    @GameTest(template = "seat_room")
    public static void manualCapabilitiesUseRegisteredBlocksAndOwnedSeating(GameTestHelper helper) {
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos bell = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos register = helper.absolutePos(new BlockPos(3, 1, 1));
        BlockPos chair = helper.absolutePos(new BlockPos(4, 1, 2));
        BlockPos table = helper.absolutePos(new BlockPos(5, 1, 2));
        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        helper.getLevel().setBlock(bell, ModBlocks.DOOR_BELL.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(register, ModBlocks.CASH_REGISTER.get().defaultBlockState(), 3);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, bell, true);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, register, true);
        manager.linkSeatToTable(restaurant.getId(), chair, table);
        RestaurantSeatingApi.markSeat(chair, restaurant.getId(), helper.getLevel());
        RestaurantSeatingApi.markTable(table, restaurant.getId(), helper.getLevel());
        RestaurantSeatingApi.linkSeatToTable(chair, table, helper.getLevel());

        RestaurantCustomerAccess access = RestaurantCustomerAccess.inspect(restaurant, helper.getLevel());
        helper.assertTrue(access.capabilities().dineIn() && access.capabilities().takeout(),
                "A valid manual setup must advertise both services");
        helper.assertTrue(access.arrivalAnchor(restaurant, CustomerServiceType.DINE_IN).filter(bell::equals).isPresent(),
                "Dine-in customers must use the registered Door Bell");
        cleanup(helper, manager, restaurant, chair, table);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void missingPrimaryRegisterFallsBackWithoutBorrowing(GameTestHelper helper) {
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos missingPrimary = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos fallback = helper.absolutePos(new BlockPos(3, 1, 1));
        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, missingPrimary, true);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, fallback, false);
        helper.getLevel().setBlock(missingPrimary, Blocks.AIR.defaultBlockState(), 3);
        helper.getLevel().setBlock(fallback, ModBlocks.CASH_REGISTER.get().defaultBlockState(), 3);

        RestaurantCustomerAccess access = RestaurantCustomerAccess.inspect(restaurant, helper.getLevel());
        helper.assertTrue(access.cashRegisters().size() == 1 && access.cashRegisters().get(0).equals(fallback),
                "A missing primary register must be skipped in favor of another owned register");
        helper.assertTrue(access.arrivalAnchor(restaurant, CustomerServiceType.TAKEOUT).filter(sign::equals).isPresent(),
                "A takeout stall without a Door Bell must fall back to the restaurant sign as its arrival anchor");
        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void foreignOwnedSeatMarkersAreRejected(GameTestHelper helper) {
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos bell = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos chair = helper.absolutePos(new BlockPos(4, 1, 2));
        BlockPos table = helper.absolutePos(new BlockPos(5, 1, 2));
        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        helper.getLevel().setBlock(bell, ModBlocks.DOOR_BELL.get().defaultBlockState(), 3);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, bell, true);
        manager.linkSeatToTable(restaurant.getId(), chair, table);
        UUID foreignRestaurant = UUID.randomUUID();
        RestaurantSeatingApi.markSeat(chair, foreignRestaurant, helper.getLevel());
        RestaurantSeatingApi.markTable(table, foreignRestaurant, helper.getLevel());

        RestaurantCustomerAccess access = RestaurantCustomerAccess.inspect(restaurant, helper.getLevel());
        helper.assertTrue(!access.capabilities().dineIn() && access.seatTableLinks().isEmpty(),
                "Manual restaurants must not borrow another restaurant's seat markers");
        cleanup(helper, manager, restaurant, chair, table);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void closingUsesRestaurantUuidOutsideManualBounds(GameTestHelper helper) {
        Restaurant first = Restaurant.createManual(
                helper.absolutePos(new BlockPos(1, 1, 1)), UUID.randomUUID(), "First");
        Restaurant second = Restaurant.createManual(
                helper.absolutePos(new BlockPos(2, 1, 1)), UUID.randomUUID(), "Second");
        var firstCustomer = helper.spawn(ModEntities.TAKEOUT_CUSTOMER.get(), Vec3.atBottomCenterOf(
                new BlockPos(8, 1, 8)));
        var secondCustomer = helper.spawn(ModEntities.TAKEOUT_CUSTOMER.get(), Vec3.atBottomCenterOf(
                new BlockPos(9, 1, 8)));
        firstCustomer.assignRestaurant(first);
        secondCustomer.assignRestaurant(second);

        int leaving = CustomerLifecycle.makeRestaurantCustomersLeave(helper.getLevel(), first.getId());
        helper.assertTrue(leaving == 1,
                "Closing must find only customers assigned to the restaurant UUID, regardless of manual bounds");
        firstCustomer.discard();
        secondCustomer.discard();
        helper.succeed();
    }

    private static void cleanup(GameTestHelper helper, RestaurantManager manager, Restaurant restaurant,
                                BlockPos chair, BlockPos table) {
        RestaurantSeatingApi.clearSeatTableLink(chair, table, helper.getLevel());
        manager.removeRestaurantAt(restaurant.getSignPos());
    }
}
