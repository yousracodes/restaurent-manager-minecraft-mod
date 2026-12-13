package com.restaurantmanager.restaurant;

import com.restaurantmanager.network.packet.OpenRestaurantManagementPacket;
import com.restaurantmanager.network.packet.RestaurantSetupActionPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.UUID;

/** Direct Phase 5 setup-mode, diagnostics, and packet serialization integration checks. */
public final class ManualRegistrationPhaseFiveTest {
    private ManualRegistrationPhaseFiveTest() {
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        switchToManualPreservesBindingsAndStats();
        managementPacketSetupStatusRoundTrip();
        setupActionPacketRoundTrip();
        unloadedSetupDiagnosticsAreSafe();
        System.out.println("4 manual restaurant Phase 5 integration checks passed.");
    }

    private static void switchToManualPreservesBindingsAndStats() {
        BlockPos sign = new BlockPos(5, 64, 5);
        BlockPos bell = new BlockPos(6, 64, 5);
        BlockPos register = new BlockPos(7, 64, 5);
        BlockPos chair = new BlockPos(8, 64, 6);
        BlockPos table = new BlockPos(9, 64, 6);

        Restaurant restaurant = new Restaurant(
                UUID.randomUUID(),
                sign,
                new AABB(sign, sign.offset(6, 4, 6)),
                120,
                14,
                true,
                new RestaurantMenu()
        );
        restaurant.addServiceBinding(RestaurantServiceRole.DOOR_BELL, bell, true);
        restaurant.addServiceBinding(RestaurantServiceRole.CASH_REGISTER, register, true);
        restaurant.addSeatTableLink(chair, table);

        restaurant.switchToManualLayout();

        check(restaurant.getLayoutMode() == RestaurantLayoutMode.MANUAL, "switched layout mode");
        check(restaurant.isOpen(), "open state preserved on mode switch");
        check(restaurant.getReputation() == 120 && restaurant.getCustomersServed() == 14, "stats preserved");
        check(restaurant.getServiceBindings().size() == 2, "service bindings preserved");
        check(restaurant.getSeatTableLinks().size() == 1, "seat-table links preserved");
    }

    private static void managementPacketSetupStatusRoundTrip() {
        BlockPos sign = new BlockPos(10, 65, -4);
        BlockPos bell = new BlockPos(12, 65, -4);
        BlockPos register = new BlockPos(14, 65, -3);
        BlockPos chair = new BlockPos(15, 65, -2);
        BlockPos table = new BlockPos(16, 65, -2);

        RestaurantSetupStatus status = new RestaurantSetupStatus(
                RestaurantLayoutMode.MANUAL,
                false,
                "",
                bell,
                1,
                1,
                1,
                false,
                true,
                1,
                0,
                "Takeout ready; dine-in has invalid or blocked blocks.",
                List.of(
                        new RestaurantSetupStatus.SetupBindingEntry(
                                RestaurantSetupStatus.BindingKind.DOOR_BELL,
                                bell,
                                BlockPos.ZERO,
                                true,
                                RestaurantSetupStatus.BindingIssue.BLOCKED
                        ),
                        new RestaurantSetupStatus.SetupBindingEntry(
                                RestaurantSetupStatus.BindingKind.CASH_REGISTER,
                                register,
                                BlockPos.ZERO,
                                true,
                                RestaurantSetupStatus.BindingIssue.VALID
                        ),
                        new RestaurantSetupStatus.SetupBindingEntry(
                                RestaurantSetupStatus.BindingKind.SEAT_LINK,
                                chair,
                                table,
                                false,
                                RestaurantSetupStatus.BindingIssue.VALID
                        )
                )
        );

        OpenRestaurantManagementPacket original = new OpenRestaurantManagementPacket(
                sign,
                true,
                "Riverside Cafe",
                "Owner",
                250,
                3,
                20,
                45,
                2,
                1,
                90,
                "1 menu(s)",
                4,
                new String[MenuCategory.values().length],
                new int[MenuCategory.values().length],
                true,
                true,
                "Cash Register registered to Riverside Cafe.",
                true,
                status
        );

        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            OpenRestaurantManagementPacket.encode(original, buffer);
            OpenRestaurantManagementPacket decoded = OpenRestaurantManagementPacket.decode(buffer);
            check(buffer.readableBytes() == 0, "management packet consumed all bytes");
            check(decoded.getSetupStatus().equals(status), "setup status round-trip equality");
        } finally {
            buffer.release();
        }
    }

    private static void setupActionPacketRoundTrip() {
        BlockPos sign = new BlockPos(4, 70, 9);
        BlockPos target = new BlockPos(8, 70, 11);
        RestaurantSetupActionPacket original = new RestaurantSetupActionPacket(
                sign,
                RestaurantSetupActions.SetupAction.SET_PRIMARY_DOOR_BELL,
                RestaurantServiceRole.DOOR_BELL,
                target
        );

        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            RestaurantSetupActionPacket.encode(original, buffer);
            RestaurantSetupActionPacket decoded = RestaurantSetupActionPacket.decode(buffer);
            check(buffer.readableBytes() == 0, "setup action packet consumed all bytes");
            check(original.equals(decoded), "setup action packet round-trip equality");
        } finally {
            buffer.release();
        }
    }

    private static void unloadedSetupDiagnosticsAreSafe() {
        Restaurant restaurant = Restaurant.createManual(new BlockPos(0, 64, 0), UUID.randomUUID(), "Owner");
        restaurant.addServiceBinding(RestaurantServiceRole.DOOR_BELL, new BlockPos(5, 64, 0), true);
        restaurant.addSeatTableLink(new BlockPos(6, 64, 0), new BlockPos(7, 64, 0));

        RestaurantSetupStatus status = RestaurantSetupStatus.inspect(restaurant, null);
        check(status.doorBellCount() == 1 && status.seatLinkCount() == 1, "unloaded counts retained");
        check(!status.dineInReady() && !status.takeoutReady(), "unloaded setup not marked ready");
        check(status.bindings().stream()
                        .allMatch(entry -> entry.issue() == RestaurantSetupStatus.BindingIssue.UNLOADED),
                "unloaded entries marked UNLOADED");
    }

    private static void check(boolean condition, String scenario) {
        if (!condition) {
            throw new AssertionError("Phase 5 integration check failed: " + scenario);
        }
    }
}
