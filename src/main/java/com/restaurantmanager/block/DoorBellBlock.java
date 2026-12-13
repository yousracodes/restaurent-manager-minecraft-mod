package com.restaurantmanager.block;

import com.restaurantmanager.restaurant.RestaurantManager;
import com.restaurantmanager.restaurant.RestaurantServiceRole;
import com.restaurantmanager.item.RestaurantServiceBlockItem;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

public class DoorBellBlock extends HorizontalDirectionalBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = box(4.0, 4.0, 1.0, 12.0, 16.0, 15.0);

    public DoorBellBlock(Properties properties) {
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
                    stack, RestaurantServiceRole.DOOR_BELL, pos, player, serverLevel);
        } else if (RestaurantManager.get(serverLevel).assignDoorBell(pos).isPresent()) {
            RestaurantSeatingApi.markDoorBell(pos, state.getValue(FACING), level);
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (!(held.getItem() instanceof RestaurantServiceBlockItem serviceItem)
                || serviceItem.getRole() != RestaurantServiceRole.DOOR_BELL) {
            return InteractionResult.PASS;
        }
        boolean registrationInteraction = player.isShiftKeyDown()
                || RestaurantServiceBlockItem.hasRestaurantSelection(held);
        if (!registrationInteraction) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
            if (player.isShiftKeyDown()) {
                RestaurantServiceBlockItem.unbindBlock(
                        held, RestaurantServiceRole.DOOR_BELL, pos, serverPlayer, serverLevel);
            } else {
                RestaurantServiceBlockItem.bindSelectedBlock(
                        held, RestaurantServiceRole.DOOR_BELL, pos, serverPlayer, serverLevel);
            }
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock())) {
            RestaurantSeatingApi.unmarkDoorBell(pos, level);
            if (level instanceof ServerLevel serverLevel) {
                RestaurantManager.get(serverLevel).clearDoorBell(pos);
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
