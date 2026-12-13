package com.restaurantmanager.item;

import com.restaurantmanager.block.RestaurantSignBlockEntity;
import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantManager;
import com.restaurantmanager.seating.MarkType;
import com.restaurantmanager.seating.MarkedPoint;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import com.restaurantmanager.seating.SeatingMarkSavedData;
import com.restaurantmanager.setup.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Restaurant-aware seating tool. It never registers service or restricted-area markers. */
public class TableLinkToolItem extends Item {
    public static final double MAX_LINK_DISTANCE = 64.0;
    private static final double MAX_LINK_DISTANCE_SQR = MAX_LINK_DISTANCE * MAX_LINK_DISTANCE;

    private static final String SELECTION = "RestaurantSelection";
    private static final String RESTAURANT_ID = "RestaurantId";
    private static final String DIMENSION = "Dimension";
    private static final String SIGN_POS = "SignPos";
    private static final String RESTAURANT_NAME = "RestaurantName";
    // Client seating preview already reads this legacy key directly.
    private static final String PENDING_SEAT = "SelectedSeat";
    private static final String PENDING_RESTAURANT = "PendingRestaurant";

    public TableLinkToolItem(Properties properties) {
        super(properties);
    }

    public static void selectRestaurant(ItemStack stack, Restaurant restaurant, Level level) {
        if (level != null) {
            selectRestaurant(stack, restaurant, level.dimension());
        }
    }

    public static void selectRestaurant(ItemStack stack, Restaurant restaurant, ResourceKey<Level> dimension) {
        if (stack.isEmpty() || restaurant == null || dimension == null) {
            return;
        }
        CompoundTag selection = new CompoundTag();
        selection.putUUID(RESTAURANT_ID, restaurant.getId());
        selection.putString(DIMENSION, dimension.location().toString());
        selection.put(SIGN_POS, NbtUtils.writeBlockPos(restaurant.getSignPos()));
        selection.putString(RESTAURANT_NAME, restaurant.getName());
        stack.getOrCreateTag().put(SELECTION, selection);
        clearPendingSeat(stack);
    }

    public static void clearRestaurantSelection(ItemStack stack) {
        if (!stack.hasTag()) {
            return;
        }
        stack.getTag().remove(SELECTION);
        clearPendingSeat(stack);
        removeEmptyTag(stack);
    }

    public static boolean hasRestaurantSelection(ItemStack stack) {
        return stack.hasTag()
                && stack.getTag().contains(SELECTION, Tag.TAG_COMPOUND)
                && stack.getTag().getCompound(SELECTION).hasUUID(RESTAURANT_ID);
    }

    public static Optional<UUID> getSelectedRestaurantId(ItemStack stack) {
        if (!hasRestaurantSelection(stack)) {
            return Optional.empty();
        }
        return Optional.of(stack.getTag().getCompound(SELECTION).getUUID(RESTAURANT_ID));
    }

    public static Optional<ResourceLocation> getSelectedDimension(ItemStack stack) {
        if (!hasRestaurantSelection(stack)) {
            return Optional.empty();
        }
        return Optional.ofNullable(ResourceLocation.tryParse(
                stack.getTag().getCompound(SELECTION).getString(DIMENSION)));
    }

    public static Optional<BlockPos> getSelectedSignPos(ItemStack stack) {
        if (!hasRestaurantSelection(stack)) {
            return Optional.empty();
        }
        CompoundTag selection = stack.getTag().getCompound(SELECTION);
        return selection.contains(SIGN_POS, Tag.TAG_COMPOUND)
                ? Optional.of(NbtUtils.readBlockPos(selection.getCompound(SIGN_POS)))
                : Optional.empty();
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return hasRestaurantSelection(stack) || super.isFoil(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Chairs: blue outlines").withStyle(style -> style.withColor(0x0072B2)));
        tooltip.add(Component.literal("Tables: orange outlines").withStyle(style -> style.withColor(0xD55E00)));
        tooltip.add(Component.literal("Click a chair, then a table. Sneak-click to unlink.")
                .withStyle(ChatFormatting.GRAY));

        if (!hasRestaurantSelection(stack)) {
            tooltip.add(Component.literal("Right-click a Restaurant Sign for manual layouts.")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        CompoundTag selection = stack.getTag().getCompound(SELECTION);
        String name = selection.getString(RESTAURANT_NAME);
        tooltip.add(Component.literal("Bound to: " + (name.isBlank() ? "Restaurant" : name))
                .withStyle(ChatFormatting.GOLD));
        getSelectedSignPos(stack).ifPresent(pos -> tooltip.add(Component.literal(
                "Sign: " + formatPos(pos)).withStyle(ChatFormatting.DARK_GRAY)));
        tooltip.add(Component.literal("Sneak-right-click the sign to clear.")
                .withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)
                || !(context.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.SUCCESS;
        }

        BlockPos clickedPos = context.getClickedPos();
        ItemStack stack = context.getItemInHand();
        RestaurantManager manager = RestaurantManager.get(level);

        if (player.isShiftKeyDown()) {
            return removeLinkedGroup(clickedPos, stack, player, level, manager);
        }

        if (!hasPendingSeat(stack)) {
            Restaurant restaurant = resolveRestaurantForTarget(stack, clickedPos, player, level, manager);
            if (restaurant == null) {
                return InteractionResult.CONSUME;
            }
            if (!canUseMarker(clickedPos, MarkType.SEAT, restaurant.getId(), level)) {
                message(player, "That point is already registered to another restaurant or as a table.");
                return InteractionResult.CONSUME;
            }
            setPendingSeat(stack, clickedPos, restaurant.getId());
            message(player, "Chair " + formatPos(clickedPos) + " selected. Now click a table.");
            return InteractionResult.CONSUME;
        }

        BlockPos seatPos = getPendingSeat(stack).orElse(null);
        UUID restaurantId = getPendingRestaurantId(stack).orElse(null);
        Restaurant restaurant = restaurantId == null ? null : manager.findById(restaurantId).orElse(null);
        if (seatPos == null || restaurant == null || !restaurant.isActive() || !restaurant.isOwner(player.getUUID())) {
            clearPendingSeat(stack);
            message(player, "The selected chair's restaurant is no longer available.");
            return InteractionResult.CONSUME;
        }

        if (!validateTableTarget(stack, clickedPos, restaurant, player, level, manager)) {
            clearPendingSeat(stack);
            return InteractionResult.CONSUME;
        }
        if (!canUseMarker(seatPos, MarkType.SEAT, restaurantId, level)
                || !canUseMarker(clickedPos, MarkType.TABLE, restaurantId, level)) {
            clearPendingSeat(stack);
            message(player, "Chair and table markers must belong to the same restaurant.");
            return InteractionResult.CONSUME;
        }
        if (manager.linkSeatToTable(restaurantId, seatPos, clickedPos).isEmpty()) {
            clearPendingSeat(stack);
            message(player, "Chair and table must belong only to " + restaurant.getName() + ".");
            return InteractionResult.CONSUME;
        }

        RestaurantSeatingApi.markSeat(seatPos, restaurantId, level);
        RestaurantSeatingApi.markTable(clickedPos, restaurantId, level);
        RestaurantSeatingApi.linkSeatToTable(seatPos, clickedPos, level);
        clearPendingSeat(stack);
        message(player, "Chair " + formatPos(seatPos) + " linked to table " + formatPos(clickedPos)
                + " for " + restaurant.getName() + ".");
        return InteractionResult.CONSUME;
    }

    private static InteractionResult removeLinkedGroup(BlockPos pos, ItemStack stack, ServerPlayer player,
                                                        ServerLevel level, RestaurantManager manager) {
        SeatingMarkSavedData data = SeatingMarkSavedData.get(level);
        if (!data.isSeat(pos) && !data.isTable(pos)) {
            message(player, "No chair or table marker found here.");
            return InteractionResult.CONSUME;
        }
        Restaurant owner = data.getRestaurantId(pos).flatMap(manager::findById)
                .or(() -> manager.findSeatTableOwner(pos))
                .orElse(null);
        if (owner != null && !owner.isOwner(player.getUUID())) {
            message(player, "Only the restaurant owner can remove this seating group.");
            return InteractionResult.CONSUME;
        }

        boolean wasSeat = data.isSeat(pos);
        RestaurantSeatingApi.clearSeatTableGroupAt(pos, level);
        clearPendingSeat(stack);
        message(player, (wasSeat ? "Chair" : "Table") + " seating group removed.");
        level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5,
                pos.getY() + 1.0, pos.getZ() + 0.5, 8,
                0.2, 0.2, 0.2, 0.0);
        return InteractionResult.CONSUME;
    }

    private static Restaurant resolveRestaurantForTarget(ItemStack stack, BlockPos target, ServerPlayer player,
                                                         ServerLevel level, RestaurantManager manager) {
        if (hasRestaurantSelection(stack)) {
            return validateSelectedRestaurant(stack, target, player, level, manager);
        }
        Restaurant restaurant = manager.findForLayoutBlock(target).orElse(null);
        if (restaurant == null) {
            message(player, "Chair must be inside or near a restaurant, or select a Restaurant Sign first.");
            return null;
        }
        if (!restaurant.isOwner(player.getUUID())) {
            message(player, "Only the restaurant owner can change its seating.");
            return null;
        }
        return restaurant;
    }

    private static boolean validateTableTarget(ItemStack stack, BlockPos tablePos, Restaurant restaurant,
                                               ServerPlayer player, ServerLevel level, RestaurantManager manager) {
        if (hasRestaurantSelection(stack)) {
            Restaurant selected = validateSelectedRestaurant(stack, tablePos, player, level, manager);
            if (selected == null || !selected.getId().equals(restaurant.getId())) {
                if (selected != null) {
                    message(player, "Select the chair again after changing restaurants.");
                }
                return false;
            }
            return true;
        }
        Optional<Restaurant> tableRestaurant = manager.findForLayoutBlock(tablePos);
        if (tableRestaurant.isEmpty() || !tableRestaurant.get().getId().equals(restaurant.getId())) {
            message(player, "Chair and table must belong to the same restaurant.");
            return false;
        }
        return true;
    }

    private static Restaurant validateSelectedRestaurant(ItemStack stack, BlockPos target, ServerPlayer player,
                                                         ServerLevel level, RestaurantManager manager) {
        UUID restaurantId = getSelectedRestaurantId(stack).orElse(null);
        ResourceLocation dimension = getSelectedDimension(stack).orElse(null);
        if (restaurantId == null || dimension == null || !dimension.equals(level.dimension().location())) {
            message(player, "The selected restaurant is in another dimension. Select its sign again.");
            return null;
        }
        Restaurant restaurant = manager.findById(restaurantId).orElse(null);
        if (restaurant == null || !restaurant.isActive()) {
            message(player, "The selected restaurant is no longer active.");
            return null;
        }
        if (!restaurant.isOwner(player.getUUID())) {
            message(player, "Only the restaurant owner can change its seating.");
            return null;
        }
        if (!isValidActiveSign(level, restaurant)) {
            message(player, "The selected restaurant sign is missing or unloaded.");
            return null;
        }
        if (!level.hasChunkAt(target) || restaurant.getSignPos().distSqr(target) > MAX_LINK_DISTANCE_SQR) {
            message(player, "Chair and table markers must be within " + (int) MAX_LINK_DISTANCE
                    + " blocks of the Restaurant Sign.");
            return null;
        }
        return restaurant;
    }

    private static boolean isValidActiveSign(ServerLevel level, Restaurant restaurant) {
        BlockPos signPos = restaurant.getSignPos();
        if (!level.hasChunkAt(signPos) || !level.getBlockState(signPos).is(ModBlocks.RESTAURANT_SIGN.get())) {
            return false;
        }
        BlockEntity blockEntity = level.getBlockEntity(signPos);
        return blockEntity instanceof RestaurantSignBlockEntity sign
                && sign.getRestaurantId().filter(restaurant.getId()::equals).isPresent();
    }

    private static boolean canUseMarker(BlockPos pos, MarkType expectedType, UUID restaurantId, ServerLevel level) {
        Optional<MarkedPoint> point = SeatingMarkSavedData.get(level).getPoint(pos);
        if (point.isEmpty()) {
            return true;
        }
        UUID ownerId = point.get().getRestaurantId();
        return point.get().getType() == expectedType && (ownerId == null || ownerId.equals(restaurantId));
    }

    private static void setPendingSeat(ItemStack stack, BlockPos seatPos, UUID restaurantId) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.put(PENDING_SEAT, NbtUtils.writeBlockPos(seatPos));
        tag.putUUID(PENDING_RESTAURANT, restaurantId);
    }

    private static boolean hasPendingSeat(ItemStack stack) {
        return stack.hasTag() && stack.getTag().contains(PENDING_SEAT, Tag.TAG_COMPOUND)
                && stack.getTag().hasUUID(PENDING_RESTAURANT);
    }

    private static Optional<BlockPos> getPendingSeat(ItemStack stack) {
        return hasPendingSeat(stack)
                ? Optional.of(NbtUtils.readBlockPos(stack.getTag().getCompound(PENDING_SEAT)))
                : Optional.empty();
    }

    private static Optional<UUID> getPendingRestaurantId(ItemStack stack) {
        return hasPendingSeat(stack)
                ? Optional.of(stack.getTag().getUUID(PENDING_RESTAURANT))
                : Optional.empty();
    }

    private static void clearPendingSeat(ItemStack stack) {
        if (!stack.hasTag()) {
            return;
        }
        stack.getTag().remove(PENDING_SEAT);
        stack.getTag().remove(PENDING_RESTAURANT);
        removeEmptyTag(stack);
    }

    private static void removeEmptyTag(ItemStack stack) {
        if (stack.hasTag() && stack.getTag().isEmpty()) {
            stack.setTag(null);
        }
    }

    private static void message(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    private static String formatPos(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
