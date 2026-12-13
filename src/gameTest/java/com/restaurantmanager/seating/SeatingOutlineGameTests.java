package com.restaurantmanager.seating;

import com.restaurantmanager.network.packet.SeatingOutlinesPacket;
import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantManager;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder("restaurantmanager")
@PrefixGameTestTemplate(false)
public class SeatingOutlineGameTests {
    @GameTest(template = "seat_room")
    public static void outlineMarkersAndRange(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(new BlockPos(5, 1, 5));
        BlockPos chair = origin.west();
        BlockPos table = origin.east();
        BlockPos queue = origin.north();
        BlockPos far = origin.above(100);
        RestaurantSeatingApi.markSeat(chair, helper.getLevel());
        RestaurantSeatingApi.markTable(table, helper.getLevel());
        RestaurantSeatingApi.markQueueSpot(queue, helper.getLevel());
        RestaurantSeatingApi.markSeat(far, helper.getLevel());
        var snapshot = SeatingDebugEvents.snapshot(helper.getLevel(), origin);
        helper.assertTrue(snapshot.chairs().contains(chair) && !snapshot.tables().contains(chair),
                "Chair must be sent as a chair outline");
        helper.assertTrue(snapshot.tables().contains(table) && !snapshot.chairs().contains(table),
                "Table must be sent as a table outline");
        helper.assertTrue(!snapshot.chairs().contains(queue) && !snapshot.tables().contains(queue),
                "Queue marker must not appear as a chair or table");
        helper.assertTrue(!snapshot.chairs().contains(far), "Distant markers must not be sent");
        helper.assertTrue(snapshot.dimension().equals(helper.getLevel().dimension().location()),
                "Snapshot must identify its dimension");
        SeatingMarkSavedData.get(helper.getLevel()).unmark(far);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void outlinePacketRoundTrip(GameTestHelper helper) {
        var chair = new BlockPos(-123, 64, 456);
        var table = chair.east();
        var original = new SeatingOutlinesPacket(new ResourceLocation("minecraft", "overworld"),
                List.of(chair), List.of(table), List.of(new SeatingOutlinesPacket.Link(chair, table)));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            SeatingOutlinesPacket.encode(original, buffer);
            helper.assertTrue(original.equals(SeatingOutlinesPacket.decode(buffer)),
                    "Client must receive the same chair/table markers and connections");
            helper.assertTrue(buffer.readableBytes() == 0, "Packet must consume its entire payload");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void markerRestaurantOwnershipRoundTrip(GameTestHelper helper) {
        BlockPos seat = helper.absolutePos(new BlockPos(4, 1, 4));
        UUID restaurantId = UUID.randomUUID();
        SeatingMarkSavedData data = new SeatingMarkSavedData();
        data.mark(new MarkedPoint(
                seat,
                helper.getLevel().dimension(),
                MarkType.SEAT,
                net.minecraft.world.phys.Vec3.atCenterOf(seat),
                restaurantId
        ));

        var restored = SeatingMarkSavedData.load(
                data.save(new net.minecraft.nbt.CompoundTag()),
                helper.getLevel().dimension()
        );
        helper.assertTrue(restored.getRestaurantId(seat).filter(restaurantId::equals).isPresent(),
                "A seating marker must retain its restaurant UUID after save/load");
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void manualRestaurantOwnsSharedTableLinks(GameTestHelper helper) {
        BlockPos firstSign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos secondSign = helper.absolutePos(new BlockPos(9, 1, 9));
        BlockPos chairOne = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockPos chairTwo = chairOne.south();
        BlockPos table = chairOne.east();
        UUID ownerId = UUID.randomUUID();
        Restaurant first = Restaurant.createManual(firstSign, ownerId, "First");
        Restaurant second = Restaurant.createManual(secondSign, ownerId, "Second");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(first);
        manager.addRestaurant(second);

        helper.assertTrue(manager.linkSeatToTable(first.getId(), chairOne, table).isPresent(),
                "A selected manual restaurant must accept a chair/table link");
        helper.assertTrue(manager.linkSeatToTable(first.getId(), chairTwo, table).isPresent(),
                "Several chairs in one restaurant must be able to share a table");
        RestaurantSeatingApi.markSeat(chairOne, first.getId(), helper.getLevel());
        RestaurantSeatingApi.markSeat(chairTwo, first.getId(), helper.getLevel());
        RestaurantSeatingApi.markTable(table, first.getId(), helper.getLevel());
        RestaurantSeatingApi.linkSeatToTable(chairOne, table, helper.getLevel());
        RestaurantSeatingApi.linkSeatToTable(chairTwo, table, helper.getLevel());

        SeatingMarkSavedData data = SeatingMarkSavedData.get(helper.getLevel());
        helper.assertTrue(data.getRestaurantId(chairOne).filter(first.getId()::equals).isPresent()
                        && data.getRestaurantId(table).filter(first.getId()::equals).isPresent(),
                "Both endpoints must be owned by the selected restaurant");
        helper.assertTrue(manager.linkSeatToTable(second.getId(), table, table.east()).isEmpty(),
                "A neighboring restaurant must not reuse an owned seating endpoint");

        RestaurantSeatingApi.clearSeatTableGroupAt(table, helper.getLevel());
        manager.removeRestaurantAt(firstSign);
        manager.removeRestaurantAt(secondSign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void removedLinkUpdatesOutlines(GameTestHelper helper) {
        BlockPos chair = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockPos table = chair.east();
        BlockPos sign = helper.absolutePos(BlockPos.ZERO);
        Restaurant restaurant = new Restaurant(sign, new AABB(sign, sign.offset(11, 5, 11)));
        restaurant.addSeatTableLink(chair, table);
        var manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        RestaurantSeatingApi.markSeat(chair, helper.getLevel());
        RestaurantSeatingApi.markTable(table, helper.getLevel());
        var before = SeatingDebugEvents.snapshot(helper.getLevel(), chair);
        helper.assertTrue(before.links().contains(new SeatingOutlinesPacket.Link(chair, table)),
                "Linked pair must be included for connector rendering");
        manager.removeSeatTableLinkAt(chair);
        RestaurantSeatingApi.clearSeatOrTable(chair, helper.getLevel());
        var after = SeatingDebugEvents.snapshot(helper.getLevel(), chair);
        helper.assertTrue(!after.chairs().contains(chair) && after.links().stream().noneMatch(link -> link.chair().equals(chair)),
                "Removed chair must lose its outline and connector");
        helper.assertTrue(!before.equals(after), "Server must detect the overlay change");
        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void destroyedChairClearsSharedTableGroup(GameTestHelper helper) {
        BlockPos chairOne = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockPos chairTwo = chairOne.south();
        BlockPos table = chairOne.east();
        BlockPos sign = helper.absolutePos(BlockPos.ZERO);
        Restaurant restaurant = new Restaurant(sign, new AABB(sign, sign.offset(11, 5, 11)));
        restaurant.addSeatTableLink(chairOne, table);
        restaurant.addSeatTableLink(chairTwo, table);
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        markLinkedGroup(helper, chairOne, chairTwo, table);

        helper.assertTrue(RestaurantSeatingApi.clearSeatTableGroupAt(chairOne, helper.getLevel()),
                "Destroying a linked chair must find its table group");
        assertGroupRemoved(helper, restaurant, chairOne, chairTwo, table);

        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void destroyedTableClearsSharedChairGroup(GameTestHelper helper) {
        BlockPos chairOne = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockPos chairTwo = chairOne.south();
        BlockPos table = chairOne.east();
        BlockPos sign = helper.absolutePos(BlockPos.ZERO);
        Restaurant restaurant = new Restaurant(sign, new AABB(sign, sign.offset(11, 5, 11)));
        restaurant.addSeatTableLink(chairOne, table);
        restaurant.addSeatTableLink(chairTwo, table);
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        markLinkedGroup(helper, chairOne, chairTwo, table);

        helper.assertTrue(RestaurantSeatingApi.clearSeatTableGroupAt(table, helper.getLevel()),
                "Destroying a linked table must find its chair group");
        assertGroupRemoved(helper, restaurant, chairOne, chairTwo, table);

        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    private static void markLinkedGroup(GameTestHelper helper, BlockPos chairOne, BlockPos chairTwo, BlockPos table) {
        RestaurantSeatingApi.markSeat(chairOne, helper.getLevel());
        RestaurantSeatingApi.markSeat(chairTwo, helper.getLevel());
        RestaurantSeatingApi.markTable(table, helper.getLevel());
        RestaurantSeatingApi.linkSeatToTable(chairOne, table, helper.getLevel());
        RestaurantSeatingApi.linkSeatToTable(chairTwo, table, helper.getLevel());
    }

    private static void assertGroupRemoved(GameTestHelper helper, Restaurant restaurant, BlockPos chairOne,
                                           BlockPos chairTwo, BlockPos table) {
        var data = SeatingMarkSavedData.get(helper.getLevel());
        helper.assertTrue(restaurant.getSeatTableLinks().isEmpty(),
                "The restaurant must not retain any links from the destroyed group");
        helper.assertTrue(!data.isSeat(chairOne) && !data.isSeat(chairTwo) && !data.isTable(table),
                "The destroyed group must not retain chair or table markers");
        helper.assertTrue(data.getLinkedTable(chairOne).isEmpty() && data.getLinkedTable(chairTwo).isEmpty(),
                "The destroyed group must not retain seat-to-table coordinates");
    }
}
