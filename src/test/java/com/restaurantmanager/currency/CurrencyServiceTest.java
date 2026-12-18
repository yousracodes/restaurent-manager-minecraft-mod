package com.restaurantmanager.currency;

import com.restaurantmanager.setup.RestaurantConfig;

import java.util.List;

/** Run directly with Java 17; verifies default emerald behavior, denomination parsing, conversion, and change-making. */
public final class CurrencyServiceTest {
    private static int checks;

    public static void main(String[] args) {
        defaultConfigUsesEmeralds();
        emeraldRewardConversion();
        denominationParsingAndSorting();
        multiDenominationChangeMaking();
        remainderRoundingAndEmptyFallback();
        System.out.println(checks + " currency service checks passed.");
    }

    private static void defaultConfigUsesEmeralds() {
        check(!RestaurantConfig.isCustomCurrencyEnabled(), "custom currency disabled by default");
        check("emeralds".equals(CurrencyService.getCurrencyLabel()), "default currency label is emeralds");
        check("5 emeralds".equals(CurrencyService.formatAmount(5)), "default formatted amount uses emeralds");
        check("120".equals(CurrencyService.formatEarnings(120)), "default earnings display stays plain integer");
    }

    private static void emeraldRewardConversion() {
        check(CurrencyService.convertEmeraldReward(5, false, 64.0) == 5, "disabled conversion keeps raw emerald count");
        check(CurrencyService.convertEmeraldReward(3, true, 64.0) == 192, "64 units per emerald converts 3 -> 192");
        check(CurrencyService.convertEmeraldReward(1, true, 0.25) == 1, "fractional conversion clamps minimum payout to 1");
        check(CurrencyService.convertEmeraldReward(0, true, 64.0) == 0, "zero reward stays zero");
        check(CurrencyService.convertEmeraldReward(-2, true, 64.0) == 0, "negative reward clamps to zero");
    }

    private static void denominationParsingAndSorting() {
        List<CurrencyService.Denomination> parsed = CurrencyService.parseDenominations(List.of(
                "numismatics:spur=1",
                "numismatics:cog=64",
                "numismatics:crown=512",
                "invalid_entry_without_equals",
                "bad id:item=10",
                "numismatics:bevel=0",
                "numismatics:sun=abc",
                "  numismatics:sprocket = 16  "
        ));

        check(parsed.size() == 4, "skips invalid entries and keeps 4 valid denominations");
        check("numismatics:crown".equals(parsed.get(0).itemId()) && parsed.get(0).value() == 512, "sorted descending #1");
        check("numismatics:cog".equals(parsed.get(1).itemId()) && parsed.get(1).value() == 64, "sorted descending #2");
        check("numismatics:sprocket".equals(parsed.get(2).itemId()) && parsed.get(2).value() == 16, "sorted descending #3");
        check("numismatics:spur".equals(parsed.get(3).itemId()) && parsed.get(3).value() == 1, "sorted descending #4");
    }

    private static void multiDenominationChangeMaking() {
        List<CurrencyService.Denomination> numismatics = List.of(
                new CurrencyService.Denomination("numismatics:crown", 512),
                new CurrencyService.Denomination("numismatics:cog", 64),
                new CurrencyService.Denomination("numismatics:sprocket", 16),
                new CurrencyService.Denomination("numismatics:bevel", 8),
                new CurrencyService.Denomination("numismatics:spur", 1)
        );

        // 600 = 1*512 + 1*64 + 1*16 + 1*8
        List<CurrencyService.PayoutItem> payout = CurrencyService.calculatePayout(600, numismatics);
        check(payout.size() == 4, "600 breaks into 4 denominations");
        check(payout.get(0).equals(new CurrencyService.PayoutItem("numismatics:crown", 1)), "1 crown");
        check(payout.get(1).equals(new CurrencyService.PayoutItem("numismatics:cog", 1)), "1 cog");
        check(payout.get(2).equals(new CurrencyService.PayoutItem("numismatics:sprocket", 1)), "1 sprocket");
        check(payout.get(3).equals(new CurrencyService.PayoutItem("numismatics:bevel", 1)), "1 bevel");

        // 192 = 3*64
        List<CurrencyService.PayoutItem> exactCogs = CurrencyService.calculatePayout(192, numismatics);
        check(exactCogs.size() == 1, "192 breaks cleanly into cogs only");
        check(exactCogs.get(0).equals(new CurrencyService.PayoutItem("numismatics:cog", 3)), "3 cogs");
    }

    private static void remainderRoundingAndEmptyFallback() {
        List<CurrencyService.Denomination> coarse = List.of(
                new CurrencyService.Denomination("example:gold", 100),
                new CurrencyService.Denomination("example:silver", 10)
        );

        // 115 = 1*100 + 1*10 + remainder 5 -> rounds up by +1 silver = 1 gold, 2 silver
        List<CurrencyService.PayoutItem> rounded = CurrencyService.calculatePayout(115, coarse);
        check(rounded.size() == 2, "115 produces gold + rounded silver");
        check(rounded.get(0).equals(new CurrencyService.PayoutItem("example:gold", 1)), "1 gold");
        check(rounded.get(1).equals(new CurrencyService.PayoutItem("example:silver", 2)), "2 silver after rounding up remainder");

        // Empty denomination list falls back to minecraft:emerald
        List<CurrencyService.PayoutItem> fallback = CurrencyService.calculatePayout(7, List.of());
        check(fallback.size() == 1, "empty denominations fall back to 1 entry");
        check(fallback.get(0).equals(new CurrencyService.PayoutItem("minecraft:emerald", 7)), "falls back to 7 minecraft:emerald");
    }

    private static void check(boolean condition, String description) {
        if (!condition) {
            throw new AssertionError("Check failed: " + description);
        }
        checks++;
    }
}
