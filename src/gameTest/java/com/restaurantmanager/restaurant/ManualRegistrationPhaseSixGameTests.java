package com.restaurantmanager.restaurant;

import com.mojang.authlib.GameProfile;
import com.restaurantmanager.block.CashRegisterBlock;
import com.restaurantmanager.block.DoorBellBlock;
import com.restaurantmanager.block.RestaurantSignBlock;
import com.restaurantmanager.block.RestaurantSignBlockEntity;
import com.restaurantmanager.entity.DineInCustomerEntity;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import com.restaurantmanager.seating.SeatingMarkSavedData;
import com.restaurantmanager.setup.ModBlocks;
import com.restaurantmanager.setup.ModEntities;
import com.restaurantmanager.setup.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("restaurantmanager")
@PrefixGameTestTemplate(false)
public final class ManualRegistrationPhaseSixGameTests {
    private ManualRegistrationPhaseSixGameTests() {
    }

    @GameTest(template = "seat_room")
    public static void signRemovalPreservesConfigurationAndReactivationRestoresIt(GameTestHelper helper) {
        buildFloor(helper);
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos replacedSign = helper.absolutePos(new BlockPos(1, 1, 2));
        BlockPos bell = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos register = helper.absolutePos(new BlockPos(4, 1, 1));
        BlockPos chair = helper.absolutePos(new BlockPos(6, 1, 4));
        BlockPos table = helper.absolutePos(new BlockPos(7, 1, 4));

        helper.getLevel().setBlock(sign, ModBlocks.RESTAURANT_SIGN.get().defaultBlockState()
                .setValue(RestaurantSignBlock.FACING, Direction.SOUTH), 3);
        helper.getLevel().setBlock(bell, ModBlocks.DOOR_BELL.get().defaultBlockState()
                .setValue(DoorBellBlock.FACING, Direction.SOUTH), 3);
        helper.getLevel().setBlock(register, ModBlocks.CASH_REGISTER.get().defaultBlockState()
                .setValue(CashRegisterBlock.FACING, Direction.NORTH), 3);
        helper.getLevel().setBlock(chair, Blocks.OAK_STAIRS.defaultBlockState(), 3);
        helper.getLevel().setBlock(table, Blocks.OAK_PLANKS.defaultBlockState(), 3);

        UUID ownerId = UUID.randomUUID();
        Restaurant restaurant = Restaurant.createManual(sign, ownerId, "Owner");
        restaurant.setOpen(true);
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, bell, true);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, register, true);
        manager.linkSeatToTable(restaurant.getId(), chair, table);
        RestaurantSeatingApi.markSeat(chair, restaurant.getId(), helper.getLevel());
        RestaurantSeatingApi.markTable(table, restaurant.getId(), helper.getLevel());
        RestaurantSeatingApi.linkSeatToTable(chair, table, helper.getLevel());

        DineInCustomerEntity customer = ModEntities.DINE_IN_CUSTOMER.get().spawn(
                helper.getLevel(), bell.south(), MobSpawnType.COMMAND);
        helper.assertTrue(customer != null, "Customer must spawn for sign-removal lifecycle test");
        customer.assignRestaurant(restaurant);

        // Removing the sign deactivates the restaurant, sends customers away, and keeps all bindings/seating.
        helper.getLevel().removeBlock(sign, false);

        helper.assertTrue(!restaurant.isActive(), "Removing sign must deactivate the restaurant");
        helper.assertTrue(restaurant.getServiceBindings().size() == 2,
                "Removing sign must preserve service bindings");
        helper.assertTrue(restaurant.getSeatTableLinks().size() == 1,
                "Removing sign must preserve seat-table links");
        helper.assertTrue(SeatingMarkSavedData.get(helper.getLevel()).isSeat(chair)
                        && SeatingMarkSavedData.get(helper.getLevel()).isTable(table),
                "Removing sign must preserve seating markers in SavedData");

        // Replacing a sign carrying the same restaurant UUID restores the restaurant.
        ServerPlayer owner = FakePlayerFactory.get(helper.getLevel(), new GameProfile(ownerId, "Owner"));
        ItemStack linkedSign = new ItemStack(ModItems.RESTAURANT_SIGN.get());
        linkedSign.getOrCreateTag().putUUID(RestaurantSignBlockEntity.RESTAURANT_ID_KEY, restaurant.getId());
        var signState = ModBlocks.RESTAURANT_SIGN.get().defaultBlockState()
                .setValue(RestaurantSignBlock.FACING, Direction.SOUTH);
        helper.getLevel().setBlock(replacedSign, signState, 3);
        ModBlocks.RESTAURANT_SIGN.get().setPlacedBy(helper.getLevel(), replacedSign, signState, owner, linkedSign);

        RestaurantSetupStatus restoredStatus = RestaurantSetupStatus.inspect(restaurant, helper.getLevel());
        helper.assertTrue(restaurant.isActive() && !restaurant.isOpen(),
                "Replacing linked sign must reactivate the manual restaurant in a closed state");
        helper.assertTrue(restaurant.getSignPos().equals(replacedSign),
                "Reactivated restaurant must anchor to the replaced sign");
        helper.assertTrue(restoredStatus.dineInReady() && restoredStatus.takeoutReady(),
                "Reactivated restaurant must retain valid dine-in and takeout readiness");

        customer.discard();
        RestaurantSeatingApi.clearSeatTableLink(chair, table, helper.getLevel());
        manager.removeRestaurantAt(replacedSign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void signReplacedTooFarReportsOutOfRangeSetupWarnings(GameTestHelper helper) {
        buildFloor(helper);
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos bell = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos register = helper.absolutePos(new BlockPos(3, 1, 1));

        helper.getLevel().setBlock(bell, ModBlocks.DOOR_BELL.get().defaultBlockState()
                .setValue(DoorBellBlock.FACING, Direction.SOUTH), 3);
        helper.getLevel().setBlock(register, ModBlocks.CASH_REGISTER.get().defaultBlockState()
                .setValue(CashRegisterBlock.FACING, Direction.NORTH), 3);

        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, bell, true);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, register, true);

        restaurant.updateManualAnchor(sign.offset(70, 0, 0));

        RestaurantSetupStatus status = RestaurantSetupStatus.inspect(restaurant, helper.getLevel());
        helper.assertTrue(status.invalidBlockCount() == 2,
                "Overly distant bindings must count as invalid warnings");
        helper.assertTrue(status.bindings().stream()
                        .allMatch(entry -> entry.issue() == RestaurantSetupStatus.BindingIssue.OUT_OF_RANGE),
                "Overly distant bindings must report OUT_OF_RANGE");
        helper.assertTrue(!status.dineInReady() && !status.takeoutReady(),
                "Overly distant setup must not report ready");

        manager.removeRestaurantAt(restaurant.getSignPos());
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void serverSetupActionsEnforceDistanceAndOwnership(GameTestHelper helper) {
        buildFloor(helper);
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.getLevel().setBlock(sign, ModBlocks.RESTAURANT_SIGN.get().defaultBlockState(), 3);

        UUID ownerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        Restaurant restaurant = Restaurant.createManual(sign, ownerId, "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);

        ServerPlayer stranger = FakePlayerFactory.get(helper.getLevel(), new GameProfile(strangerId, "Stranger"));
        stranger.setPos(sign.getX() + 0.5, sign.getY(), sign.getZ() + 0.5);
        var unauthorized = RestaurantSetupActions.execute(
                helper.getLevel(), stranger, sign,
                RestaurantSetupActions.SetupAction.USE_MANUAL_LAYOUT, null, BlockPos.ZERO);
        helper.assertTrue(!unauthorized.success(), "Non-owner setup action must be rejected");

        ServerPlayer farOwner = FakePlayerFactory.get(helper.getLevel(), new GameProfile(ownerId, "Owner"));
        farOwner.setPos(sign.getX() + 12.5, sign.getY(), sign.getZ() + 0.5);
        var tooFar = RestaurantSetupActions.execute(
                helper.getLevel(), farOwner, sign,
                RestaurantSetupActions.SetupAction.USE_MANUAL_LAYOUT, null, BlockPos.ZERO);
        helper.assertTrue(!tooFar.success(), "Setup action beyond 8 blocks from sign must be rejected");

        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void roomRefreshSkipsBlocksExplicitlyOwnedByManualRestaurant(GameTestHelper helper) {
        buildEnclosedRoom(helper);
        BlockPos roomSign = helper.absolutePos(new BlockPos(5, 2, 0));
        BlockPos manualSign = helper.absolutePos(new BlockPos(0, 1, 0));
        BlockPos roomBell = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos manualRegister = helper.absolutePos(new BlockPos(8, 1, 2));

        helper.getLevel().setBlock(roomSign, ModBlocks.RESTAURANT_SIGN.get().defaultBlockState()
                .setValue(RestaurantSignBlock.FACING, Direction.NORTH), 3);
        helper.getLevel().setBlock(roomBell, ModBlocks.DOOR_BELL.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(manualRegister, ModBlocks.CASH_REGISTER.get().defaultBlockState(), 3);

        Restaurant room = RestaurantDetector.detect(helper.getLevel(), roomSign).orElseThrow();
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.getRestaurants().stream()
                .filter(existing -> existing.getBounds().intersects(room.getBounds()))
                .map(Restaurant::getSignPos)
                .toList()
                .forEach(manager::removeRestaurantAt);

        Restaurant manual = Restaurant.createManual(manualSign, UUID.randomUUID(), "ManualOwner");
        manager.addRestaurant(manual);
        manager.bindServiceBlock(manual.getId(), RestaurantServiceRole.CASH_REGISTER, manualRegister, true);
        manager.addRestaurant(room);

        manager.refreshLayoutBlocks(room, helper.getLevel());

        helper.assertTrue(room.getDoorBellPos().filter(roomBell::equals).isPresent(),
                "Room restaurant must still bind unbound Door Bell inside the room");
        helper.assertTrue(room.getCounterPos().filter(manualRegister::equals).isEmpty(),
                "Room refresh must not bind a Cash Register already owned by a manual restaurant");
        helper.assertTrue(manager.findServiceBlockOwner(manualRegister)
                        .filter(owner -> owner.getId().equals(manual.getId())).isPresent(),
                "Manual restaurant must keep ownership of its explicitly registered Cash Register");

        manager.removeRestaurantAt(roomSign);
        manager.removeRestaurantAt(manualSign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void hybridRoomPreservesManualAdditionsAndProtectsSeating(GameTestHelper helper) {
        for (int x = 1; x <= 7; x++) {
            for (int z = 1; z <= 7; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
                helper.setBlock(x, 4, z, Blocks.STONE);
                for (int y = 1; y <= 3; y++) {
                    boolean wall = x == 1 || x == 7 || z == 1 || z == 7;
                    helper.setBlock(x, y, z, wall ? Blocks.STONE : Blocks.AIR);
                }
            }
        }
        for (int x = 0; x <= 10; x++) {
            for (int z = 0; z <= 10; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
        BlockPos roomSign = helper.absolutePos(new BlockPos(4, 2, 0));
        BlockPos indoorBell = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos indoorRegister = helper.absolutePos(new BlockPos(5, 1, 2));
        BlockPos outdoorRegister = helper.absolutePos(new BlockPos(9, 1, 2));
        BlockPos chair = helper.absolutePos(new BlockPos(3, 1, 5));
        BlockPos table = helper.absolutePos(new BlockPos(4, 1, 5));
        // Place queue markers 24 blocks above the cell so they stay within the cell's XZ footprint while outside room bounds.
        BlockPos outdoorOwnedQueue = helper.absolutePos(new BlockPos(5, 25, 5));
        BlockPos outsideUnownedQueue = helper.absolutePos(new BlockPos(6, 25, 5));

        helper.getLevel().setBlock(roomSign, ModBlocks.RESTAURANT_SIGN.get().defaultBlockState()
                .setValue(RestaurantSignBlock.FACING, Direction.NORTH), 3);
        helper.getLevel().setBlock(indoorBell, ModBlocks.DOOR_BELL.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(indoorRegister, ModBlocks.CASH_REGISTER.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(outdoorRegister, ModBlocks.CASH_REGISTER.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(chair, Blocks.OAK_STAIRS.defaultBlockState(), 3);
        helper.getLevel().setBlock(table, Blocks.OAK_PLANKS.defaultBlockState(), 3);

        UUID ownerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        Restaurant room = RestaurantDetector.detect(helper.getLevel(), roomSign).orElseThrow();
        room.setIdentity("Hybrid Room", ownerId, "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.getRestaurants().stream()
                .filter(existing -> existing.getBounds().intersects(room.getBounds()))
                .map(Restaurant::getSignPos)
                .toList()
                .forEach(manager::removeRestaurantAt);
        manager.addRestaurant(room);

        // Add manual outdoor register + linked seating + owned outdoor queue spot to the ROOM restaurant.
        manager.bindServiceBlock(room.getId(), RestaurantServiceRole.DOOR_BELL, indoorBell, true);
        manager.bindServiceBlock(room.getId(), RestaurantServiceRole.CASH_REGISTER, outdoorRegister, true);
        manager.linkSeatToTable(room.getId(), chair, table);
        RestaurantSeatingApi.markSeat(chair, room.getId(), helper.getLevel());
        RestaurantSeatingApi.markTable(table, room.getId(), helper.getLevel());
        RestaurantSeatingApi.linkSeatToTable(chair, table, helper.getLevel());
        RestaurantSeatingApi.markQueueSpot(outdoorOwnedQueue, room.getId(), helper.getLevel());
        RestaurantSeatingApi.markQueueSpot(outsideUnownedQueue, helper.getLevel());

        // Room refresh and unselected room register placement must preserve the manual outdoor register.
        manager.refreshLayoutBlocks(room, helper.getLevel());
        manager.assignCounter(indoorRegister);
        helper.assertTrue(room.getServiceBindings(RestaurantServiceRole.CASH_REGISTER).size() == 2
                        && room.getCounterPos().filter(outdoorRegister::equals).isPresent(),
                "Hybrid ROOM restaurant must keep manual outdoor register alongside auto-assigned indoor register");

        // Hybrid ROOM restaurant must find owned outdoor queue spots up to 64 blocks while ignoring distant unowned ones.
        var foundOwnedQueue = RestaurantSeatingApi.findNearestAvailableQueueSpot(
                BlockPos.containing(room.getBounds().getCenter()),
                64.0,
                Math.max(8.0, Math.max(room.getBounds().getXsize(), room.getBounds().getZsize()) + 4.0),
                room.getId(),
                point -> true,
                helper.getLevel()
        );
        helper.assertTrue(foundOwnedQueue.filter(p -> p.getPos().equals(outdoorOwnedQueue)).isPresent(),
                "Hybrid ROOM restaurant must locate owned outdoor queue spots within 64 blocks");

        // Non-owner must not break registered chair/table blocks.
        ServerPlayer stranger = FakePlayerFactory.get(helper.getLevel(), new GameProfile(strangerId, "Stranger"));
        BlockEvent.BreakEvent breakEvent = new BlockEvent.BreakEvent(
                helper.getLevel(), chair, helper.getLevel().getBlockState(chair), stranger);
        MinecraftForge.EVENT_BUS.post(breakEvent);
        helper.assertTrue(breakEvent.isCanceled()
                        && SeatingMarkSavedData.get(helper.getLevel()).isSeat(chair),
                "Non-owner breaking a registered chair must be canceled and preserve seating");

        RestaurantSeatingApi.unmarkQueueSpot(outdoorOwnedQueue, helper.getLevel());
        RestaurantSeatingApi.unmarkQueueSpot(outsideUnownedQueue, helper.getLevel());
        RestaurantSeatingApi.clearSeatTableLink(chair, table, helper.getLevel());
        manager.removeRestaurantAt(roomSign);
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
}
