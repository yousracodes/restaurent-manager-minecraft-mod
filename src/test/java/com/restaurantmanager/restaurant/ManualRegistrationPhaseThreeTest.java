package com.restaurantmanager.restaurant;

import com.restaurantmanager.item.TableLinkToolItem;
import com.restaurantmanager.seating.SeatingMarkerPersistenceTest;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.UUID;

/** Direct Phase 3 selection, owned-link, and persistence integration checks. */
public final class ManualRegistrationPhaseThreeTest {
    private ManualRegistrationPhaseThreeTest() {
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        linkToolSelectionRoundTrip();
        explicitManualLinksAreExclusiveAndShareTables();
        SeatingMarkerPersistenceTest.runPhaseThree();
        System.out.println("3 manual restaurant Phase 3 integration checks passed.");
    }

    private static void linkToolSelectionRoundTrip() {
        BlockPos sign = new BlockPos(12, 70, -5);
        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        ItemStack stack = new ItemStack(Items.STICK);

        TableLinkToolItem.selectRestaurant(stack, restaurant, Level.OVERWORLD);
        check(TableLinkToolItem.hasRestaurantSelection(stack), "link tool selected state");
        check(TableLinkToolItem.getSelectedRestaurantId(stack).filter(restaurant.getId()::equals).isPresent(),
                "link tool restaurant UUID");
        check(TableLinkToolItem.getSelectedDimension(stack)
                        .filter(Level.OVERWORLD.location()::equals).isPresent(),
                "link tool dimension");
        check(TableLinkToolItem.getSelectedSignPos(stack).filter(sign::equals).isPresent(),
                "link tool sign position");

        TableLinkToolItem.clearRestaurantSelection(stack);
        check(!TableLinkToolItem.hasRestaurantSelection(stack), "link tool selection clear");
    }

    private static void explicitManualLinksAreExclusiveAndShareTables() {
        UUID ownerId = UUID.randomUUID();
        Restaurant first = Restaurant.createManual(new BlockPos(0, 64, 0), ownerId, "First");
        Restaurant second = Restaurant.createManual(new BlockPos(30, 64, 0), ownerId, "Second");
        RestaurantManager manager = new RestaurantManager();
        manager.addRestaurant(first);
        manager.addRestaurant(second);

        BlockPos chairOne = new BlockPos(4, 64, 4);
        BlockPos chairTwo = chairOne.south();
        BlockPos sharedTable = chairOne.east();
        check(manager.findForLayoutBlock(chairOne).isEmpty(), "manual layout does not use room inference");
        check(manager.linkSeatToTable(first.getId(), chairOne, sharedTable).filter(first::equals).isPresent(),
                "explicit manual link");
        check(manager.linkSeatToTable(first.getId(), chairTwo, sharedTable).filter(first::equals).isPresent(),
                "shared table in one restaurant");
        check(first.getSeatTableLinks().size() == 2, "two chairs retained for shared table");
        check(manager.linkSeatToTable(second.getId(), sharedTable, sharedTable.east()).isEmpty(),
                "other restaurant cannot claim an endpoint");
        check(manager.findSeatTableOwner(sharedTable).filter(first::equals).isPresent(),
                "seating owner lookup");

        check(manager.removeSeatTableLinkAt(sharedTable), "shared table group link removal");
        check(first.getSeatTableLinks().isEmpty(), "all shared-table links removed");
    }

    private static void check(boolean condition, String scenario) {
        if (!condition) {
            throw new AssertionError("Phase 3 integration check failed: " + scenario);
        }
    }
}
