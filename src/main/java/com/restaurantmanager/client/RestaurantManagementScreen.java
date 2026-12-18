package com.restaurantmanager.client;

import com.restaurantmanager.currency.CurrencyService;
import com.restaurantmanager.network.ModNetwork;
import com.restaurantmanager.network.packet.RenameRestaurantPacket;
import com.restaurantmanager.network.packet.RestaurantSetupActionPacket;
import com.restaurantmanager.network.packet.ToggleRestaurantOpenPacket;
import com.restaurantmanager.restaurant.MenuCategory;
import com.restaurantmanager.restaurant.RestaurantLayoutMode;
import com.restaurantmanager.restaurant.RestaurantServiceConditions;
import com.restaurantmanager.restaurant.RestaurantServiceRole;
import com.restaurantmanager.restaurant.RestaurantSetupActions;
import com.restaurantmanager.restaurant.RestaurantSetupStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public class RestaurantManagementScreen extends Screen {
    private static final int GUI_WIDTH = 340;
    private static final int GUI_HEIGHT = 240;
    private static final int MARGIN = 9;
    private static final int CARD_GAP = 4;
    private static final int CARD_HEIGHT = 28;
    private static final int CONDITIONS_BAR_Y = 69;
    private static final int CONDITIONS_BAR_HEIGHT = 16;
    private static final int OVERVIEW_FIRST_CARD_Y = 88;

    private static final int SETUP_PANEL_Y = 70;
    private static final int SETUP_PANEL_HEIGHT = 93;
    private static final int SETUP_LIST_ROW_HEIGHT = 18;
    private static final int SETUP_VISIBLE_ROWS = 4;

    private static final int OUTLINE = 0xFF000000;
    private static final int PANEL_SHADOW = 0xFF9C815D;
    private static final int PANEL_DARK_SHADOW = 0xFF5C4A36;
    private static final int MUTED_TEXT = 0xFF5F5F5F;
    private static final int VALUE_TEXT = 0xFF202020;
    private static final int WOOD_DARK = 0xFF4A2817;
    private static final int OPEN_GREEN = 0xFF39753B;
    private static final int CLOSED_RED = 0xFF8B3434;
    private static final int READY_TEXT = 0xFF236627;
    private static final int WARN_TEXT = 0xFF8F3424;
    private static final int RUSH_TEXT = 0xFF8C4E00;
    private static final int WEATHER_TEXT = 0xFF1F5D85;

    private static final ResourceLocation SIGN_ICON = icon("sign");
    private static final ResourceLocation MENUS_ICON = icon("menus");
    private static final ResourceLocation OWNER_ICON = icon("owner");
    private static final ResourceLocation STAR_ICON = icon("star");
    private static final ResourceLocation REPUTATION_ICON = icon("heart");
    private static final ResourceLocation GUESTS_ICON = icon("guests");
    private static final ResourceLocation EARNINGS_ICON = icon("coin");
    private static final ResourceLocation COMPLETED_ICON = icon("completed");
    private static final ResourceLocation FAILED_ICON = icon("failed");
    private static final ResourceLocation LOST_ICON = icon("lost");

    private final BlockPos signPos;
    private boolean open;
    private final String ownerName;
    private final int reputation;
    private final int starRating;
    private final int customersServed;
    private final int ordersCompleted;
    private final int ordersFailed;
    private final int customersLost;
    private final int moneyEarned;
    private final String[] menuTitles;
    private final int[] menuItemCounts;
    private final boolean canEdit;
    private final RestaurantSetupStatus setupStatus;
    private final RestaurantServiceConditions serviceConditions;
    private String restaurantName;
    private String feedbackMessage;
    private boolean feedbackSuccess;
    private boolean setupTab;
    private int selectedBindingIndex = -1;
    private int bindingScrollOffset = 0;

    private CrispEditBox nameBox;
    private ThemedButton overviewTabButton;
    private ThemedButton setupTabButton;
    private ThemedButton menusButton;
    private ThemedButton toggleOpenButton;
    private ThemedButton useManualButton;
    private ThemedButton redetectRoomButton;
    private ThemedButton highlightButton;
    private ThemedButton setPrimaryBellButton;
    private ThemedButton unregisterButton;
    private int leftPos;
    private int topPos;

    public RestaurantManagementScreen(BlockPos signPos, boolean open) {
        this(signPos, open, "Restaurant", "", 0, 1, 0, 0, 0, 0, 0, "", 0);
    }

    public RestaurantManagementScreen(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                      int customersServed, int ordersCompleted, int ordersFailed,
                                      int customersLost, int moneyEarned, String menuTitle, int menuItemCount) {
        this(signPos, open, name, ownerName, reputation, starRating, customersServed, ordersCompleted, ordersFailed,
                customersLost, moneyEarned, menuTitle, menuItemCount, null, null);
    }

    public RestaurantManagementScreen(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                      int customersServed, int ordersCompleted, int ordersFailed,
                                      int customersLost, int moneyEarned, String menuTitle, int menuItemCount,
                                      String[] menuTitles, int[] menuItemCounts) {
        this(signPos, open, name, ownerName, reputation, starRating, customersServed, ordersCompleted, ordersFailed,
                customersLost, moneyEarned, menuTitle, menuItemCount, menuTitles, menuItemCounts,
                true, false, "", true, RestaurantSetupStatus.empty());
    }

    public RestaurantManagementScreen(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                      int customersServed, int ordersCompleted, int ordersFailed,
                                      int customersLost, int moneyEarned, String menuTitle, int menuItemCount,
                                      String[] menuTitles, int[] menuItemCounts, boolean canEdit,
                                      boolean openSetupTab, String feedbackMessage, boolean feedbackSuccess,
                                      RestaurantSetupStatus setupStatus) {
        this(signPos, open, name, ownerName, reputation, starRating, customersServed, ordersCompleted, ordersFailed,
                customersLost, moneyEarned, menuTitle, menuItemCount, menuTitles, menuItemCounts, canEdit,
                openSetupTab, feedbackMessage, feedbackSuccess, setupStatus, RestaurantServiceConditions.normal());
    }

    public RestaurantManagementScreen(BlockPos signPos, boolean open, String name, String ownerName, int reputation, int starRating,
                                      int customersServed, int ordersCompleted, int ordersFailed,
                                      int customersLost, int moneyEarned, String menuTitle, int menuItemCount,
                                      String[] menuTitles, int[] menuItemCounts, boolean canEdit,
                                      boolean openSetupTab, String feedbackMessage, boolean feedbackSuccess,
                                      RestaurantSetupStatus setupStatus,
                                      RestaurantServiceConditions serviceConditions) {
        super(Component.literal("Restaurant Management"));
        this.signPos = signPos;
        this.open = open;
        this.ownerName = ownerName == null || ownerName.isBlank() ? "Unknown" : ownerName;
        this.reputation = reputation;
        this.starRating = starRating;
        this.customersServed = customersServed;
        this.ordersCompleted = ordersCompleted;
        this.ordersFailed = ordersFailed;
        this.customersLost = customersLost;
        this.moneyEarned = moneyEarned;
        this.menuTitles = normalizeTitles(menuTitles);
        this.menuItemCounts = normalizeCounts(menuItemCounts);
        if (menuTitles == null && this.menuTitles.length > 0 && menuTitle != null && !menuTitle.isBlank()) {
            this.menuTitles[0] = menuTitle;
        }
        if (menuItemCounts == null && this.menuItemCounts.length > 0) {
            this.menuItemCounts[0] = Math.max(0, menuItemCount);
        }
        this.restaurantName = name == null || name.isBlank() ? "Restaurant" : name;
        this.canEdit = canEdit;
        this.setupTab = openSetupTab;
        this.feedbackMessage = feedbackMessage == null ? "" : feedbackMessage;
        this.feedbackSuccess = feedbackSuccess;
        this.setupStatus = setupStatus == null ? RestaurantSetupStatus.empty() : setupStatus;
        this.serviceConditions = serviceConditions == null ? RestaurantServiceConditions.normal() : serviceConditions;
        if (!this.setupStatus.bindings().isEmpty()) {
            this.selectedBindingIndex = 0;
        }
    }

    @Override
    protected void init() {
        this.leftPos = (this.width - GUI_WIDTH) / 2;
        this.topPos = (this.height - GUI_HEIGHT) / 2;

        int headerWidth = GUI_WIDTH - MARGIN * 2;
        this.nameBox = new CrispEditBox(this.font, this.leftPos + 46, this.topPos + 21, headerWidth - 122, 21,
                Component.literal("Restaurant Name"), CodeGuiTheme.TEXT);
        this.nameBox.setValue(this.restaurantName);
        this.nameBox.setMaxLength(32);
        this.nameBox.setBordered(false);
        this.nameBox.setFocused(false);
        this.nameBox.setEditable(this.canEdit);
        this.addRenderableWidget(this.nameBox);

        int tabY = this.topPos + 50;
        this.overviewTabButton = this.addRenderableWidget(new ThemedButton(
                this.leftPos + MARGIN, tabY, 74, 16, Component.literal("Overview"),
                button -> switchTab(false)));
        this.setupTabButton = this.addRenderableWidget(new ThemedButton(
                this.leftPos + MARGIN + 78, tabY, 74, 16, Component.literal("Setup"),
                button -> switchTab(true)));

        int row1Y = this.topPos + 166;
        int row1Width = 105;
        this.useManualButton = this.addRenderableWidget(new ThemedButton(
                this.leftPos + MARGIN, row1Y, row1Width, 18, Component.literal("Use Manual Layout"),
                button -> sendSetupAction(RestaurantSetupActions.SetupAction.USE_MANUAL_LAYOUT, null, BlockPos.ZERO)));
        this.redetectRoomButton = this.addRenderableWidget(new ThemedButton(
                this.leftPos + MARGIN + row1Width + CARD_GAP, row1Y, row1Width, 18, Component.literal("Re-detect Room"),
                button -> sendSetupAction(RestaurantSetupActions.SetupAction.REDETECT_ROOM, null, BlockPos.ZERO)));
        this.highlightButton = this.addRenderableWidget(new ThemedButton(
                this.leftPos + MARGIN + (row1Width + CARD_GAP) * 2, row1Y, 104, 18, highlightLabel(),
                button -> toggleHighlights()));

        int row2Y = this.topPos + 187;
        int halfWidth = (GUI_WIDTH - MARGIN * 2 - CARD_GAP) / 2;
        this.setPrimaryBellButton = this.addRenderableWidget(new ThemedButton(
                this.leftPos + MARGIN, row2Y, halfWidth, 18, Component.literal("Set Primary Door Bell"),
                button -> setPrimarySelectedDoorBell()));
        this.unregisterButton = this.addRenderableWidget(new ThemedButton(
                this.leftPos + MARGIN + halfWidth + CARD_GAP, row2Y, halfWidth, 18, Component.literal("Unregister"),
                button -> unregisterSelectedBinding(), true));

        int buttonY = this.topPos + 211;
        int bottomWidth = 105;
        this.menusButton = this.addRenderableWidget(new ThemedButton(
                this.leftPos + MARGIN, buttonY, bottomWidth, 20, Component.literal("Menus"),
                button -> {
                    saveName();
                    this.minecraft.setScreen(new RestaurantMenuManagerScreen(this, this.signPos, this.menuTitles, this.menuItemCounts));
                }));
        this.toggleOpenButton = this.addRenderableWidget(new ThemedButton(
                this.leftPos + MARGIN + bottomWidth + CARD_GAP, buttonY, bottomWidth, 20, toggleLabel(),
                button -> {
                    saveName();
                    boolean requestedOpen = !this.open;
                    this.open = requestedOpen;
                    button.setMessage(toggleLabel());
                    ModNetwork.CHANNEL.sendToServer(new ToggleRestaurantOpenPacket(this.signPos, requestedOpen));
                }));
        this.addRenderableWidget(new ThemedButton(
                this.leftPos + MARGIN + (bottomWidth + CARD_GAP) * 2, buttonY, 104, 20,
                Component.literal("Done"), button -> this.onClose()));

        syncWidgetState();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        syncWidgetState();
        drawRaisedPanel(graphics, this.leftPos, this.topPos, GUI_WIDTH, GUI_HEIGHT);
        drawHeader(graphics);
        drawReadinessPill(graphics);
        if (this.setupTab) {
            drawSetupSection(graphics, mouseX, mouseY);
        } else {
            drawServiceConditionsBanner(graphics);
            drawStats(graphics);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        drawHoverTooltips(graphics, mouseX, mouseY);
    }

    private void drawHeader(GuiGraphics graphics) {
        int x = this.leftPos + MARGIN;
        int y = this.topPos + MARGIN;
        int width = GUI_WIDTH - MARGIN * 2;
        drawWoodPanel(graphics, x, y, width, 38);

        CodeGuiTheme.drawWoodIconBadge(graphics, x + 6, y + 8, 22);
        drawIcon(graphics, SIGN_ICON, x + 9, y + 11);

        graphics.drawString(this.font, Component.literal("RESTAURANT"), x + 35, y + 4, 0xFFFFD99A, false);
        CodeGuiTheme.drawInsetPanel(graphics, this.leftPos + 42, this.topPos + 19, width - 114, 24);
        drawStatusBadge(graphics, x + width - 72, y + 12, 66, 21);
    }

    private void drawReadinessPill(GuiGraphics graphics) {
        int x = this.leftPos + 165;
        int y = this.topPos + 50;
        int width = GUI_WIDTH - MARGIN - 165;
        CodeGuiTheme.drawInsetPanel(graphics, x, y, width, 16);

        String text;
        int color;
        if (!this.feedbackMessage.isBlank()) {
            text = this.feedbackMessage;
            color = this.feedbackSuccess ? READY_TEXT : WARN_TEXT;
        } else if (this.setupStatus.dineInReady() && this.setupStatus.takeoutReady()) {
            text = "Ready: Dine-in + Takeout";
            color = READY_TEXT;
        } else if (this.setupStatus.takeoutReady()) {
            text = "Ready: Takeout only";
            color = READY_TEXT;
        } else if (this.setupStatus.dineInReady()) {
            text = "Ready: Dine-in only";
            color = READY_TEXT;
        } else {
            text = "Setup incomplete";
            color = WARN_TEXT;
        }
        graphics.drawString(this.font, fitText(text, width - 10), x + 5, y + 4, color, false);
    }

    private void drawSectionTitle(GuiGraphics graphics, String title, int y) {
        int centerX = this.leftPos + GUI_WIDTH / 2;
        int titleWidth = this.font.width(title);
        int left = this.leftPos + MARGIN;
        int right = this.leftPos + GUI_WIDTH - MARGIN;
        int lineY = y + 4;
        graphics.fill(left, lineY, centerX - titleWidth / 2 - 7, lineY + 1, PANEL_SHADOW);
        graphics.fill(centerX + titleWidth / 2 + 7, lineY, right, lineY + 1, PANEL_SHADOW);
        graphics.drawString(this.font, Component.literal(title), centerX - titleWidth / 2, y, MUTED_TEXT, false);
    }

    private void drawServiceConditionsBanner(GuiGraphics graphics) {
        int x = this.leftPos + MARGIN;
        int y = this.topPos + CONDITIONS_BAR_Y;
        int width = GUI_WIDTH - MARGIN * 2;
        CodeGuiTheme.drawInsetPanel(graphics, x, y, width, CONDITIONS_BAR_HEIGHT);

        int accentColor;
        if (this.serviceConditions.hasOutdoorWeatherWarning()) {
            accentColor = WARN_TEXT;
        } else if (this.serviceConditions.period().isRushHour()) {
            accentColor = RUSH_TEXT;
        } else if (this.serviceConditions.weather().isAdverse()) {
            accentColor = WEATHER_TEXT;
        } else {
            accentColor = MUTED_TEXT;
        }

        graphics.fill(x + 5, y + 6, x + 9, y + 10, accentColor);

        String rightText = buildConditionsRightBadge();
        int rightWidth = rightText.isEmpty() ? 0 : this.font.width(rightText) + 10;
        String leftText = this.serviceConditions.shortStatusLabel();
        graphics.drawString(this.font, fitText(leftText, width - 16 - rightWidth), x + 13, y + 4, accentColor, false);

        if (!rightText.isEmpty()) {
            int rightColor = this.serviceConditions.hasOutdoorWeatherWarning()
                    ? WARN_TEXT
                    : (this.serviceConditions.tipBonusPercent() > 0 ? READY_TEXT : MUTED_TEXT);
            graphics.drawString(this.font, rightText, x + width - this.font.width(rightText) - 5, y + 4, rightColor, false);
        }
    }

    private String buildConditionsRightBadge() {
        List<String> parts = new ArrayList<>();
        if (this.serviceConditions.tipBonusPercent() > 0) {
            parts.add("+" + this.serviceConditions.tipBonusPercent() + "% tips");
        }
        if (this.serviceConditions.capBonus() > 0) {
            parts.add("+" + this.serviceConditions.capBonus() + " cap");
        }
        if (this.serviceConditions.weather().isAdverse() && this.serviceConditions.totalSeats() > 0) {
            parts.add(this.serviceConditions.shelteredSeats() + "/" + this.serviceConditions.totalSeats() + " covered");
        }
        return parts.isEmpty() ? "Standard rates" : String.join(" | ", parts);
    }

    private void drawStats(GuiGraphics graphics) {
        int contentX = this.leftPos + MARGIN;
        int contentWidth = GUI_WIDTH - MARGIN * 2;
        int halfWidth = (contentWidth - CARD_GAP) / 2;
        int row1 = this.topPos + OVERVIEW_FIRST_CARD_Y;
        int row2 = row1 + CARD_HEIGHT + 2;
        int row3 = row2 + CARD_HEIGHT + 2;
        int row4 = row3 + CARD_HEIGHT + 2;

        drawIconStatCard(graphics, contentX, row1, halfWidth, CARD_HEIGHT,
                MENUS_ICON, "Menus", menuSummary());
        drawIconStatCard(graphics, contentX + halfWidth + CARD_GAP, row1, halfWidth, CARD_HEIGHT,
                OWNER_ICON, "Owner", this.ownerName);

        drawIconStatCard(graphics, contentX, row2, halfWidth, CARD_HEIGHT,
                STAR_ICON, "Star rating", this.starRating + " / 5");
        drawReputationCard(graphics, contentX + halfWidth + CARD_GAP, row2, halfWidth, CARD_HEIGHT);

        drawIconStatCard(graphics, contentX, row3, halfWidth, CARD_HEIGHT,
                GUESTS_ICON, "Guests served", Integer.toString(this.customersServed));
        drawIconStatCard(graphics, contentX + halfWidth + CARD_GAP, row3, halfWidth, CARD_HEIGHT,
                EARNINGS_ICON, "Money earned", CurrencyService.formatEarnings(this.moneyEarned));

        int thirdWidth = (contentWidth - CARD_GAP * 2) / 3;
        drawCompactIconStatCard(graphics, contentX, row4, thirdWidth, CARD_HEIGHT,
                COMPLETED_ICON, "Completed", this.ordersCompleted);
        drawCompactIconStatCard(graphics, contentX + thirdWidth + CARD_GAP, row4, thirdWidth, CARD_HEIGHT,
                FAILED_ICON, "Failed", this.ordersFailed);
        drawCompactIconStatCard(graphics, contentX + (thirdWidth + CARD_GAP) * 2, row4,
                contentWidth - thirdWidth * 2 - CARD_GAP * 2, CARD_HEIGHT,
                LOST_ICON, "Lost", this.customersLost);
    }

    private void drawSetupSection(GuiGraphics graphics, int mouseX, int mouseY) {
        int leftX = this.leftPos + MARGIN;
        int panelY = this.topPos + SETUP_PANEL_Y;
        int panelWidth = (GUI_WIDTH - MARGIN * 2 - CARD_GAP) / 2;
        int rightX = leftX + panelWidth + CARD_GAP;

        CodeGuiTheme.drawInsetPanel(graphics, leftX, panelY, panelWidth, SETUP_PANEL_HEIGHT);
        int textX = leftX + 5;
        int lineY = panelY + 5;
        int maxTextWidth = panelWidth - 10;

        String modeText = this.setupStatus.layoutMode() == RestaurantLayoutMode.MANUAL ? "Manual" : "Room";
        String roomText = this.setupStatus.roomDetected()
                ? (this.setupStatus.roomSummary().isBlank() ? "Detected" : "Room " + this.setupStatus.roomSummary())
                : "Manual / none";
        String bellText = this.setupStatus.primaryDoorBell() == null
                ? "None"
                : formatPos(this.setupStatus.primaryDoorBell());

        drawDiagnosticLine(graphics, textX, lineY, maxTextWidth, "Mode: " + modeText, VALUE_TEXT);
        drawDiagnosticLine(graphics, textX, lineY + 10, maxTextWidth, "Room: " + roomText, VALUE_TEXT);
        drawDiagnosticLine(graphics, textX, lineY + 20, maxTextWidth, "Primary Bell: " + bellText, VALUE_TEXT);
        drawDiagnosticLine(graphics, textX, lineY + 30, maxTextWidth,
                "Bells: " + this.setupStatus.doorBellCount() + "  Registers: " + this.setupStatus.cashRegisterCount(),
                VALUE_TEXT);
        drawDiagnosticLine(graphics, textX, lineY + 40, maxTextWidth,
                "Seat Links: " + this.setupStatus.seatLinkCount() + "  Areas: " + this.setupStatus.restrictedAreaCount(),
                VALUE_TEXT);
        drawDiagnosticLine(graphics, textX, lineY + 50, maxTextWidth,
                "Dine-in: " + (this.setupStatus.dineInReady() ? "Ready" : "Not ready"),
                this.setupStatus.dineInReady() ? READY_TEXT : WARN_TEXT);
        drawDiagnosticLine(graphics, textX, lineY + 60, maxTextWidth,
                "Takeout: " + (this.setupStatus.takeoutReady() ? "Ready" : "Not ready"),
                this.setupStatus.takeoutReady() ? READY_TEXT : WARN_TEXT);
        drawDiagnosticLine(graphics, textX, lineY + 70, maxTextWidth,
                "Invalid Blocks: " + this.setupStatus.invalidBlockCount(),
                this.setupStatus.invalidBlockCount() > 0 ? WARN_TEXT : VALUE_TEXT);
        drawDiagnosticLine(graphics, textX, lineY + 80, maxTextWidth,
                this.canEdit
                        ? (this.setupStatus.layoutMode() == RestaurantLayoutMode.ROOM
                        ? "Room + tools supported"
                        : "Owner controls active")
                        : "Read-only (owner only)",
                this.canEdit ? MUTED_TEXT : WARN_TEXT);

        CodeGuiTheme.drawInsetPanel(graphics, rightX, panelY, panelWidth, SETUP_PANEL_HEIGHT);
        List<RestaurantSetupStatus.SetupBindingEntry> bindings = this.setupStatus.bindings();
        String listHeader = bindings.isEmpty()
                ? "Registered Blocks (0)"
                : "Registered (" + (this.bindingScrollOffset + 1) + "-"
                + Math.min(bindings.size(), this.bindingScrollOffset + SETUP_VISIBLE_ROWS)
                + "/" + bindings.size() + ")";
        graphics.drawString(this.font, fitText(listHeader, panelWidth - 10), rightX + 5, panelY + 5, MUTED_TEXT, false);

        if (bindings.isEmpty()) {
            graphics.drawString(this.font, fitText("No registered blocks yet.", panelWidth - 10),
                    rightX + 5, panelY + 22, MUTED_TEXT, false);
            graphics.drawString(this.font, fitText("Select sign with Register,", panelWidth - 10),
                    rightX + 5, panelY + 34, MUTED_TEXT, false);
            graphics.drawString(this.font, fitText("Door Bell, or Link Tool.", panelWidth - 10),
                    rightX + 5, panelY + 44, MUTED_TEXT, false);
            return;
        }

        int listX = rightX + 4;
        int listWidth = panelWidth - 8;
        int listTop = panelY + 17;
        for (int row = 0; row < SETUP_VISIBLE_ROWS; row++) {
            int index = this.bindingScrollOffset + row;
            if (index >= bindings.size()) {
                break;
            }
            RestaurantSetupStatus.SetupBindingEntry entry = bindings.get(index);
            int rowY = listTop + row * SETUP_LIST_ROW_HEIGHT;
            boolean selected = index == this.selectedBindingIndex;
            boolean hovered = isInside(mouseX, mouseY, listX, rowY, listWidth, SETUP_LIST_ROW_HEIGHT - 1);
            int fill = selected ? 0xFFC8B082 : (hovered ? 0xFFD9C398 : 0xFFE9D5AB);
            graphics.fill(listX, rowY, listX + listWidth, rowY + SETUP_LIST_ROW_HEIGHT - 1,
                    selected ? WOOD_DARK : PANEL_SHADOW);
            graphics.fill(listX + 1, rowY + 1, listX + listWidth - 1, rowY + SETUP_LIST_ROW_HEIGHT - 2, fill);

            String label = formatBindingRow(entry);
            int color = entry.issue().isInvalid() ? WARN_TEXT : VALUE_TEXT;
            graphics.drawString(this.font, fitText(label, listWidth - 6), listX + 3, rowY + 4, color, false);
        }
    }

    private void drawHoverTooltips(GuiGraphics graphics, int mouseX, int mouseY) {
        if (isInside(mouseX, mouseY, this.leftPos + 165, this.topPos + 50,
                GUI_WIDTH - MARGIN - 165, 16)) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(this.setupStatus.readinessSummary()));
            if (!this.feedbackMessage.isBlank()) {
                lines.add(Component.literal(this.feedbackMessage));
            }
            graphics.renderComponentTooltip(this.font, lines, mouseX, mouseY);
            return;
        }
        if (!this.setupTab && isInside(mouseX, mouseY, this.leftPos + MARGIN, this.topPos + CONDITIONS_BAR_Y,
                GUI_WIDTH - MARGIN * 2, CONDITIONS_BAR_HEIGHT)) {
            List<Component> lines = new ArrayList<>();
            for (String detail : this.serviceConditions.detailLines()) {
                lines.add(Component.literal(detail));
            }
            graphics.renderComponentTooltip(this.font, lines, mouseX, mouseY);
            return;
        }
        if (this.setupTab && !this.canEdit && (this.useManualButton.isMouseOver(mouseX, mouseY)
                || this.redetectRoomButton.isMouseOver(mouseX, mouseY)
                || this.setPrimaryBellButton.isMouseOver(mouseX, mouseY)
                || this.unregisterButton.isMouseOver(mouseX, mouseY)
                || this.toggleOpenButton.isMouseOver(mouseX, mouseY))) {
            graphics.renderTooltip(this.font,
                    Component.literal("Only the restaurant owner can change its setup."), mouseX, mouseY);
        }
    }

    private void drawDiagnosticLine(GuiGraphics graphics, int x, int y, int maxWidth, String text, int color) {
        graphics.drawString(this.font, fitText(text, maxWidth), x, y, color, false);
    }

    private String formatBindingRow(RestaurantSetupStatus.SetupBindingEntry entry) {
        String prefix = switch (entry.kind()) {
            case DOOR_BELL -> entry.primary() ? "[Bell*] " : "[Bell] ";
            case CASH_REGISTER -> "[Reg] ";
            case SEAT_LINK -> "[Seat] ";
            case RESTRICTED_AREA -> "[Area] ";
        };
        String suffix = entry.issue() == RestaurantSetupStatus.BindingIssue.VALID
                ? ""
                : " (" + entry.issue().label() + ")";
        if (entry.kind() == RestaurantSetupStatus.BindingKind.RESTRICTED_AREA) {
            return prefix + formatPos(entry.pos()) + ".." + formatPos(entry.secondaryPos()) + suffix;
        }
        return prefix + formatPos(entry.pos()) + suffix;
    }

    private void switchTab(boolean showSetup) {
        this.setupTab = showSetup;
        syncWidgetState();
    }

    private void syncWidgetState() {
        boolean overview = !this.setupTab;
        if (this.overviewTabButton != null) {
            this.overviewTabButton.active = this.setupTab;
        }
        if (this.setupTabButton != null) {
            this.setupTabButton.active = !this.setupTab;
        }
        if (this.toggleOpenButton != null) {
            this.toggleOpenButton.active = this.canEdit;
        }
        if (this.menusButton != null) {
            this.menusButton.active = this.canEdit;
        }

        RestaurantSetupStatus.SetupBindingEntry selected = getSelectedBinding();
        boolean hasSelectedDoorBell = selected != null
                && selected.kind() == RestaurantSetupStatus.BindingKind.DOOR_BELL
                && !selected.primary();

        if (this.useManualButton != null) {
            this.useManualButton.visible = this.setupTab;
            this.useManualButton.active = this.canEdit
                    && this.setupStatus.layoutMode() != RestaurantLayoutMode.MANUAL;
        }
        if (this.redetectRoomButton != null) {
            this.redetectRoomButton.visible = this.setupTab;
            this.redetectRoomButton.active = this.canEdit;
        }
        if (this.highlightButton != null) {
            this.highlightButton.visible = this.setupTab;
            this.highlightButton.setMessage(highlightLabel());
        }
        if (this.setPrimaryBellButton != null) {
            this.setPrimaryBellButton.visible = this.setupTab;
            this.setPrimaryBellButton.active = this.canEdit && hasSelectedDoorBell;
        }
        if (this.unregisterButton != null) {
            this.unregisterButton.visible = this.setupTab;
            this.unregisterButton.active = this.canEdit && selected != null;
        }
    }

    private RestaurantSetupStatus.SetupBindingEntry getSelectedBinding() {
        List<RestaurantSetupStatus.SetupBindingEntry> bindings = this.setupStatus.bindings();
        if (this.selectedBindingIndex < 0 || this.selectedBindingIndex >= bindings.size()) {
            return null;
        }
        return bindings.get(this.selectedBindingIndex);
    }

    private void sendSetupAction(RestaurantSetupActions.SetupAction action,
                                 RestaurantServiceRole role, BlockPos targetPos) {
        saveName();
        ModNetwork.CHANNEL.sendToServer(new RestaurantSetupActionPacket(this.signPos, action, role, targetPos));
    }

    private void setPrimarySelectedDoorBell() {
        RestaurantSetupStatus.SetupBindingEntry selected = getSelectedBinding();
        if (selected == null || selected.kind() != RestaurantSetupStatus.BindingKind.DOOR_BELL) {
            this.feedbackMessage = "Select a registered Door Bell first.";
            this.feedbackSuccess = false;
            return;
        }
        sendSetupAction(RestaurantSetupActions.SetupAction.SET_PRIMARY_DOOR_BELL,
                RestaurantServiceRole.DOOR_BELL, selected.pos());
    }

    private void unregisterSelectedBinding() {
        RestaurantSetupStatus.SetupBindingEntry selected = getSelectedBinding();
        if (selected == null) {
            this.feedbackMessage = "Select a registered block first.";
            this.feedbackSuccess = false;
            return;
        }
        if (selected.kind() == RestaurantSetupStatus.BindingKind.SEAT_LINK) {
            sendSetupAction(RestaurantSetupActions.SetupAction.UNREGISTER_SEAT_LINK, null, selected.pos());
        } else if (selected.kind() == RestaurantSetupStatus.BindingKind.RESTRICTED_AREA) {
            sendSetupAction(RestaurantSetupActions.SetupAction.UNREGISTER_RESTRICTED_AREA, null, selected.pos());
        } else {
            RestaurantServiceRole role = selected.kind() == RestaurantSetupStatus.BindingKind.DOOR_BELL
                    ? RestaurantServiceRole.DOOR_BELL
                    : RestaurantServiceRole.CASH_REGISTER;
            sendSetupAction(RestaurantSetupActions.SetupAction.UNREGISTER_SERVICE, role, selected.pos());
        }
    }

    private void toggleHighlights() {
        if (SeatingOutlines.isRestaurantHighlighted(this.signPos)) {
            SeatingOutlines.clearRestaurantHighlight();
            this.feedbackMessage = "Registered block highlights cleared.";
            this.feedbackSuccess = true;
            if (this.minecraft != null && this.minecraft.player != null) {
                this.minecraft.player.displayClientMessage(Component.literal(this.feedbackMessage), true);
            }
        } else {
            SeatingOutlines.activateRestaurantHighlight(this.signPos, this.setupStatus);
            this.feedbackMessage = "Highlighting registered blocks for 30s.";
            this.feedbackSuccess = true;
            if (this.minecraft != null && this.minecraft.player != null) {
                this.minecraft.player.displayClientMessage(
                        Component.literal("Highlighting registered blocks for 30s. Close screen to inspect."), true);
            }
        }
        syncWidgetState();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.setupTab && button == 0) {
            int leftX = this.leftPos + MARGIN;
            int panelWidth = (GUI_WIDTH - MARGIN * 2 - CARD_GAP) / 2;
            int rightX = leftX + panelWidth + CARD_GAP;
            int listX = rightX + 4;
            int listWidth = panelWidth - 8;
            int listTop = this.topPos + SETUP_PANEL_Y + 17;
            List<RestaurantSetupStatus.SetupBindingEntry> bindings = this.setupStatus.bindings();
            for (int row = 0; row < SETUP_VISIBLE_ROWS; row++) {
                int index = this.bindingScrollOffset + row;
                if (index >= bindings.size()) {
                    break;
                }
                int rowY = listTop + row * SETUP_LIST_ROW_HEIGHT;
                if (isInside(mouseX, mouseY, listX, rowY, listWidth, SETUP_LIST_ROW_HEIGHT - 1)) {
                    this.selectedBindingIndex = index;
                    syncWidgetState();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.setupTab) {
            int maxOffset = Math.max(0, this.setupStatus.bindings().size() - SETUP_VISIBLE_ROWS);
            if (maxOffset > 0) {
                int step = delta > 0 ? -1 : 1;
                this.bindingScrollOffset = Math.max(0, Math.min(maxOffset, this.bindingScrollOffset + step));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    private void drawIconStatCard(GuiGraphics graphics, int x, int y, int width, int height,
                                  ResourceLocation icon, String label, String value) {
        drawStatPanel(graphics, x, y, width, height);
        drawIconBadge(graphics, x + 4, y + 3);
        drawIcon(graphics, icon, x + 7, y + 6);
        graphics.drawString(this.font, fitText(label, width - 35), x + 32, y + 4, MUTED_TEXT, false);
        graphics.drawString(this.font, fitText(value, width - 35), x + 32, y + 15, VALUE_TEXT, false);
    }

    private void drawReputationCard(GuiGraphics graphics, int x, int y, int width, int height) {
        drawStatPanel(graphics, x, y, width, height);
        drawIconBadge(graphics, x + 4, y + 3);
        drawIcon(graphics, REPUTATION_ICON, x + 7, y + 6);
        graphics.drawString(this.font, fitText("Reputation: " + this.reputation, width - 38),
                x + 32, y + 4, MUTED_TEXT, false);

        int barX = x + 32;
        int barY = y + 16;
        int barWidth = width - 39;
        graphics.fill(barX, barY, barX + barWidth, barY + 7, OUTLINE);
        graphics.fill(barX + 1, barY + 1, barX + barWidth - 1, barY + 6, PANEL_DARK_SHADOW);
        int progressWidth = (int) ((barWidth - 2) * Math.min(1.0D, Math.max(0, this.reputation) / 1000.0D));
        if (progressWidth > 0) {
            graphics.fill(barX + 1, barY + 1, barX + 1 + progressWidth, barY + 6, 0xFF55AA22);
            graphics.fill(barX + 1, barY + 1, barX + 1 + progressWidth, barY + 3, 0xFF80D43A);
        }
    }

    private void drawCompactIconStatCard(GuiGraphics graphics, int x, int y, int width, int height,
                                         ResourceLocation icon, String label, int value) {
        drawStatPanel(graphics, x, y, width, height);
        drawIconBadge(graphics, x + 4, y + 3);
        drawIcon(graphics, icon, x + 7, y + 6);
        graphics.drawString(this.font, fitText(label, width - 34), x + 32, y + 4, MUTED_TEXT, false);
        graphics.drawString(this.font, Integer.toString(value), x + 32, y + 15, VALUE_TEXT, false);
    }

    private void drawIcon(GuiGraphics graphics, ResourceLocation icon, int x, int y) {
        graphics.blit(icon, x, y, 0, 0, 16, 16, 16, 16);
    }

    private void drawRaisedPanel(GuiGraphics graphics, int x, int y, int width, int height) {
        CodeGuiTheme.drawScreenPanel(graphics, x, y, width, height);
    }

    private void drawStatPanel(GuiGraphics graphics, int x, int y, int width, int height) {
        CodeGuiTheme.drawInsetPanel(graphics, x, y, width, height);
    }

    private void drawIconBadge(GuiGraphics graphics, int x, int y) {
        CodeGuiTheme.drawIconBadge(graphics, x, y, 22);
    }

    private void drawWoodPanel(GuiGraphics graphics, int x, int y, int width, int height) {
        CodeGuiTheme.drawWoodHeader(graphics, x, y, width, height);
    }

    private void drawStatusBadge(GuiGraphics graphics, int x, int y, int width, int height) {
        int color = this.open ? OPEN_GREEN : CLOSED_RED;
        graphics.fill(x, y, x + width, y + height, WOOD_DARK);
        graphics.fill(x + 2, y + 2, x + width - 2, y + height - 2, color);
        graphics.fill(x + 3, y + 3, x + width - 3, y + 5, brighten(color, 28));
        graphics.fill(x + 6, y + 8, x + 10, y + 12, this.open ? 0xFF83D275 : 0xFFE06A5E);
        String status = this.open ? "OPEN" : "CLOSED";
        graphics.drawString(this.font, Component.literal(status),
                x + width / 2 + 4 - this.font.width(status) / 2,
                y + (height - this.font.lineHeight) / 2, 0xFFFFFFFF, false);
    }

    private int brighten(int color, int amount) {
        int red = Math.min(255, ((color >> 16) & 255) + amount);
        int green = Math.min(255, ((color >> 8) & 255) + amount);
        int blue = Math.min(255, (color & 255) + amount);
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }

    private static ResourceLocation icon(String name) {
        return new ResourceLocation("restaurantmanager", "textures/gui/icons/" + name + ".png");
    }

    private Component toggleLabel() {
        return Component.literal(this.open ? "Close" : "Open");
    }

    private Component highlightLabel() {
        return Component.literal(SeatingOutlines.isRestaurantHighlighted(this.signPos)
                ? "Clear Highlights"
                : "Highlight Blocks");
    }

    private String menuSummary() {
        int menuCount = 0;
        int itemCount = 0;
        for (int i = 0; i < this.menuTitles.length; i++) {
            if (!this.menuTitles[i].isBlank() || this.menuItemCounts[i] > 0) {
                menuCount++;
            }
            itemCount += this.menuItemCounts[i];
        }
        String menus = menuCount == 1 ? " menu" : " menus";
        String items = itemCount == 1 ? " item" : " items";
        return menuCount + menus + " / " + itemCount + items;
    }

    private String fitText(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String suffix = "...";
        return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - this.font.width(suffix))) + suffix;
    }

    private static String formatPos(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    private static boolean isInside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    @Override
    public void onClose() {
        saveName();
        super.onClose();
    }

    private void saveName() {
        if (this.nameBox == null || !this.canEdit) {
            return;
        }
        String nextName = this.nameBox.getValue().isBlank() ? "Restaurant" : this.nameBox.getValue();
        if (!nextName.equals(this.restaurantName)) {
            this.restaurantName = nextName;
            ModNetwork.CHANNEL.sendToServer(new RenameRestaurantPacket(this.signPos, this.restaurantName));
        }
    }

    public BlockPos getSignPos() {
        return signPos;
    }

    public boolean isSetupTabActive() {
        return setupTab;
    }

    public void setMenuSummary(MenuCategory category, String title, int itemCount) {
        if (category == null) {
            return;
        }
        this.menuTitles[category.ordinal()] = title == null ? "" : title;
        this.menuItemCounts[category.ordinal()] = Math.max(0, itemCount);
    }

    public String[] copyMenuTitles() {
        return this.menuTitles.clone();
    }

    public int[] copyMenuItemCounts() {
        return this.menuItemCounts.clone();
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
            normalized[i] = counts != null && i < counts.length ? Math.max(0, counts[i]) : 0;
        }
        return normalized;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
