package com.restaurantmanager.restaurant;

import com.restaurantmanager.block.CashRegisterBlock;
import com.restaurantmanager.block.DoorBellBlock;
import com.restaurantmanager.entity.CustomerServiceType;
import com.restaurantmanager.seating.MarkType;
import com.restaurantmanager.seating.MarkedPoint;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import com.restaurantmanager.setup.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Comparator;

/** Runtime-validated customer targets for one restaurant. */
public record RestaurantCustomerAccess(
        List<BlockPos> doorBells,
        List<BlockPos> cashRegisters,
        List<SeatTableLink> seatTableLinks
) {
    public RestaurantCustomerAccess {
        doorBells = List.copyOf(doorBells);
        cashRegisters = List.copyOf(cashRegisters);
        seatTableLinks = List.copyOf(seatTableLinks);
    }

    public static RestaurantCustomerAccess inspect(Restaurant restaurant, ServerLevel level) {
        if (restaurant == null || level == null || !restaurant.isActive()) {
            return new RestaurantCustomerAccess(List.of(), List.of(), List.of());
        }
        RestaurantManager manager = RestaurantManager.get(level);
        if (restaurant.getLayoutMode() == RestaurantLayoutMode.ROOM
                && restaurant.getServiceBindings().isEmpty()) {
            manager.refreshLayoutBlocks(restaurant, level);
        }

        List<BlockPos> bells = validServiceBlocks(restaurant, RestaurantServiceRole.DOOR_BELL, level);
        List<BlockPos> registers = validServiceBlocks(restaurant, RestaurantServiceRole.CASH_REGISTER, level);
        List<SeatTableLink> links = restaurant.getSeatTableLinks().stream()
                .filter(link -> isUsableSeatLink(restaurant, link, level))
                .toList();
        if (!restaurant.getRestrictedAreas().isEmpty()) {
            RestaurantAreaValidation.ReachabilityReport reachability =
                    RestaurantAreaValidation.inspectReachability(restaurant, level, bells, registers, links);
            bells = bells.stream().filter(reachability.reachableDoorBells()::contains).toList();
            registers = registers.stream().filter(reachability.reachableCashRegisters()::contains).toList();
            links = links.stream()
                    .filter(link -> reachability.reachableSeats().contains(link.getChairPos()))
                    .toList();
        }
        return new RestaurantCustomerAccess(bells, registers, links);
    }

    private static List<BlockPos> validServiceBlocks(Restaurant restaurant, RestaurantServiceRole role,
                                                     ServerLevel level) {
        return restaurant.getServiceBindings(role).stream()
                .sorted(Comparator.comparing(RestaurantServiceBinding::primary).reversed())
                .map(RestaurantServiceBinding::pos)
                .filter(level::hasChunkAt)
                .filter(pos -> role == RestaurantServiceRole.DOOR_BELL
                        ? level.getBlockState(pos).is(ModBlocks.DOOR_BELL.get())
                        : level.getBlockState(pos).is(ModBlocks.CASH_REGISTER.get()))
                .filter(pos -> hasWalkableServiceInteraction(pos, role, level, restaurant))
                .toList();
    }

    public static boolean hasWalkableServiceInteraction(BlockPos pos, RestaurantServiceRole role,
                                                         ServerLevel level) {
        return hasWalkableServiceInteraction(pos, role, level, null);
    }

    public static boolean hasWalkableServiceInteraction(BlockPos pos, RestaurantServiceRole role,
                                                         ServerLevel level,
                                                         @javax.annotation.Nullable Restaurant restaurant) {
        var state = level.getBlockState(pos);
        Direction facing;
        Vec3 interaction;
        if (role == RestaurantServiceRole.DOOR_BELL) {
            facing = state.hasProperty(DoorBellBlock.FACING) ? state.getValue(DoorBellBlock.FACING) : Direction.NORTH;
            interaction = RestaurantSeatingApi.getDoorBellInteractionPosition(pos, facing, level);
        } else {
            facing = state.hasProperty(CashRegisterBlock.FACING) ? state.getValue(CashRegisterBlock.FACING) : Direction.NORTH;
            interaction = RestaurantSeatingApi.getCounterInteractionPosition(pos, facing, level);
        }
        BlockPos feet = BlockPos.containing(interaction);
        if (restaurant != null && (restaurant.isPositionRestricted(pos)
                || restaurant.isPositionRestricted(feet)
                || restaurant.isPositionRestricted(feet.above()))) {
            return false;
        }
        return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                && !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty();
    }

    public RestaurantCapabilities capabilities() {
        return new RestaurantCapabilities(!doorBells.isEmpty() && !seatTableLinks.isEmpty(), !cashRegisters.isEmpty());
    }

    public boolean supports(CustomerServiceType serviceType) {
        return capabilities().supports(serviceType);
    }

    public Optional<BlockPos> arrivalAnchor(Restaurant restaurant, CustomerServiceType serviceType) {
        if (!doorBells.isEmpty()) {
            return Optional.of(doorBells.get(0));
        }
        if (serviceType == CustomerServiceType.TAKEOUT && !cashRegisters.isEmpty()) {
            return Optional.of(cashRegisters.get(0));
        }
        return restaurant == null ? Optional.empty() : Optional.of(restaurant.getSignPos());
    }

    public boolean containsCounter(BlockPos pos) {
        return pos != null && cashRegisters.contains(pos);
    }

    public boolean containsSeat(BlockPos chairPos) {
        return chairPos != null && seatTableLinks.stream().anyMatch(link -> link.hasChair(chairPos));
    }

    private static boolean isUsableSeatLink(Restaurant restaurant, SeatTableLink link, ServerLevel level) {
        BlockPos chair = link.getChairPos();
        BlockPos table = link.getTablePos();
        if (!level.hasChunkAt(chair) || !level.hasChunkAt(table)) {
            return false;
        }
        Optional<MarkedPoint> chairPoint = RestaurantSeatingApi.getPoint(chair, level);
        Optional<MarkedPoint> tablePoint = RestaurantSeatingApi.getPoint(table, level);
        return chairPoint.filter(point -> point.getType() == MarkType.SEAT)
                .filter(point -> markerBelongsTo(point, restaurant))
                .isPresent()
                && tablePoint.filter(point -> point.getType() == MarkType.TABLE)
                .filter(point -> markerBelongsTo(point, restaurant))
                .isPresent();
    }

    private static boolean markerBelongsTo(MarkedPoint point, Restaurant restaurant) {
        UUID markerOwner = point.getRestaurantId();
        if (restaurant.getLayoutMode() == RestaurantLayoutMode.MANUAL) {
            return restaurant.getId().equals(markerOwner);
        }
        return markerOwner == null || restaurant.getId().equals(markerOwner);
    }
}
