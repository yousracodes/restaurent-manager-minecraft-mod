package com.restaurantmanager.client;

import com.restaurantmanager.restaurant.CashRegisterData;
import com.restaurantmanager.restaurant.MenuCategory;
import com.restaurantmanager.restaurant.RestaurantServiceConditions;
import com.restaurantmanager.restaurant.RestaurantSetupStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public class ClientRestaurantScreens {
    public static void openManagement(BlockPos signPos, boolean open) {
        Minecraft.getInstance().setScreen(new RestaurantManagementScreen(signPos, open));
    }

    public static void openManagement(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                      int customersServed, int ordersCompleted, int ordersFailed,
                                      int customersLost, int moneyEarned, String menuTitle, int menuItemCount) {
        openManagement(signPos, open, name, ownerName, reputation, starRating, customersServed, ordersCompleted, ordersFailed,
                customersLost, moneyEarned, menuTitle, menuItemCount, null, null);
    }

    public static void openManagement(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                      int customersServed, int ordersCompleted, int ordersFailed,
                                      int customersLost, int moneyEarned, String menuTitle, int menuItemCount,
                                      String[] menuTitles, int[] menuItemCounts) {
        openManagement(signPos, open, name, ownerName, reputation, starRating,
                customersServed, ordersCompleted, ordersFailed, customersLost, moneyEarned, menuTitle, menuItemCount,
                menuTitles, menuItemCounts, true, false, "", true, RestaurantSetupStatus.empty());
    }

    public static void openManagement(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                      int customersServed, int ordersCompleted, int ordersFailed,
                                      int customersLost, int moneyEarned, String menuTitle, int menuItemCount,
                                      String[] menuTitles, int[] menuItemCounts, boolean canEdit,
                                      boolean openSetupTab, String feedbackMessage, boolean feedbackSuccess,
                                      RestaurantSetupStatus setupStatus) {
        openManagement(signPos, open, name, ownerName, reputation, starRating, customersServed, ordersCompleted, ordersFailed,
                customersLost, moneyEarned, menuTitle, menuItemCount, menuTitles, menuItemCounts, canEdit,
                openSetupTab, feedbackMessage, feedbackSuccess, setupStatus, RestaurantServiceConditions.normal());
    }

    public static void openManagement(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                      int customersServed, int ordersCompleted, int ordersFailed,
                                      int customersLost, int moneyEarned, String menuTitle, int menuItemCount,
                                      String[] menuTitles, int[] menuItemCounts, boolean canEdit,
                                      boolean openSetupTab, String feedbackMessage, boolean feedbackSuccess,
                                      RestaurantSetupStatus setupStatus,
                                      RestaurantServiceConditions serviceConditions) {
        SeatingOutlines.refreshRestaurantHighlightIfActive(signPos, setupStatus);
        Minecraft minecraft = Minecraft.getInstance();
        boolean preserveSetupTab = openSetupTab
                || (minecraft.screen instanceof RestaurantManagementScreen current
                && signPos.equals(current.getSignPos())
                && current.isSetupTabActive());
        minecraft.setScreen(new RestaurantManagementScreen(signPos, open, name, ownerName, reputation, starRating,
                customersServed, ordersCompleted, ordersFailed, customersLost, moneyEarned, menuTitle, menuItemCount,
                menuTitles, menuItemCounts, canEdit, preserveSetupTab, feedbackMessage, feedbackSuccess,
                setupStatus, serviceConditions));
    }

    public static void openMenu(BlockPos signPos, MenuCategory category, List<ResourceLocation> items) {
        Minecraft.getInstance().setScreen(new RestaurantMenuScreen(signPos, category, items));
    }

    public static void openMenuItemEditor(InteractionHand hand, ItemStack stack) {
        Minecraft.getInstance().setScreen(new MenuItemEditorScreen(hand, stack));
    }

    public static void openRestaurantMenuEditor(BlockPos signPos, String title, MenuCategory category, List<ResourceLocation> items) {
        Minecraft.getInstance().setScreen(new MenuItemEditorScreen(signPos, title, category, items));
    }

    public static void openCashRegister(CashRegisterData data) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof CashRegisterScreen existing
                && existing.isSameRegister(data.registerPos())) {
            existing.applyUpdatedData(data);
            return;
        }
        minecraft.setScreen(new CashRegisterScreen(data));
    }
}
