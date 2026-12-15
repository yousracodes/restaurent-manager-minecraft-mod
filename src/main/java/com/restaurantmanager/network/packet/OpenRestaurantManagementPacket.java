package com.restaurantmanager.network.packet;

import com.restaurantmanager.client.ClientRestaurantScreens;
import com.restaurantmanager.restaurant.MenuCategory;
import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantLayoutMode;
import com.restaurantmanager.restaurant.RestaurantMenu;
import com.restaurantmanager.restaurant.RestaurantServiceConditions;
import com.restaurantmanager.restaurant.RestaurantSetupStatus;
import com.restaurantmanager.restaurant.ServicePeriod;
import com.restaurantmanager.restaurant.WeatherCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public class OpenRestaurantManagementPacket {
    public static final int MAX_BINDINGS = 512;

    private final BlockPos signPos;
    private final boolean open;
    private final String name;
    private final String ownerName;
    private final int reputation;
    private final int starRating;
    private final int customersServed;
    private final int ordersCompleted;
    private final int ordersFailed;
    private final int customersLost;
    private final int moneyEarned;
    private final String menuTitle;
    private final int menuItemCount;
    private final String[] menuTitles;
    private final int[] menuItemCounts;
    private final boolean canEdit;
    private final boolean openSetupTab;
    private final String feedbackMessage;
    private final boolean feedbackSuccess;
    private final RestaurantSetupStatus setupStatus;
    private final RestaurantServiceConditions serviceConditions;

    public OpenRestaurantManagementPacket(BlockPos signPos, Restaurant restaurant) {
        this(signPos, restaurant, null, null, false, "", true);
    }

    public OpenRestaurantManagementPacket(BlockPos signPos, Restaurant restaurant,
                                          ServerLevel level, UUID viewerUuid,
                                          boolean openSetupTab, String feedbackMessage, boolean feedbackSuccess) {
        this(
                signPos,
                restaurant.isOpen(),
                restaurant.getName(),
                restaurant.getOwnerName(),
                restaurant.getReputation(),
                restaurant.getStarRating(),
                restaurant.getCustomersServed(),
                restaurant.getOrdersCompleted(),
                restaurant.getOrdersFailed(),
                restaurant.getCustomersLost(),
                restaurant.getMoneyEarned(),
                restaurant.getMenus().size() + " menu(s)",
                restaurant.getMenuItemCount(),
                readMenuTitles(restaurant),
                readMenuItemCounts(restaurant),
                viewerUuid == null || restaurant.isOwner(viewerUuid),
                openSetupTab,
                feedbackMessage,
                feedbackSuccess,
                level == null ? RestaurantSetupStatus.empty() : RestaurantSetupStatus.inspect(restaurant, level),
                level == null ? RestaurantServiceConditions.normal() : RestaurantServiceConditions.inspect(restaurant, level)
        );
    }

    public OpenRestaurantManagementPacket(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                          int customersServed, int ordersCompleted, int ordersFailed,
                                          int customersLost, int moneyEarned, String menuTitle, int menuItemCount) {
        this(signPos, open, name, ownerName, reputation, starRating, customersServed, ordersCompleted, ordersFailed,
                customersLost, moneyEarned, menuTitle, menuItemCount, new String[MenuCategory.values().length],
                new int[MenuCategory.values().length], true, false, "", true, RestaurantSetupStatus.empty());
    }

    public OpenRestaurantManagementPacket(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                          int customersServed, int ordersCompleted, int ordersFailed,
                                          int customersLost, int moneyEarned, String menuTitle, int menuItemCount,
                                          String[] menuTitles, int[] menuItemCounts) {
        this(signPos, open, name, ownerName, reputation, starRating, customersServed, ordersCompleted, ordersFailed,
                customersLost, moneyEarned, menuTitle, menuItemCount, menuTitles, menuItemCounts,
                true, false, "", true, RestaurantSetupStatus.empty());
    }

    public OpenRestaurantManagementPacket(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                          int customersServed, int ordersCompleted, int ordersFailed,
                                          int customersLost, int moneyEarned, String menuTitle, int menuItemCount,
                                          String[] menuTitles, int[] menuItemCounts, boolean canEdit,
                                          boolean openSetupTab, String feedbackMessage, boolean feedbackSuccess,
                                          RestaurantSetupStatus setupStatus) {
        this(signPos, open, name, ownerName, reputation, starRating, customersServed, ordersCompleted, ordersFailed,
                customersLost, moneyEarned, menuTitle, menuItemCount, menuTitles, menuItemCounts, canEdit,
                openSetupTab, feedbackMessage, feedbackSuccess, setupStatus, RestaurantServiceConditions.normal());
    }

    public OpenRestaurantManagementPacket(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                          int customersServed, int ordersCompleted, int ordersFailed,
                                          int customersLost, int moneyEarned, String menuTitle, int menuItemCount,
                                          String[] menuTitles, int[] menuItemCounts, boolean canEdit,
                                          boolean openSetupTab, String feedbackMessage, boolean feedbackSuccess,
                                          RestaurantSetupStatus setupStatus,
                                          RestaurantServiceConditions serviceConditions) {
        this.signPos = signPos;
        this.open = open;
        this.name = name;
        this.ownerName = ownerName;
        this.reputation = reputation;
        this.starRating = starRating;
        this.customersServed = customersServed;
        this.ordersCompleted = ordersCompleted;
        this.ordersFailed = ordersFailed;
        this.customersLost = customersLost;
        this.moneyEarned = moneyEarned;
        this.menuTitle = menuTitle;
        this.menuItemCount = menuItemCount;
        this.menuTitles = normalizeTitles(menuTitles);
        this.menuItemCounts = normalizeCounts(menuItemCounts);
        this.canEdit = canEdit;
        this.openSetupTab = openSetupTab;
        this.feedbackMessage = feedbackMessage == null ? "" : feedbackMessage;
        this.feedbackSuccess = feedbackSuccess;
        this.setupStatus = setupStatus == null ? RestaurantSetupStatus.empty() : setupStatus;
        this.serviceConditions = serviceConditions == null ? RestaurantServiceConditions.normal() : serviceConditions;
    }

    public static void encode(OpenRestaurantManagementPacket packet, FriendlyByteBuf buffer) {
        buffer.writeBlockPos(packet.signPos);
        buffer.writeBoolean(packet.open);
        buffer.writeUtf(packet.name, 64);
        buffer.writeUtf(packet.ownerName, 64);
        buffer.writeInt(packet.reputation);
        buffer.writeInt(packet.starRating);
        buffer.writeInt(packet.customersServed);
        buffer.writeInt(packet.ordersCompleted);
        buffer.writeInt(packet.ordersFailed);
        buffer.writeInt(packet.customersLost);
        buffer.writeInt(packet.moneyEarned);
        buffer.writeUtf(packet.menuTitle, 64);
        buffer.writeInt(packet.menuItemCount);
        for (int i = 0; i < MenuCategory.values().length; i++) {
            buffer.writeUtf(packet.menuTitles[i], 64);
            buffer.writeInt(packet.menuItemCounts[i]);
        }
        buffer.writeBoolean(packet.canEdit);
        buffer.writeBoolean(packet.openSetupTab);
        buffer.writeUtf(packet.feedbackMessage, 160);
        buffer.writeBoolean(packet.feedbackSuccess);
        encodeSetupStatus(packet.setupStatus, buffer);
        encodeServiceConditions(packet.serviceConditions, buffer);
    }

    public static OpenRestaurantManagementPacket decode(FriendlyByteBuf buffer) {
        BlockPos signPos = buffer.readBlockPos();
        boolean open = buffer.readBoolean();
        String name = buffer.readUtf(64);
        String ownerName = buffer.readUtf(64);
        int reputation = buffer.readInt();
        int starRating = buffer.readInt();
        int customersServed = buffer.readInt();
        int ordersCompleted = buffer.readInt();
        int ordersFailed = buffer.readInt();
        int customersLost = buffer.readInt();
        int moneyEarned = buffer.readInt();
        String menuTitle = buffer.readUtf(64);
        int menuItemCount = buffer.readInt();
        String[] menuTitles = new String[MenuCategory.values().length];
        int[] menuItemCounts = new int[MenuCategory.values().length];
        for (int i = 0; i < MenuCategory.values().length; i++) {
            menuTitles[i] = buffer.readUtf(64);
            menuItemCounts[i] = buffer.readInt();
        }
        boolean canEdit = buffer.readBoolean();
        boolean openSetupTab = buffer.readBoolean();
        String feedbackMessage = buffer.readUtf(160);
        boolean feedbackSuccess = buffer.readBoolean();
        RestaurantSetupStatus setupStatus = decodeSetupStatus(buffer);
        RestaurantServiceConditions serviceConditions = decodeServiceConditions(buffer);
        return new OpenRestaurantManagementPacket(
                signPos,
                open,
                name,
                ownerName,
                reputation,
                starRating,
                customersServed,
                ordersCompleted,
                ordersFailed,
                customersLost,
                moneyEarned,
                menuTitle,
                menuItemCount,
                menuTitles,
                menuItemCounts,
                canEdit,
                openSetupTab,
                feedbackMessage,
                feedbackSuccess,
                setupStatus,
                serviceConditions
        );
    }

    public static void handle(OpenRestaurantManagementPacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientRestaurantScreens.openManagement(
                        packet.signPos, packet.open, packet.name, packet.ownerName,
                        packet.reputation, packet.starRating, packet.customersServed, packet.ordersCompleted, packet.ordersFailed,
                        packet.customersLost, packet.moneyEarned, packet.menuTitle, packet.menuItemCount,
                        packet.menuTitles, packet.menuItemCounts, packet.canEdit, packet.openSetupTab,
                        packet.feedbackMessage, packet.feedbackSuccess, packet.setupStatus, packet.serviceConditions)));
        context.setPacketHandled(true);
    }

    private static void encodeSetupStatus(RestaurantSetupStatus status, FriendlyByteBuf buffer) {
        buffer.writeUtf(status.layoutMode().name(), 32);
        buffer.writeBoolean(status.roomDetected());
        buffer.writeUtf(status.roomSummary(), 32);
        buffer.writeBoolean(status.primaryDoorBell() != null);
        if (status.primaryDoorBell() != null) {
            buffer.writeBlockPos(status.primaryDoorBell());
        }
        buffer.writeVarInt(status.doorBellCount());
        buffer.writeVarInt(status.cashRegisterCount());
        buffer.writeVarInt(status.seatLinkCount());
        buffer.writeBoolean(status.dineInReady());
        buffer.writeBoolean(status.takeoutReady());
        buffer.writeVarInt(status.invalidBlockCount());
        buffer.writeVarInt(status.restrictedAreaCount());
        buffer.writeUtf(status.readinessSummary(), 160);
        int count = Math.min(status.bindings().size(), MAX_BINDINGS);
        buffer.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            RestaurantSetupStatus.SetupBindingEntry entry = status.bindings().get(i);
            buffer.writeUtf(entry.kind().name(), 32);
            buffer.writeBlockPos(entry.pos());
            buffer.writeBlockPos(entry.secondaryPos());
            buffer.writeBoolean(entry.primary());
            buffer.writeUtf(entry.issue().name(), 32);
        }
    }

    private static RestaurantSetupStatus decodeSetupStatus(FriendlyByteBuf buffer) {
        RestaurantLayoutMode layoutMode = RestaurantLayoutMode.byName(buffer.readUtf(32));
        boolean roomDetected = buffer.readBoolean();
        String roomSummary = buffer.readUtf(32);
        BlockPos primaryDoorBell = buffer.readBoolean() ? buffer.readBlockPos() : null;
        int doorBellCount = buffer.readVarInt();
        int cashRegisterCount = buffer.readVarInt();
        int seatLinkCount = buffer.readVarInt();
        boolean dineInReady = buffer.readBoolean();
        boolean takeoutReady = buffer.readBoolean();
        int invalidBlockCount = buffer.readVarInt();
        int restrictedAreaCount = buffer.readVarInt();
        String readinessSummary = buffer.readUtf(160);
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_BINDINGS) {
            throw new IllegalArgumentException("Invalid setup binding count: " + count);
        }
        List<RestaurantSetupStatus.SetupBindingEntry> bindings = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            bindings.add(new RestaurantSetupStatus.SetupBindingEntry(
                    RestaurantSetupStatus.BindingKind.byName(buffer.readUtf(32)),
                    buffer.readBlockPos(),
                    buffer.readBlockPos(),
                    buffer.readBoolean(),
                    RestaurantSetupStatus.BindingIssue.byName(buffer.readUtf(32))
            ));
        }
        return new RestaurantSetupStatus(
                layoutMode,
                roomDetected,
                roomSummary,
                primaryDoorBell,
                doorBellCount,
                cashRegisterCount,
                seatLinkCount,
                dineInReady,
                takeoutReady,
                invalidBlockCount,
                restrictedAreaCount,
                readinessSummary,
                bindings
        );
    }

    private static void encodeServiceConditions(RestaurantServiceConditions conditions, FriendlyByteBuf buffer) {
        buffer.writeUtf(conditions.period().name(), 32);
        buffer.writeUtf(conditions.weather().name(), 32);
        buffer.writeVarInt(conditions.shelteredSeats());
        buffer.writeVarInt(conditions.totalSeats());
        buffer.writeVarInt(conditions.tipBonusPercent());
        buffer.writeVarInt(conditions.capBonus());
        buffer.writeFloat(conditions.spawnChanceMultiplier());
        buffer.writeVarInt(conditions.takeoutChancePercent());
    }

    private static RestaurantServiceConditions decodeServiceConditions(FriendlyByteBuf buffer) {
        ServicePeriod period = ServicePeriod.byName(buffer.readUtf(32));
        WeatherCondition weather = WeatherCondition.byName(buffer.readUtf(32));
        int shelteredSeats = buffer.readVarInt();
        int totalSeats = buffer.readVarInt();
        int tipBonusPercent = buffer.readVarInt();
        int capBonus = buffer.readVarInt();
        float spawnChanceMultiplier = buffer.readFloat();
        int takeoutChancePercent = buffer.readVarInt();
        return new RestaurantServiceConditions(
                period,
                weather,
                shelteredSeats,
                totalSeats,
                tipBonusPercent,
                capBonus,
                spawnChanceMultiplier,
                takeoutChancePercent
        );
    }

    public RestaurantSetupStatus getSetupStatus() {
        return setupStatus;
    }

    public RestaurantServiceConditions getServiceConditions() {
        return serviceConditions;
    }

    private static String[] readMenuTitles(Restaurant restaurant) {
        String[] titles = new String[MenuCategory.values().length];
        for (MenuCategory category : MenuCategory.values()) {
            RestaurantMenu menu = restaurant.getMenuByCategory(category).orElse(null);
            titles[category.ordinal()] = menu == null ? "" : menu.getTitle();
        }
        return titles;
    }

    private static int[] readMenuItemCounts(Restaurant restaurant) {
        int[] counts = new int[MenuCategory.values().length];
        for (MenuCategory category : MenuCategory.values()) {
            RestaurantMenu menu = restaurant.getMenuByCategory(category).orElse(null);
            counts[category.ordinal()] = menu == null ? 0 : menu.getItems().size();
        }
        return counts;
    }

    private static String[] normalizeTitles(String[] titles) {
        String[] normalized = new String[MenuCategory.values().length];
        for (int i = 0; i < normalized.length; i++) {
            normalized[i] = titles != null && i < titles.length && titles[i] != null ? titles[i] : "";
        }
        return normalized;
    }

    private static int[] normalizeCounts(int[] counts) {
        int[] normalized = new int[MenuCategory.values().length];
        for (int i = 0; i < normalized.length; i++) {
            normalized[i] = counts != null && i < counts.length ? counts[i] : 0;
        }
        return normalized;
    }
}
