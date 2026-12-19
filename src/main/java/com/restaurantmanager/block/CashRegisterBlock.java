package com.restaurantmanager.block;

import com.restaurantmanager.network.ModNetwork;
import com.restaurantmanager.network.packet.OpenCashRegisterPacket;
import com.restaurantmanager.restaurant.CashRegisterData;
import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantManager;
import com.restaurantmanager.restaurant.RestaurantServiceRole;
import com.restaurantmanager.item.RestaurantServiceBlockItem;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

public class CashRegisterBlock extends HorizontalDirectionalBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = box(2.0, 0.0, 2.0, 14.0, 12.0, 14.0);

    public CashRegisterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (placer instanceof ServerPlayer player && RestaurantServiceBlockItem.hasRestaurantSelection(stack)) {
            RestaurantServiceBlockItem.bindSelectedBlock(
                    stack, RestaurantServiceRole.CASH_REGISTER, pos, player, serverLevel);
        } else if (RestaurantManager.get(serverLevel).assignCounter(pos).isPresent()) {
            RestaurantSeatingApi.markCounter(pos, state.getValue(FACING), level);
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof RestaurantServiceBlockItem serviceItem
                && serviceItem.getRole() == RestaurantServiceRole.CASH_REGISTER) {
            boolean registrationInteraction = player.isShiftKeyDown()
                    || RestaurantServiceBlockItem.hasRestaurantSelection(held);
            if (registrationInteraction) {
                if (level.isClientSide()) {
                    return InteractionResult.SUCCESS;
                }
                if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
                    if (player.isShiftKeyDown()) {
                        RestaurantServiceBlockItem.unbindBlock(
                                held, RestaurantServiceRole.CASH_REGISTER, pos, serverPlayer, serverLevel);
                    } else {
                        RestaurantServiceBlockItem.bindSelectedBlock(
                                held, RestaurantServiceRole.CASH_REGISTER, pos, serverPlayer, serverLevel);
                    }
                }
                return InteractionResult.CONSUME;
            }
        }

        if (hand != InteractionHand.MAIN_HAND || player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
            RestaurantManager manager = RestaurantManager.get(serverLevel);
            Restaurant restaurant = manager.findServiceBlockOwner(pos)
                    .or(() -> manager.findByPosition(pos))
                    .filter(Restaurant::isActive)
                    .orElse(null);
            if (restaurant == null) {
                serverPlayer.displayClientMessage(
                        Component.literal("This cash register is not linked to an active restaurant."), true);
                return InteractionResult.CONSUME;
            }
            CashRegisterData data = CashRegisterData.capture(pos, restaurant, serverLevel, serverPlayer.getUUID());
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> serverPlayer), new OpenCashRegisterPacket(data));
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock())) {
            RestaurantSeatingApi.unmarkCounter(pos, level);
            if (level instanceof ServerLevel serverLevel) {
                RestaurantManager.get(serverLevel).clearCounter(pos);
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
