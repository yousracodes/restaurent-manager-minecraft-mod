package com.restaurantmanager.restaurant;

import com.restaurantmanager.currency.CurrencyService;
import com.restaurantmanager.setup.RestaurantConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Snapshot of a restaurant's menus, prices, discount, service bonuses, and active currency
 * sent from server to client when opening or refreshing the Cash Register UI.
 */
public record CashRegisterData(
        BlockPos registerPos,
        BlockPos signPos,
        String restaurantName,
        int starRating,
        int moneyEarned,
        boolean canEdit,
        int discountPercent,
        int tipBonusPercent,
        String conditionsLabel,
        double averageMarkupRatio,
        float spawnMultiplier,
        CurrencySnapshot currency,
        List<MenuSection> menus
) {
    public record CurrencySnapshot(
            boolean customEnabled,
            String currencyName,
            double unitsPerEmerald,
            List<CurrencyService.Denomination> denominations
    ) {
        public static CurrencySnapshot fromConfig() {
            boolean enabled = RestaurantConfig.isCustomCurrencyEnabled();
            String label = CurrencyService.getCurrencyLabel();
            double rate = enabled ? RestaurantConfig.getUnitsPerEmerald() : 1.0;
            List<CurrencyService.Denomination> denoms = enabled
                    ? CurrencyService.parseDenominations(RestaurantConfig.getCurrencyDenominations())
                    : List.of(new CurrencyService.Denomination("minecraft:emerald", 1));
            if (denoms.isEmpty()) {
                denoms = List.of(new CurrencyService.Denomination("minecraft:emerald", 1));
            }
            return new CurrencySnapshot(enabled, label, rate, List.copyOf(denoms));
        }

        public int displayAmount(int emeraldAmount) {
            return CurrencyService.convertEmeraldReward(emeraldAmount, customEnabled, unitsPerEmerald);
        }

        public String formatAmount(int emeraldAmount) {
            return displayAmount(emeraldAmount) + " " + currencyName;
        }

        public List<ItemStack> resolveCoinStacks(int emeraldAmount) {
            if (emeraldAmount <= 0) {
                return List.of();
            }
            if (!customEnabled) {
                return List.of(new ItemStack(Items.EMERALD, emeraldAmount));
            }
            List<CurrencyService.Denomination> valid = new ArrayList<>();
            Map<String, Item> itemsById = new LinkedHashMap<>();
            for (CurrencyService.Denomination denom : denominations) {
                ResourceLocation id = ResourceLocation.tryParse(denom.itemId());
                Item item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
                if (item != null && item != Items.AIR) {
                    valid.add(denom);
                    itemsById.put(denom.itemId(), item);
                }
            }
            if (valid.isEmpty()) {
                return List.of(new ItemStack(Items.EMERALD, emeraldAmount));
            }
            int totalUnits = displayAmount(emeraldAmount);
            List<CurrencyService.PayoutItem> payouts = CurrencyService.calculatePayout(totalUnits, valid);
            List<ItemStack> stacks = new ArrayList<>();
            for (CurrencyService.PayoutItem payout : payouts) {
                Item item = itemsById.get(payout.itemId());
                if (item != null && item != Items.AIR && payout.count() > 0) {
                    stacks.add(new ItemStack(item, payout.count()));
                }
            }
            return stacks.isEmpty() ? List.of(new ItemStack(Items.EMERALD, emeraldAmount)) : stacks;
        }
    }

    public record DishPriceEntry(
            ResourceLocation itemId,
            int fairBasePrice,
            int customBasePrice
    ) {
        public boolean hasCustomPrice() {
            return customBasePrice >= RestaurantPricing.MIN_CUSTOM_PRICE;
        }

        public int configuredBasePrice() {
            return hasCustomPrice() ? customBasePrice : fairBasePrice;
        }
    }

    public record MenuSection(
            MenuCategory category,
            String title,
            List<DishPriceEntry> items
    ) {
    }

    public static CashRegisterData capture(BlockPos registerPos,
                                           Restaurant restaurant,
                                           @Nullable ServerLevel level,
                                           @Nullable UUID viewerUuid) {
        RestaurantServiceConditions conditions = level == null
                ? RestaurantServiceConditions.normal()
                : RestaurantServiceConditions.inspect(restaurant, level);

        List<MenuSection> sections = new ArrayList<>();
        for (MenuCategory category : MenuCategory.values()) {
            RestaurantMenu menu = restaurant.getMenuByCategory(category).orElse(null);
            String title = menu == null ? "" : menu.getTitle();
            List<DishPriceEntry> entries = new ArrayList<>();
            if (menu != null) {
                for (ResourceLocation itemId : menu.getItems()) {
                    int fair = RestaurantPricing.getFairBasePrice(itemId);
                    int custom = restaurant.getCustomPrice(itemId).orElse(-1);
                    entries.add(new DishPriceEntry(itemId, fair, custom));
                }
            }
            sections.add(new MenuSection(category, title, List.copyOf(entries)));
        }

        double avgMarkup = RestaurantPricing.calculateRestaurantAverageMarkup(restaurant);
        float spawnMultiplier = RestaurantPricing.calculateSpawnMultiplier(avgMarkup);
        String condLabel = buildConditionsLabel(conditions);

        return new CashRegisterData(
                registerPos.immutable(),
                restaurant.getSignPos().immutable(),
                restaurant.getName(),
                restaurant.getStarRating(),
                restaurant.getMoneyEarned(),
                viewerUuid == null || restaurant.isOwner(viewerUuid),
                restaurant.getDiscountPercent(),
                conditions.tipBonusPercent(),
                condLabel,
                avgMarkup,
                spawnMultiplier,
                CurrencySnapshot.fromConfig(),
                List.copyOf(sections)
        );
    }

    private static String buildConditionsLabel(RestaurantServiceConditions conditions) {
        if (conditions == null) {
            return "Normal";
        }
        List<String> parts = new ArrayList<>();
        if (conditions.period().isRushHour()) {
            parts.add(conditions.period().displayName());
        }
        if (conditions.weather().isAdverse()) {
            parts.add(conditions.weather().displayName());
        }
        if (parts.isEmpty()) {
            return "Normal";
        }
        return String.join(" + ", parts);
    }
}
