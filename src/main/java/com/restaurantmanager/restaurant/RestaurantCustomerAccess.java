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
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Runtime-validated customer targets for one restaurant, cached per restaurant to avoid per-tick BFS. */
public record RestaurantCustomerAccess(
        List<BlockPos> doorBells,
        List<BlockPos> cashRegisters,
        List<SeatTableLink> seatTableLinks,
        List<BlockPos> approachPoints
) {
    private static final long CACHE_TTL_TICKS = 60L;
    private static final Map<CacheKey, CachedAccess> CACHE = new ConcurrentHashMap<>();

    private record CacheKey(ResourceKey<Level> dimension, UUID restaurantId) {
    }

    private record CachedAccess(long computedAtTick, int layoutVersion, RestaurantCustomerAccess access) {
    }

    public RestaurantCustomerAccess(List<BlockPos> doorBells,
                                    List<BlockPos> cashRegisters,
                                    List<SeatTableLink> seatTableLinks) {
        this(doorBells, cashRegisters, seatTableLinks, List.of());
    }

    public RestaurantCustomerAccess {
        doorBells = List.copyOf(doorBells);
        cashRegisters = List.copyOf(cashRegisters);
        seatTableLinks = List.copyOf(seatTableLinks);
        approachPoints = approachPoints == null ? List.of() : List.copyOf(approachPoints);
    }

    public static void invalidate(UUID restaurantId) {
        if (restaurantId == null) {
            return;
        }
        CACHE.keySet().removeIf(key -> restaurantId.equals(key.restaurantId()));
    }

    public static void clearCache() {
        CACHE.clear();
    }

    public static RestaurantCustomerAccess inspect(Restaurant restaurant, ServerLevel level) {
        if (restaurant == null || level == null || !restaurant.isActive()) {
            return new RestaurantCustomerAccess(List.of(), List.of(), List.of(), List.of());
        }
        long now = level.getGameTime();
        int layoutVersion = restaurant.getLayoutVersion();
        CacheKey key = new CacheKey(level.dimension(), restaurant.getId());
        CachedAccess cached = CACHE.get(key);
        if (cached != null
                && cached.layoutVersion() == layoutVersion
                && now >= cached.computedAtTick()
                && (now - cached.computedAtTick()) < CACHE_TTL_TICKS) {
            return cached.access();
        }

        RestaurantCustomerAccess computed = inspectFresh(restaurant, level);
        CACHE.put(key, new CachedAccess(now, restaurant.getLayoutVersion(), computed));
        return computed;
    }

    public static RestaurantCustomerAccess inspectFresh(Restaurant restaurant, ServerLevel level) {
        if (restaurant == null || level == null || !restaurant.isActive()) {
            return new RestaurantCustomerAccess(List.of(), List.of(), List.of(), List.of());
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
        List<BlockPos> approaches;
        if (!restaurant.getRestrictedAreas().isEmpty()) {
            RestaurantAreaValidation.ReachabilityReport reachability =
                    RestaurantAreaValidation.inspectReachability(restaurant, level, bells, registers, links);
            bells = bells.stream().filter(reachability.reachableDoorBells()::contains).toList();
            registers = registers.stream().filter(reachability.reachableCashRegisters()::contains).toList();
            links = links.stream()
                    .filter(link -> reachability.reachableSeats().contains(link.getChairPos()))
                    .toList();
            approaches = reachability.approachPoints();
        } else {
            BlockPos anchor = !bells.isEmpty()
                    ? bells.get(0)
                    : restaurant.getSignPos();
            approaches = RestaurantAreaValidation.findApproachPoints(level, restaurant, anchor, null);
        }
        return new RestaurantCustomerAccess(bells, registers, links, approaches);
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
        return new RestaurantCapabilities(!seatTableLinks.isEmpty(), !cashRegisters.isEmpty());
    }

    public boolean supports(CustomerServiceType serviceType) {
        return capabilities().supports(serviceType);
    }

    public Optional<BlockPos> pickApproachPos(Random random) {
        if (approachPoints.isEmpty()) {
            return Optional.empty();
        }
        int index = random == null ? 0 : random.nextInt(approachPoints.size());
        return Optional.of(approachPoints.get(index));
    }

    public Optional<BlockPos> pickApproachPos(net.minecraft.util.RandomSource random) {
        if (approachPoints.isEmpty()) {
            return Optional.empty();
        }
        int index = random == null ? 0 : random.nextInt(approachPoints.size());
        return Optional.of(approachPoints.get(index));
    }

    public Optional<BlockPos> arrivalAnchor(Restaurant restaurant, CustomerServiceType serviceType) {
        if (!doorBells.isEmpty()) {
            return Optional.of(doorBells.get(0));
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
