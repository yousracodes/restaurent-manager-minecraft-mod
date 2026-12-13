package com.restaurantmanager.restaurant;

import com.restaurantmanager.network.ModNetwork;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

/** Direct Phase 6 migration, sign-preservation, range-warning, and security integration checks. */
public final class ManualRegistrationPhaseSixTest {
    private ManualRegistrationPhaseSixTest() {
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        preVersionedSaveMigrationPreservesAllData();
        signRemovalPreservesBindingsAndRestoresRestaurant();
        overlyDistantBindingsReportOutOfRangeWarning();
        adjacentRestaurantsCannotShareOrStealExplicitBindings();
        hybridRoomAssignDoesNotOverwriteExistingBindings();
        networkProtocolVersionIsBumped();
        System.out.println("6 manual restaurant Phase 6 integration checks passed.");
    }

    private static void preVersionedSaveMigrationPreservesAllData() {
        UUID id = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        BlockPos sign = new BlockPos(10, 64, 10);
        BlockPos bell = new BlockPos(12, 64, 10);
        BlockPos register = new BlockPos(14, 64, 11);
        BlockPos chair = new BlockPos(13, 64, 13);
        BlockPos table = new BlockPos(14, 64, 13);

        CompoundTag restaurantTag = new CompoundTag();
        restaurantTag.putUUID("id", id);
        restaurantTag.put("signPos", NbtUtils.writeBlockPos(sign));
        CompoundTag bounds = new CompoundTag();
        bounds.putDouble("minX", 10);
        bounds.putDouble("minY", 64);
        bounds.putDouble("minZ", 10);
        bounds.putDouble("maxX", 18);
        bounds.putDouble("maxY", 68);
        bounds.putDouble("maxZ", 18);
        restaurantTag.put("bounds", bounds);
        restaurantTag.putInt("reputation", 320);
        restaurantTag.putInt("customersServed", 42);
        restaurantTag.putInt("ordersCompleted", 39);
        restaurantTag.putInt("ordersFailed", 3);
        restaurantTag.putInt("customersLost", 1);
        restaurantTag.putInt("moneyEarned", 850);
        restaurantTag.putBoolean("open", true);
        restaurantTag.putBoolean("active", true);
        restaurantTag.putString("name", "Legacy Bistro");
        restaurantTag.putUUID("ownerUuid", ownerId);
        restaurantTag.putString("ownerName", "Chef");
        restaurantTag.put("doorBellPos", NbtUtils.writeBlockPos(bell));
        restaurantTag.put("counterPos", NbtUtils.writeBlockPos(register));

        ListTag links = new ListTag();
        CompoundTag linkTag = new CompoundTag();
        linkTag.put("chairPos", NbtUtils.writeBlockPos(chair));
        linkTag.put("tablePos", NbtUtils.writeBlockPos(table));
        links.add(linkTag);
        restaurantTag.put("seatTableLinks", links);

        ListTag menus = new ListTag();
        CompoundTag menuTag = new CompoundTag();
        menuTag.putString("title", "House Specials");
        menuTag.putString("category", MenuCategory.MAIN_DISH.name());
        ListTag items = new ListTag();
        CompoundTag itemTag = new CompoundTag();
        itemTag.putString("id", "minecraft:cooked_beef");
        items.add(itemTag);
        menuTag.put("items", items);
        menus.add(menuTag);
        restaurantTag.put("menus", menus);

        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        list.add(restaurantTag);
        root.put("restaurants", list);

        RestaurantManager manager = RestaurantManager.load(root);
        Restaurant loaded = manager.findById(id).orElseThrow();
        check(loaded.getLayoutMode() == RestaurantLayoutMode.ROOM, "pre-versioned save defaults to ROOM");
        check(loaded.getDoorBellPos().filter(bell::equals).isPresent(), "legacy doorBellPos migrated");
        check(loaded.getCounterPos().filter(register::equals).isPresent(), "legacy counterPos migrated");
        check(loaded.getSeatTableLinks().size() == 1, "legacy seat-table links preserved");
        check(loaded.getReputation() == 320 && loaded.getCustomersServed() == 42 && loaded.getMoneyEarned() == 850,
                "statistics preserved");
        check(loaded.getOwnerUuid().equals(ownerId) && "Legacy Bistro".equals(loaded.getName()),
                "owner and name preserved");
        check(loaded.getMenuItemCount() == 1, "menu items preserved");
        check(manager.findServiceBlockOwner(bell).filter(r -> r.getId().equals(id)).isPresent(),
                "ownership index rebuilt for doorbell");
        check(manager.findServiceBlockOwner(register).filter(r -> r.getId().equals(id)).isPresent(),
                "ownership index rebuilt for register");
    }

    private static void signRemovalPreservesBindingsAndRestoresRestaurant() {
        BlockPos sign = new BlockPos(0, 64, 0);
        BlockPos bell = new BlockPos(2, 64, 0);
        BlockPos register = new BlockPos(4, 64, 0);
        BlockPos chair = new BlockPos(2, 64, 2);
        BlockPos table = new BlockPos(3, 64, 2);

        RestaurantManager manager = new RestaurantManager();
        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        restaurant.setName("Harbor Stall");
        restaurant.addReputation(150);
        restaurant.addMoneyEarned(400);
        restaurant.setOpen(true);
        manager.addRestaurant(restaurant);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, bell, true);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, register, true);
        manager.linkSeatToTable(restaurant.getId(), chair, table);

        manager.detachRestaurantAt(sign);

        check(!restaurant.isActive(), "sign removal deactivates restaurant");
        check(restaurant.getServiceBindings().size() == 2, "service bindings preserved when sign removed");
        check(restaurant.getSeatTableLinks().size() == 1, "seat-table links preserved when sign removed");
        check(manager.findServiceBlockOwner(register).filter(r -> r.getId().equals(restaurant.getId())).isPresent(),
                "ownership index retains detached restaurant bindings");

        BlockPos replacedSign = new BlockPos(5, 64, 0);
        restaurant.updateManualAnchor(replacedSign);
        check(restaurant.isActive(), "replacing sign reactivates restaurant");
        check(!restaurant.isOpen(), "reactivated manual restaurant starts closed");
        check(restaurant.getSignPos().equals(replacedSign), "sign position updated");
        check(restaurant.getServiceBindings().size() == 2 && restaurant.getSeatTableLinks().size() == 1,
                "bindings and links remain after reactivation");
        check(restaurant.getReputation() == 150 && restaurant.getMoneyEarned() == 400,
                "reputation and earnings preserved after reactivation");
    }

    private static void overlyDistantBindingsReportOutOfRangeWarning() {
        BlockPos sign = new BlockPos(0, 64, 0);
        BlockPos farBell = new BlockPos(70, 64, 0);
        BlockPos farChair = new BlockPos(68, 64, 0);
        BlockPos farTable = new BlockPos(69, 64, 0);

        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        restaurant.addServiceBinding(RestaurantServiceRole.DOOR_BELL, farBell, true);
        restaurant.addSeatTableLink(farChair, farTable);

        RestaurantSetupStatus status = RestaurantSetupStatus.inspect(restaurant, null);
        check(status.invalidBlockCount() == 2, "overly distant bindings count as invalid");
        check(status.bindings().stream()
                        .allMatch(entry -> entry.issue() == RestaurantSetupStatus.BindingIssue.OUT_OF_RANGE),
                "overly distant bindings report OUT_OF_RANGE even without loaded chunks");
        check(!status.dineInReady() && !status.takeoutReady(), "out-of-range setup cannot be ready");
    }

    private static void adjacentRestaurantsCannotShareOrStealExplicitBindings() {
        BlockPos roomSign = new BlockPos(0, 64, 0);
        BlockPos manualSign = new BlockPos(12, 64, 0);
        BlockPos sharedCandidateBell = new BlockPos(8, 64, 2);
        BlockPos sharedChair = new BlockPos(9, 64, 2);
        BlockPos sharedTable = new BlockPos(10, 64, 2);

        RestaurantManager manager = new RestaurantManager();
        Restaurant room = new Restaurant(UUID.randomUUID(), roomSign, new AABB(0, 64, 0, 8, 68, 8), 0, 0);
        Restaurant manual = Restaurant.createManual(manualSign, UUID.randomUUID(), "Owner");
        manager.addRestaurant(room);
        manager.addRestaurant(manual);

        check(manager.bindServiceBlock(manual.getId(), RestaurantServiceRole.DOOR_BELL, sharedCandidateBell, true),
                "manual restaurant claims bell");
        check(!manager.bindServiceBlock(room.getId(), RestaurantServiceRole.DOOR_BELL, sharedCandidateBell, true),
                "adjacent room restaurant cannot steal explicit bell");
        check(manager.linkSeatToTable(manual.getId(), sharedChair, sharedTable).isPresent(),
                "manual restaurant claims seat-table link");
        check(manager.linkSeatToTable(room.getId(), sharedChair, new BlockPos(6, 64, 2)).isEmpty(),
                "adjacent room restaurant cannot share manual chair");
        check(manager.findForLayoutBlock(manualSign).filter(r -> r.getId().equals(manual.getId())).isEmpty(),
                "findForLayoutBlock ignores MANUAL restaurants");
    }

    private static void hybridRoomAssignDoesNotOverwriteExistingBindings() {
        BlockPos roomSign = new BlockPos(0, 64, 0);
        BlockPos indoorRegister = new BlockPos(3, 64, 3);
        BlockPos outdoorRegister = new BlockPos(25, 64, 3);
        BlockPos secondIndoorRegister = new BlockPos(4, 64, 3);

        RestaurantManager manager = new RestaurantManager();
        Restaurant room = new Restaurant(UUID.randomUUID(), roomSign, new AABB(0, 64, 0, 8, 68, 8), 0, 0);
        manager.addRestaurant(room);

        check(manager.bindServiceBlock(room.getId(), RestaurantServiceRole.CASH_REGISTER, indoorRegister, true),
                "bind primary indoor register");
        check(manager.bindServiceBlock(room.getId(), RestaurantServiceRole.CASH_REGISTER, outdoorRegister, false),
                "bind manual outdoor register to ROOM restaurant");

        // Placing an unselected register near the ROOM restaurant must add alongside existing bindings, not wipe them.
        check(manager.assignCounter(secondIndoorRegister).isPresent(),
                "unselected register near ROOM restaurant assigns");
        check(room.getServiceBindings(RestaurantServiceRole.CASH_REGISTER).size() == 3,
                "existing indoor and manual outdoor registers preserved");
        check(room.getCounterPos().filter(indoorRegister::equals).isPresent(),
                "original primary register remains primary");
    }

    private static void networkProtocolVersionIsBumped() throws Exception {
        Field field = ModNetwork.class.getDeclaredField("PROTOCOL_VERSION");
        field.setAccessible(true);
        String version = (String) field.get(null);
        check(Integer.parseInt(version) >= 3, "network protocol version bumped to at least 3");
    }

    private static void check(boolean condition, String scenario) {
        if (!condition) {
            throw new AssertionError("Phase 6 integration check failed: " + scenario);
        }
    }
}
