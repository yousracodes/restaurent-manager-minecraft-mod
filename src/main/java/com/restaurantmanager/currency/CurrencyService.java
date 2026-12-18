package com.restaurantmanager.currency;

import com.restaurantmanager.RestaurantManagerMod;
import com.restaurantmanager.setup.RestaurantConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Config-driven currency conversion and multi-denomination payout service.
 * Defaults to vanilla emeralds unless custom currency conversion is enabled in config.
 */
public final class CurrencyService {
    private static final String EMERALD_ID = "minecraft:emerald";
    private static final Set<String> WARNED_ENTRIES = ConcurrentHashMap.newKeySet();

    public record Denomination(String itemId, int value) {
    }

    public record PayoutItem(String itemId, int count) {
    }

    private CurrencyService() {
    }

    /**
     * Parses denomination config entries of the form "modid:item_id=value" into a list
     * sorted from highest value to lowest. Invalid entries are skipped.
     */
    public static List<Denomination> parseDenominations(List<? extends String> rawEntries) {
        if (rawEntries == null || rawEntries.isEmpty()) {
            return List.of();
        }

        Map<String, Denomination> byItemId = new LinkedHashMap<>();
        for (String raw : rawEntries) {
            if (raw == null) {
                continue;
            }
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq <= 0 || eq >= trimmed.length() - 1) {
                warnOnce("invalid-format:" + trimmed,
                        "Ignoring invalid currency denomination '{}' (expected 'modid:item_id=value').", trimmed);
                continue;
            }

            String itemId = trimmed.substring(0, eq).trim();
            String valueText = trimmed.substring(eq + 1).trim();
            if (ResourceLocation.tryParse(itemId) == null) {
                warnOnce("invalid-id:" + itemId,
                        "Ignoring currency denomination with invalid item ID '{}'.", itemId);
                continue;
            }

            int value;
            try {
                value = Integer.parseInt(valueText);
            } catch (NumberFormatException ex) {
                warnOnce("invalid-value:" + trimmed,
                        "Ignoring currency denomination '{}' with non-integer value.", trimmed);
                continue;
            }
            if (value <= 0) {
                warnOnce("non-positive:" + trimmed,
                        "Ignoring currency denomination '{}' with non-positive value.", trimmed);
                continue;
            }

            byItemId.put(itemId, new Denomination(itemId, value));
        }

        List<Denomination> result = new ArrayList<>(byItemId.values());
        result.sort(Comparator.comparingInt(Denomination::value).reversed());
        return result;
    }

    /**
     * Converts an emerald-equivalent reward into base currency units.
     */
    public static int convertEmeraldReward(int emeraldReward, boolean customEnabled, double unitsPerEmerald) {
        if (emeraldReward <= 0) {
            return 0;
        }
        if (!customEnabled) {
            return emeraldReward;
        }
        double safeRate = unitsPerEmerald > 0.0 ? unitsPerEmerald : 1.0;
        long converted = Math.round(emeraldReward * safeRate);
        if (converted <= 0L) {
            return 1;
        }
        return (int) Math.min(Integer.MAX_VALUE, converted);
    }

    /**
     * Breaks a total base-unit amount down into denominations (largest first).
     * If a remainder cannot be represented cleanly by the smallest denomination,
     * rounds up by 1 of the smallest denomination so players are never underpaid.
     */
    public static List<PayoutItem> calculatePayout(int totalUnits, List<Denomination> denominations) {
        if (totalUnits <= 0) {
            return List.of();
        }
        if (denominations == null || denominations.isEmpty()) {
            return List.of(new PayoutItem(EMERALD_ID, totalUnits));
        }

        List<Denomination> sorted = new ArrayList<>(denominations);
        sorted.sort(Comparator.comparingInt(Denomination::value).reversed());

        List<PayoutItem> payouts = new ArrayList<>();
        int remaining = totalUnits;
        for (Denomination denom : sorted) {
            if (denom.value() <= 0) {
                continue;
            }
            int count = remaining / denom.value();
            if (count > 0) {
                payouts.add(new PayoutItem(denom.itemId(), count));
                remaining -= count * denom.value();
            }
        }

        if (remaining > 0) {
            Denomination smallest = sorted.get(sorted.size() - 1);
            if (!payouts.isEmpty() && payouts.get(payouts.size() - 1).itemId().equals(smallest.itemId())) {
                PayoutItem last = payouts.get(payouts.size() - 1);
                payouts.set(payouts.size() - 1, new PayoutItem(last.itemId(), last.count() + 1));
            } else {
                payouts.add(new PayoutItem(smallest.itemId(), 1));
            }
        }

        return payouts;
    }

    /**
     * Resolves an emerald-equivalent reward into Minecraft ItemStacks using the active config,
     * splitting stacks according to each item's max stack size and safely falling back to emeralds
     * if custom currency is disabled or no configured items exist in the item registry.
     */
    public static List<ItemStack> resolvePayoutStacks(int emeraldReward) {
        if (emeraldReward <= 0) {
            return List.of();
        }
        if (!RestaurantConfig.isCustomCurrencyEnabled()) {
            return splitStacks(Items.EMERALD, emeraldReward);
        }

        List<Denomination> parsed = parseDenominations(RestaurantConfig.getCurrencyDenominations());
        List<Denomination> resolvedDenominations = new ArrayList<>();
        Map<String, Item> resolvedItems = new LinkedHashMap<>();

        for (Denomination denom : parsed) {
            ResourceLocation id = ResourceLocation.tryParse(denom.itemId());
            Item item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
            if (item == null || item == Items.AIR) {
                warnOnce("missing-item:" + denom.itemId(),
                        "Configured currency item '{}' is not registered; skipping it.", denom.itemId());
                continue;
            }
            resolvedDenominations.add(denom);
            resolvedItems.put(denom.itemId(), item);
        }

        if (resolvedDenominations.isEmpty()) {
            warnOnce("no-valid-denominations",
                    "Custom currency is enabled, but no configured currency items exist. Falling back to vanilla emeralds.");
            return splitStacks(Items.EMERALD, emeraldReward);
        }

        int totalUnits = convertEmeraldReward(emeraldReward, true, RestaurantConfig.getUnitsPerEmerald());
        List<PayoutItem> payouts = calculatePayout(totalUnits, resolvedDenominations);
        List<ItemStack> stacks = new ArrayList<>();
        for (PayoutItem payout : payouts) {
            Item item = resolvedItems.get(payout.itemId());
            if (item != null && item != Items.AIR) {
                stacks.addAll(splitStacks(item, payout.count()));
            }
        }
        return stacks.isEmpty() ? splitStacks(Items.EMERALD, emeraldReward) : stacks;
    }

    public static void payToPlayer(ServerPlayer player, int emeraldReward) {
        if (player == null || emeraldReward <= 0) {
            return;
        }
        for (ItemStack stack : resolvePayoutStacks(emeraldReward)) {
            player.getInventory().placeItemBackInInventory(stack);
        }
    }

    public static void dropAtEntity(Entity entity, int emeraldReward) {
        if (entity == null || emeraldReward <= 0) {
            return;
        }
        for (ItemStack stack : resolvePayoutStacks(emeraldReward)) {
            entity.spawnAtLocation(stack);
        }
    }

    public static String getCurrencyLabel() {
        if (!RestaurantConfig.isCustomCurrencyEnabled()) {
            return RestaurantConfig.DEFAULT_CURRENCY_NAME;
        }
        return RestaurantConfig.getCurrencyName();
    }

    public static int getDisplayAmount(int emeraldReward) {
        return convertEmeraldReward(
                emeraldReward,
                RestaurantConfig.isCustomCurrencyEnabled(),
                RestaurantConfig.getUnitsPerEmerald());
    }

    public static String formatAmount(int emeraldReward) {
        return getDisplayAmount(emeraldReward) + " " + getCurrencyLabel();
    }

    public static String formatEarnings(int moneyEarnedInEmeralds) {
        if (!RestaurantConfig.isCustomCurrencyEnabled()) {
            return Integer.toString(moneyEarnedInEmeralds);
        }
        return getDisplayAmount(moneyEarnedInEmeralds) + " " + getCurrencyLabel();
    }

    private static List<ItemStack> splitStacks(Item item, int count) {
        if (item == null || item == Items.AIR || count <= 0) {
            return List.of();
        }
        int maxStack = Math.max(1, new ItemStack(item).getMaxStackSize());
        List<ItemStack> stacks = new ArrayList<>();
        int remaining = count;
        while (remaining > 0) {
            int stackCount = Math.min(remaining, maxStack);
            stacks.add(new ItemStack(item, stackCount));
            remaining -= stackCount;
        }
        return stacks;
    }

    private static void warnOnce(String key, String message, Object... args) {
        if (WARNED_ENTRIES.add(key)) {
            RestaurantManagerMod.LOGGER.warn(message, args);
        }
    }
}
