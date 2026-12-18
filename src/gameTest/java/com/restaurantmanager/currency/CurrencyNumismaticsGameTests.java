package com.restaurantmanager.currency;

import com.restaurantmanager.setup.RestaurantConfig;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

@GameTestHolder("restaurantmanager")
@PrefixGameTestTemplate(false)
public class CurrencyNumismaticsGameTests {
    private static final List<String> NUMISMATICS_DENOMINATIONS = List.of(
            "numismatics:sun=4096",
            "numismatics:crown=512",
            "numismatics:cog=64",
            "numismatics:sprocket=16",
            "numismatics:bevel=8",
            "numismatics:spur=1"
    );

    @GameTest(template = "seat_room", timeoutTicks = 40)
    public static void numismaticsConversionAndFallback(GameTestHelper helper) {
        boolean prevEnabled = RestaurantConfig.ENABLE_CUSTOM_CURRENCY.get();
        String prevName = RestaurantConfig.CURRENCY_NAME.get();
        double prevRate = RestaurantConfig.UNITS_PER_EMERALD.get();
        List<? extends String> prevDenoms = List.copyOf(RestaurantConfig.CURRENCY_DENOMINATIONS.get());

        try {
            // 1. Default mode (disabled) must always pay vanilla emeralds.
            RestaurantConfig.ENABLE_CUSTOM_CURRENCY.set(false);
            List<ItemStack> defaultStacks = CurrencyService.resolvePayoutStacks(5);
            helper.assertTrue(defaultStacks.size() == 1
                            && defaultStacks.get(0).is(Items.EMERALD)
                            && defaultStacks.get(0).getCount() == 5,
                    "Expected 5 vanilla emeralds when custom currency is disabled.");

            // 2. Enable Create: Numismatics conversion (1 emerald = 64 spurs = 1 cog).
            RestaurantConfig.ENABLE_CUSTOM_CURRENCY.set(true);
            RestaurantConfig.CURRENCY_NAME.set("spurs");
            RestaurantConfig.UNITS_PER_EMERALD.set(64.0);
            RestaurantConfig.CURRENCY_DENOMINATIONS.set(NUMISMATICS_DENOMINATIONS);

            // 9 emeralds * 64 spurs = 576 spurs = 1 Crown (512) + 1 Cog (64).
            List<ItemStack> payout = CurrencyService.resolvePayoutStacks(9);

            if (ModList.get().isLoaded("numismatics")) {
                helper.assertTrue(payout.size() == 2,
                        "Expected 2 coin stacks (1 crown + 1 cog) for 9 emeralds, got " + payout.size());
                ResourceLocation firstId = ForgeRegistries.ITEMS.getKey(payout.get(0).getItem());
                ResourceLocation secondId = ForgeRegistries.ITEMS.getKey(payout.get(1).getItem());
                helper.assertTrue(new ResourceLocation("numismatics:crown").equals(firstId)
                                && payout.get(0).getCount() == 1,
                        "Expected 1x numismatics:crown, got " + firstId + " x" + payout.get(0).getCount());
                helper.assertTrue(new ResourceLocation("numismatics:cog").equals(secondId)
                                && payout.get(1).getCount() == 1,
                        "Expected 1x numismatics:cog, got " + secondId + " x" + payout.get(1).getCount());
                helper.assertTrue("576 spurs".equals(CurrencyService.formatAmount(9)),
                        "Expected formatted amount '576 spurs', got '" + CurrencyService.formatAmount(9) + "'");
            } else {
                // When Numismatics is absent, must safely fall back to 9 vanilla emeralds.
                helper.assertTrue(payout.size() == 1
                                && payout.get(0).is(Items.EMERALD)
                                && payout.get(0).getCount() == 9,
                        "Expected fallback to 9 vanilla emeralds when numismatics is not loaded.");
            }
            helper.succeed();
        } finally {
            RestaurantConfig.ENABLE_CUSTOM_CURRENCY.set(prevEnabled);
            RestaurantConfig.CURRENCY_NAME.set(prevName);
            RestaurantConfig.UNITS_PER_EMERALD.set(prevRate);
            RestaurantConfig.CURRENCY_DENOMINATIONS.set(prevDenoms);
        }
    }
}
