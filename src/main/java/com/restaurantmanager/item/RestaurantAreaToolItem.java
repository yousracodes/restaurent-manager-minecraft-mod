package com.restaurantmanager.item;

import com.restaurantmanager.block.RestaurantSignBlockEntity;
import com.restaurantmanager.entity.CustomerLifecycle;
import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantAreaValidation;
import com.restaurantmanager.restaurant.RestaurantManager;
import com.restaurantmanager.restaurant.RestaurantSetupStatus;
import com.restaurantmanager.restaurant.RestrictedArea;
import com.restaurantmanager.setup.ModBlocks;
import com.restaurantmanager.setup.RestaurantConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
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

/** Tool for defining and removing customer-restricted cuboids owned by a restaurant. */
public class RestaurantAreaToolItem extends Item {
    public static final double MAX_AREA_DISTANCE = 64.0;
    private static final double MAX_AREA_DISTANCE_SQR = MAX_AREA_DISTANCE * MAX_AREA_DISTANCE;

    private static final String SELECTION = "RestaurantSelection";
    private static final String RESTAURANT_ID = "RestaurantId";
    private static final String DIMENSION = "Dimension";
    private static final String SIGN_POS = "SignPos";
    private static final String RESTAURANT_NAME = "RestaurantName";

    private static final String CORNER_1 = "Corner1";
    private static final String CORNER_2 = "Corner2";
    private static final String PENDING_RESTAURANT = "PendingRestaurant";

    public RestaurantAreaToolItem(Properties properties) {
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
        clearPendingCorners(stack);
    }

    public static void clearRestaurantSelection(ItemStack stack) {
        if (!stack.hasTag()) {
            return;
        }
        stack.getTag().remove(SELECTION);
        clearPendingCorners(stack);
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

    public static Optional<BlockPos> getCorner1(ItemStack stack) {
        if (!stack.hasTag() || !stack.getTag().contains(CORNER_1, Tag.TAG_COMPOUND)) {
            return Optional.empty();
        }
        return Optional.of(NbtUtils.readBlockPos(stack.getTag().getCompound(CORNER_1)));
    }

    public static Optional<BlockPos> getCorner2(ItemStack stack) {
        if (!stack.hasTag() || !stack.getTag().contains(CORNER_2, Tag.TAG_COMPOUND)) {
            return Optional.empty();
        }
        return Optional.of(NbtUtils.readBlockPos(stack.getTag().getCompound(CORNER_2)));
    }

    public static boolean hasPreview(ItemStack stack) {
        return getCorner1(stack).isPresent() && getCorner2(stack).isPresent();
    }

    public static void clearPendingCorners(ItemStack stack) {
        if (!stack.hasTag()) {
            return;
        }
        stack.getTag().remove(CORNER_1);
        stack.getTag().remove(CORNER_2);
        stack.getTag().remove(PENDING_RESTAURANT);
        removeEmptyTag(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return hasRestaurantSelection(stack) || super.isFoil(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Defines restricted zones avoided only by this restaurant's customers.")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Click two corners, review red preview, click again to confirm.")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Sneak-click a restricted zone to remove it.")
                .withStyle(ChatFormatting.GRAY));

        if (!hasRestaurantSelection(stack)) {
            tooltip.add(Component.literal("Right-click a Restaurant Sign to select it.")
                    .withStyle(ChatFormatting.GOLD));
            return;
        }
        CompoundTag selection = stack.getTag().getCompound(SELECTION);
        String name = selection.getString(RESTAURANT_NAME);
        tooltip.add(Component.literal("Bound to: " + (name.isBlank() ? "Restaurant" : name))
                .withStyle(ChatFormatting.GOLD));
        getSelectedSignPos(stack).ifPresent(pos -> tooltip.add(Component.literal(
                "Sign: " + formatPos(pos)).withStyle(ChatFormatting.DARK_GRAY)));
        if (hasPreview(stack)) {
            BlockPos c1 = getCorner1(stack).orElse(BlockPos.ZERO);
            BlockPos c2 = getCorner2(stack).orElse(BlockPos.ZERO);
            RestrictedArea preview = new RestrictedArea(UUID.randomUUID(), c1, c2);
            tooltip.add(Component.literal("Preview: " + formatDimensions(preview)
                    + " (" + preview.volume() + " blocks)").withStyle(ChatFormatting.RED));
        } else {
            getCorner1(stack).ifPresent(pos -> tooltip.add(Component.literal(
                    "First corner: " + formatPos(pos)).withStyle(ChatFormatting.RED)));
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }
        if (player.isShiftKeyDown() && getCorner1(stack).isPresent()) {
            clearPendingCorners(stack);
            message(serverPlayer, "Restricted area preview cleared.");
            return InteractionResultHolder.consume(stack);
        }
        if (!player.isShiftKeyDown() && hasPreview(stack)) {
            addRestrictedAreaFromPreview(stack, serverPlayer, serverLevel);
            return InteractionResultHolder.consume(stack);
        }
        return InteractionResultHolder.pass(stack);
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
            if (getCorner1(stack).isPresent()) {
                clearPendingCorners(stack);
                message(player, "Restricted area preview cleared.");
                return InteractionResult.CONSUME;
            }
            removeRestrictedAreaAt(clickedPos, stack, player, level, manager);
            return InteractionResult.CONSUME;
        }

        if (hasPreview(stack)) {
            addRestrictedAreaFromPreview(stack, player, level);
            return InteractionResult.CONSUME;
        }

        Restaurant restaurant = validateSelectedRestaurant(stack, clickedPos, player, level, manager);
        if (restaurant == null) {
            return InteractionResult.CONSUME;
        }

        Optional<BlockPos> corner1 = getCorner1(stack);
        if (corner1.isEmpty() || !restaurant.getId().equals(getPendingRestaurantId(stack).orElse(null))) {
            setCorner1(stack, clickedPos, restaurant.getId());
            message(player, "First corner set at " + formatPos(clickedPos) + ". Click the opposite corner.");
            return InteractionResult.CONSUME;
        }

        RestrictedArea candidate = new RestrictedArea(UUID.randomUUID(), corner1.get(), clickedPos);
        if (!candidate.allCornersWithinRange(restaurant.getSignPos(), MAX_AREA_DISTANCE_SQR)) {
            message(player, "All corners of a restricted area must be within "
                    + (int) MAX_AREA_DISTANCE + " blocks of the Restaurant Sign.");
            return InteractionResult.CONSUME;
        }
        int maxVolume = RestaurantConfig.getMaxRestrictedAreaVolume();
        if (candidate.volume() > maxVolume) {
            message(player, "Restricted area volume (" + candidate.volume()
                    + ") exceeds maximum (" + maxVolume + " blocks).");
            return InteractionResult.CONSUME;
        }
        if (RestaurantAreaValidation.coversServiceInteractionTarget(restaurant, candidate, level)) {
            message(player, "Service interaction targets cannot be covered by a restricted area.");
            return InteractionResult.CONSUME;
        }

        setCorner2(stack, clickedPos);
        message(player, "Previewing restricted area (" + formatDimensions(candidate)
                + ", " + candidate.volume() + " blocks). Right-click again to confirm, or sneak-click to cancel.");
        return InteractionResult.CONSUME;
    }

    public static boolean addRestrictedAreaFromPreview(ItemStack stack, ServerPlayer player, ServerLevel level) {
        BlockPos corner1 = getCorner1(stack).orElse(null);
        BlockPos corner2 = getCorner2(stack).orElse(null);
        if (corner1 == null || corner2 == null) {
            return false;
        }
        RestaurantManager manager = RestaurantManager.get(level);
        Restaurant restaurant = validateSelectedRestaurant(stack, corner1, player, level, manager);
        if (restaurant == null) {
            clearPendingCorners(stack);
            return false;
        }
        if (!level.hasChunkAt(corner2) || restaurant.getSignPos().distSqr(corner2) > MAX_AREA_DISTANCE_SQR) {
            message(player, "Both corners must be loaded and within "
                    + (int) MAX_AREA_DISTANCE + " blocks of the Restaurant Sign.");
            clearPendingCorners(stack);
            return false;
        }
        if (restaurant.getRestrictedAreas().size() >= Restaurant.MAX_RESTRICTED_AREAS) {
            message(player, "This restaurant already has the maximum of "
                    + Restaurant.MAX_RESTRICTED_AREAS + " restricted areas.");
            clearPendingCorners(stack);
            return false;
        }

        RestrictedArea candidate = new RestrictedArea(UUID.randomUUID(), corner1, corner2);
        if (!candidate.allCornersWithinRange(restaurant.getSignPos(), MAX_AREA_DISTANCE_SQR)) {
            message(player, "All corners of a restricted area must be within "
                    + (int) MAX_AREA_DISTANCE + " blocks of the Restaurant Sign.");
            clearPendingCorners(stack);
            return false;
        }
        int maxVolume = RestaurantConfig.getMaxRestrictedAreaVolume();
        if (candidate.volume() > maxVolume) {
            message(player, "Restricted area volume (" + candidate.volume()
                    + ") exceeds maximum (" + maxVolume + " blocks).");
            clearPendingCorners(stack);
            return false;
        }
        if (RestaurantAreaValidation.coversServiceInteractionTarget(restaurant, candidate, level)) {
            message(player, "Service interaction targets cannot be covered by a restricted area.");
            clearPendingCorners(stack);
            return false;
        }

        if (!restaurant.addRestrictedArea(candidate)) {
            message(player, "Could not add restricted area.");
            clearPendingCorners(stack);
            return false;
        }

        CustomerLifecycle.invalidateRestaurantCustomerPaths(level, restaurant.getId());
        manager.setDirty();
        clearPendingCorners(stack);

        RestaurantSetupStatus status = RestaurantSetupStatus.inspect(restaurant, level);
        boolean hasUnreachable = status.bindings().stream()
                .anyMatch(entry -> entry.issue() == RestaurantSetupStatus.BindingIssue.UNREACHABLE);
        if (hasUnreachable) {
            message(player, "Restricted area added (" + restaurant.getRestrictedAreas().size()
                    + "/" + Restaurant.MAX_RESTRICTED_AREAS + "). Warning: some targets are now unreachable.");
        } else {
            message(player, "Restricted area added to " + restaurant.getName()
                    + " (" + restaurant.getRestrictedAreas().size() + "/" + Restaurant.MAX_RESTRICTED_AREAS + ").");
        }
        return true;
    }

    public static boolean removeRestrictedAreaAt(BlockPos pos, ItemStack stack, ServerPlayer player,
                                                 ServerLevel level, RestaurantManager manager) {
        Restaurant target = null;
        if (hasRestaurantSelection(stack)) {
            UUID selectedId = getSelectedRestaurantId(stack).orElse(null);
            ResourceLocation selectedDim = getSelectedDimension(stack).orElse(null);
            if (selectedId != null && selectedDim != null && selectedDim.equals(level.dimension().location())) {
                Restaurant candidate = manager.findById(selectedId).orElse(null);
                if (candidate != null && candidate.findRestrictedAreaAt(pos).isPresent()) {
                    target = candidate;
                }
            }
        }
        if (target == null) {
            for (Restaurant candidate : manager.getRestaurants()) {
                if (candidate.isActive() && candidate.findRestrictedAreaAt(pos).isPresent()) {
                    target = candidate;
                    break;
                }
            }
        }
        if (target == null) {
            message(player, "No restricted area found at this block.");
            return false;
        }
        if (!target.isOwner(player.getUUID())) {
            message(player, "Only the restaurant owner can remove restricted areas.");
            return false;
        }
        if (!target.removeRestrictedAreaAt(pos)) {
            message(player, "No restricted area found at this block.");
            return false;
        }
        CustomerLifecycle.invalidateRestaurantCustomerPaths(level, target.getId());
        manager.setDirty();
        message(player, "Restricted area removed from " + target.getName() + ".");
        return true;
    }

    @Nullable
    private static Restaurant validateSelectedRestaurant(ItemStack stack, BlockPos target, ServerPlayer player,
                                                         ServerLevel level, RestaurantManager manager) {
        if (!hasRestaurantSelection(stack)) {
            message(player, "Right-click a Restaurant Sign first to select a restaurant.");
            return null;
        }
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
            message(player, "Only the restaurant owner can change restricted areas.");
            return null;
        }
        if (!isValidActiveSign(level, restaurant)) {
            message(player, "The selected restaurant sign is missing or unloaded.");
            return null;
        }
        if (!level.hasChunkAt(target) || restaurant.getSignPos().distSqr(target) > MAX_AREA_DISTANCE_SQR) {
            message(player, "Restricted area corners must be within "
                    + (int) MAX_AREA_DISTANCE + " blocks of the Restaurant Sign.");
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

    private static void setCorner1(ItemStack stack, BlockPos pos, UUID restaurantId) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.put(CORNER_1, NbtUtils.writeBlockPos(pos.immutable()));
        tag.remove(CORNER_2);
        tag.putUUID(PENDING_RESTAURANT, restaurantId);
    }

    private static void setCorner2(ItemStack stack, BlockPos pos) {
        stack.getOrCreateTag().put(CORNER_2, NbtUtils.writeBlockPos(pos.immutable()));
    }

    private static Optional<UUID> getPendingRestaurantId(ItemStack stack) {
        if (!stack.hasTag() || !stack.getTag().hasUUID(PENDING_RESTAURANT)) {
            return Optional.empty();
        }
        return Optional.of(stack.getTag().getUUID(PENDING_RESTAURANT));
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

    private static String formatDimensions(RestrictedArea area) {
        int dx = area.maxCorner().getX() - area.minCorner().getX() + 1;
        int dy = area.maxCorner().getY() - area.minCorner().getY() + 1;
        int dz = area.maxCorner().getZ() - area.minCorner().getZ() + 1;
        return dx + "x" + dy + "x" + dz;
    }
}
