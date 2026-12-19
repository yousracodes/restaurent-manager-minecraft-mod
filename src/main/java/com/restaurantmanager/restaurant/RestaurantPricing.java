package com.restaurantmanager.restaurant;

import com.restaurantmanager.food.FoodRegistryScanner;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

/**
 * Shared pricing, discount, markup sentiment, and customer spawn-impact formulas.
 * All prices are represented in base emerald-equivalent units and converted to
 * custom currencies at display/payout time via CurrencyService.
 */
public final class RestaurantPricing {
    public static final int STAR_PRICE_STEP_PERCENT = 25;
    public static final int MIN_CUSTOM_PRICE = 1;
    public static final int MAX_CUSTOM_PRICE = 200;
    public static final int MIN_DISCOUNT_PERCENT = 0;
    public static final int MAX_DISCOUNT_PERCENT = 75;

    public static final double DISCOUNT_DEAL_THRESHOLD = 0.90;
    public static final double HIGH_PRICE_THRESHOLD = 1.25;
    public static final double OVERPRICED_THRESHOLD = 1.75;

    public enum PriceTier {
        GREAT_DEAL("Deal", 0xFF236627),
        FAIR("Fair", 0xFF5F5F5F),
        HIGH("High", 0xFF9C5700),
        OVERPRICED("Overpriced", 0xFF9E2A2B);

        private final String label;
        private final int color;

        PriceTier(String label, int color) {
            this.label = label;
            this.color = color;
        }

        public String label() {
            return label;
        }

        public int color() {
            return color;
        }

        public boolean isComplaintWorthy() {
            return this == HIGH || this == OVERPRICED;
        }
    }

    private RestaurantPricing() {
    }

    public static int clampCustomPrice(int price) {
        return Math.max(MIN_CUSTOM_PRICE, Math.min(MAX_CUSTOM_PRICE, price));
    }

    public static int clampDiscountPercent(int discountPercent) {
        return Math.max(MIN_DISCOUNT_PERCENT, Math.min(MAX_DISCOUNT_PERCENT, discountPercent));
    }

    public static int getFairBasePrice(Item item) {
        if (item == null) {
            return 1;
        }
        return Math.max(1, FoodRegistryScanner.calculateReward(new ItemStack(item)));
    }

    public static int getFairBasePrice(ResourceLocation itemId) {
        if (itemId == null || !ForgeRegistries.ITEMS.containsKey(itemId)) {
            return 1;
        }
        return getFairBasePrice(ForgeRegistries.ITEMS.getValue(itemId));
    }

    public static int getConfiguredBasePrice(@Nullable Restaurant restaurant, ResourceLocation itemId, int fairBasePrice) {
        int safeFair = Math.max(1, fairBasePrice);
        if (restaurant == null || itemId == null) {
            return safeFair;
        }
        return restaurant.getCustomPrice(itemId).orElse(safeFair);
    }

    public static int getConfiguredBasePrice(@Nullable Restaurant restaurant, Item item, int fairBasePrice) {
        if (restaurant == null || item == null) {
            return Math.max(1, fairBasePrice);
        }
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(item);
        return getConfiguredBasePrice(restaurant, itemId, fairBasePrice);
    }

    /**
     * Computes final emerald-equivalent payout for a dish given its configured base price,
     * restaurant star rating, live tip bonus percentage, and active restaurant discount.
     */
    public static int calculateEffectivePrice(int configuredBasePrice,
                                              int starRating,
                                              int tipBonusPercent,
                                              int discountPercent) {
        int safeBase = Math.max(1, configuredBasePrice);
        int safeStars = Math.max(1, starRating);
        int safeTip = Math.max(0, tipBonusPercent);
        int safeDiscount = clampDiscountPercent(discountPercent);

        int scalePercent = 100 + Math.max(0, safeStars - 1) * STAR_PRICE_STEP_PERCENT + safeTip;
        int scaled = Math.max(1, (int) Math.ceil(safeBase * scalePercent / 100.0));
        if (safeDiscount <= 0) {
            return scaled;
        }
        return Math.max(1, (int) Math.round(scaled * (100 - safeDiscount) / 100.0));
    }

    /**
     * Computes how expensive an item is relative to its fair base price after applying
     * the restaurant's discount (1.0 = fair, >1.25 = high, >1.75 = overpriced, <=0.90 = deal).
     */
    public static double calculateMarkupRatio(int fairBasePrice, int configuredBasePrice, int discountPercent) {
        double safeFair = Math.max(1, fairBasePrice);
        double safeConfigured = Math.max(1, configuredBasePrice);
        int safeDiscount = clampDiscountPercent(discountPercent);
        double effectiveBase = safeConfigured * (100.0 - safeDiscount) / 100.0;
        return effectiveBase / safeFair;
    }

    public static PriceTier classifyMarkup(double markupRatio) {
        if (markupRatio <= DISCOUNT_DEAL_THRESHOLD) {
            return PriceTier.GREAT_DEAL;
        }
        if (markupRatio <= HIGH_PRICE_THRESHOLD) {
            return PriceTier.FAIR;
        }
        if (markupRatio <= OVERPRICED_THRESHOLD) {
            return PriceTier.HIGH;
        }
        return PriceTier.OVERPRICED;
    }

    /**
     * Average markup ratio across all unique dishes currently on the restaurant's menus.
     * Returns 1.0 when the restaurant has no menu items (or applies discount if set).
     */
    public static double calculateRestaurantAverageMarkup(@Nullable Restaurant restaurant) {
        if (restaurant == null) {
            return 1.0;
        }
        Set<ResourceLocation> uniqueItems = new HashSet<>();
        for (RestaurantMenu menu : restaurant.getMenus()) {
            uniqueItems.addAll(menu.getItems());
        }
        if (uniqueItems.isEmpty()) {
            return (100.0 - restaurant.getDiscountPercent()) / 100.0;
        }

        double totalRatio = 0.0;
        int count = 0;
        int discount = restaurant.getDiscountPercent();
        for (ResourceLocation itemId : uniqueItems) {
            int fair = getFairBasePrice(itemId);
            int configured = getConfiguredBasePrice(restaurant, itemId, fair);
            totalRatio += calculateMarkupRatio(fair, configured, discount);
            count++;
        }
        return count == 0 ? 1.0 : totalRatio / count;
    }

    /**
     * Multiplier applied to customer spawn chance based on average menu markup.
     * Fair prices = 1.0, discounts boost up to 1.25, high prices reduce down to 0.15.
     */
    public static float calculateSpawnMultiplier(double averageMarkupRatio) {
        if (averageMarkupRatio <= DISCOUNT_DEAL_THRESHOLD) {
            double discountDepth = Math.min(0.60, DISCOUNT_DEAL_THRESHOLD - averageMarkupRatio);
            return (float) Math.min(1.25, 1.05 + discountDepth * 0.35);
        }
        if (averageMarkupRatio <= HIGH_PRICE_THRESHOLD) {
            return 1.0F;
        }
        double excess = averageMarkupRatio - HIGH_PRICE_THRESHOLD;
        double multiplier = 1.0 / (1.0 + excess * 1.4);
        return (float) Math.max(0.15, Math.min(1.0, multiplier));
    }

    public static float calculateRestaurantSpawnMultiplier(@Nullable Restaurant restaurant) {
        return calculateSpawnMultiplier(calculateRestaurantAverageMarkup(restaurant));
    }

    /**
     * Probability (0..1) that a customer actively voices a complaint about an overpriced dish.
     */
    public static float complaintChance(double markupRatio) {
        if (markupRatio <= HIGH_PRICE_THRESHOLD) {
            return 0.0F;
        }
        if (markupRatio <= OVERPRICED_THRESHOLD) {
            return 0.45F;
        }
        return 0.85F;
    }
}
