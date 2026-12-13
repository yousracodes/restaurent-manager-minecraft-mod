package com.restaurantmanager.item;

import com.restaurantmanager.block.CashRegisterBlock;
import com.restaurantmanager.block.DoorBellBlock;
import com.restaurantmanager.block.RestaurantSignBlockEntity;
import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantManager;
import com.restaurantmanager.restaurant.RestaurantServiceBinding;
import com.restaurantmanager.restaurant.RestaurantServiceRole;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import com.restaurantmanager.setup.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Block item that carries an owner-authorized restaurant selection for service registration. */
public class RestaurantServiceBlockItem extends BlockItem {
    public static final double MAX_BIND_DISTANCE = 64.0;
    private static final double MAX_BIND_DISTANCE_SQR = MAX_BIND_DISTANCE * MAX_BIND_DISTANCE;
    private static final String SELECTION = "RestaurantSelection";
    private static final String RESTAURANT_ID = "RestaurantId";
    private static final String DIMENSION = "Dimension";
    private static final String SIGN_POS = "SignPos";
    private static final String RESTAURANT_NAME = "RestaurantName";

    private final RestaurantServiceRole role;

    public RestaurantServiceBlockItem(Block block, RestaurantServiceRole role, Properties properties) {
        super(block, properties);
        this.role = role;
    }

    public RestaurantServiceRole getRole() {
        return role;
    }

    public static void selectRestaurant(ItemStack stack, Restaurant restaurant, Level level) {
        if (stack.isEmpty() || restaurant == null || level == null) {
            return;
        }
        selectRestaurant(stack, restaurant, level.dimension().location());
    }

    public static void selectRestaurant(ItemStack stack, Restaurant restaurant,
                                        net.minecraft.resources.ResourceKey<Level> dimension) {
        if (dimension != null) {
            selectRestaurant(stack, restaurant, dimension.location());
        }
    }

    private static void selectRestaurant(ItemStack stack, Restaurant restaurant, ResourceLocation dimension) {
        if (stack.isEmpty() || restaurant == null || dimension == null) {
            return;
        }
        CompoundTag selection = new CompoundTag();
        selection.putUUID(RESTAURANT_ID, restaurant.getId());
        selection.putString(DIMENSION, dimension.toString());
        selection.put(SIGN_POS, NbtUtils.writeBlockPos(restaurant.getSignPos()));
        selection.putString(RESTAURANT_NAME, restaurant.getName());
        stack.getOrCreateTag().put(SELECTION, selection);
    }

    public static void clearRestaurantSelection(ItemStack stack) {
        if (!stack.hasTag()) {
            return;
        }
        stack.getTag().remove(SELECTION);
        if (stack.getTag().isEmpty()) {
            stack.setTag(null);
        }
    }

    public static boolean hasRestaurantSelection(ItemStack stack) {
        return stack.hasTag()
                && stack.getTag().contains(SELECTION, net.minecraft.nbt.Tag.TAG_COMPOUND)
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
        return selection.contains(SIGN_POS, net.minecraft.nbt.Tag.TAG_COMPOUND)
                ? Optional.of(NbtUtils.readBlockPos(selection.getCompound(SIGN_POS)))
                : Optional.empty();
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return hasRestaurantSelection(stack) || super.isFoil(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        if (!hasRestaurantSelection(stack)) {
            tooltip.add(Component.literal("Right-click a Restaurant Sign to select it.")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        CompoundTag selection = stack.getTag().getCompound(SELECTION);
        String name = selection.getString(RESTAURANT_NAME);
        tooltip.add(Component.literal("Bound to: " + (name.isBlank() ? "Restaurant" : name))
                .withStyle(ChatFormatting.GOLD));
        getSelectedSignPos(stack).ifPresent(pos -> tooltip.add(Component.literal(
                "Sign: " + pos.getX() + " " + pos.getY() + " " + pos.getZ())
                .withStyle(ChatFormatting.DARK_GRAY)));
        tooltip.add(Component.literal("Sneak-right-click the sign to clear.")
                .withStyle(ChatFormatting.GRAY));
    }

    public static boolean bindSelectedBlock(ItemStack stack, RestaurantServiceRole expectedRole, BlockPos pos,
                                            ServerPlayer player, ServerLevel level) {
        if (!(stack.getItem() instanceof RestaurantServiceBlockItem serviceItem)
                || serviceItem.getRole() != expectedRole || !hasRestaurantSelection(stack)) {
            return false;
        }

        UUID restaurantId = getSelectedRestaurantId(stack).orElse(null);
        ResourceLocation selectedDimension = getSelectedDimension(stack).orElse(null);
        if (restaurantId == null || selectedDimension == null
                || !selectedDimension.equals(level.dimension().location())) {
            message(player, "The selected restaurant is in another dimension. Select its sign again.");
            return false;
        }

        RestaurantManager manager = RestaurantManager.get(level);
        Restaurant restaurant = manager.findById(restaurantId).orElse(null);
        if (restaurant == null || !restaurant.isActive()) {
            message(player, "The selected restaurant is no longer active.");
            return false;
        }
        if (!restaurant.isOwner(player.getUUID())) {
            message(player, "Only the restaurant owner can change its setup.");
            return false;
        }
        if (!isValidActiveSign(level, restaurant)) {
            message(player, "The selected restaurant sign is missing or unloaded.");
            return false;
        }
        if (restaurant.getSignPos().distSqr(pos) > MAX_BIND_DISTANCE_SQR) {
            message(player, "The service block is more than " + (int) MAX_BIND_DISTANCE + " blocks from the Restaurant Sign.");
            return false;
        }
        if (!level.hasChunkAt(pos) || !matchesRole(level.getBlockState(pos), expectedRole)) {
            message(player, "The selected item does not match this service block.");
            return false;
        }

        Restaurant previousOwner = manager.findServiceBlockOwner(pos).orElse(null);
        RestaurantServiceBinding previousBinding = previousOwner == null ? null : previousOwner.getServiceBindings().stream()
                .filter(binding -> binding.pos().equals(pos))
                .findFirst()
                .orElse(null);
        if (previousOwner != null && !previousOwner.getId().equals(restaurantId)) {
            if (!previousOwner.isOwner(player.getUUID())) {
                message(player, "This block belongs to " + previousOwner.getName() + ".");
                return false;
            }
            if (previousBinding != null) {
                manager.unbindServiceBlock(previousBinding.role(), pos);
            }
        }

        boolean bound = manager.bindServiceBlock(restaurantId, expectedRole, pos, false);
        if (!bound) {
            if (previousOwner != null && previousBinding != null) {
                manager.bindServiceBlock(previousOwner.getId(), previousBinding.role(), pos, previousBinding.primary());
            }
            message(player, "The service block could not be registered.");
            return false;
        }

        markServicePoint(pos, expectedRole, restaurantId, level);
        message(player, displayName(expectedRole) + " registered to " + restaurant.getName() + ".");
        return true;
    }

    public static boolean unbindBlock(ItemStack stack, RestaurantServiceRole expectedRole, BlockPos pos,
                                      ServerPlayer player, ServerLevel level) {
        if (!(stack.getItem() instanceof RestaurantServiceBlockItem serviceItem)
                || serviceItem.getRole() != expectedRole) {
            return false;
        }
        RestaurantManager manager = RestaurantManager.get(level);
        Restaurant owner = manager.findServiceBlockOwner(pos).orElse(null);
        if (owner == null || !owner.hasServiceBinding(expectedRole, pos)) {
            message(player, "This " + displayName(expectedRole) + " is not registered.");
            return false;
        }
        if (!owner.isOwner(player.getUUID())) {
            message(player, "Only the restaurant owner can unregister this service block.");
            return false;
        }
        if (!manager.unbindServiceBlock(expectedRole, pos)) {
            message(player, "The service block could not be unregistered.");
            return false;
        }
        if (expectedRole == RestaurantServiceRole.DOOR_BELL) {
            RestaurantSeatingApi.unmarkDoorBell(pos, level);
        } else {
            RestaurantSeatingApi.unmarkCounter(pos, level);
        }
        message(player, displayName(expectedRole) + " unregistered from " + owner.getName() + ".");
        return true;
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

    private static boolean matchesRole(BlockState state, RestaurantServiceRole role) {
        return role == RestaurantServiceRole.DOOR_BELL
                ? state.is(ModBlocks.DOOR_BELL.get())
                : state.is(ModBlocks.CASH_REGISTER.get());
    }

    private static void markServicePoint(BlockPos pos, RestaurantServiceRole role, UUID restaurantId, ServerLevel level) {
        BlockState state = level.getBlockState(pos);
        if (role == RestaurantServiceRole.DOOR_BELL) {
            RestaurantSeatingApi.markDoorBell(pos,
                    state.hasProperty(DoorBellBlock.FACING) ? state.getValue(DoorBellBlock.FACING) : net.minecraft.core.Direction.NORTH,
                    restaurantId,
                    level);
        } else {
            RestaurantSeatingApi.markCounter(pos,
                    state.hasProperty(CashRegisterBlock.FACING) ? state.getValue(CashRegisterBlock.FACING) : net.minecraft.core.Direction.NORTH,
                    restaurantId,
                    level);
        }
    }

    private static String displayName(RestaurantServiceRole role) {
        return role == RestaurantServiceRole.DOOR_BELL ? "Door Bell" : "Cash Register";
    }

    private static void message(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }
}
