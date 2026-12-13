package com.restaurantmanager.restaurant;

import com.restaurantmanager.item.RestaurantAreaToolItem;
import com.restaurantmanager.network.ModNetwork;
import com.restaurantmanager.network.packet.OpenRestaurantManagementPacket;
import com.restaurantmanager.network.packet.RestrictedAreasPacket;
import com.restaurantmanager.setup.RestaurantConfig;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

/** Direct Phase 7 restricted-area model, limits, persistence, tool NBT, and packet checks. */
public final class ManualRegistrationPhaseSevenTest {
    private ManualRegistrationPhaseSevenTest() {
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        restrictedAreaPersistenceAndLimits();
        areaToolSelectionNbt();
        restrictedAreaPacketsAndSetupStatusRoundTrip();
        networkProtocolVersionBumped();
        System.out.println("4 manual restaurant Phase 7 integration checks passed.");
    }

    private static void restrictedAreaPersistenceAndLimits() {
        BlockPos sign = new BlockPos(0, 64, 0);
        RestaurantManager manager = new RestaurantManager();
        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        manager.addRestaurant(restaurant);

        RestrictedArea first = new RestrictedArea(
                UUID.randomUUID(),
                new BlockPos(8, 66, 9),
                new BlockPos(5, 64, 6)
        );
        check(first.minCorner().equals(new BlockPos(5, 64, 6)), "min corner normalized");
        check(first.maxCorner().equals(new BlockPos(8, 66, 9)), "max corner normalized");
        check(first.volume() == 4L * 3L * 4L, "cuboid volume computed accurately");
        check(first.contains(new BlockPos(6, 65, 7)), "cuboid contains interior point");
        check(!first.contains(new BlockPos(4, 65, 7)), "cuboid excludes exterior point");
        check(first.allCornersWithinRange(sign, 64.0 * 64.0), "nearby cuboid within binding range");
        check(!new RestrictedArea(UUID.randomUUID(), new BlockPos(60, 64, 0), new BlockPos(70, 64, 0))
                        .allCornersWithinRange(sign, 64.0 * 64.0),
                "corner beyond 64 blocks fails range check");

        check(restaurant.addRestrictedArea(first), "first restricted area added");
        for (int i = 1; i < Restaurant.MAX_RESTRICTED_AREAS; i++) {
            check(restaurant.addRestrictedArea(new RestrictedArea(
                    UUID.randomUUID(), new BlockPos(i, 64, 2), new BlockPos(i, 64, 2))),
                    "area " + i + " added within limit");
        }
        check(!restaurant.addRestrictedArea(new RestrictedArea(
                UUID.randomUUID(), new BlockPos(40, 64, 2), new BlockPos(40, 64, 2))),
                "adding 33rd restricted area is rejected");

        CompoundTag saved = manager.save(new CompoundTag());
        RestaurantManager reloaded = RestaurantManager.load(saved);
        Restaurant loaded = reloaded.findById(restaurant.getId()).orElseThrow();
        check(loaded.getRestrictedAreas().size() == Restaurant.MAX_RESTRICTED_AREAS,
                "all restricted areas survive save/load");
        check(loaded.getRestrictedAreas().get(0).equals(first),
                "first restricted area UUID and bounds preserved");
        check(RestaurantConfig.getMaxRestrictedAreaVolume() == RestaurantConfig.DEFAULT_MAX_RESTRICTED_AREA_VOLUME,
                "config fallback volume works without loaded Forge config");
    }

    private static void areaToolSelectionNbt() {
        Restaurant restaurant = Restaurant.createManual(new BlockPos(12, 64, -8), UUID.randomUUID(), "Owner");
        restaurant.setName("Garden Cafe");
        ItemStack stack = new ItemStack(Items.STICK);

        RestaurantAreaToolItem.selectRestaurant(stack, restaurant, Level.OVERWORLD);
        check(RestaurantAreaToolItem.hasRestaurantSelection(stack), "area tool stores selection");
        check(RestaurantAreaToolItem.getSelectedRestaurantId(stack).filter(restaurant.getId()::equals).isPresent(),
                "area tool stores restaurant UUID");
        check(RestaurantAreaToolItem.getSelectedDimension(stack)
                        .filter(Level.OVERWORLD.location()::equals).isPresent(),
                "area tool stores dimension");

        RestaurantAreaToolItem.clearRestaurantSelection(stack);
        check(!RestaurantAreaToolItem.hasRestaurantSelection(stack), "area tool clears selection");
    }

    private static void restrictedAreaPacketsAndSetupStatusRoundTrip() {
        RestrictedAreasPacket areasPacket = new RestrictedAreasPacket(
                new ResourceLocation("minecraft", "overworld"),
                List.of(new RestrictedAreasPacket.AreaEntry(
                        UUID.randomUUID(), new BlockPos(2, 64, 2), new BlockPos(5, 66, 5)))
        );
        FriendlyByteBuf areaBuf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            RestrictedAreasPacket.encode(areasPacket, areaBuf);
            RestrictedAreasPacket decoded = RestrictedAreasPacket.decode(areaBuf);
            check(areaBuf.readableBytes() == 0, "restricted areas packet consumed all bytes");
            check(decoded.equals(areasPacket), "restricted areas packet round-trip equality");
        } finally {
            areaBuf.release();
        }

        RestaurantSetupStatus status = new RestaurantSetupStatus(
                RestaurantLayoutMode.MANUAL,
                false,
                "",
                null,
                1,
                1,
                0,
                false,
                false,
                1,
                1,
                "Warning: setup unreachable due to restricted areas (1 target(s)).",
                List.of(
                        new RestaurantSetupStatus.SetupBindingEntry(
                                RestaurantSetupStatus.BindingKind.CASH_REGISTER,
                                new BlockPos(5, 64, 5),
                                BlockPos.ZERO,
                                true,
                                RestaurantSetupStatus.BindingIssue.UNREACHABLE
                        ),
                        new RestaurantSetupStatus.SetupBindingEntry(
                                RestaurantSetupStatus.BindingKind.RESTRICTED_AREA,
                                new BlockPos(2, 64, 2),
                                new BlockPos(4, 66, 4),
                                false,
                                RestaurantSetupStatus.BindingIssue.VALID
                        )
                )
        );
        OpenRestaurantManagementPacket mgmtPacket = new OpenRestaurantManagementPacket(
                new BlockPos(0, 64, 0), false, "Test", "Owner", 0, 1, 0, 0, 0, 0, 0,
                "1 menu(s)", 0, new String[MenuCategory.values().length], new int[MenuCategory.values().length],
                true, true, "", true, status
        );
        FriendlyByteBuf mgmtBuf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            OpenRestaurantManagementPacket.encode(mgmtPacket, mgmtBuf);
            OpenRestaurantManagementPacket decoded = OpenRestaurantManagementPacket.decode(mgmtBuf);
            check(mgmtBuf.readableBytes() == 0, "management packet consumed all bytes");
            check(decoded.getSetupStatus().equals(status), "management packet preserves restricted area status");
        } finally {
            mgmtBuf.release();
        }
    }

    private static void networkProtocolVersionBumped() throws Exception {
        Field field = ModNetwork.class.getDeclaredField("PROTOCOL_VERSION");
        field.setAccessible(true);
        String version = (String) field.get(null);
        check(Integer.parseInt(version) >= 4, "network protocol version bumped to at least 4");
    }

    private static void check(boolean condition, String scenario) {
        if (!condition) {
            throw new AssertionError("Phase 7 integration check failed: " + scenario);
        }
    }
}
