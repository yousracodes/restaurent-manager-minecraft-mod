package com.restaurantmanager.restaurant;

import com.restaurantmanager.block.DoorBellBlock;
import com.restaurantmanager.entity.CustomerLifecycle;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import com.restaurantmanager.setup.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.Optional;

/** Owner-validated setup mutations executed on the server for a registered restaurant. */
public final class RestaurantSetupActions {
    private static final double MAX_SIGN_INTERACT_DISTANCE_SQR = 64.0;

    private RestaurantSetupActions() {
    }

    public enum SetupAction {
        USE_MANUAL_LAYOUT,
        REDETECT_ROOM,
        SET_PRIMARY_DOOR_BELL,
        UNREGISTER_SERVICE,
        UNREGISTER_SEAT_LINK,
        UNREGISTER_RESTRICTED_AREA;

        public static SetupAction byName(String name) {
            if (name != null) {
                for (SetupAction action : values()) {
                    if (action.name().equalsIgnoreCase(name)) {
                        return action;
                    }
                }
            }
            return USE_MANUAL_LAYOUT;
        }
    }

    public record ActionResult(boolean success, String message, @Nullable Restaurant restaurant) {
    }

    public static ActionResult execute(ServerLevel level, ServerPlayer player, BlockPos signPos,
                                       SetupAction action, @Nullable RestaurantServiceRole role,
                                       @Nullable BlockPos targetPos) {
        if (level == null || player == null || signPos == null || action == null) {
            return new ActionResult(false, "Invalid setup request.", null);
        }
        if (player.distanceToSqr(signPos.getX() + 0.5, signPos.getY() + 0.5, signPos.getZ() + 0.5)
                > MAX_SIGN_INTERACT_DISTANCE_SQR) {
            return new ActionResult(false, "Move closer to the Restaurant Sign.", null);
        }

        RestaurantManager manager = RestaurantManager.get(level);
        Restaurant restaurant = manager.findBySignPos(signPos).orElse(null);
        if (restaurant == null) {
            return new ActionResult(false, "No registered restaurant found for this sign.", null);
        }
        if (!restaurant.isOwner(player.getUUID())) {
            return new ActionResult(false, "Only the restaurant owner can change its setup.", restaurant);
        }

        return switch (action) {
            case USE_MANUAL_LAYOUT -> useManualLayout(manager, restaurant);
            case REDETECT_ROOM -> redetectRoom(level, manager, restaurant);
            case SET_PRIMARY_DOOR_BELL -> setPrimaryDoorBell(level, manager, restaurant, targetPos);
            case UNREGISTER_SERVICE -> unregisterService(level, manager, restaurant, role, targetPos);
            case UNREGISTER_SEAT_LINK -> unregisterSeatLink(level, manager, restaurant, targetPos);
            case UNREGISTER_RESTRICTED_AREA -> unregisterRestrictedArea(level, manager, restaurant, targetPos);
        };
    }

    private static ActionResult useManualLayout(RestaurantManager manager, Restaurant restaurant) {
        if (restaurant.getLayoutMode() == RestaurantLayoutMode.MANUAL) {
            return new ActionResult(true, "Already using manual layout.", restaurant);
        }
        restaurant.switchToManualLayout();
        manager.setDirty();
        return new ActionResult(true, "Switched to Manual layout. Existing bindings preserved.", restaurant);
    }

    private static ActionResult redetectRoom(ServerLevel level, RestaurantManager manager, Restaurant restaurant) {
        BlockPos signPos = restaurant.getSignPos();
        if (!level.hasChunkAt(signPos)) {
            return new ActionResult(false, "The Restaurant Sign chunk is not loaded.", restaurant);
        }
        Optional<Restaurant> detected = RestaurantDetector.detect(level, signPos);
        if (detected.isEmpty()) {
            return new ActionResult(false, "No enclosed room detected behind this sign.", restaurant);
        }
        Restaurant detectedRoom = detected.get();
        if (manager.overlaps(detectedRoom.getBounds(), restaurant.getId())) {
            return new ActionResult(false, "Detected room overlaps another active restaurant.", restaurant);
        }

        restaurant.updateAnchor(signPos, detectedRoom.getBounds());
        manager.refreshLayoutBlocks(restaurant, level);
        manager.setDirty();
        return new ActionResult(true, "Room detected; switched to Room layout.", restaurant);
    }

    private static ActionResult setPrimaryDoorBell(ServerLevel level, RestaurantManager manager,
                                                   Restaurant restaurant, @Nullable BlockPos targetPos) {
        if (targetPos == null || !restaurant.hasServiceBinding(RestaurantServiceRole.DOOR_BELL, targetPos)) {
            return new ActionResult(false, "Select a registered Door Bell first.", restaurant);
        }
        restaurant.addServiceBinding(RestaurantServiceRole.DOOR_BELL, targetPos, true);
        if (level.hasChunkAt(targetPos)) {
            var state = level.getBlockState(targetPos);
            if (state.is(ModBlocks.DOOR_BELL.get())) {
                Direction facing = state.hasProperty(DoorBellBlock.FACING)
                        ? state.getValue(DoorBellBlock.FACING)
                        : Direction.NORTH;
                RestaurantSeatingApi.markDoorBell(targetPos, facing, restaurant.getId(), level);
            }
        }
        manager.setDirty();
        return new ActionResult(true, "Primary Door Bell set to " + formatPos(targetPos) + ".", restaurant);
    }

    private static ActionResult unregisterService(ServerLevel level, RestaurantManager manager,
                                                  Restaurant restaurant, @Nullable RestaurantServiceRole role,
                                                  @Nullable BlockPos targetPos) {
        if (role == null || targetPos == null || !restaurant.hasServiceBinding(role, targetPos)) {
            return new ActionResult(false, "That service block is not registered to this restaurant.", restaurant);
        }
        manager.unbindServiceBlock(role, targetPos);
        if (role == RestaurantServiceRole.DOOR_BELL) {
            RestaurantSeatingApi.unmarkDoorBell(targetPos, level);
        } else {
            RestaurantSeatingApi.unmarkCounter(targetPos, level);
        }
        String closedNote = closeIfNoCapabilities(level, restaurant);
        manager.setDirty();
        String label = role == RestaurantServiceRole.DOOR_BELL ? "Door Bell" : "Cash Register";
        return new ActionResult(true, label + " unregistered from " + restaurant.getName() + "." + closedNote, restaurant);
    }

    private static ActionResult unregisterSeatLink(ServerLevel level, RestaurantManager manager,
                                                   Restaurant restaurant, @Nullable BlockPos chairPos) {
        if (chairPos == null || restaurant.getSeatTableLinks().stream().noneMatch(link -> link.hasChair(chairPos))) {
            return new ActionResult(false, "That seat link is not registered to this restaurant.", restaurant);
        }
        BlockPos linkedTable = restaurant.getSeatTableLinks().stream()
                .filter(link -> link.hasChair(chairPos))
                .map(SeatTableLink::getTablePos)
                .findFirst()
                .orElse(null);

        restaurant.removeSeatTableLinkAt(chairPos);
        RestaurantSeatingApi.clearSeatOrTable(chairPos, level);
        if (linkedTable != null && restaurant.getSeatTableLinks().stream()
                .noneMatch(link -> link.getTablePos().equals(linkedTable))) {
            RestaurantSeatingApi.clearSeatOrTable(linkedTable, level);
        }
        String closedNote = closeIfNoCapabilities(level, restaurant);
        manager.setDirty();
        return new ActionResult(true, "Seat link unregistered from " + restaurant.getName() + "." + closedNote, restaurant);
    }

    private static ActionResult unregisterRestrictedArea(ServerLevel level, RestaurantManager manager,
                                                         Restaurant restaurant, @Nullable BlockPos targetPos) {
        if (targetPos == null) {
            return new ActionResult(false, "Select a restricted area first.", restaurant);
        }
        RestrictedArea match = restaurant.getRestrictedAreas().stream()
                .filter(area -> area.minCorner().equals(targetPos) || area.contains(targetPos))
                .findFirst()
                .orElse(null);
        if (match == null || !restaurant.removeRestrictedArea(match.areaId())) {
            return new ActionResult(false, "That restricted area is not registered to this restaurant.", restaurant);
        }
        CustomerLifecycle.invalidateRestaurantCustomerPaths(level, restaurant.getId());
        manager.setDirty();
        return new ActionResult(true, "Restricted area removed from " + restaurant.getName() + ".", restaurant);
    }

    private static String closeIfNoCapabilities(ServerLevel level, Restaurant restaurant) {
        if (!restaurant.isOpen()) {
            return "";
        }
        if (RestaurantCustomerAccess.inspect(restaurant, level).capabilities().canOpen()) {
            return "";
        }
        restaurant.setOpen(false);
        int leaving = CustomerLifecycle.makeRestaurantCustomersLeave(level, restaurant.getId());
        return leaving > 0
                ? " Restaurant closed (" + leaving + " customer(s) leaving)."
                : " Restaurant closed.";
    }

    private static String formatPos(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }
}
