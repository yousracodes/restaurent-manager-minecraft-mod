package com.restaurantmanager.restaurant;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class Restaurant {
    public static final int MAX_RESTRICTED_AREAS = 32;

    private final UUID id;
    private BlockPos signPos;
    private AABB bounds;
    private RestaurantLayoutMode layoutMode;
    private int reputation;
    private int customersServed;
    private int ordersCompleted;
    private int ordersFailed;
    private int customersLost;
    private int moneyEarned;
    private boolean open;
    private boolean active;
    private String name;
    private UUID ownerUuid;
    private String ownerName;
    private final List<RestaurantMenu> menus = new ArrayList<>();
    private final List<RestaurantServiceBinding> serviceBindings = new ArrayList<>();
    private final List<SeatTableLink> seatTableLinks = new ArrayList<>();
    private final List<RestrictedArea> restrictedAreas = new ArrayList<>();
    private final Map<ResourceLocation, Integer> customPrices = new LinkedHashMap<>();
    private int discountPercent = 0;
    private int layoutVersion = 0;

    public Restaurant(UUID id, BlockPos signPos, AABB bounds, int reputation, int customersServed, int ordersCompleted,
                      int ordersFailed, int customersLost, int moneyEarned, boolean open, String name,
                      UUID ownerUuid, String ownerName, RestaurantMenu menu) {
        this(id, signPos, bounds, reputation, customersServed, ordersCompleted, ordersFailed, customersLost,
                moneyEarned, open, true, name, ownerUuid, ownerName, menu == null ? List.of() : List.of(menu));
    }

    public Restaurant(UUID id, BlockPos signPos, AABB bounds, int reputation, int customersServed, int ordersCompleted,
                      int ordersFailed, int customersLost, int moneyEarned, boolean open, boolean active, String name,
                      UUID ownerUuid, String ownerName, RestaurantMenu menu) {
        this(id, signPos, bounds, reputation, customersServed, ordersCompleted, ordersFailed, customersLost,
                moneyEarned, open, active, name, ownerUuid, ownerName, menu == null ? List.of() : List.of(menu));
    }

    public Restaurant(UUID id, BlockPos signPos, AABB bounds, int reputation, int customersServed, int ordersCompleted,
                      int ordersFailed, int customersLost, int moneyEarned, boolean open, boolean active, String name,
                      UUID ownerUuid, String ownerName, List<RestaurantMenu> menus) {
        this(id, signPos, bounds, reputation, customersServed, ordersCompleted, ordersFailed, customersLost,
                moneyEarned, open, active, name, ownerUuid, ownerName, menus, RestaurantLayoutMode.ROOM,
                List.of(), List.of());
    }

    public Restaurant(UUID id, BlockPos signPos, AABB bounds, int reputation, int customersServed, int ordersCompleted,
                      int ordersFailed, int customersLost, int moneyEarned, boolean open, boolean active, String name,
                      UUID ownerUuid, String ownerName, List<RestaurantMenu> menus, BlockPos doorBellPos,
                      BlockPos counterPos, List<SeatTableLink> seatTableLinks) {
        this(id, signPos, bounds, reputation, customersServed, ordersCompleted, ordersFailed, customersLost,
                moneyEarned, open, active, name, ownerUuid, ownerName, menus, RestaurantLayoutMode.ROOM,
                legacyServiceBindings(doorBellPos, counterPos), seatTableLinks);
    }

    public Restaurant(UUID id, BlockPos signPos, AABB bounds, int reputation, int customersServed, int ordersCompleted,
                      int ordersFailed, int customersLost, int moneyEarned, boolean open, boolean active, String name,
                      UUID ownerUuid, String ownerName, List<RestaurantMenu> menus, RestaurantLayoutMode layoutMode,
                      List<RestaurantServiceBinding> serviceBindings, List<SeatTableLink> seatTableLinks) {
        this(id, signPos, bounds, reputation, customersServed, ordersCompleted, ordersFailed, customersLost,
                moneyEarned, open, active, name, ownerUuid, ownerName, menus, layoutMode,
                serviceBindings, seatTableLinks, List.of());
    }

    public Restaurant(UUID id, BlockPos signPos, AABB bounds, int reputation, int customersServed, int ordersCompleted,
                      int ordersFailed, int customersLost, int moneyEarned, boolean open, boolean active, String name,
                      UUID ownerUuid, String ownerName, List<RestaurantMenu> menus, RestaurantLayoutMode layoutMode,
                      List<RestaurantServiceBinding> serviceBindings, List<SeatTableLink> seatTableLinks,
                      List<RestrictedArea> restrictedAreas) {
        this.id = id;
        this.signPos = signPos;
        this.bounds = bounds;
        this.layoutMode = layoutMode == null ? RestaurantLayoutMode.ROOM : layoutMode;
        this.reputation = reputation;
        this.customersServed = customersServed;
        this.ordersCompleted = ordersCompleted;
        this.ordersFailed = ordersFailed;
        this.customersLost = customersLost;
        this.moneyEarned = moneyEarned;
        this.open = open;
        this.active = active;
        this.name = name == null || name.isBlank() ? "Restaurant" : name;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName == null ? "" : ownerName;
        replaceMenus(menus);
        replaceServiceBindings(serviceBindings);
        replaceSeatTableLinks(seatTableLinks);
        replaceRestrictedAreas(restrictedAreas);
    }

    public Restaurant(UUID id, BlockPos signPos, AABB bounds, int reputation, int customersServed, boolean open, RestaurantMenu menu) {
        this(id, signPos, bounds, reputation, customersServed, 0, 0, 0, 0, open, "Restaurant", null, "", menu);
    }

    public Restaurant(UUID id, BlockPos signPos, AABB bounds, int reputation, int customersServed, boolean open) {
        this(id, signPos, bounds, reputation, customersServed, open, new RestaurantMenu());
    }

    public Restaurant(UUID id, BlockPos signPos, AABB bounds, int reputation, int customersServed) {
        this(id, signPos, bounds, reputation, customersServed, true);
    }

    public Restaurant(BlockPos signPos, AABB bounds) {
        this(UUID.randomUUID(), signPos, bounds, 0, 0, true);
    }

    public static Restaurant createManual(BlockPos signPos, UUID ownerUuid, String ownerName) {
        String resolvedOwnerName = ownerName == null ? "" : ownerName;
        String restaurantName = resolvedOwnerName.isBlank()
                ? "Restaurant"
                : resolvedOwnerName + "'s Restaurant";
        return new Restaurant(
                UUID.randomUUID(),
                signPos,
                manualAnchorBounds(signPos),
                0,
                0,
                0,
                0,
                0,
                0,
                false,
                true,
                restaurantName,
                ownerUuid,
                resolvedOwnerName,
                List.of(new RestaurantMenu()),
                RestaurantLayoutMode.MANUAL,
                List.of(),
                List.of()
        );
    }

    public UUID getId() {
        return id;
    }

    public BlockPos getSignPos() {
        return signPos;
    }

    public AABB getBounds() {
        return bounds;
    }

    public RestaurantLayoutMode getLayoutMode() {
        return layoutMode;
    }

    public void setLayoutMode(RestaurantLayoutMode layoutMode) {
        RestaurantLayoutMode next = layoutMode == null ? RestaurantLayoutMode.ROOM : layoutMode;
        if (this.layoutMode != next) {
            this.layoutMode = next;
            bumpLayoutVersion();
        }
    }

    public int getLayoutVersion() {
        return layoutVersion;
    }

    public void bumpLayoutVersion() {
        this.layoutVersion++;
    }

    public List<RestaurantServiceBinding> getServiceBindings() {
        return Collections.unmodifiableList(serviceBindings);
    }

    public List<RestaurantServiceBinding> getServiceBindings(RestaurantServiceRole role) {
        if (role == null) {
            return List.of();
        }
        return serviceBindings.stream().filter(binding -> binding.role() == role).toList();
    }

    public Optional<RestaurantServiceBinding> getPrimaryServiceBinding(RestaurantServiceRole role) {
        List<RestaurantServiceBinding> matching = getServiceBindings(role);
        return matching.stream().filter(RestaurantServiceBinding::primary).findFirst()
                .or(() -> matching.stream().findFirst());
    }

    public Optional<BlockPos> getDoorBellPos() {
        return getPrimaryServiceBinding(RestaurantServiceRole.DOOR_BELL)
                .map(RestaurantServiceBinding::pos);
    }

    public boolean hasDoorBell(BlockPos pos) {
        return hasServiceBinding(RestaurantServiceRole.DOOR_BELL, pos);
    }

    public void setDoorBellPos(BlockPos doorBellPos) {
        replaceRoleWithSingleBinding(RestaurantServiceRole.DOOR_BELL, doorBellPos);
    }

    public void clearDoorBellPos(BlockPos pos) {
        removeServiceBinding(RestaurantServiceRole.DOOR_BELL, pos);
    }

    public Optional<BlockPos> getCounterPos() {
        return getPrimaryServiceBinding(RestaurantServiceRole.CASH_REGISTER)
                .map(RestaurantServiceBinding::pos);
    }

    public boolean hasCounter(BlockPos pos) {
        return hasServiceBinding(RestaurantServiceRole.CASH_REGISTER, pos);
    }

    public void setCounterPos(BlockPos counterPos) {
        replaceRoleWithSingleBinding(RestaurantServiceRole.CASH_REGISTER, counterPos);
    }

    public void clearCounterPos(BlockPos pos) {
        removeServiceBinding(RestaurantServiceRole.CASH_REGISTER, pos);
    }

    public boolean hasServiceBinding(RestaurantServiceRole role, BlockPos pos) {
        return role != null && pos != null && serviceBindings.stream()
                .anyMatch(binding -> binding.role() == role && binding.pos().equals(pos));
    }

    public void addServiceBinding(RestaurantServiceRole role, BlockPos pos, boolean primary) {
        if (role == null || pos == null) {
            return;
        }
        serviceBindings.removeIf(binding -> binding.pos().equals(pos));
        if (primary) {
            demotePrimaryBinding(role);
        }
        boolean resolvedPrimary = primary || getServiceBindings(role).isEmpty();
        serviceBindings.add(new RestaurantServiceBinding(role, pos, resolvedPrimary));
        bumpLayoutVersion();
    }

    public boolean removeServiceBinding(RestaurantServiceRole role, BlockPos pos) {
        if (role == null || pos == null) {
            return false;
        }
        boolean removedPrimary = serviceBindings.stream()
                .anyMatch(binding -> binding.role() == role && binding.pos().equals(pos) && binding.primary());
        boolean removed = serviceBindings.removeIf(binding -> binding.role() == role && binding.pos().equals(pos));
        if (removed && removedPrimary) {
            promoteFirstBinding(role);
        }
        if (removed) {
            bumpLayoutVersion();
        }
        return removed;
    }

    public boolean removeServiceBindingAt(BlockPos pos) {
        if (pos == null) {
            return false;
        }
        Set<RestaurantServiceRole> affectedRoles = new HashSet<>();
        serviceBindings.stream()
                .filter(binding -> binding.pos().equals(pos))
                .forEach(binding -> affectedRoles.add(binding.role()));
        boolean removed = serviceBindings.removeIf(binding -> binding.pos().equals(pos));
        affectedRoles.forEach(this::promoteFirstBinding);
        if (removed) {
            bumpLayoutVersion();
        }
        return removed;
    }

    public void replaceServiceBindings(List<RestaurantServiceBinding> bindings) {
        serviceBindings.clear();
        if (bindings != null) {
            for (RestaurantServiceBinding binding : bindings) {
                if (binding != null && serviceBindings.stream().noneMatch(existing -> existing.pos().equals(binding.pos()))) {
                    serviceBindings.add(binding);
                }
            }
        }
        for (RestaurantServiceRole role : RestaurantServiceRole.values()) {
            normalizePrimaryBinding(role);
        }
        bumpLayoutVersion();
    }

    public List<SeatTableLink> getSeatTableLinks() {
        return Collections.unmodifiableList(seatTableLinks);
    }

    public void addSeatTableLink(BlockPos chairPos, BlockPos tablePos) {
        seatTableLinks.removeIf(link -> link.hasChair(chairPos));
        seatTableLinks.add(new SeatTableLink(chairPos, tablePos));
        bumpLayoutVersion();
    }

    public void removeSeatTableLinkAt(BlockPos pos) {
        if (seatTableLinks.removeIf(link -> link.contains(pos))) {
            bumpLayoutVersion();
        }
    }

    public void replaceSeatTableLinks(List<SeatTableLink> links) {
        seatTableLinks.clear();
        if (links != null) {
            for (SeatTableLink link : links) {
                if (link != null) {
                    seatTableLinks.add(link);
                }
            }
        }
        bumpLayoutVersion();
    }

    public List<RestrictedArea> getRestrictedAreas() {
        return Collections.unmodifiableList(restrictedAreas);
    }

    public boolean addRestrictedArea(RestrictedArea area) {
        if (area == null || restrictedAreas.size() >= MAX_RESTRICTED_AREAS) {
            return false;
        }
        restrictedAreas.removeIf(existing -> existing.areaId().equals(area.areaId()));
        restrictedAreas.add(area);
        bumpLayoutVersion();
        return true;
    }

    public boolean removeRestrictedArea(UUID areaId) {
        boolean removed = areaId != null && restrictedAreas.removeIf(area -> area.areaId().equals(areaId));
        if (removed) {
            bumpLayoutVersion();
        }
        return removed;
    }

    public Optional<RestrictedArea> findRestrictedAreaAt(BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        return restrictedAreas.stream().filter(area -> area.contains(pos)).findFirst();
    }

    public boolean removeRestrictedAreaAt(BlockPos pos) {
        if (pos == null) {
            return false;
        }
        for (int i = restrictedAreas.size() - 1; i >= 0; i--) {
            if (restrictedAreas.get(i).contains(pos)) {
                restrictedAreas.remove(i);
                bumpLayoutVersion();
                return true;
            }
        }
        return false;
    }

    public void replaceRestrictedAreas(List<RestrictedArea> areas) {
        restrictedAreas.clear();
        if (areas != null) {
            for (RestrictedArea area : areas) {
                if (area != null && restrictedAreas.size() < MAX_RESTRICTED_AREAS) {
                    restrictedAreas.add(area);
                }
            }
        }
        bumpLayoutVersion();
    }

    public boolean isPositionRestricted(BlockPos pos) {
        if (pos == null || restrictedAreas.isEmpty()) {
            return false;
        }
        return isPositionRestricted(pos.getX(), pos.getY(), pos.getZ());
    }

    public boolean isPositionRestricted(int x, int y, int z) {
        if (restrictedAreas.isEmpty()) {
            return false;
        }
        for (int i = 0; i < restrictedAreas.size(); i++) {
            if (restrictedAreas.get(i).contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    public boolean isAdjacentToRestrictedArea(int x, int y, int z) {
        if (restrictedAreas.isEmpty()) {
            return false;
        }
        for (int i = 0; i < restrictedAreas.size(); i++) {
            if (restrictedAreas.get(i).isHorizontallyAdjacent(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    public boolean isPositionRestricted(double x, double y, double z) {
        if (restrictedAreas.isEmpty()) {
            return false;
        }
        for (RestrictedArea area : restrictedAreas) {
            if (area.contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    public void updateAnchor(BlockPos signPos, AABB bounds) {
        this.signPos = signPos;
        this.bounds = bounds;
        this.layoutMode = RestaurantLayoutMode.ROOM;
        this.active = true;
    }

    /** Switches to manual layout while preserving existing service bindings, seating links, and open state. */
    public void switchToManualLayout() {
        this.layoutMode = RestaurantLayoutMode.MANUAL;
        this.bounds = manualAnchorBounds(this.signPos);
    }

    public void updateManualAnchor(BlockPos signPos) {
        this.signPos = signPos.immutable();
        this.bounds = manualAnchorBounds(signPos);
        this.layoutMode = RestaurantLayoutMode.MANUAL;
        this.active = true;
        this.open = false;
    }

    private static AABB manualAnchorBounds(BlockPos signPos) {
        return new AABB(signPos, signPos.offset(1, 1, 1));
    }

    private void replaceRoleWithSingleBinding(RestaurantServiceRole role, BlockPos pos) {
        serviceBindings.removeIf(binding -> binding.role() == role);
        if (pos != null) {
            serviceBindings.removeIf(binding -> binding.pos().equals(pos));
            serviceBindings.add(new RestaurantServiceBinding(role, pos, true));
        }
    }

    private void demotePrimaryBinding(RestaurantServiceRole role) {
        for (int i = 0; i < serviceBindings.size(); i++) {
            RestaurantServiceBinding binding = serviceBindings.get(i);
            if (binding.role() == role && binding.primary()) {
                serviceBindings.set(i, new RestaurantServiceBinding(role, binding.pos(), false));
            }
        }
    }

    private void promoteFirstBinding(RestaurantServiceRole role) {
        if (serviceBindings.stream().anyMatch(binding -> binding.role() == role && binding.primary())) {
            return;
        }
        for (int i = 0; i < serviceBindings.size(); i++) {
            RestaurantServiceBinding binding = serviceBindings.get(i);
            if (binding.role() == role) {
                serviceBindings.set(i, new RestaurantServiceBinding(role, binding.pos(), true));
                return;
            }
        }
    }

    private void normalizePrimaryBinding(RestaurantServiceRole role) {
        boolean foundPrimary = false;
        for (int i = 0; i < serviceBindings.size(); i++) {
            RestaurantServiceBinding binding = serviceBindings.get(i);
            if (binding.role() != role || !binding.primary()) {
                continue;
            }
            if (foundPrimary) {
                serviceBindings.set(i, new RestaurantServiceBinding(role, binding.pos(), false));
            } else {
                foundPrimary = true;
            }
        }
        if (!foundPrimary) {
            promoteFirstBinding(role);
        }
    }

    private static List<RestaurantServiceBinding> legacyServiceBindings(BlockPos doorBellPos, BlockPos counterPos) {
        List<RestaurantServiceBinding> bindings = new ArrayList<>();
        if (doorBellPos != null) {
            bindings.add(new RestaurantServiceBinding(RestaurantServiceRole.DOOR_BELL, doorBellPos, true));
        }
        if (counterPos != null && !counterPos.equals(doorBellPos)) {
            bindings.add(new RestaurantServiceBinding(RestaurantServiceRole.CASH_REGISTER, counterPos, true));
        }
        return bindings;
    }

    public int getReputation() {
        return reputation;
    }

    public int getStarRating() {
        if (reputation >= 1000) {
            return 5;
        }
        if (reputation >= 500) {
            return 4;
        }
        if (reputation >= 250) {
            return 3;
        }
        if (reputation >= 100) {
            return 2;
        }
        return 1;
    }

    public int getCustomersServed() {
        return customersServed;
    }

    public int getOrdersCompleted() {
        return ordersCompleted;
    }

    public int getOrdersFailed() {
        return ordersFailed;
    }

    public int getCustomersLost() {
        return customersLost;
    }

    public int getMoneyEarned() {
        return moneyEarned;
    }

    public String getName() {
        return name;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public boolean hasOwner() {
        return ownerUuid != null;
    }

    public boolean isOwner(UUID playerUuid) {
        return ownerUuid == null || ownerUuid.equals(playerUuid);
    }

    public void setIdentity(String name, UUID ownerUuid, String ownerName) {
        this.name = name == null || name.isBlank() ? "Restaurant" : name;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName == null ? "" : ownerName;
    }

    public void setName(String name) {
        this.name = name == null || name.isBlank() ? "Restaurant" : name;
    }

    public boolean isOpen() {
        return open;
    }

    public void setOpen(boolean open) {
        this.open = open;
    }

    public boolean isActive() {
        return active;
    }

    public void detachSign() {
        this.active = false;
    }

    public RestaurantMenu getMenu() {
        return menus.isEmpty() ? addOrReplaceMenu(new RestaurantMenu()) : menus.get(0);
    }

    public List<RestaurantMenu> getMenus() {
        return Collections.unmodifiableList(menus);
    }

    public Optional<RestaurantMenu> getMenuByCategory(MenuCategory category) {
        MenuCategory resolvedCategory = category == null ? MenuCategory.MAIN_DISH : category;
        return menus.stream().filter(menu -> menu.getCategory() == resolvedCategory).findFirst();
    }

    public RestaurantMenu getOrCreateMenu(MenuCategory category) {
        return getMenuByCategory(category).orElseGet(() -> addOrReplaceMenu(new RestaurantMenu("", category, List.of())));
    }

    public RestaurantMenu addOrReplaceMenu(RestaurantMenu menu) {
        RestaurantMenu resolvedMenu = menu == null ? new RestaurantMenu() : menu;
        removeMenu(resolvedMenu.getCategory());
        menus.add(resolvedMenu);
        return resolvedMenu;
    }

    public boolean removeMenu(MenuCategory category) {
        MenuCategory resolvedCategory = category == null ? MenuCategory.MAIN_DISH : category;
        return menus.removeIf(menu -> menu.getCategory() == resolvedCategory);
    }

    public void replaceMenus(List<RestaurantMenu> newMenus) {
        menus.clear();
        if (newMenus != null) {
            for (RestaurantMenu menu : newMenus) {
                if (menu != null) {
                    addOrReplaceMenu(menu);
                }
            }
        }
        if (menus.isEmpty()) {
            menus.add(new RestaurantMenu());
        }
    }

    public int getMenuItemCount() {
        return menus.stream().mapToInt(menu -> menu.getItems().size()).sum();
    }

    public boolean hasMenuItems() {
        return menus.stream().anyMatch(menu -> !menu.isEmpty());
    }

    public int getUniqueMenuItemCount() {
        Set<net.minecraft.resources.ResourceLocation> uniqueItems = new HashSet<>();
        for (RestaurantMenu menu : menus) {
            uniqueItems.addAll(menu.getItems());
        }
        return uniqueItems.size();
    }

    public int getMenuCategoryCount() {
        return (int) menus.stream()
                .filter(menu -> !menu.isEmpty())
                .map(RestaurantMenu::getCategory)
                .distinct()
                .count();
    }

    public int getVarietyReputationBonus() {
        int bonus = 0;
        int uniqueItems = getUniqueMenuItemCount();
        int categories = getMenuCategoryCount();

        if (uniqueItems >= 5) {
            bonus++;
        }
        if (uniqueItems >= 10) {
            bonus++;
        }
        if (categories >= 3) {
            bonus++;
        }
        if (categories >= 5) {
            bonus++;
        }
        return bonus;
    }

    public void addCustomerServed() {
        this.customersServed++;
    }

    public void addReputation(int amount) {
        this.reputation += amount;
    }

    public void addOrderCompleted() {
        this.ordersCompleted++;
    }

    public void addOrderFailed() {
        this.ordersFailed++;
    }

    public void addCustomerLost() {
        this.customersLost++;
    }

    public void addMoneyEarned(int amount) {
        this.moneyEarned += amount;
    }

    public int getDiscountPercent() {
        return discountPercent;
    }

    public void setDiscountPercent(int discountPercent) {
        this.discountPercent = RestaurantPricing.clampDiscountPercent(discountPercent);
    }

    public Map<ResourceLocation, Integer> getCustomPrices() {
        return Collections.unmodifiableMap(customPrices);
    }

    public Optional<Integer> getCustomPrice(ResourceLocation itemId) {
        if (itemId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(customPrices.get(itemId));
    }

    public void setCustomPrice(ResourceLocation itemId, int price) {
        if (itemId == null) {
            return;
        }
        customPrices.put(itemId, RestaurantPricing.clampCustomPrice(price));
    }

    public boolean clearCustomPrice(ResourceLocation itemId) {
        if (itemId == null) {
            return false;
        }
        return customPrices.remove(itemId) != null;
    }

    public void clearAllCustomPrices() {
        customPrices.clear();
    }

    public void replaceCustomPrices(Map<ResourceLocation, Integer> prices) {
        customPrices.clear();
        if (prices != null) {
            for (Map.Entry<ResourceLocation, Integer> entry : prices.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    customPrices.put(entry.getKey(), RestaurantPricing.clampCustomPrice(entry.getValue()));
                }
            }
        }
    }
}
