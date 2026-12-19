package com.restaurantmanager.restaurant;

import com.restaurantmanager.block.CashRegisterBlock;
import com.restaurantmanager.block.DoorBellBlock;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import com.restaurantmanager.seating.SeatingMarkSavedData;
import com.restaurantmanager.setup.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Server-side validation and reachability checks for restaurant restricted areas. */
public final class RestaurantAreaValidation {
    private static final int MAX_REACHABILITY_VISITED_NODES = 16384;
    private static final double MAX_REACHABILITY_RANGE_SQR = 72.0 * 72.0;
    private static final int APPROACH_IDEAL_FORWARD = 4;
    private static final int APPROACH_MIN_SPACING_SQR = 2 * 2;
    private static final int MAX_APPROACH_POINTS = 6;

    private RestaurantAreaValidation() {
    }

    public record ReachabilityReport(
            boolean hasDineInSpawn,
            boolean hasTakeoutSpawn,
            Set<BlockPos> reachableDoorBells,
            Set<BlockPos> reachableCashRegisters,
            Set<BlockPos> reachableSeats,
            List<BlockPos> approachPoints
    ) {
        public ReachabilityReport(boolean hasDineInSpawn,
                                  boolean hasTakeoutSpawn,
                                  Set<BlockPos> reachableDoorBells,
                                  Set<BlockPos> reachableCashRegisters,
                                  Set<BlockPos> reachableSeats) {
            this(hasDineInSpawn, hasTakeoutSpawn, reachableDoorBells, reachableCashRegisters, reachableSeats, List.of());
        }

        public boolean isDineInReachable() {
            return hasDineInSpawn && !reachableSeats.isEmpty();
        }

        public boolean isTakeoutReachable() {
            return hasTakeoutSpawn && !reachableCashRegisters.isEmpty();
        }
    }

    /**
     * Service interaction targets (Door Bells, Cash Registers, and their customer interaction spots)
     * cannot be covered by a restricted area.
     */
    public static boolean coversServiceInteractionTarget(Restaurant restaurant, RestrictedArea candidate,
                                                         @Nullable ServerLevel level) {
        if (restaurant == null || candidate == null) {
            return false;
        }
        for (RestaurantServiceBinding binding : restaurant.getServiceBindings()) {
            BlockPos pos = binding.pos();
            if (candidate.contains(pos)) {
                return true;
            }
            if (level != null && level.hasChunkAt(pos)) {
                BlockPos interactionFeet = serviceInteractionPos(pos, binding.role(), level);
                if (candidate.contains(interactionFeet) || candidate.contains(interactionFeet.above())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static BlockPos serviceInteractionPos(BlockPos pos, RestaurantServiceRole role, ServerLevel level) {
        BlockState state = level.getBlockState(pos);
        Direction facing;
        Vec3 interaction;
        if (role == RestaurantServiceRole.DOOR_BELL) {
            facing = state.hasProperty(DoorBellBlock.FACING) ? state.getValue(DoorBellBlock.FACING) : Direction.NORTH;
            interaction = RestaurantSeatingApi.getDoorBellInteractionPosition(pos, facing, level);
        } else {
            facing = state.hasProperty(CashRegisterBlock.FACING) ? state.getValue(CashRegisterBlock.FACING) : Direction.NORTH;
            interaction = RestaurantSeatingApi.getCounterInteractionPosition(pos, facing, level);
        }
        return BlockPos.containing(interaction);
    }

    public static List<BlockPos> findValidSpawnCandidates(ServerLevel level, Restaurant restaurant, BlockPos anchorPos) {
        if (level == null || restaurant == null || anchorPos == null || !level.hasChunkAt(anchorPos)) {
            return List.of();
        }
        BlockState anchorState = level.getBlockState(anchorPos);
        Direction facing = anchorState.hasProperty(com.restaurantmanager.block.RestaurantSignBlock.FACING)
                ? anchorState.getValue(com.restaurantmanager.block.RestaurantSignBlock.FACING)
                : anchorState.hasProperty(DoorBellBlock.FACING)
                ? anchorState.getValue(DoorBellBlock.FACING)
                : anchorState.hasProperty(CashRegisterBlock.FACING)
                ? anchorState.getValue(CashRegisterBlock.FACING)
                : Direction.NORTH;
        List<BlockPos> candidates = List.of(
                anchorPos.relative(facing).above(),
                anchorPos.relative(facing),
                anchorPos.relative(facing).below(),
                anchorPos.relative(facing).relative(facing.getClockWise()).above(),
                anchorPos.relative(facing).relative(facing.getCounterClockWise()).above(),
                anchorPos.relative(facing, 2).above(),
                anchorPos.above(),
                anchorPos.relative(facing.getOpposite()).above(),
                anchorPos.relative(facing.getOpposite())
        );
        List<BlockPos> valid = new ArrayList<>();
        for (BlockPos pos : candidates) {
            if (isValidSpawnPos(level, restaurant, pos)) {
                valid.add(pos.immutable());
            }
        }
        return valid;
    }

    public static boolean isValidSpawnPos(ServerLevel level, Restaurant restaurant, BlockPos pos) {
        if (level == null || restaurant == null || pos == null || !level.hasChunkAt(pos)) {
            return false;
        }
        if (restaurant.isPositionRestricted(pos) || restaurant.isPositionRestricted(pos.above())) {
            return false;
        }
        return isPassableWalkable(level, restaurant, pos, SeatingMarkSavedData.get(level), false);
    }

    public static ReachabilityReport inspectReachability(Restaurant restaurant, ServerLevel level,
                                                         List<BlockPos> doorBells,
                                                         List<BlockPos> cashRegisters,
                                                         List<SeatTableLink> seatLinks) {
        if (restaurant == null || level == null) {
            return new ReachabilityReport(false, false, Set.of(), Set.of(), Set.of());
        }
        if (restaurant.getRestrictedAreas().isEmpty()) {
            Set<BlockPos> seatChairs = new HashSet<>();
            for (SeatTableLink link : seatLinks) {
                seatChairs.add(link.getChairPos());
            }
            BlockPos anchor = !doorBells.isEmpty()
                    ? doorBells.get(0)
                    : restaurant.getSignPos();
            List<BlockPos> approachPoints = findApproachPoints(level, restaurant, anchor, null);
            return new ReachabilityReport(
                    true,
                    true,
                    Set.copyOf(doorBells),
                    Set.copyOf(cashRegisters),
                    Set.copyOf(seatChairs),
                    approachPoints
            );
        }

        List<BlockPos> dineInSpawns = collectSpawnCandidates(level, restaurant, doorBells, restaurant.getSignPos());
        List<BlockPos> takeoutSpawns = !dineInSpawns.isEmpty()
                ? dineInSpawns
                : collectSpawnCandidates(level, restaurant,
                !cashRegisters.isEmpty() ? cashRegisters : doorBells, restaurant.getSignPos());

        SeatingMarkSavedData marks = SeatingMarkSavedData.get(level);
        Set<BlockPos> dineInTargets = new HashSet<>();
        for (BlockPos bell : doorBells) {
            dineInTargets.add(serviceInteractionPos(bell, RestaurantServiceRole.DOOR_BELL, level));
        }
        for (SeatTableLink link : seatLinks) {
            BlockPos chair = link.getChairPos();
            if (!restaurant.isPositionRestricted(chair)) {
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    BlockPos approach = chair.relative(direction);
                    if (isPassableWalkable(level, restaurant, approach, marks, true)) {
                        dineInTargets.add(approach);
                    }
                }
            }
        }
        Set<BlockPos> takeoutTargets = new HashSet<>();
        for (BlockPos bell : doorBells) {
            takeoutTargets.add(serviceInteractionPos(bell, RestaurantServiceRole.DOOR_BELL, level));
        }
        for (BlockPos register : cashRegisters) {
            takeoutTargets.add(serviceInteractionPos(register, RestaurantServiceRole.CASH_REGISTER, level));
        }

        Set<BlockPos> dineInReachable = !dineInSpawns.isEmpty()
                ? floodFill(level, restaurant, dineInSpawns, dineInTargets, marks)
                : Set.of();
        Set<BlockPos> takeoutReachable = takeoutSpawns.equals(dineInSpawns)
                ? dineInReachable
                : (!takeoutSpawns.isEmpty() ? floodFill(level, restaurant, takeoutSpawns, takeoutTargets, marks) : Set.of());

        Set<BlockPos> reachableBells = new HashSet<>();
        for (BlockPos bell : doorBells) {
            BlockPos bellFeet = serviceInteractionPos(bell, RestaurantServiceRole.DOOR_BELL, level);
            if (isTargetReached(bellFeet, dineInReachable) || isTargetReached(bellFeet, takeoutReachable)) {
                reachableBells.add(bell);
            }
        }

        Set<BlockPos> reachableRegisters = new HashSet<>();
        for (BlockPos register : cashRegisters) {
            BlockPos registerFeet = serviceInteractionPos(register, RestaurantServiceRole.CASH_REGISTER, level);
            if (isTargetReached(registerFeet, takeoutReachable)) {
                reachableRegisters.add(register);
            }
        }

        Set<BlockPos> reachableSeats = new HashSet<>();
        for (SeatTableLink link : seatLinks) {
            BlockPos chair = link.getChairPos();
            if (restaurant.isPositionRestricted(chair)) {
                continue;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos approach = chair.relative(direction);
                if (isTargetReached(approach, dineInReachable)
                        && isPassableWalkable(level, restaurant, approach, marks, true)) {
                    reachableSeats.add(chair);
                    break;
                }
            }
        }

        BlockPos approachAnchor = !doorBells.isEmpty()
                ? doorBells.get(0)
                : restaurant.getSignPos();
        Set<BlockPos> combinedReachable = dineInReachable.isEmpty() ? takeoutReachable : dineInReachable;
        List<BlockPos> approachPoints = findApproachPoints(level, restaurant, approachAnchor, combinedReachable);

        return new ReachabilityReport(
                !dineInSpawns.isEmpty(),
                !takeoutSpawns.isEmpty(),
                Set.copyOf(reachableBells),
                Set.copyOf(reachableRegisters),
                Set.copyOf(reachableSeats),
                approachPoints
        );
    }

    /**
     * Picks walkable, non-restricted approach/departure points ~4 blocks in front of the
     * anchor (Door Bell if placed, otherwise the Restaurant Sign) so customers spawn naturally
     * in front of the restaurant and walk in to seats or the cash register.
     */
    public static List<BlockPos> findApproachPoints(ServerLevel level,
                                                    Restaurant restaurant,
                                                    BlockPos anchorPos,
                                                    @Nullable Set<BlockPos> reachableSet) {
        if (level == null || restaurant == null || anchorPos == null || !level.hasChunkAt(anchorPos)) {
            return List.of();
        }
        SeatingMarkSavedData marks = SeatingMarkSavedData.get(level);
        Direction facing = resolveAnchorFacing(level, anchorPos);
        Direction right = facing.getClockWise();
        List<BlockPos> candidates = new ArrayList<>();

        // Prefer spots directly in front of the sign/doorbell (~4 blocks away, slight lateral spread).
        int[] forwardDistances = {APPROACH_IDEAL_FORWARD, 3, 5, 2};
        int[] lateralOffsets = {0, -1, 1, -2, 2};
        for (int forward : forwardDistances) {
            for (int lateral : lateralOffsets) {
                BlockPos column = anchorPos.relative(facing, forward).relative(right, lateral);
                BlockPos walkable = findWalkableAtColumn(level, restaurant, column, marks, reachableSet);
                if (walkable != null) {
                    candidates.add(walkable);
                }
            }
        }

        // Fallback: if the front of the sign is walled off or restricted, sample a 4-block ring around it.
        if (candidates.isEmpty()) {
            int[] radii = {APPROACH_IDEAL_FORWARD, 3, 5};
            for (int radius : radii) {
                for (int step = 0; step < 12; step++) {
                    double angle = (Math.PI * 2.0 * step) / 12.0;
                    int x = anchorPos.getX() + (int) Math.round(Math.cos(angle) * radius);
                    int z = anchorPos.getZ() + (int) Math.round(Math.sin(angle) * radius);
                    BlockPos column = new BlockPos(x, anchorPos.getY(), z);
                    BlockPos walkable = findWalkableAtColumn(level, restaurant, column, marks, reachableSet);
                    if (walkable != null) {
                        candidates.add(walkable);
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            return findValidSpawnCandidates(level, restaurant, anchorPos);
        }

        List<BlockPos> selected = new ArrayList<>(MAX_APPROACH_POINTS);
        for (BlockPos candidate : candidates) {
            boolean tooClose = false;
            for (BlockPos existing : selected) {
                if (existing.distSqr(candidate) < APPROACH_MIN_SPACING_SQR) {
                    tooClose = true;
                    break;
                }
            }
            if (!tooClose) {
                selected.add(candidate);
                if (selected.size() >= MAX_APPROACH_POINTS) {
                    break;
                }
            }
        }
        return List.copyOf(selected);
    }

    public static Direction resolveAnchorFacing(ServerLevel level, BlockPos anchorPos) {
        BlockState anchorState = level.getBlockState(anchorPos);
        if (anchorState.hasProperty(com.restaurantmanager.block.RestaurantSignBlock.FACING)) {
            return anchorState.getValue(com.restaurantmanager.block.RestaurantSignBlock.FACING);
        }
        if (anchorState.hasProperty(DoorBellBlock.FACING)) {
            return anchorState.getValue(DoorBellBlock.FACING);
        }
        if (anchorState.hasProperty(CashRegisterBlock.FACING)) {
            return anchorState.getValue(CashRegisterBlock.FACING);
        }
        return Direction.NORTH;
    }

    @Nullable
    private static BlockPos findWalkableAtColumn(ServerLevel level,
                                                 Restaurant restaurant,
                                                 BlockPos column,
                                                 SeatingMarkSavedData marks,
                                                 @Nullable Set<BlockPos> reachableSet) {
        int[] yOffsets = {0, -1, 1, -2, -3, -4, -5, -6, 2};
        for (int dy : yOffsets) {
            BlockPos pos = column.offset(0, dy, 0);
            if (!isPassableWalkable(level, restaurant, pos, marks, true)) {
                continue;
            }
            if (reachableSet != null && !reachableSet.isEmpty() && !isTargetReached(pos, reachableSet)) {
                continue;
            }
            return pos.immutable();
        }
        return null;
    }

    private static boolean isTargetReached(BlockPos target, Set<BlockPos> visited) {
        return visited.contains(target) || visited.contains(target.above()) || visited.contains(target.below());
    }

    private static List<BlockPos> collectSpawnCandidates(ServerLevel level, Restaurant restaurant,
                                                         List<BlockPos> anchors, BlockPos fallbackAnchor) {
        List<BlockPos> result = new ArrayList<>();
        if (anchors != null) {
            for (BlockPos anchor : anchors) {
                for (BlockPos candidate : findValidSpawnCandidates(level, restaurant, anchor)) {
                    if (!result.contains(candidate)) {
                        result.add(candidate);
                    }
                }
            }
        }
        if (result.isEmpty() && fallbackAnchor != null) {
            result.addAll(findValidSpawnCandidates(level, restaurant, fallbackAnchor));
        }
        return result;
    }

    private static Set<BlockPos> floodFill(ServerLevel level, Restaurant restaurant,
                                           List<BlockPos> starts, Set<BlockPos> goals,
                                           SeatingMarkSavedData marks) {
        Set<BlockPos> visited = new HashSet<>();
        Set<BlockPos> remainingGoals = new HashSet<>(goals);
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        BlockPos signPos = restaurant.getSignPos();
        for (BlockPos start : starts) {
            if (visited.add(start)) {
                queue.add(start);
                markReachedGoals(start, remainingGoals);
            }
        }
        if (remainingGoals.isEmpty()) {
            return visited;
        }
        while (!queue.isEmpty() && visited.size() < MAX_REACHABILITY_VISITED_NODES) {
            BlockPos current = queue.poll();
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos horizontal = current.relative(direction);
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos next = horizontal.offset(0, dy, 0);
                    if (visited.contains(next) || signPos.distSqr(next) > MAX_REACHABILITY_RANGE_SQR) {
                        continue;
                    }
                    if (!isPassableWalkable(level, restaurant, next, marks, true)) {
                        continue;
                    }
                    if (visited.add(next)) {
                        queue.add(next);
                        markReachedGoals(next, remainingGoals);
                        if (remainingGoals.isEmpty() || visited.size() >= MAX_REACHABILITY_VISITED_NODES) {
                            return visited;
                        }
                    }
                    break;
                }
            }
        }
        return visited;
    }

    private static void markReachedGoals(BlockPos reached, Set<BlockPos> remainingGoals) {
        if (remainingGoals.isEmpty()) {
            return;
        }
        remainingGoals.remove(reached);
        remainingGoals.remove(reached.above());
        remainingGoals.remove(reached.below());
    }

    private static boolean isPassableWalkable(ServerLevel level, Restaurant restaurant, BlockPos pos,
                                              SeatingMarkSavedData marks, boolean checkFurnitureMarks) {
        if (!level.hasChunkAt(pos)) {
            return false;
        }
        if (restaurant.isPositionRestricted(pos) || restaurant.isPositionRestricted(pos.above())) {
            return false;
        }
        if (checkFurnitureMarks && (marks.isSeat(pos) || marks.isTable(pos)
                || marks.isSeat(pos.below()) || marks.isTable(pos.below()))) {
            return false;
        }
        if (!isBlockPassable(level, pos) || !isBlockPassable(level, pos.above())) {
            return false;
        }
        return !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
    }

    private static boolean isBlockPassable(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof DoorBlock door) {
            return door.type().canOpenByHand() || state.getValue(DoorBlock.OPEN);
        }
        return state.getCollisionShape(level, pos).isEmpty();
    }
}
