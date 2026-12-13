package com.restaurantmanager.client;

import com.restaurantmanager.food.FoodRegistryScanner;
import com.restaurantmanager.item.RestaurantMenuItem;
import com.restaurantmanager.network.ModNetwork;
import com.restaurantmanager.network.packet.SaveMenuItemPacket;
import com.restaurantmanager.network.packet.SaveRestaurantMenuPacket;
import com.restaurantmanager.restaurant.MenuCategory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MenuItemEditorScreen extends Screen {
    private static final ResourceLocation BACKGROUND =
            new ResourceLocation("restaurantmanager", "textures/gui/restaurant_menu_editor.png");
    private static final ResourceLocation SEARCH_ICON =
            new ResourceLocation("restaurantmanager", "textures/gui/search_icon.png");
    private static final int TEXTURE_SIZE = 256;
    private static final int SEARCH_ICON_TEXTURE_SIZE = 12;
    private static final int DARK_TEXT_COLOR = 0x2B2118;
    private static final int MUTED_TEXT_COLOR = 0x6F5538;
    private static final int DANGER_TEXT_COLOR = 0x9D1E16;
    private static final int HOVER_TINT = 0x33FFF8E6;
    private static final int SELECTED_ROW_TINT = 0x266A8D46;
    private static final int REMOVE_HOVER_TINT = 0x33C84B31;
    private static final int SCROLL_THUMB_FILL = 0xFFEEDEC8;
    private static final int SCROLL_THUMB_HOVER = 0xFFF5E8D5;
    private static final int SCROLL_THUMB_HIGHLIGHT = 0xFFFCF4E7;
    private static final int SCROLL_THUMB_SHADE = 0xFFB89F80;
    private static final int SCROLL_THUMB_CAP = 0xFF573E26;
    private static final int VISIBLE_ROWS = 6;

    // Exact 256x256 texture layout constants
    private static final int HEADER_X = 36;
    private static final int HEADER_Y = 11;
    private static final int HEADER_WIDTH = 184;
    private static final int HEADER_HEIGHT = 20;

    private static final int MENU_NAME_BOX_X = 26;
    private static final int MENU_NAME_BOX_Y = 34;
    private static final int MENU_NAME_BOX_WIDTH = 204;
    private static final int MENU_NAME_BOX_HEIGHT = 16;

    private static final int CATEGORY_LEFT_X = 58;
    private static final int CATEGORY_RIGHT_X = 182;
    private static final int CATEGORY_Y = 53;
    private static final int CATEGORY_BUTTON_SIZE = 16;
    private static final int CATEGORY_BOX_X = 77;
    private static final int CATEGORY_BOX_WIDTH = 102;
    private static final int CATEGORY_BOX_HEIGHT = 16;

    private static final int LEFT_PANE_X = 11;
    private static final int RIGHT_PANE_X = 130;
    private static final int PANE_Y = 71;
    private static final int PANE_WIDTH = 115;
    private static final int PANE_HEIGHT = 153;

    private static final int SEARCH_ICON_BOX_X = 15;
    private static final int SEARCH_ICON_X = 17;
    private static final int SEARCH_ICON_Y = 77;
    private static final int SEARCH_BAR_Y = 75;
    private static final int SEARCH_BAR_HEIGHT = 16;
    private static final int SEARCH_INPUT_X = 31;
    private static final int SEARCH_INPUT_WIDTH = 81;
    private static final int SEARCH_TEXT_X = 34;
    private static final int SEARCH_TEXT_WIDTH = 74;

    private static final int LIST_START_Y = 94;
    private static final int ROW_STRIDE = 21;
    private static final int ROW_INNER_HEIGHT = 20;
    private static final int FOOD_ROW_X = 16;
    private static final int SELECTED_ROW_X = 135;
    private static final int ROW_INNER_WIDTH = 95;
    private static final int FOOD_ICON_X = 18;
    private static final int SELECTED_ICON_X = 137;
    private static final int ICON_SLOT_OFFSET_Y = 2;
    private static final int ICON_SLOT_INNER_SIZE = 16;
    private static final int FOOD_TEXT_X = 37;
    private static final int FOOD_TEXT_WIDTH = 72;
    private static final int SELECTED_TEXT_X = 156;
    private static final int SELECTED_TEXT_WIDTH = 54;
    private static final int REMOVE_BUTTON_X = 212;
    private static final int REMOVE_BUTTON_OFFSET_Y = 2;
    private static final int REMOVE_BUTTON_SIZE = 16;

    private static final int LEFT_SCROLL_X = 115;
    private static final int RIGHT_SCROLL_X = 234;
    private static final int SCROLL_TRACK_Y = 94;
    private static final int SCROLL_TRACK_WIDTH = 6;
    private static final int SCROLL_TRACK_HEIGHT = 125;

    private static final int SAVE_X = 42;
    private static final int CANCEL_X = 130;
    private static final int ACTION_Y = 227;
    private static final int ACTION_WIDTH = 84;
    private static final int ACTION_HEIGHT = 18;

    private final InteractionHand hand;
    private final BlockPos restaurantSignPos;
    private final String initialTitle;
    private final List<ItemStack> foodCatalog = new ArrayList<>();
    private final List<ItemStack> filteredFoods = new ArrayList<>();
    private final List<ResourceLocation> selectedItems = new ArrayList<>();
    private MenuCategory category;
    private EditBox menuNameBox;
    private EditBox searchBox;
    private int leftPos;
    private int topPos;
    private int guiSize;
    private int foodScrollOffset;
    private int selectedScrollOffset;
    private int draggingScrollbar; // 0 = none, 1 = food, 2 = selected

    public MenuItemEditorScreen(InteractionHand hand, ItemStack stack) {
        super(Component.literal("Restaurant Menu"));
        this.hand = hand;
        this.restaurantSignPos = null;
        this.initialTitle = RestaurantMenuItem.getMenuTitle(stack);
        this.selectedItems.addAll(RestaurantMenuItem.getMenuItems(stack));
        this.category = RestaurantMenuItem.getMenuCategory(stack);
        loadFoodCatalog();
        updateFilteredFoods();
    }

    public MenuItemEditorScreen(BlockPos restaurantSignPos, String title, MenuCategory category, List<ResourceLocation> items) {
        super(Component.literal("Restaurant Menu"));
        this.hand = null;
        this.restaurantSignPos = restaurantSignPos;
        this.initialTitle = title == null ? "" : title;
        this.category = category == null ? MenuCategory.MAIN_DISH : category;
        if (items != null) {
            this.selectedItems.addAll(items);
        }
        loadFoodCatalog();
        updateFilteredFoods();
    }

    @Override
    protected void init() {
        this.guiSize = Math.min(TEXTURE_SIZE, Math.min(this.width - 8, this.height - 8));
        this.leftPos = (this.width - this.guiSize) / 2;
        this.topPos = (this.height - this.guiSize) / 2;

        String existingMenuName = this.menuNameBox != null ? this.menuNameBox.getValue() : this.initialTitle;
        String existingSearch = this.searchBox != null ? this.searchBox.getValue() : "";

        this.menuNameBox = new EditBox(this.font,
                textureX(MENU_NAME_BOX_X + 4), textureY(MENU_NAME_BOX_Y + 4),
                textureWidth(MENU_NAME_BOX_WIDTH - 8), textureHeight(MENU_NAME_BOX_HEIGHT - 4),
                Component.literal("Menu Name"));
        this.menuNameBox.setValue(existingMenuName);
        this.menuNameBox.setMaxLength(64);
        this.menuNameBox.setBordered(false);
        this.menuNameBox.setTextColor(DARK_TEXT_COLOR);
        this.menuNameBox.setTextColorUneditable(DARK_TEXT_COLOR);
        this.addRenderableWidget(this.menuNameBox);

        this.searchBox = new EditBox(this.font,
                textureX(SEARCH_TEXT_X), textureY(SEARCH_BAR_Y + 4),
                textureWidth(SEARCH_TEXT_WIDTH), textureHeight(SEARCH_BAR_HEIGHT - 4),
                Component.literal("Search Foods"));
        this.searchBox.setValue(existingSearch);
        this.searchBox.setMaxLength(64);
        this.searchBox.setBordered(false);
        this.searchBox.setTextColor(DARK_TEXT_COLOR);
        this.searchBox.setTextColorUneditable(DARK_TEXT_COLOR);
        this.searchBox.setResponder(value -> {
            this.foodScrollOffset = 0;
            updateFilteredFoods();
        });
        this.addRenderableWidget(this.searchBox);

        clampScrollOffsets();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        graphics.blit(BACKGROUND, this.leftPos, this.topPos, this.guiSize, this.guiSize,
                0.0F, 0.0F, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE);

        drawCenteredDark(graphics, "Restaurant",
                textureX(HEADER_X) + textureWidth(HEADER_WIDTH) / 2,
                centeredTextY(textureY(HEADER_Y), textureHeight(HEADER_HEIGHT)));

        drawEditableCenteredDark(graphics, this.menuNameBox,
                textureX(MENU_NAME_BOX_X) + textureWidth(MENU_NAME_BOX_WIDTH) / 2,
                centeredTextY(textureY(MENU_NAME_BOX_Y), textureHeight(MENU_NAME_BOX_HEIGHT)),
                textureWidth(MENU_NAME_BOX_WIDTH - 10));

        drawCenteredDark(graphics, this.category.getDisplayName(),
                textureX(CATEGORY_BOX_X) + textureWidth(CATEGORY_BOX_WIDTH) / 2,
                centeredTextY(textureY(CATEGORY_Y), textureHeight(CATEGORY_BOX_HEIGHT)));

        renderArrowHover(graphics, textureX(CATEGORY_LEFT_X), textureY(CATEGORY_Y), mouseX, mouseY);
        renderArrowHover(graphics, textureX(CATEGORY_RIGHT_X), textureY(CATEGORY_Y), mouseX, mouseY);

        drawSearchIcon(graphics, textureX(SEARCH_ICON_X), textureY(SEARCH_ICON_Y),
                textureWidth(SEARCH_ICON_TEXTURE_SIZE), textureHeight(SEARCH_ICON_TEXTURE_SIZE));
        drawEditableFittedDark(graphics, this.searchBox,
                textureX(SEARCH_TEXT_X),
                centeredTextY(textureY(SEARCH_BAR_Y), textureHeight(SEARCH_BAR_HEIGHT)),
                textureWidth(SEARCH_TEXT_WIDTH), "Search");

        drawSelectedHeader(graphics);

        ItemStack hoveredFood = renderFoodCatalog(graphics, mouseX, mouseY);
        ItemStack hoveredSelected = renderSelectedItems(graphics, mouseX, mouseY);

        renderScrollbar(graphics, LEFT_SCROLL_X, this.filteredFoods.size(), this.foodScrollOffset,
                getMaxFoodScroll(), mouseX, mouseY, this.draggingScrollbar == 1);
        renderScrollbar(graphics, RIGHT_SCROLL_X, this.selectedItems.size(), this.selectedScrollOffset,
                getMaxSelectedScroll(), mouseX, mouseY, this.draggingScrollbar == 2);

        renderActionLabel(graphics, textureX(SAVE_X), textureY(ACTION_Y),
                textureWidth(ACTION_WIDTH), textureHeight(ACTION_HEIGHT), "Save", mouseX, mouseY);
        renderActionLabel(graphics, textureX(CANCEL_X), textureY(ACTION_Y),
                textureWidth(ACTION_WIDTH), textureHeight(ACTION_HEIGHT), "Cancel", mouseX, mouseY);

        ItemStack hoveredTooltip = !hoveredSelected.isEmpty() ? hoveredSelected : hoveredFood;
        if (!hoveredTooltip.isEmpty()) {
            graphics.renderTooltip(this.font, hoveredTooltip, mouseX, mouseY);
        }
    }

    private void drawSelectedHeader(GuiGraphics graphics) {
        String label = this.selectedItems.isEmpty()
                ? "Selected"
                : "Selected (" + this.selectedItems.size() + ")";
        drawCentered(graphics, label,
                textureX(SELECTED_ROW_X) + textureWidth(ROW_INNER_WIDTH) / 2,
                centeredTextY(textureY(SEARCH_BAR_Y), textureHeight(SEARCH_BAR_HEIGHT)),
                MUTED_TEXT_COLOR);
    }

    private ItemStack renderFoodCatalog(GuiGraphics graphics, int mouseX, int mouseY) {
        ItemStack hovered = ItemStack.EMPTY;
        int rowX = textureX(FOOD_ROW_X);
        int rowW = textureWidth(ROW_INNER_WIDTH);
        int rowH = textureHeight(ROW_INNER_HEIGHT);
        int iconX = textureX(FOOD_ICON_X);
        int iconSize = textureWidth(ICON_SLOT_INNER_SIZE);
        int textX = textureX(FOOD_TEXT_X);
        int textW = textureWidth(FOOD_TEXT_WIDTH);

        int end = Math.min(this.filteredFoods.size(), this.foodScrollOffset + VISIBLE_ROWS);
        for (int i = this.foodScrollOffset; i < end; i++) {
            int row = i - this.foodScrollOffset;
            int rowTopTexY = LIST_START_Y + row * ROW_STRIDE;
            int rowY = textureY(rowTopTexY);
            ItemStack stack = this.filteredFoods.get(i);
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            boolean alreadySelected = id != null && this.selectedItems.contains(id);
            boolean hoveredRow = isInside(mouseX, mouseY, rowX, rowY, rowW, rowH);
            if (alreadySelected) {
                graphics.fill(rowX, rowY, rowX + rowW, rowY + rowH, SELECTED_ROW_TINT);
            }
            if (hoveredRow) {
                graphics.fill(rowX, rowY, rowX + rowW, rowY + rowH, HOVER_TINT);
                hovered = stack;
            }
            int iconY = textureY(rowTopTexY + ICON_SLOT_OFFSET_Y);
            renderSlotItem(graphics, stack, iconX, iconY, iconSize);
            drawFittedDark(graphics, stack.getHoverName().getString(), textX, centeredTextY(rowY, rowH), textW);
        }
        if (this.filteredFoods.isEmpty()) {
            drawCentered(graphics, "No foods found",
                    rowX + rowW / 2, textureY(152), MUTED_TEXT_COLOR);
        }
        return hovered;
    }

    private ItemStack renderSelectedItems(GuiGraphics graphics, int mouseX, int mouseY) {
        ItemStack hovered = ItemStack.EMPTY;
        int rowX = textureX(SELECTED_ROW_X);
        int rowW = textureWidth(ROW_INNER_WIDTH);
        int rowH = textureHeight(ROW_INNER_HEIGHT);
        int iconX = textureX(SELECTED_ICON_X);
        int iconSize = textureWidth(ICON_SLOT_INNER_SIZE);
        int textX = textureX(SELECTED_TEXT_X);
        int textW = textureWidth(SELECTED_TEXT_WIDTH);
        int removeX = textureX(REMOVE_BUTTON_X);
        int removeSize = textureWidth(REMOVE_BUTTON_SIZE);

        int end = Math.min(this.selectedItems.size(), this.selectedScrollOffset + VISIBLE_ROWS);
        for (int i = this.selectedScrollOffset; i < end; i++) {
            int row = i - this.selectedScrollOffset;
            int rowTopTexY = LIST_START_Y + row * ROW_STRIDE;
            int rowY = textureY(rowTopTexY);
            ItemStack stack = stackForId(this.selectedItems.get(i));
            int removeY = textureY(rowTopTexY + REMOVE_BUTTON_OFFSET_Y);
            boolean hoveredRemove = isInside(mouseX, mouseY, removeX, removeY, removeSize, removeSize);
            boolean hoveredRow = isInside(mouseX, mouseY, rowX, rowY, rowW, rowH);
            if (hoveredRow && !hoveredRemove) {
                graphics.fill(rowX, rowY, rowX + rowW, rowY + rowH, HOVER_TINT);
                hovered = stack;
            }
            int iconY = textureY(rowTopTexY + ICON_SLOT_OFFSET_Y);
            if (!stack.isEmpty()) {
                renderSlotItem(graphics, stack, iconX, iconY, iconSize);
                drawFittedDark(graphics, stack.getHoverName().getString(), textX, centeredTextY(rowY, rowH), textW);
            } else {
                drawFittedDark(graphics, this.selectedItems.get(i).toString(), textX, centeredTextY(rowY, rowH), textW);
            }
            if (hoveredRemove) {
                graphics.fill(removeX + 1, removeY + 1, removeX + removeSize - 1, removeY + removeSize - 1, REMOVE_HOVER_TINT);
            }
            drawCentered(graphics, "X", removeX + removeSize / 2,
                    centeredTextY(removeY, removeSize), DANGER_TEXT_COLOR);
        }
        if (this.selectedItems.isEmpty()) {
            drawCentered(graphics, "No items",
                    rowX + rowW / 2, textureY(152), MUTED_TEXT_COLOR);
        }
        return hovered;
    }

    private void renderScrollbar(GuiGraphics graphics, int trackTexX, int totalItems, int scrollOffset,
                                 int maxScroll, int mouseX, int mouseY, boolean dragging) {
        int trackX = textureX(trackTexX);
        int trackY = textureY(SCROLL_TRACK_Y);
        int trackW = Math.max(3, textureWidth(SCROLL_TRACK_WIDTH));
        int trackH = textureHeight(SCROLL_TRACK_HEIGHT);

        int thumbH = maxScroll <= 0
                ? trackH
                : Math.max(Math.max(12, textureHeight(18)), trackH * VISIBLE_ROWS / Math.max(VISIBLE_ROWS, totalItems));
        int thumbTravel = Math.max(0, trackH - thumbH);
        int thumbY = maxScroll <= 0 ? trackY : trackY + scrollOffset * thumbTravel / maxScroll;

        boolean hovered = dragging || isInside(mouseX, mouseY, trackX, thumbY, trackW, thumbH);
        int fill = hovered ? SCROLL_THUMB_HOVER : SCROLL_THUMB_FILL;

        graphics.fill(trackX, thumbY, trackX + trackW, thumbY + thumbH, fill);
        graphics.fill(trackX, thumbY, trackX + 1, thumbY + thumbH, SCROLL_THUMB_HIGHLIGHT);
        graphics.fill(trackX + trackW - 1, thumbY, trackX + trackW, thumbY + thumbH, SCROLL_THUMB_SHADE);

        int topHighlightY = thumbY > trackY ? thumbY + 1 : thumbY;
        int bottomShadeY = thumbY + thumbH < trackY + trackH ? thumbY + thumbH - 2 : thumbY + thumbH - 1;
        graphics.fill(trackX, topHighlightY, trackX + trackW - 1, topHighlightY + 1, SCROLL_THUMB_HIGHLIGHT);
        graphics.fill(trackX + 1, bottomShadeY, trackX + trackW, bottomShadeY + 1, SCROLL_THUMB_SHADE);

        if (thumbY > trackY) {
            graphics.fill(trackX, thumbY, trackX + trackW, thumbY + 1, SCROLL_THUMB_CAP);
        }
        if (thumbY + thumbH < trackY + trackH) {
            graphics.fill(trackX, thumbY + thumbH - 1, trackX + trackW, thumbY + thumbH, SCROLL_THUMB_CAP);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && isInside(mouseX, mouseY,
                textureX(MENU_NAME_BOX_X), textureY(MENU_NAME_BOX_Y),
                textureWidth(MENU_NAME_BOX_WIDTH), textureHeight(MENU_NAME_BOX_HEIGHT))) {
            this.menuNameBox.setFocused(true);
            this.searchBox.setFocused(false);
            this.setFocused(this.menuNameBox);
            return true;
        }
        if (button == 0 && isInside(mouseX, mouseY,
                textureX(SEARCH_ICON_BOX_X), textureY(SEARCH_BAR_Y),
                textureWidth(SEARCH_INPUT_X + SEARCH_INPUT_WIDTH - SEARCH_ICON_BOX_X),
                textureHeight(SEARCH_BAR_HEIGHT))) {
            this.menuNameBox.setFocused(false);
            this.searchBox.setFocused(true);
            this.setFocused(this.searchBox);
            return true;
        }

        // Clicking elsewhere clears text field focus
        this.menuNameBox.setFocused(false);
        this.searchBox.setFocused(false);
        this.setFocused(null);

        if (button == 0 && isInside(mouseX, mouseY,
                textureX(LEFT_SCROLL_X - 1), textureY(SCROLL_TRACK_Y),
                textureWidth(SCROLL_TRACK_WIDTH + 2), textureHeight(SCROLL_TRACK_HEIGHT))) {
            this.draggingScrollbar = 1;
            updateScrollFromMouse(mouseY, true);
            return true;
        }
        if (button == 0 && isInside(mouseX, mouseY,
                textureX(RIGHT_SCROLL_X - 1), textureY(SCROLL_TRACK_Y),
                textureWidth(SCROLL_TRACK_WIDTH + 2), textureHeight(SCROLL_TRACK_HEIGHT))) {
            this.draggingScrollbar = 2;
            updateScrollFromMouse(mouseY, false);
            return true;
        }
        if (isInside(mouseX, mouseY, textureX(CATEGORY_LEFT_X), textureY(CATEGORY_Y),
                textureWidth(CATEGORY_BUTTON_SIZE), textureHeight(CATEGORY_BUTTON_SIZE))) {
            cycleCategory(-1);
            return true;
        }
        if (isInside(mouseX, mouseY, textureX(CATEGORY_RIGHT_X), textureY(CATEGORY_Y),
                textureWidth(CATEGORY_BUTTON_SIZE), textureHeight(CATEGORY_BUTTON_SIZE))) {
            cycleCategory(1);
            return true;
        }
        if (isInside(mouseX, mouseY, textureX(SAVE_X), textureY(ACTION_Y),
                textureWidth(ACTION_WIDTH), textureHeight(ACTION_HEIGHT))) {
            saveMenu();
            this.onClose();
            return true;
        }
        if (isInside(mouseX, mouseY, textureX(CANCEL_X), textureY(ACTION_Y),
                textureWidth(ACTION_WIDTH), textureHeight(ACTION_HEIGHT))) {
            this.onClose();
            return true;
        }
        if (handleFoodCatalogClick(mouseX, mouseY)) {
            return true;
        }
        if (handleSelectedItemsClick(mouseX, mouseY)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.draggingScrollbar == 1) {
            updateScrollFromMouse(mouseY, true);
            return true;
        }
        if (this.draggingScrollbar == 2) {
            updateScrollFromMouse(mouseY, false);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.draggingScrollbar != 0) {
            this.draggingScrollbar = 0;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void updateScrollFromMouse(double mouseY, boolean foodList) {
        int maxScroll = foodList ? getMaxFoodScroll() : getMaxSelectedScroll();
        if (maxScroll <= 0) {
            return;
        }
        int trackY = textureY(SCROLL_TRACK_Y);
        int trackH = Math.max(1, textureHeight(SCROLL_TRACK_HEIGHT));
        double fraction = Mth.clamp((mouseY - trackY) / trackH, 0.0D, 1.0D);
        int offset = Mth.clamp((int) Math.round(fraction * maxScroll), 0, maxScroll);
        if (foodList) {
            this.foodScrollOffset = offset;
        } else {
            this.selectedScrollOffset = offset;
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.menuNameBox.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER
                || keyCode == GLFW.GLFW_KEY_ESCAPE)) {
            this.menuNameBox.setFocused(false);
            this.setFocused(null);
            return true;
        }
        if (this.searchBox.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER
                || keyCode == GLFW.GLFW_KEY_ESCAPE)) {
            this.searchBox.setFocused(false);
            this.setFocused(null);
            return true;
        }
        if (this.menuNameBox.keyPressed(keyCode, scanCode, modifiers) || this.menuNameBox.canConsumeInput()) {
            return true;
        }
        if (this.searchBox.keyPressed(keyCode, scanCode, modifiers) || this.searchBox.canConsumeInput()) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.menuNameBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        if (this.searchBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (isInside(mouseX, mouseY, textureX(LEFT_PANE_X), textureY(PANE_Y),
                textureWidth(PANE_WIDTH), textureHeight(PANE_HEIGHT))) {
            this.foodScrollOffset = scroll(this.foodScrollOffset, getMaxFoodScroll(), delta);
            return true;
        }
        if (isInside(mouseX, mouseY, textureX(RIGHT_PANE_X), textureY(PANE_Y),
                textureWidth(PANE_WIDTH), textureHeight(PANE_HEIGHT))) {
            this.selectedScrollOffset = scroll(this.selectedScrollOffset, getMaxSelectedScroll(), delta);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    private boolean handleFoodCatalogClick(double mouseX, double mouseY) {
        int rowX = textureX(FOOD_ROW_X);
        int rowW = textureWidth(ROW_INNER_WIDTH);
        int rowH = textureHeight(ROW_INNER_HEIGHT);
        for (int row = 0; row < VISIBLE_ROWS; row++) {
            int index = this.foodScrollOffset + row;
            if (index >= this.filteredFoods.size()) {
                break;
            }
            int rowY = textureY(LIST_START_Y + row * ROW_STRIDE);
            if (isInside(mouseX, mouseY, rowX, rowY, rowW, rowH)) {
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(this.filteredFoods.get(index).getItem());
                if (id != null && !this.selectedItems.contains(id)) {
                    this.selectedItems.add(id);
                    this.selectedScrollOffset = getMaxSelectedScroll();
                }
                return true;
            }
        }
        return false;
    }

    private boolean handleSelectedItemsClick(double mouseX, double mouseY) {
        int removeX = textureX(REMOVE_BUTTON_X);
        int removeSize = textureWidth(REMOVE_BUTTON_SIZE);
        for (int row = 0; row < VISIBLE_ROWS; row++) {
            int index = this.selectedScrollOffset + row;
            if (index >= this.selectedItems.size()) {
                break;
            }
            int removeY = textureY(LIST_START_Y + row * ROW_STRIDE + REMOVE_BUTTON_OFFSET_Y);
            if (isInside(mouseX, mouseY, removeX, removeY, removeSize, removeSize)) {
                this.selectedItems.remove(index);
                this.selectedScrollOffset = Math.min(this.selectedScrollOffset, getMaxSelectedScroll());
                return true;
            }
        }
        return false;
    }

    private void loadFoodCatalog() {
        if (!FoodRegistryScanner.hasEdibleFoods()) {
            FoodRegistryScanner.scanEdibleFoods();
        }
        this.foodCatalog.clear();
        for (Item item : FoodRegistryScanner.getEdibleItems()) {
            this.foodCatalog.add(new ItemStack(item));
        }
    }

    private void updateFilteredFoods() {
        String query = this.searchBox == null ? "" : this.searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        this.filteredFoods.clear();
        for (ItemStack stack : this.foodCatalog) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            String itemId = id == null ? "" : id.toString().toLowerCase(Locale.ROOT);
            String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
            if (query.isEmpty() || name.contains(query) || itemId.contains(query)) {
                this.filteredFoods.add(stack);
            }
        }
        clampScrollOffsets();
    }

    private void saveMenu() {
        if (this.restaurantSignPos != null) {
            ModNetwork.CHANNEL.sendToServer(new SaveRestaurantMenuPacket(this.restaurantSignPos,
                    this.menuNameBox.getValue(), this.category, this.selectedItems));
            return;
        }
        ModNetwork.CHANNEL.sendToServer(new SaveMenuItemPacket(this.hand, this.menuNameBox.getValue(), this.category, this.selectedItems));
    }

    private void cycleCategory(int direction) {
        MenuCategory[] categories = MenuCategory.values();
        int index = (this.category.ordinal() + direction) % categories.length;
        if (index < 0) {
            index += categories.length;
        }
        this.category = categories[index];
    }

    private ItemStack stackForId(ResourceLocation id) {
        Item item = ForgeRegistries.ITEMS.getValue(id);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    private int scroll(int offset, int maxOffset, double delta) {
        if (delta < 0) {
            return Math.min(maxOffset, offset + 1);
        }
        if (delta > 0) {
            return Math.max(0, offset - 1);
        }
        return offset;
    }

    private void clampScrollOffsets() {
        this.foodScrollOffset = Math.min(this.foodScrollOffset, getMaxFoodScroll());
        this.selectedScrollOffset = Math.min(this.selectedScrollOffset, getMaxSelectedScroll());
    }

    private int getMaxFoodScroll() {
        return Math.max(0, this.filteredFoods.size() - VISIBLE_ROWS);
    }

    private int getMaxSelectedScroll() {
        return Math.max(0, this.selectedItems.size() - VISIBLE_ROWS);
    }

    private void renderActionLabel(GuiGraphics graphics, int x, int y, int width, int height, String label, int mouseX, int mouseY) {
        if (isInside(mouseX, mouseY, x, y, width, height)) {
            graphics.fill(x + 2, y + 2, x + width - 2, y + height - 2, HOVER_TINT);
        }
        drawCenteredDark(graphics, label, x + width / 2, centeredTextY(y, height));
    }

    private void renderArrowHover(GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        int size = textureWidth(CATEGORY_BUTTON_SIZE);
        if (isInside(mouseX, mouseY, x, y, size, size)) {
            graphics.fill(x + 2, y + 2, x + size - 2, y + size - 2, HOVER_TINT);
        }
    }

    private void drawFittedDark(GuiGraphics graphics, String text, int x, int y, int maxWidth) {
        if (maxWidth <= 0) {
            return;
        }
        String fitted = text;
        if (this.font.width(fitted) > maxWidth) {
            fitted = this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - this.font.width("..."))) + "...";
        }
        graphics.drawString(this.font, Component.literal(fitted), x, y, DARK_TEXT_COLOR, false);
    }

    private void renderSlotItem(GuiGraphics graphics, ItemStack stack, int slotX, int slotY, int slotSize) {
        if (slotSize == 16) {
            graphics.renderItem(stack, slotX, slotY);
            graphics.renderItemDecorations(this.font, stack, slotX, slotY);
            return;
        }
        float scale = slotSize / 16.0F;
        graphics.pose().pushPose();
        graphics.pose().translate(slotX, slotY, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.renderItem(stack, 0, 0);
        graphics.renderItemDecorations(this.font, stack, 0, 0);
        graphics.pose().popPose();
    }

    private void drawSearchIcon(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.blit(SEARCH_ICON, x, y, width, height, 0.0F, 0.0F,
                SEARCH_ICON_TEXTURE_SIZE, SEARCH_ICON_TEXTURE_SIZE,
                SEARCH_ICON_TEXTURE_SIZE, SEARCH_ICON_TEXTURE_SIZE);
    }

    private void drawEditableCenteredDark(GuiGraphics graphics, EditBox box, int centerX, int y, int maxWidth) {
        String value = box.getValue();
        String text = value.isEmpty() && !box.isFocused() ? "Menu Name" : value;
        if (box.isFocused() && (System.currentTimeMillis() / 500L) % 2L == 0L) {
            text += "_";
        }
        if (this.font.width(text) > maxWidth) {
            text = this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - this.font.width("..."))) + "...";
        }
        drawCentered(graphics, text, centerX, y, value.isEmpty() ? MUTED_TEXT_COLOR : DARK_TEXT_COLOR);
    }

    private void drawEditableFittedDark(GuiGraphics graphics, EditBox box, int x, int y, int maxWidth, String placeholder) {
        String value = box.getValue();
        String text = value.isEmpty() && !box.isFocused() ? placeholder : value;
        if (box.isFocused() && (System.currentTimeMillis() / 500L) % 2L == 0L) {
            text += "_";
        }
        if (this.font.width(text) > maxWidth) {
            text = this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - this.font.width("..."))) + "...";
        }
        graphics.drawString(this.font, Component.literal(text), x, y, value.isEmpty() ? MUTED_TEXT_COLOR : DARK_TEXT_COLOR, false);
    }

    private int centeredTextY(int boxY, int boxHeight) {
        return boxY + (boxHeight - this.font.lineHeight) / 2 + 1;
    }

    private void drawCenteredDark(GuiGraphics graphics, String text, int centerX, int y) {
        drawCentered(graphics, text, centerX, y, DARK_TEXT_COLOR);
    }

    private void drawCentered(GuiGraphics graphics, String text, int centerX, int y, int color) {
        graphics.drawString(this.font, Component.literal(text), centerX - this.font.width(text) / 2, y, color, false);
    }

    private int textureX(int textureX) {
        return this.leftPos + textureX * this.guiSize / TEXTURE_SIZE;
    }

    private int textureY(int textureY) {
        return this.topPos + textureY * this.guiSize / TEXTURE_SIZE;
    }

    private int textureWidth(int textureWidth) {
        return textureWidth * this.guiSize / TEXTURE_SIZE;
    }

    private int textureHeight(int textureHeight) {
        return textureHeight * this.guiSize / TEXTURE_SIZE;
    }

    private boolean isInside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
