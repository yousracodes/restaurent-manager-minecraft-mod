package com.restaurantmanager.client;

import com.restaurantmanager.RestaurantManagerMod;
import com.restaurantmanager.currency.CurrencyService;
import com.restaurantmanager.network.ModNetwork;
import com.restaurantmanager.network.packet.UpdateCashRegisterPricingPacket;
import com.restaurantmanager.restaurant.CashRegisterData;
import com.restaurantmanager.restaurant.MenuCategory;
import com.restaurantmanager.restaurant.RestaurantPricing;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dedicated Cash Register UI displaying menu prices in the active currency with
 * visual coin breakdowns, editable per-item pricing, and restaurant-wide discounts.
 */
public class CashRegisterScreen extends Screen {
    private static final int GUI_WIDTH = 368;
    private static final int GUI_HEIGHT = 250;
    private static final int MARGIN = 9;

    private static final int HEADER_Y = 9;
    private static final int HEADER_H = 26;
    private static final int STRIP_Y = 38;
    private static final int STRIP_H = 22;
    private static final int CONTROLS_Y = 63;
    private static final int CONTROLS_H = 19;
    private static final int TABS_Y = 85;
    private static final int TABS_H = 18;
    private static final int LIST_Y = 105;
    private static final int LIST_H = 113;
    private static final int ROW_H = 21;
    private static final int VISIBLE_ROWS = 5;
    private static final int FOOTER_Y = 222;
    private static final int FOOTER_H = 19;

    private static final int[] DISCOUNT_PRESETS = {0, 10, 20, 30, 50};

    private static final ResourceLocation COIN_ICON = new ResourceLocation(
            RestaurantManagerMod.MODID, "textures/gui/icons/coin.png");
    private static final ResourceLocation STAR_ICON = new ResourceLocation(
            RestaurantManagerMod.MODID, "textures/gui/icons/star.png");

    private enum SortMode {
        NAME("Name"),
        PRICE_DESC("Price ↓"),
        PRICE_ASC("Price ↑");

        private final String label;

        SortMode(String label) {
            this.label = label;
        }

        SortMode next() {
            SortMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    private record DisplayRow(
            MenuCategory category,
            CashRegisterData.DishPriceEntry entry,
            ItemStack stack,
            String displayName,
            int effectivePrice,
            int undiscountedPrice,
            double markupRatio,
            RestaurantPricing.PriceTier tier,
            List<ItemStack> coinStacks
    ) {
    }

    private CashRegisterData data;
    private int leftPos;
    private int topPos;

    /** null = All menus; otherwise filter to specific category. */
    @Nullable
    private MenuCategory selectedCategory = null;
    private boolean livePriceMode = false;
    private SortMode sortMode = SortMode.NAME;
    private int scrollOffset = 0;

    private List<DisplayRow> visibleRows = List.of();

    private ThemedButton discountMinusButton;
    private ThemedButton discountPresetButton;
    private ThemedButton discountPlusButton;
    private ThemedButton priceModeButton;
    private ThemedButton sortButton;
    private ThemedButton resetAllButton;
    private ThemedButton closeButton;

    public CashRegisterScreen(CashRegisterData data) {
        super(Component.literal("Cash Register"));
        this.data = data;
    }

    public boolean isSameRegister(BlockPos pos) {
        return pos != null && pos.equals(data.registerPos());
    }

    public void applyUpdatedData(CashRegisterData updated) {
        this.data = updated;
        rebuildRows();
        refreshControlLabels();
    }

    @Override
    protected void init() {
        this.leftPos = (this.width - GUI_WIDTH) / 2;
        this.topPos = (this.height - GUI_HEIGHT) / 2;

        int x = leftPos + MARGIN;
        int y = topPos + CONTROLS_Y;

        this.discountMinusButton = addRenderableWidget(new ThemedButton(
                x, y, 16, CONTROLS_H, Component.literal("-"),
                btn -> adjustDiscount(hasShiftDown() ? -10 : -5)));
        this.discountPresetButton = addRenderableWidget(new ThemedButton(
                x + 18, y, 86, CONTROLS_H, Component.literal("Discount: 0%"),
                btn -> cycleDiscountPreset()));
        this.discountPlusButton = addRenderableWidget(new ThemedButton(
                x + 106, y, 16, CONTROLS_H, Component.literal("+"),
                btn -> adjustDiscount(hasShiftDown() ? 10 : 5)));

        this.priceModeButton = addRenderableWidget(new ThemedButton(
                x + 126, y, 102, CONTROLS_H, Component.literal("Mode: Standard"),
                btn -> {
                    livePriceMode = !livePriceMode;
                    rebuildRows();
                    refreshControlLabels();
                }));

        this.sortButton = addRenderableWidget(new ThemedButton(
                x + 232, y, 64, CONTROLS_H, Component.literal("Name"),
                btn -> {
                    sortMode = sortMode.next();
                    rebuildRows();
                    refreshControlLabels();
                }));

        this.resetAllButton = addRenderableWidget(new ThemedButton(
                x + 300, y, 50, CONTROLS_H, Component.literal("Reset"),
                btn -> sendPricingUpdate(UpdateCashRegisterPricingPacket.Action.RESET_ALL_PRICES, null, 0),
                true));

        this.closeButton = addRenderableWidget(new ThemedButton(
                leftPos + GUI_WIDTH - MARGIN - 64, topPos + FOOTER_Y, 64, FOOTER_H,
                Component.literal("Close"),
                btn -> onClose()));

        rebuildRows();
        refreshControlLabels();
    }

    private void refreshControlLabels() {
        if (discountPresetButton == null) {
            return;
        }
        int discount = data.discountPercent();
        discountPresetButton.setMessage(Component.literal("Discount: " + discount + "%"));
        discountMinusButton.active = data.canEdit() && discount > RestaurantPricing.MIN_DISCOUNT_PERCENT;
        discountPresetButton.active = data.canEdit();
        discountPlusButton.active = data.canEdit() && discount < RestaurantPricing.MAX_DISCOUNT_PERCENT;

        if (livePriceMode) {
            String tipText = data.tipBonusPercent() > 0 ? " (+" + data.tipBonusPercent() + "%)" : "";
            priceModeButton.setMessage(Component.literal("Live" + tipText));
        } else {
            priceModeButton.setMessage(Component.literal("Standard"));
        }
        sortButton.setMessage(Component.literal(sortMode.label));

        boolean hasOverrides = data.discountPercent() > 0 || hasAnyCustomPrice();
        resetAllButton.active = data.canEdit() && hasOverrides;
    }

    private boolean hasAnyCustomPrice() {
        for (CashRegisterData.MenuSection section : data.menus()) {
            for (CashRegisterData.DishPriceEntry entry : section.items()) {
                if (entry.hasCustomPrice()) {
                    return true;
                }
            }
        }
        return false;
    }

    private void adjustDiscount(int delta) {
        if (!data.canEdit()) {
            return;
        }
        int next = RestaurantPricing.clampDiscountPercent(data.discountPercent() + delta);
        if (next != data.discountPercent()) {
            sendPricingUpdate(UpdateCashRegisterPricingPacket.Action.SET_DISCOUNT, null, next);
        }
    }

    private void cycleDiscountPreset() {
        if (!data.canEdit()) {
            return;
        }
        int current = data.discountPercent();
        int next = DISCOUNT_PRESETS[0];
        for (int preset : DISCOUNT_PRESETS) {
            if (preset > current) {
                next = preset;
                break;
            }
        }
        sendPricingUpdate(UpdateCashRegisterPricingPacket.Action.SET_DISCOUNT, null, next);
    }

    private void sendPricingUpdate(UpdateCashRegisterPricingPacket.Action action,
                                   @Nullable ResourceLocation itemId,
                                   int value) {
        ModNetwork.CHANNEL.sendToServer(new UpdateCashRegisterPricingPacket(
                data.registerPos(), data.signPos(), action, itemId, value));
    }

    private void rebuildRows() {
        Map<ResourceLocation, DisplayRow> deduped = new LinkedHashMap<>();
        int tipBonus = livePriceMode ? data.tipBonusPercent() : 0;

        for (CashRegisterData.MenuSection section : data.menus()) {
            if (selectedCategory != null && section.category() != selectedCategory) {
                continue;
            }
            for (CashRegisterData.DishPriceEntry entry : section.items()) {
                if (selectedCategory == null && deduped.containsKey(entry.itemId())) {
                    continue;
                }
                Item item = ForgeRegistries.ITEMS.getValue(entry.itemId());
                ItemStack stack = item == null || item == Items.AIR
                        ? new ItemStack(Items.BREAD)
                        : new ItemStack(item);
                String name = item == null || item == Items.AIR
                        ? entry.itemId().toString()
                        : stack.getHoverName().getString();

                int configuredBase = entry.configuredBasePrice();
                int undiscounted = RestaurantPricing.calculateEffectivePrice(
                        configuredBase, data.starRating(), tipBonus, 0);
                int effective = RestaurantPricing.calculateEffectivePrice(
                        configuredBase, data.starRating(), tipBonus, data.discountPercent());
                double markup = RestaurantPricing.calculateMarkupRatio(
                        entry.fairBasePrice(), configuredBase, data.discountPercent());
                RestaurantPricing.PriceTier tier = RestaurantPricing.classifyMarkup(markup);
                List<ItemStack> coins = data.currency().resolveCoinStacks(effective);

                deduped.put(entry.itemId(), new DisplayRow(
                        section.category(), entry, stack, name,
                        effective, undiscounted, markup, tier, coins));
            }
        }

        List<DisplayRow> rows = new ArrayList<>(deduped.values());
        switch (sortMode) {
            case NAME -> rows.sort(Comparator.comparing(r -> r.displayName().toLowerCase()));
            case PRICE_DESC -> rows.sort(Comparator.comparingInt(DisplayRow::effectivePrice).reversed()
                    .thenComparing(r -> r.displayName().toLowerCase()));
            case PRICE_ASC -> rows.sort(Comparator.comparingInt(DisplayRow::effectivePrice)
                    .thenComparing(r -> r.displayName().toLowerCase()));
        }
        this.visibleRows = rows;
        int maxScroll = Math.max(0, rows.size() - VISIBLE_ROWS);
        if (scrollOffset > maxScroll) {
            scrollOffset = maxScroll;
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        CodeGuiTheme.drawScreenPanel(graphics, leftPos, topPos, GUI_WIDTH, GUI_HEIGHT);

        renderHeader(graphics);
        renderCurrencyAndTrafficStrip(graphics, mouseX, mouseY);
        renderCategoryTabs(graphics, mouseX, mouseY);
        renderPriceList(graphics, mouseX, mouseY);
        renderFooter(graphics);

        super.render(graphics, mouseX, mouseY, partialTick);

        renderTooltips(graphics, mouseX, mouseY);
    }

    private void renderHeader(GuiGraphics graphics) {
        int x = leftPos + MARGIN;
        int y = topPos + HEADER_Y;
        int w = GUI_WIDTH - MARGIN * 2;
        CodeGuiTheme.drawWoodHeader(graphics, x, y, w, HEADER_H);

        CodeGuiTheme.drawWoodIconBadge(graphics, x + 6, y + 4, 18);
        graphics.blit(COIN_ICON, x + 8, y + 6, 0, 0, 14, 14, 14, 14);

        String title = trimText(data.restaurantName() + " - Price Ledger", 185);
        graphics.drawString(font, title, x + 28, y + 9, CodeGuiTheme.LIGHT_TEXT, false);

        // Star rating badge
        String starText = data.starRating() + "★";
        int starX = x + w - 122;
        graphics.blit(STAR_ICON, starX, y + 6, 0, 0, 13, 13, 13, 13);
        graphics.drawString(font, starText, starX + 15, y + 9, 0xFFFFD97D, false);

        // Active currency badge on the right
        CashRegisterData.CurrencySnapshot currency = data.currency();
        String currencyLabel = currency.customEnabled()
                ? currency.currencyName() + " (1:" + formatRate(currency.unitsPerEmerald()) + ")"
                : "Emeralds";
        String trimmedCurrency = trimText(currencyLabel, 92);
        int currX = x + w - 7 - font.width(trimmedCurrency);
        graphics.drawString(font, trimmedCurrency, currX, y + 9, 0xFFE9D2A6, false);
    }

    private void renderCurrencyAndTrafficStrip(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = leftPos + MARGIN;
        int y = topPos + STRIP_Y;
        int totalW = GUI_WIDTH - MARGIN * 2;
        int denomW = 210;
        int trafficX = x + denomW + 4;
        int trafficW = totalW - denomW - 4;

        // Left: Denomination coin legend
        CodeGuiTheme.drawInsetPanel(graphics, x, y, denomW, STRIP_H);
        List<CurrencyService.Denomination> denoms = data.currency().denominations();
        int cursorX = x + 5;
        int maxIcons = Math.min(denoms.size(), 5);
        for (int i = 0; i < maxIcons; i++) {
            CurrencyService.Denomination denom = denoms.get(i);
            ItemStack coinStack = resolveItemStack(denom.itemId());
            if (cursorX + 38 > x + denomW - 3) {
                break;
            }
            graphics.renderItem(coinStack, cursorX, y + 3);
            String val = "=" + compactNumber(denom.value());
            graphics.drawString(font, val, cursorX + 16, y + 7, CodeGuiTheme.TEXT, false);
            cursorX += 18 + font.width(val) + 4;
        }

        // Right: Customer traffic / sentiment indicator
        CodeGuiTheme.drawInsetPanel(graphics, trafficX, y, trafficW, STRIP_H);
        int trafficPct = Math.round(data.spawnMultiplier() * 100.0F);
        RestaurantPricing.PriceTier overallTier = RestaurantPricing.classifyMarkup(data.averageMarkupRatio());
        String trafficText = "Traffic: " + trafficPct + "% (" + overallTier.label() + ")";
        String trimmed = trimText(trafficText, trafficW - 8);
        int textX = trafficX + (trafficW - font.width(trimmed)) / 2;
        graphics.drawString(font, trimmed, textX, y + 7, overallTier.color(), false);
    }

    private void renderCategoryTabs(GuiGraphics graphics, int mouseX, int mouseY) {
        int startX = leftPos + MARGIN;
        int y = topPos + TABS_Y;
        int totalW = GUI_WIDTH - MARGIN * 2;
        int tabCount = MenuCategory.values().length + 1;
        int tabW = totalW / tabCount;

        for (int i = 0; i < tabCount; i++) {
            MenuCategory cat = i == 0 ? null : MenuCategory.values()[i - 1];
            int tx = startX + i * tabW;
            int w = (i == tabCount - 1) ? (startX + totalW - tx) : (tabW - 1);
            boolean active = (cat == selectedCategory);
            boolean hovered = isInside(mouseX, mouseY, tx, y, w, TABS_H);
            int count = countItemsForCategory(cat);

            int border = 0xFF4A2817;
            int fill = active ? 0xFFF7E6BC : (hovered ? 0xFFD9C092 : 0xFFC4AB7F);
            graphics.fill(tx, y, tx + w, y + TABS_H, border);
            graphics.fill(tx + 1, y + 1, tx + w - 1, y + TABS_H - (active ? 0 : 1), fill);

            String shortLabel = shortCategoryLabel(cat);
            int textColor = active ? CodeGuiTheme.TEXT : (count == 0 ? 0xFF8C795D : CodeGuiTheme.MUTED_TEXT);
            int labelX = tx + (w - font.width(shortLabel)) / 2;
            graphics.drawString(font, shortLabel, labelX, y + 5, textColor, false);
        }
    }

    private void renderPriceList(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = leftPos + MARGIN;
        int y = topPos + LIST_Y;
        int w = GUI_WIDTH - MARGIN * 2;
        CodeGuiTheme.drawInsetPanel(graphics, x, y, w, LIST_H);

        if (visibleRows.isEmpty()) {
            String emptyMsg = selectedCategory == null
                    ? "No dishes on your restaurant menus yet."
                    : "No dishes in " + selectedCategory.getDisplayName() + ".";
            int ex = x + (w - font.width(emptyMsg)) / 2;
            graphics.drawString(font, emptyMsg, ex, y + LIST_H / 2 - 4, CodeGuiTheme.MUTED_TEXT, false);
            return;
        }

        int listInnerX = x + 4;
        int listInnerW = w - 14;
        int startIndex = scrollOffset;
        int endIndex = Math.min(visibleRows.size(), startIndex + VISIBLE_ROWS);

        for (int idx = startIndex; idx < endIndex; idx++) {
            DisplayRow row = visibleRows.get(idx);
            int rowY = y + 4 + (idx - startIndex) * ROW_H;
            boolean hovered = isInside(mouseX, mouseY, listInnerX, rowY, listInnerW, ROW_H - 1);

            int rowBg = hovered ? 0xFFFBF0D0 : ((idx % 2 == 0) ? 0xFFECDAAD : 0xFFE5D1A1);
            graphics.fill(listInnerX, rowY, listInnerX + listInnerW, rowY + ROW_H - 1, rowBg);
            graphics.fill(listInnerX, rowY + ROW_H - 2, listInnerX + listInnerW, rowY + ROW_H - 1, 0xFFD4BE8E);

            // 1. Food Icon
            graphics.renderItem(row.stack(), listInnerX + 2, rowY + 2);

            // 2. Dish Name
            int nameMaxW = data.canEdit() ? 84 : 118;
            String dishName = trimText(row.displayName(), nameMaxW);
            graphics.drawString(font, dishName, listInnerX + 21, rowY + 6, CodeGuiTheme.TEXT, false);

            // 3. Tier Badge
            int tierX = listInnerX + 21 + nameMaxW + 3;
            String tierText = row.tier().label();
            graphics.drawString(font, tierText, tierX, rowY + 6, row.tier().color(), false);

            // 4. Formatted Price
            int priceColRight = tierX + 122;
            String priceText = trimText(data.currency().formatAmount(row.effectivePrice()), 66);
            int priceColor = row.tier() == RestaurantPricing.PriceTier.FAIR ? CodeGuiTheme.TEXT : row.tier().color();
            int priceX = priceColRight - font.width(priceText);
            graphics.drawString(font, priceText, priceX, rowY + 6, priceColor, false);

            // 5. Visual Coin Breakdown (up to 3 stacks)
            int coinX = priceColRight + 4;
            List<ItemStack> coins = row.coinStacks();
            int maxCoins = Math.min(coins.size(), 3);
            for (int c = 0; c < maxCoins; c++) {
                ItemStack coin = coins.get(c);
                int cx = coinX + c * 17;
                graphics.renderItem(coin, cx, rowY + 2);
                graphics.renderItemDecorations(font, coin, cx, rowY + 2);
            }

            // 6. Inline Edit Buttons (-, +, R) for owner
            if (data.canEdit()) {
                int btnY = rowY + 3;
                int minusX = listInnerX + listInnerW - 47;
                int plusX = listInnerX + listInnerW - 31;
                int resetX = listInnerX + listInnerW - 15;

                drawMiniButton(graphics, minusX, btnY, 14, 14, "-",
                        row.entry().configuredBasePrice() > RestaurantPricing.MIN_CUSTOM_PRICE,
                        isInside(mouseX, mouseY, minusX, btnY, 14, 14), false);
                drawMiniButton(graphics, plusX, btnY, 14, 14, "+",
                        row.entry().configuredBasePrice() < RestaurantPricing.MAX_CUSTOM_PRICE,
                        isInside(mouseX, mouseY, plusX, btnY, 14, 14), false);
                drawMiniButton(graphics, resetX, btnY, 14, 14, "↺",
                        row.entry().hasCustomPrice(),
                        isInside(mouseX, mouseY, resetX, btnY, 14, 14), true);
            }
        }

        // Scrollbar
        if (visibleRows.size() > VISIBLE_ROWS) {
            int barX = x + w - 8;
            int barY = y + 4;
            int barH = LIST_H - 8;
            graphics.fill(barX, barY, barX + 4, barY + barH, 0xFFC5AE82);
            int thumbH = Math.max(16, barH * VISIBLE_ROWS / visibleRows.size());
            int maxScroll = visibleRows.size() - VISIBLE_ROWS;
            int thumbY = barY + (barH - thumbH) * scrollOffset / Math.max(1, maxScroll);
            graphics.fill(barX, thumbY, barX + 4, thumbY + thumbH, 0xFF6C492D);
        }
    }

    private void renderFooter(GuiGraphics graphics) {
        int x = leftPos + MARGIN;
        int y = topPos + FOOTER_Y;
        int earnedW = GUI_WIDTH - MARGIN * 2 - 70;
        CodeGuiTheme.drawInsetPanel(graphics, x, y, earnedW, FOOTER_H);

        graphics.blit(COIN_ICON, x + 5, y + 3, 0, 0, 13, 13, 13, 13);
        String earnedText = "Total Earned: " + data.currency().formatAmount(data.moneyEarned());
        graphics.drawString(font, earnedText, x + 22, y + 6, CodeGuiTheme.TEXT, false);

        if (data.discountPercent() > 0) {
            String discBadge = "-" + data.discountPercent() + "% Active";
            int bx = x + earnedW - 6 - font.width(discBadge);
            graphics.drawString(font, discBadge, bx, y + 6, 0xFF236627, false);
        } else if (!data.canEdit()) {
            String ro = "View Only";
            int bx = x + earnedW - 6 - font.width(ro);
            graphics.drawString(font, ro, bx, y + 6, CodeGuiTheme.MUTED_TEXT, false);
        }
    }

    private void renderTooltips(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = leftPos + MARGIN;
        int y = topPos + STRIP_Y;
        int totalW = GUI_WIDTH - MARGIN * 2;
        int denomW = 210;
        int trafficX = x + denomW + 4;
        int trafficW = totalW - denomW - 4;

        // Traffic strip tooltip
        if (isInside(mouseX, mouseY, trafficX, y, trafficW, STRIP_H)) {
            int pct = Math.round(data.spawnMultiplier() * 100.0F);
            int avgPct = Math.round((float) (data.averageMarkupRatio() * 100.0));
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("Customer Demand & Pricing").withStyle(ChatFormatting.GOLD));
            tip.add(Component.literal("Average Menu Price: " + avgPct + "% of fair value").withStyle(ChatFormatting.GRAY));
            tip.add(Component.literal("Spawn Rate Multiplier: " + pct + "%").withStyle(ChatFormatting.WHITE));
            if (data.averageMarkupRatio() > RestaurantPricing.HIGH_PRICE_THRESHOLD) {
                tip.add(Component.literal("High prices reduce spawns & make customers complain!")
                        .withStyle(ChatFormatting.RED));
            } else if (data.averageMarkupRatio() <= RestaurantPricing.DISCOUNT_DEAL_THRESHOLD) {
                tip.add(Component.literal("Great deals attract extra customers!")
                        .withStyle(ChatFormatting.GREEN));
            } else {
                tip.add(Component.literal("Prices are fair — normal customer flow.")
                        .withStyle(ChatFormatting.GREEN));
            }
            if (data.tipBonusPercent() > 0) {
                tip.add(Component.literal("Live Bonus: " + data.conditionsLabel() + " (+" + data.tipBonusPercent() + "% tips)")
                        .withStyle(ChatFormatting.AQUA));
            }
            graphics.renderComponentTooltip(font, tip, mouseX, mouseY);
            return;
        }

        // Denomination legend tooltip
        if (isInside(mouseX, mouseY, x, y, denomW, STRIP_H)) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("Active Currency: " + data.currency().currencyName()).withStyle(ChatFormatting.GOLD));
            if (data.currency().customEnabled()) {
                tip.add(Component.literal("Rate: 1 Emerald = " + formatRate(data.currency().unitsPerEmerald())
                        + " " + data.currency().currencyName()).withStyle(ChatFormatting.GRAY));
            }
            for (CurrencyService.Denomination denom : data.currency().denominations()) {
                ItemStack stack = resolveItemStack(denom.itemId());
                tip.add(Component.literal("• " + stack.getHoverName().getString() + " = " + denom.value()
                        + " " + data.currency().currencyName()).withStyle(ChatFormatting.WHITE));
            }
            graphics.renderComponentTooltip(font, tip, mouseX, mouseY);
            return;
        }

        // Dish row tooltip
        int listX = leftPos + MARGIN + 4;
        int listY = topPos + LIST_Y + 4;
        int listW = GUI_WIDTH - MARGIN * 2 - 14;
        int endIndex = Math.min(visibleRows.size(), scrollOffset + VISIBLE_ROWS);
        for (int idx = scrollOffset; idx < endIndex; idx++) {
            int rowY = listY + (idx - scrollOffset) * ROW_H;
            if (!isInside(mouseX, mouseY, listX, rowY, listW, ROW_H - 1)) {
                continue;
            }
            // Don't show row tooltip when hovering the +/-/R edit buttons
            if (data.canEdit() && mouseX >= listX + listW - 49) {
                List<Component> btnTip = new ArrayList<>();
                btnTip.add(Component.literal("Click: ±1 base unit | Shift+Click: ±5").withStyle(ChatFormatting.GRAY));
                btnTip.add(Component.literal("↺ resets dish to fair default price").withStyle(ChatFormatting.DARK_GRAY));
                graphics.renderComponentTooltip(font, btnTip, mouseX, mouseY);
                return;
            }
            DisplayRow row = visibleRows.get(idx);
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal(row.displayName()).withStyle(ChatFormatting.GOLD));
            tip.add(Component.literal("Category: " + row.category().getDisplayName()).withStyle(ChatFormatting.GRAY));
            tip.add(Component.literal("Fair Base: " + data.currency().formatAmount(row.entry().fairBasePrice()))
                    .withStyle(ChatFormatting.GRAY));
            if (row.entry().hasCustomPrice()) {
                tip.add(Component.literal("Custom Base: " + data.currency().formatAmount(row.entry().customBasePrice()))
                        .withStyle(ChatFormatting.YELLOW));
            }
            int starBonus = Math.max(0, data.starRating() - 1) * RestaurantPricing.STAR_PRICE_STEP_PERCENT;
            if (starBonus > 0) {
                tip.add(Component.literal("Star Rating (" + data.starRating() + "★): +" + starBonus + "%")
                        .withStyle(ChatFormatting.AQUA));
            }
            if (livePriceMode && data.tipBonusPercent() > 0) {
                tip.add(Component.literal(data.conditionsLabel() + ": +" + data.tipBonusPercent() + "% tips")
                        .withStyle(ChatFormatting.AQUA));
            }
            if (data.discountPercent() > 0) {
                tip.add(Component.literal("Restaurant Discount: -" + data.discountPercent() + "%")
                        .withStyle(ChatFormatting.GREEN));
            }
            tip.add(Component.literal("Payout: " + data.currency().formatAmount(row.effectivePrice()))
                    .withStyle(ChatFormatting.WHITE));

            if (row.tier() == RestaurantPricing.PriceTier.OVERPRICED) {
                tip.add(Component.literal("Overpriced! Customers will complain & visit much less.")
                        .withStyle(ChatFormatting.RED));
            } else if (row.tier() == RestaurantPricing.PriceTier.HIGH) {
                tip.add(Component.literal("Pricey — customers may grumble and spawn less.")
                        .withStyle(ChatFormatting.GOLD));
            } else if (row.tier() == RestaurantPricing.PriceTier.GREAT_DEAL) {
                tip.add(Component.literal("Great Deal! Customers love this price.")
                        .withStyle(ChatFormatting.GREEN));
            }
            graphics.renderComponentTooltip(font, tip, mouseX, mouseY);
            return;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            // Check category tabs
            int startX = leftPos + MARGIN;
            int y = topPos + TABS_Y;
            int totalW = GUI_WIDTH - MARGIN * 2;
            int tabCount = MenuCategory.values().length + 1;
            int tabW = totalW / tabCount;
            for (int i = 0; i < tabCount; i++) {
                int tx = startX + i * tabW;
                int w = (i == tabCount - 1) ? (startX + totalW - tx) : (tabW - 1);
                if (isInside((int) mouseX, (int) mouseY, tx, y, w, TABS_H)) {
                    selectedCategory = i == 0 ? null : MenuCategory.values()[i - 1];
                    scrollOffset = 0;
                    rebuildRows();
                    return true;
                }
            }

            // Check per-row price edit buttons
            if (data.canEdit()) {
                int listX = leftPos + MARGIN + 4;
                int listY = topPos + LIST_Y + 4;
                int listW = GUI_WIDTH - MARGIN * 2 - 14;
                int endIndex = Math.min(visibleRows.size(), scrollOffset + VISIBLE_ROWS);
                int step = hasShiftDown() ? 5 : 1;

                for (int idx = scrollOffset; idx < endIndex; idx++) {
                    DisplayRow row = visibleRows.get(idx);
                    int btnY = listY + (idx - scrollOffset) * ROW_H + 3;
                    int minusX = listX + listW - 47;
                    int plusX = listX + listW - 31;
                    int resetX = listX + listW - 15;

                    if (isInside((int) mouseX, (int) mouseY, minusX, btnY, 14, 14)) {
                        int next = RestaurantPricing.clampCustomPrice(row.entry().configuredBasePrice() - step);
                        sendPricingUpdate(UpdateCashRegisterPricingPacket.Action.SET_ITEM_PRICE,
                                row.entry().itemId(), next);
                        return true;
                    }
                    if (isInside((int) mouseX, (int) mouseY, plusX, btnY, 14, 14)) {
                        int next = RestaurantPricing.clampCustomPrice(row.entry().configuredBasePrice() + step);
                        sendPricingUpdate(UpdateCashRegisterPricingPacket.Action.SET_ITEM_PRICE,
                                row.entry().itemId(), next);
                        return true;
                    }
                    if (row.entry().hasCustomPrice() && isInside((int) mouseX, (int) mouseY, resetX, btnY, 14, 14)) {
                        sendPricingUpdate(UpdateCashRegisterPricingPacket.Action.RESET_ITEM_PRICE,
                                row.entry().itemId(), 0);
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (visibleRows.size() > VISIBLE_ROWS) {
            int maxScroll = visibleRows.size() - VISIBLE_ROWS;
            int next = scrollOffset - (int) Math.signum(delta);
            scrollOffset = Math.max(0, Math.min(maxScroll, next));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void drawMiniButton(GuiGraphics graphics, int x, int y, int w, int h,
                                String label, boolean enabled, boolean hovered, boolean danger) {
        int border = 0xFF24170F;
        int fill;
        if (!enabled) {
            fill = 0xFF9C8B72;
        } else if (danger) {
            fill = hovered ? 0xFFC45A48 : 0xFF873A2E;
        } else {
            fill = hovered ? 0xFFA87545 : 0xFF6C492D;
        }
        graphics.fill(x, y, x + w, y + h, border);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        int textColor = enabled ? CodeGuiTheme.LIGHT_TEXT : 0xFF6F5F4A;
        int tx = x + (w - font.width(label)) / 2;
        int ty = y + (h - font.lineHeight) / 2 + 1;
        graphics.drawString(font, label, tx, ty, textColor, false);
    }

    private int countItemsForCategory(@Nullable MenuCategory category) {
        if (category == null) {
            return (int) data.menus().stream()
                    .flatMap(section -> section.items().stream())
                    .map(CashRegisterData.DishPriceEntry::itemId)
                    .distinct()
                    .count();
        }
        return data.menus().stream()
                .filter(section -> section.category() == category)
                .mapToInt(section -> section.items().size())
                .sum();
    }

    private static String shortCategoryLabel(@Nullable MenuCategory category) {
        if (category == null) {
            return "All";
        }
        return switch (category) {
            case MAIN_DISH -> "Main";
            case DRINK -> "Drink";
            case DESSERT -> "Dessert";
            case BREAKFAST -> "Breakf.";
            case APPETIZER -> "Appet.";
            case SPECIAL -> "Special";
        };
    }

    private static ItemStack resolveItemStack(String itemId) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        Item item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
        return item == null || item == Items.AIR ? new ItemStack(Items.EMERALD) : new ItemStack(item);
    }

    private static String formatRate(double rate) {
        if (Math.abs(rate - Math.rint(rate)) < 1e-6) {
            return Long.toString(Math.round(rate));
        }
        return String.format(java.util.Locale.ROOT, "%.2f", rate);
    }

    private static String compactNumber(int value) {
        if (value >= 10000) {
            return (value / 1000) + "k";
        }
        return Integer.toString(value);
    }

    private String trimText(String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int limit = Math.max(0, maxWidth - font.width(ellipsis));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (font.width(sb.toString() + c) > limit) {
                break;
            }
            sb.append(c);
        }
        return sb + ellipsis;
    }

    private static boolean isInside(int mouseX, int mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }
}
