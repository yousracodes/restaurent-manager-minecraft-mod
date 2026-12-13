package com.restaurantmanager.seating;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Package-local saved-data integration exercised by the Phase 1 test harness. */
public final class SeatingMarkerPersistenceTest {
    private SeatingMarkerPersistenceTest() {
    }

    public static void run() {
        BlockPos seat = new BlockPos(5, 64, 5);
        UUID restaurantId = UUID.randomUUID();
        SeatingMarkSavedData data = new SeatingMarkSavedData();
        data.mark(new MarkedPoint(seat, Level.OVERWORLD, MarkType.SEAT, Vec3.atCenterOf(seat), restaurantId));

        SeatingMarkSavedData restored = SeatingMarkSavedData.load(
                data.save(new CompoundTag()), Level.OVERWORLD);
        if (restored.getRestaurantId(seat).filter(restaurantId::equals).isEmpty()) {
            throw new AssertionError("Phase 1 integration check failed: marker restaurant ownership round trip");
        }
    }

    public static void runPhaseThree() {
        BlockPos seat = new BlockPos(15, 64, 15);
        BlockPos table = seat.east();
        UUID restaurantId = UUID.randomUUID();
        UUID otherRestaurantId = UUID.randomUUID();
        SeatingMarkSavedData data = new SeatingMarkSavedData();

        data.mark(new MarkedPoint(
                seat, Level.OVERWORLD, MarkType.SEAT, Vec3.atCenterOf(seat), restaurantId));
        data.mark(new MarkedPoint(
                seat, Level.OVERWORLD, MarkType.SEAT, Vec3.atCenterOf(seat), otherRestaurantId));
        if (data.getRestaurantId(seat).filter(restaurantId::equals).isEmpty()) {
            throw new AssertionError("Phase 3 integration check failed: owned marker was reassigned");
        }

        data.mark(new MarkedPoint(table, Level.OVERWORLD, MarkType.TABLE, Vec3.atCenterOf(table)));
        if (!data.claimRestaurant(table, restaurantId) || data.claimRestaurant(table, otherRestaurantId)) {
            throw new AssertionError("Phase 3 integration check failed: marker ownership claim exclusivity");
        }
        data.linkSeatToTable(seat, table);

        SeatingMarkSavedData restored = SeatingMarkSavedData.load(
                data.save(new CompoundTag()), Level.OVERWORLD);
        if (restored.getRestaurantId(seat).filter(restaurantId::equals).isEmpty()
                || restored.getRestaurantId(table).filter(restaurantId::equals).isEmpty()
                || restored.getLinkedTable(seat).filter(table::equals).isEmpty()) {
            throw new AssertionError("Phase 3 integration check failed: owned seating link round trip");
        }
    }
}
