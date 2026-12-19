package com.restaurantmanager.restaurant;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

/** Standalone test runner verifying editable menu pricing, discounts, markup tiers, and spawn penalties. */
public final class RestaurantPricingTest {
    private static int checks;

    public static void main(String[] args) {
        effectivePriceMatchesVanillaStarAndTipScalingWhenNoDiscount();
        discountReducesEffectivePriceWithMinimumOfOne();
        markupClassificationReflectsDealsFairHighAndOverpriced();
        discountCanOffsetHighCustomPrices();
        highPricesReduceCustomerSpawnMultiplierAndTriggerComplaints();
        restaurantStoresAndClampsCustomPricesAndDiscount();
        System.out.println(checks + " restaurant pricing checks passed.");
    }

    private static void effectivePriceMatchesVanillaStarAndTipScalingWhenNoDiscount() {
        check(RestaurantPricing.calculateEffectivePrice(4, 1, 0, 0) == 4, "1-star base 4 stays 4");
        check(RestaurantPricing.calculateEffectivePrice(4, 2, 0, 0) == 5, "2-star base 4 scales to 5");
        check(RestaurantPricing.calculateEffectivePrice(4, 5, 0, 0) == 8, "5-star base 4 scales to 8");
        check(RestaurantPricing.calculateEffectivePrice(4, 1, 35, 0) == 6, "35% dinner rush tip scales 4 -> 6");
    }

    private static void discountReducesEffectivePriceWithMinimumOfOne() {
        check(RestaurantPricing.calculateEffectivePrice(10, 1, 0, 20) == 8, "20% discount reduces 10 -> 8");
        check(RestaurantPricing.calculateEffectivePrice(10, 1, 0, 50) == 5, "50% discount reduces 10 -> 5");
        check(RestaurantPricing.calculateEffectivePrice(1, 1, 0, 75) == 1, "discount clamps minimum payout to 1");
    }

    private static void markupClassificationReflectsDealsFairHighAndOverpriced() {
        check(RestaurantPricing.classifyMarkup(RestaurantPricing.calculateMarkupRatio(10, 10, 20))
                == RestaurantPricing.PriceTier.GREAT_DEAL, "20% discount is GREAT_DEAL");
        check(RestaurantPricing.classifyMarkup(RestaurantPricing.calculateMarkupRatio(10, 11, 0))
                == RestaurantPricing.PriceTier.FAIR, "10% markup is FAIR");
        check(RestaurantPricing.classifyMarkup(RestaurantPricing.calculateMarkupRatio(10, 15, 0))
                == RestaurantPricing.PriceTier.HIGH, "50% markup is HIGH");
        check(RestaurantPricing.classifyMarkup(RestaurantPricing.calculateMarkupRatio(10, 20, 0))
                == RestaurantPricing.PriceTier.OVERPRICED, "100% markup is OVERPRICED");
    }

    private static void discountCanOffsetHighCustomPrices() {
        double ratio = RestaurantPricing.calculateMarkupRatio(10, 20, 50);
        check(Math.abs(ratio - 1.0) < 1e-6, "2x price with 50% discount yields 1.0 ratio");
        check(RestaurantPricing.classifyMarkup(ratio) == RestaurantPricing.PriceTier.FAIR,
                "offset price is classified FAIR");
    }

    private static void highPricesReduceCustomerSpawnMultiplierAndTriggerComplaints() {
        float fair = RestaurantPricing.calculateSpawnMultiplier(1.0);
        float deal = RestaurantPricing.calculateSpawnMultiplier(0.75);
        float high = RestaurantPricing.calculateSpawnMultiplier(1.50);
        float overpriced = RestaurantPricing.calculateSpawnMultiplier(2.50);

        check(Math.abs(fair - 1.0F) < 1e-6F, "fair prices have 1.0 spawn multiplier");
        check(deal > fair, "discounts attract extra customers");
        check(high < fair, "high prices reduce customer spawns");
        check(overpriced < high, "overpriced menus reduce spawns even more");
        check(overpriced >= 0.15F, "spawn multiplier keeps a small floor");

        check(RestaurantPricing.complaintChance(1.0) == 0.0F, "fair prices have 0 complaint chance");
        check(RestaurantPricing.complaintChance(1.5) > 0.0F, "high prices have positive complaint chance");
        check(RestaurantPricing.complaintChance(2.0) > RestaurantPricing.complaintChance(1.5),
                "overpriced menus have higher complaint chance than high menus");
    }

    private static void restaurantStoresAndClampsCustomPricesAndDiscount() {
        Restaurant restaurant = new Restaurant(BlockPos.ZERO, new AABB(0, 0, 0, 5, 5, 5));
        ResourceLocation bread = new ResourceLocation("minecraft", "bread");

        restaurant.setCustomPrice(bread, 500);
        check(restaurant.getCustomPrice(bread).orElse(-1) == RestaurantPricing.MAX_CUSTOM_PRICE,
                "custom price clamps to max");

        restaurant.setCustomPrice(bread, -3);
        check(restaurant.getCustomPrice(bread).orElse(-1) == RestaurantPricing.MIN_CUSTOM_PRICE,
                "custom price clamps to min");

        restaurant.setDiscountPercent(90);
        check(restaurant.getDiscountPercent() == RestaurantPricing.MAX_DISCOUNT_PERCENT,
                "discount clamps to max");

        check(restaurant.clearCustomPrice(bread), "clearing existing custom price returns true");
        check(restaurant.getCustomPrice(bread).isEmpty(), "cleared custom price is absent");
    }

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError("Failed check: " + label);
        }
        checks++;
    }
}
