package com.restaurantmanager.restaurant;

import com.mojang.authlib.GameProfile;
import com.restaurantmanager.block.CashRegisterBlock;
import com.restaurantmanager.block.DoorBellBlock;
import com.restaurantmanager.block.RestaurantSignBlock;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import com.restaurantmanager.setup.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("restaurantmanager")
@PrefixGameTestTemplate(false)
public final class ManualRegistrationPhaseFiveGameTests {
    private ManualRegistrationPhaseFiveGameTests() {
    }

    @GameTest(template = "seat_room")
    public static void setupStatusCountsValidAndInvalidBlocks(GameTestHelper helper) {
        buildFloor(helper);
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos bell = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos missingRegister = helper.absolutePos(new BlockPos(4, 1, 1));
        BlockPos blockedRegister = helper.absolutePos(new BlockPos(6, 1, 1));
        BlockPos chair = helper.absolutePos(new BlockPos(3, 1, 4));
        BlockPos table = helper.absolutePos(new BlockPos(4, 1, 4));

        helper.getLevel().setBlock(sign, ModBlocks.RESTAURANT_SIGN.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(bell, ModBlocks.DOOR_BELL.get().defaultBlockState()
                .setValue(DoorBellBlock.FACING, Direction.SOUTH), 3);
        helper.getLevel().setBlock(missingRegister, Blocks.AIR.defaultBlockState(), 3);
        helper.getLevel().setBlock(blockedRegister, ModBlocks.CASH_REGISTER.get().defaultBlockState()
                .setValue(CashRegisterBlock.FACING, Direction.NORTH), 3);
        // CashRegister interaction target is facing.getOpposite(), which is south of blockedRegister.
        helper.getLevel().setBlock(blockedRegister.south(), Blocks.STONE.defaultBlockState(), 3);
        helper.getLevel().setBlock(chair, Blocks.OAK_STAIRS.defaultBlockState(), 3);
        helper.getLevel().setBlock(table, Blocks.OAK_PLANKS.defaultBlockState(), 3);

        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, bell, true);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, missingRegister, true);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, blockedRegister, false);
        manager.linkSeatToTable(restaurant.getId(), chair, table);
        RestaurantSeatingApi.markSeat(chair, restaurant.getId(), helper.getLevel());
        RestaurantSeatingApi.markTable(table, restaurant.getId(), helper.getLevel());
        RestaurantSeatingApi.linkSeatToTable(chair, table, helper.getLevel());

        RestaurantSetupStatus status = RestaurantSetupStatus.inspect(restaurant, helper.getLevel());
        helper.assertTrue(status.doorBellCount() == 1 && status.cashRegisterCount() == 2 && status.seatLinkCount() == 1,
                "Setup status must report exact Door Bell, Cash Register, and seat link counts");
        helper.assertTrue(status.invalidBlockCount() == 2,
                "Missing and blocked service blocks must both count as invalid blocks");
        helper.assertTrue(status.dineInReady() && !status.takeoutReady(),
                "Dine-in must be ready while takeout remains not ready when all registers are invalid");
        helper.assertTrue(status.restrictedAreaCount() == 0,
                "Restricted-area count must default to zero before Phase 7");

        cleanup(helper, manager, restaurant, chair, table);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void modeSwitchPreservesBindingsAndRedetectsRoom(GameTestHelper helper) {
        buildEnclosedRoom(helper);
        BlockPos sign = helper.absolutePos(new BlockPos(5, 2, 0));
        BlockPos bell = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos register = helper.absolutePos(new BlockPos(8, 1, 2));

        helper.getLevel().setBlock(sign, ModBlocks.RESTAURANT_SIGN.get().defaultBlockState()
                .setValue(RestaurantSignBlock.FACING, Direction.NORTH), 3);
        helper.getLevel().setBlock(bell, ModBlocks.DOOR_BELL.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(register, ModBlocks.CASH_REGISTER.get().defaultBlockState(), 3);

        UUID ownerId = UUID.randomUUID();
        Restaurant restaurant = RestaurantDetector.detect(helper.getLevel(), sign).orElseThrow();
        restaurant.setIdentity("Test Room", ownerId, "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        // Remove any stale restaurant left at this test cell by an earlier GameTestServer run.
        manager.getRestaurants().stream()
                .filter(existing -> existing.getBounds().intersects(restaurant.getBounds()))
                .map(Restaurant::getSignPos)
                .toList()
                .forEach(manager::removeRestaurantAt);
        manager.addRestaurant(restaurant);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, bell, true);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, register, true);

        ServerPlayer owner = FakePlayerFactory.get(helper.getLevel(), new GameProfile(ownerId, "Owner"));
        owner.setPos(sign.getX() + 0.5, sign.getY(), sign.getZ() + 0.5);

        var toManual = RestaurantSetupActions.execute(
                helper.getLevel(), owner, sign,
                RestaurantSetupActions.SetupAction.USE_MANUAL_LAYOUT, null, BlockPos.ZERO);
        helper.assertTrue(toManual.success() && restaurant.getLayoutMode() == RestaurantLayoutMode.MANUAL,
                "Owner must be able to switch a detected room restaurant to Manual layout");
        helper.assertTrue(restaurant.getServiceBindings().size() == 2,
                "Switching to Manual layout must preserve existing service bindings");

        var toRoom = RestaurantSetupActions.execute(
                helper.getLevel(), owner, sign,
                RestaurantSetupActions.SetupAction.REDETECT_ROOM, null, BlockPos.ZERO);
        helper.assertTrue(toRoom.success() && restaurant.getLayoutMode() == RestaurantLayoutMode.ROOM,
                "Re-detect Room must restore ROOM layout when an enclosed room is present (msg="
                        + toRoom.message() + ", mode=" + restaurant.getLayoutMode() + ")");
        helper.assertTrue(restaurant.getServiceBindings().size() == 2,
                "Re-detect Room must preserve existing service bindings");

        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void setupActionsEnforceOwnershipAndManageBindings(GameTestHelper helper) {
        buildFloor(helper);
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos firstBell = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos secondBell = helper.absolutePos(new BlockPos(3, 1, 1));
        BlockPos register = helper.absolutePos(new BlockPos(4, 1, 1));
        BlockPos chairOne = helper.absolutePos(new BlockPos(5, 1, 4));
        BlockPos chairTwo = helper.absolutePos(new BlockPos(5, 1, 6));
        BlockPos table = helper.absolutePos(new BlockPos(5, 1, 5));

        helper.getLevel().setBlock(sign, ModBlocks.RESTAURANT_SIGN.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(firstBell, ModBlocks.DOOR_BELL.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(secondBell, ModBlocks.DOOR_BELL.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(register, ModBlocks.CASH_REGISTER.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(chairOne, Blocks.OAK_STAIRS.defaultBlockState(), 3);
        helper.getLevel().setBlock(chairTwo, Blocks.OAK_STAIRS.defaultBlockState(), 3);
        helper.getLevel().setBlock(table, Blocks.OAK_PLANKS.defaultBlockState(), 3);

        UUID ownerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        Restaurant restaurant = Restaurant.createManual(sign, ownerId, "Owner");
        restaurant.setOpen(true);
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, firstBell, true);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, secondBell, false);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, register, true);
        manager.linkSeatToTable(restaurant.getId(), chairOne, table);
        manager.linkSeatToTable(restaurant.getId(), chairTwo, table);
        RestaurantSeatingApi.markSeat(chairOne, restaurant.getId(), helper.getLevel());
        RestaurantSeatingApi.markSeat(chairTwo, restaurant.getId(), helper.getLevel());
        RestaurantSeatingApi.markTable(table, restaurant.getId(), helper.getLevel());
        RestaurantSeatingApi.linkSeatToTable(chairOne, table, helper.getLevel());
        RestaurantSeatingApi.linkSeatToTable(chairTwo, table, helper.getLevel());

        ServerPlayer stranger = FakePlayerFactory.get(helper.getLevel(), new GameProfile(strangerId, "Stranger"));
        stranger.setPos(sign.getX() + 0.5, sign.getY(), sign.getZ() + 0.5);
        var denied = RestaurantSetupActions.execute(
                helper.getLevel(), stranger, sign,
                RestaurantSetupActions.SetupAction.SET_PRIMARY_DOOR_BELL,
                RestaurantServiceRole.DOOR_BELL, secondBell);
        helper.assertTrue(!denied.success() && restaurant.getDoorBellPos().filter(firstBell::equals).isPresent(),
                "Non-owners must not be allowed to change primary Door Bell");

        ServerPlayer owner = FakePlayerFactory.get(helper.getLevel(), new GameProfile(ownerId, "Owner"));
        owner.setPos(sign.getX() + 0.5, sign.getY(), sign.getZ() + 0.5);

        var promoted = RestaurantSetupActions.execute(
                helper.getLevel(), owner, sign,
                RestaurantSetupActions.SetupAction.SET_PRIMARY_DOOR_BELL,
                RestaurantServiceRole.DOOR_BELL, secondBell);
        helper.assertTrue(promoted.success() && restaurant.getDoorBellPos().filter(secondBell::equals).isPresent(),
                "Owner must be able to promote another registered Door Bell to primary");

        var unlinkedChairOne = RestaurantSetupActions.execute(
                helper.getLevel(), owner, sign,
                RestaurantSetupActions.SetupAction.UNREGISTER_SEAT_LINK, null, chairOne);
        helper.assertTrue(unlinkedChairOne.success()
                        && restaurant.getSeatTableLinks().size() == 1
                        && restaurant.getSeatTableLinks().get(0).hasChair(chairTwo),
                "Unregistering one chair link must leave other chairs on the shared table intact");

        var unregisteredReg = RestaurantSetupActions.execute(
                helper.getLevel(), owner, sign,
                RestaurantSetupActions.SetupAction.UNREGISTER_SERVICE,
                RestaurantServiceRole.CASH_REGISTER, register);
        helper.assertTrue(unregisteredReg.success()
                        && restaurant.getServiceBindings(RestaurantServiceRole.CASH_REGISTER).isEmpty()
                        && helper.getLevel().getBlockState(register).is(ModBlocks.CASH_REGISTER.get()),
                "Unregistering a service block must keep the physical block while removing its binding");

        // Unregister remaining seating and verify an open restaurant closes automatically when no capability remains.
        RestaurantSetupActions.execute(
                helper.getLevel(), owner, sign,
                RestaurantSetupActions.SetupAction.UNREGISTER_SEAT_LINK, null, chairTwo);
        helper.assertTrue(!restaurant.isOpen(),
                "Unregistering the last valid capability must close the open restaurant");

        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    private static void buildFloor(GameTestHelper helper) {
        for (int x = 0; x < 11; x++) {
            for (int z = 0; z < 11; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
    }

    private static void buildEnclosedRoom(GameTestHelper helper) {
        for (int x = 1; x <= 9; x++) {
            for (int z = 1; z <= 9; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
                helper.setBlock(x, 4, z, Blocks.STONE);
                for (int y = 1; y <= 3; y++) {
                    boolean wall = x == 1 || x == 9 || z == 1 || z == 9;
                    helper.setBlock(x, y, z, wall ? Blocks.STONE : Blocks.AIR);
                }
            }
        }
    }

    private static void cleanup(GameTestHelper helper, RestaurantManager manager, Restaurant restaurant,
                                BlockPos chair, BlockPos table) {
        RestaurantSeatingApi.clearSeatTableLink(chair, table, helper.getLevel());
        manager.removeRestaurantAt(restaurant.getSignPos());
    }
}
