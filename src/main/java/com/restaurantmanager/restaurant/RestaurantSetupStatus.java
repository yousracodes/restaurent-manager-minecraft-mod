package com.restaurantmanager.restaurant;

import com.restaurantmanager.seating.MarkType;
import com.restaurantmanager.seating.MarkedPoint;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import com.restaurantmanager.setup.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Server-computed setup diagnostics for a restaurant's management screen. */
public record RestaurantSetupStatus(
        RestaurantLayoutMode layoutMode,
        boolean roomDetected,
        String roomSummary,
        @Nullable BlockPos primaryDoorBell,
        int doorBellCount,
        int cashRegisterCount,
        int seatLinkCount,
        boolean dineInReady,
        boolean takeoutReady,
        int invalidBlockCount,
        int restrictedAreaCount,
        String readinessSummary,
        List<SetupBindingEntry> bindings
) {
    public RestaurantSetupStatus {
        layoutMode = layoutMode == null ? RestaurantLayoutMode.ROOM : layoutMode;
        roomSummary = roomSummary == null ? "" : roomSummary;
        readinessSummary = readinessSummary == null ? "" : readinessSummary;
        bindings = bindings == null ? List.of() : List.copyOf(bindings);
    }

    public enum BindingKind {
        DOOR_BELL,
        CASH_REGISTER,
        SEAT_LINK,
        RESTRICTED_AREA;

        public static BindingKind byName(String name) {
            if (name != null) {
                for (BindingKind kind : values()) {
                    if (kind.name().equalsIgnoreCase(name)) {
                        return kind;
                    }
                }
            }
            return DOOR_BELL;
        }
    }

    public enum BindingIssue {
        VALID("Ready"),
        MISSING_BLOCK("Missing"),
        BLOCKED("Blocked"),
        UNLOADED("Unloaded"),
        OUT_OF_RANGE("Too far"),
        UNREACHABLE("Unreachable"),
        INVALID_MARKER("Invalid link");

        private final String label;

        BindingIssue(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public boolean isInvalid() {
            return this == MISSING_BLOCK || this == BLOCKED || this == OUT_OF_RANGE
                    || this == UNREACHABLE || this == INVALID_MARKER;
        }

        public static BindingIssue byName(String name) {
            if (name != null) {
                for (BindingIssue issue : values()) {
                    if (issue.name().equalsIgnoreCase(name)) {
                        return issue;
                    }
                }
            }
            return VALID;
        }
    }

    public record SetupBindingEntry(
            BindingKind kind,
            BlockPos pos,
            BlockPos secondaryPos,
            boolean primary,
            BindingIssue issue
    ) {
        public SetupBindingEntry {
            kind = kind == null ? BindingKind.DOOR_BELL : kind;
            pos = pos == null ? BlockPos.ZERO : pos.immutable();
            secondaryPos = secondaryPos == null ? BlockPos.ZERO : secondaryPos.immutable();
            issue = issue == null ? BindingIssue.VALID : issue;
        }
    }

    public static RestaurantSetupStatus inspect(Restaurant restaurant, ServerLevel level) {
        if (restaurant == null) {
            return empty();
        }
        boolean hasLoadedSign = level != null && level.hasChunkAt(restaurant.getSignPos());
        Optional<Restaurant> detected = hasLoadedSign
                ? RestaurantDetector.detect(level, restaurant.getSignPos())
                : Optional.empty();
        boolean roomDetected = detected.isPresent();
        String roomSummary = detected.map(value -> formatBoundsSize(value.getBounds()))
                .orElseGet(() -> restaurant.getLayoutMode() == RestaurantLayoutMode.ROOM
                        && hasRoomBounds(restaurant.getBounds())
                        ? formatBoundsSize(restaurant.getBounds())
                        : "");

        List<SetupBindingEntry> entries = new ArrayList<>();
        int doorBellCount = 0;
        int validDoorBells = 0;
        int cashRegisterCount = 0;
        int validCashRegisters = 0;
        int invalidCount = 0;
        List<BlockPos> validBellPositions = new ArrayList<>();
        List<BlockPos> validRegisterPositions = new ArrayList<>();
        List<SeatTableLink> validSeatLinkObjects = new ArrayList<>();

        List<RestaurantServiceBinding> sortedServiceBindings = restaurant.getServiceBindings().stream()
                .sorted(Comparator
                        .comparing((RestaurantServiceBinding binding) -> binding.role().ordinal())
                        .thenComparing(Comparator.comparing(RestaurantServiceBinding::primary).reversed())
                        .thenComparingLong(binding -> binding.pos().asLong()))
                .toList();

        for (RestaurantServiceBinding binding : sortedServiceBindings) {
            BindingIssue issue = validateServiceBinding(restaurant, binding, level);
            BindingKind kind = binding.role() == RestaurantServiceRole.DOOR_BELL
                    ? BindingKind.DOOR_BELL
                    : BindingKind.CASH_REGISTER;
            entries.add(new SetupBindingEntry(kind, binding.pos(), BlockPos.ZERO, binding.primary(), issue));

            if (binding.role() == RestaurantServiceRole.DOOR_BELL) {
                doorBellCount++;
                if (issue == BindingIssue.VALID) {
                    validDoorBells++;
                    validBellPositions.add(binding.pos());
                }
            } else {
                cashRegisterCount++;
                if (issue == BindingIssue.VALID) {
                    validCashRegisters++;
                    validRegisterPositions.add(binding.pos());
                }
            }
            if (issue.isInvalid()) {
                invalidCount++;
            }
        }

        int seatLinkCount = restaurant.getSeatTableLinks().size();
        int validSeatLinks = 0;
        for (SeatTableLink link : restaurant.getSeatTableLinks()) {
            BindingIssue issue = validateSeatLink(restaurant, link, level);
            entries.add(new SetupBindingEntry(
                    BindingKind.SEAT_LINK, link.getChairPos(), link.getTablePos(), false, issue));
            if (issue == BindingIssue.VALID) {
                validSeatLinks++;
                validSeatLinkObjects.add(link);
            } else if (issue.isInvalid()) {
                invalidCount++;
            }
        }

        int unreachableCount = 0;
        if (level != null && !restaurant.getRestrictedAreas().isEmpty()) {
            RestaurantAreaValidation.ReachabilityReport reachability =
                    RestaurantAreaValidation.inspectReachability(
                            restaurant, level, validBellPositions, validRegisterPositions, validSeatLinkObjects);
            for (int i = 0; i < entries.size(); i++) {
                SetupBindingEntry entry = entries.get(i);
                if (entry.issue() != BindingIssue.VALID) {
                    continue;
                }
                boolean reachable = switch (entry.kind()) {
                    case DOOR_BELL -> reachability.reachableDoorBells().contains(entry.pos());
                    case CASH_REGISTER -> reachability.reachableCashRegisters().contains(entry.pos());
                    case SEAT_LINK -> reachability.reachableSeats().contains(entry.pos());
                    case RESTRICTED_AREA -> true;
                };
                if (!reachable) {
                    entries.set(i, new SetupBindingEntry(
                            entry.kind(), entry.pos(), entry.secondaryPos(), entry.primary(), BindingIssue.UNREACHABLE));
                    unreachableCount++;
                    invalidCount++;
                    switch (entry.kind()) {
                        case DOOR_BELL -> validDoorBells = Math.max(0, validDoorBells - 1);
                        case CASH_REGISTER -> validCashRegisters = Math.max(0, validCashRegisters - 1);
                        case SEAT_LINK -> validSeatLinks = Math.max(0, validSeatLinks - 1);
                        case RESTRICTED_AREA -> {
                        }
                    }
                }
            }
        }

        for (RestrictedArea area : restaurant.getRestrictedAreas()) {
            BindingIssue issue = area.allCornersWithinRange(restaurant.getSignPos(), MAX_BIND_DISTANCE_SQR)
                    ? BindingIssue.VALID
                    : BindingIssue.OUT_OF_RANGE;
            entries.add(new SetupBindingEntry(
                    BindingKind.RESTRICTED_AREA, area.minCorner(), area.maxCorner(), false, issue));
            if (issue.isInvalid()) {
                invalidCount++;
            }
        }

        boolean dineInReady = validDoorBells > 0 && validSeatLinks > 0;
        boolean takeoutReady = validCashRegisters > 0;
        String readinessSummary = buildReadinessSummary(
                dineInReady, takeoutReady, doorBellCount, cashRegisterCount, seatLinkCount,
                invalidCount, unreachableCount);

        return new RestaurantSetupStatus(
                restaurant.getLayoutMode(),
                roomDetected,
                roomSummary,
                restaurant.getDoorBellPos().orElse(null),
                doorBellCount,
                cashRegisterCount,
                seatLinkCount,
                dineInReady,
                takeoutReady,
                invalidCount,
                restaurant.getRestrictedAreas().size(),
                readinessSummary,
                entries
        );
    }

    public static RestaurantSetupStatus empty() {
        return new RestaurantSetupStatus(
                RestaurantLayoutMode.ROOM,
                false,
                "",
                null,
                0,
                0,
                0,
                false,
                false,
                0,
                0,
                "No setup data.",
                List.of()
        );
    }

    private static final double MAX_BIND_DISTANCE_SQR = 64.0 * 64.0;

    private static BindingIssue validateServiceBinding(Restaurant restaurant, RestaurantServiceBinding binding,
                                                       @Nullable ServerLevel level) {
        if (restaurant.getSignPos().distSqr(binding.pos()) > MAX_BIND_DISTANCE_SQR) {
            return BindingIssue.OUT_OF_RANGE;
        }
        if (level == null || !level.hasChunkAt(binding.pos())) {
            return BindingIssue.UNLOADED;
        }
        boolean matchesBlock = binding.role() == RestaurantServiceRole.DOOR_BELL
                ? level.getBlockState(binding.pos()).is(ModBlocks.DOOR_BELL.get())
                : level.getBlockState(binding.pos()).is(ModBlocks.CASH_REGISTER.get());
        if (!matchesBlock) {
            return BindingIssue.MISSING_BLOCK;
        }
        if (!RestaurantCustomerAccess.hasWalkableServiceInteraction(binding.pos(), binding.role(), level)) {
            return BindingIssue.BLOCKED;
        }
        return BindingIssue.VALID;
    }

    private static BindingIssue validateSeatLink(Restaurant restaurant, SeatTableLink link, @Nullable ServerLevel level) {
        BlockPos chair = link.getChairPos();
        BlockPos table = link.getTablePos();
        if (restaurant.getSignPos().distSqr(chair) > MAX_BIND_DISTANCE_SQR
                || restaurant.getSignPos().distSqr(table) > MAX_BIND_DISTANCE_SQR) {
            return BindingIssue.OUT_OF_RANGE;
        }
        if (level == null || !level.hasChunkAt(chair) || !level.hasChunkAt(table)) {
            return BindingIssue.UNLOADED;
        }
        if (level.getBlockState(chair).isAir() || level.getBlockState(table).isAir()) {
            return BindingIssue.MISSING_BLOCK;
        }
        Optional<MarkedPoint> chairPoint = RestaurantSeatingApi.getPoint(chair, level);
        Optional<MarkedPoint> tablePoint = RestaurantSeatingApi.getPoint(table, level);
        boolean chairValid = chairPoint.filter(point -> point.getType() == MarkType.SEAT)
                .filter(point -> markerBelongsTo(point, restaurant))
                .isPresent();
        boolean tableValid = tablePoint.filter(point -> point.getType() == MarkType.TABLE)
                .filter(point -> markerBelongsTo(point, restaurant))
                .isPresent();
        return chairValid && tableValid ? BindingIssue.VALID : BindingIssue.INVALID_MARKER;
    }

    private static boolean markerBelongsTo(MarkedPoint point, Restaurant restaurant) {
        UUID markerOwner = point.getRestaurantId();
        if (restaurant.getLayoutMode() == RestaurantLayoutMode.MANUAL) {
            return restaurant.getId().equals(markerOwner);
        }
        return markerOwner == null || restaurant.getId().equals(markerOwner);
    }

    private static String buildReadinessSummary(boolean dineInReady, boolean takeoutReady,
                                                int doorBellCount, int cashRegisterCount,
                                                int seatLinkCount, int invalidCount, int unreachableCount) {
        if (dineInReady && takeoutReady) {
            if (unreachableCount > 0) {
                return "Dine-in and takeout ready (warning: " + unreachableCount + " unreachable target(s)).";
            }
            return invalidCount > 0
                    ? "Dine-in and takeout ready (" + invalidCount + " invalid block(s))."
                    : "Dine-in and takeout ready.";
        }
        if (takeoutReady) {
            if (doorBellCount == 0 && seatLinkCount == 0) {
                return "Takeout ready; dine-in needs a Door Bell and linked chair/table.";
            }
            if (doorBellCount == 0) {
                return "Takeout ready; dine-in needs a Door Bell.";
            }
            if (seatLinkCount == 0) {
                return "Takeout ready; dine-in needs at least one linked chair and table.";
            }
            if (unreachableCount > 0) {
                return "Takeout ready; warning: dine-in targets are unreachable due to restricted areas.";
            }
            return "Takeout ready; dine-in setup has invalid or blocked blocks.";
        }
        if (dineInReady) {
            if (unreachableCount > 0) {
                return "Dine-in ready; warning: takeout Cash Register is unreachable due to restricted areas.";
            }
            return cashRegisterCount == 0
                    ? "Dine-in ready; takeout needs a Cash Register."
                    : "Dine-in ready; takeout Cash Register is missing or blocked.";
        }
        if (unreachableCount > 0) {
            return "Warning: setup unreachable due to restricted areas (" + unreachableCount + " target(s)).";
        }
        if (invalidCount > 0) {
            return "Not ready: " + invalidCount + " invalid or missing block(s).";
        }
        return "Needs a Cash Register for takeout, or a Door Bell and linked chair/table.";
    }

    private static boolean hasRoomBounds(AABB bounds) {
        return bounds != null && bounds.getXsize() >= 3.0 && bounds.getYsize() >= 3.0 && bounds.getZsize() >= 3.0;
    }

    private static String formatBoundsSize(AABB bounds) {
        return (int) Math.round(bounds.getXsize()) + "x"
                + (int) Math.round(bounds.getYsize()) + "x"
                + (int) Math.round(bounds.getZsize());
    }
}
