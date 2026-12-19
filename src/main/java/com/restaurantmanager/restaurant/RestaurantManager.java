package com.restaurantmanager.restaurant;

import com.restaurantmanager.RestaurantManagerMod;
import com.restaurantmanager.block.CashRegisterBlock;
import com.restaurantmanager.block.DoorBellBlock;
import com.restaurantmanager.entity.CustomerLifecycle;
import com.restaurantmanager.setup.ModBlocks;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class RestaurantManager extends SavedData {
    private static final String KEY = "restaurant_manager_restaurants";
    public static final int CURRENT_DATA_VERSION = 1;
    private static final double LAYOUT_BIND_RANGE = 12.0;
    private final List<Restaurant> restaurants = new ArrayList<>();
    private final Map<BlockPos, UUID> serviceBlockOwners = new HashMap<>();

    public static RestaurantManager get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(RestaurantManager::load, RestaurantManager::new, KEY);
    }

    static RestaurantManager load(CompoundTag compound) {
        RestaurantManager manager = new RestaurantManager();
        ListTag list = compound.getList("restaurants", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            manager.restaurants.add(restaurantFromCompound(list.getCompound(i)));
        }
        manager.rebuildServiceBlockOwnerIndex();
        return manager;
    }

    public RestaurantManager() {
    }

    public List<Restaurant> getRestaurants() {
        return restaurants;
    }

    public void addRestaurant(Restaurant restaurant) {
        restaurants.add(restaurant);
        indexServiceBindings(restaurant);
        setDirty();
    }

    public void removeRestaurantAt(BlockPos signPos) {
        List<Restaurant> removed = restaurants.stream()
                .filter(restaurant -> restaurant.getSignPos().equals(signPos))
                .toList();
        if (!removed.isEmpty()) {
            removed.forEach(this::unindexServiceBindings);
            restaurants.removeAll(removed);
            setDirty();
        }
    }

    public void detachRestaurantAt(BlockPos signPos) {
        findBySignPos(signPos).ifPresent(restaurant -> {
            restaurant.detachSign();
            setDirty();
        });
    }

    public void detachRestaurantAt(BlockPos signPos, ServerLevel level) {
        findBySignPos(signPos).ifPresent(restaurant -> {
            CustomerLifecycle.makeRestaurantCustomersLeave(level, restaurant.getId());
            restaurant.detachSign();
            setDirty();
        });
    }

    public Optional<Restaurant> findById(UUID id) {
        return restaurants.stream().filter(r -> r.getId().equals(id)).findFirst();
    }

    public Optional<Restaurant> findByPosition(BlockPos pos) {
        return restaurants.stream()
                .filter(Restaurant::isActive)
                .filter(r -> r.getBounds().contains(pos.getX(), pos.getY(), pos.getZ()))
                .findFirst();
    }

    public Optional<Restaurant> findBySignPos(BlockPos signPos) {
        return restaurants.stream()
                .filter(Restaurant::isActive)
                .filter(r -> r.getSignPos().equals(signPos))
                .findFirst();
    }

    public Optional<Restaurant> findServiceBlockOwner(BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        UUID restaurantId = serviceBlockOwners.get(pos);
        return restaurantId == null ? Optional.empty() : findById(restaurantId);
    }

    /**
     * Explicitly binds a service block. A block position is exclusive to one restaurant,
     * while a restaurant may own multiple blocks for each role.
     */
    public boolean bindServiceBlock(UUID restaurantId, RestaurantServiceRole role, BlockPos pos, boolean primary) {
        if (restaurantId == null || role == null || pos == null) {
            return false;
        }
        Restaurant restaurant = findById(restaurantId).orElse(null);
        if (restaurant == null) {
            return false;
        }
        UUID existingOwner = serviceBlockOwners.get(pos);
        if (existingOwner != null && !existingOwner.equals(restaurantId)) {
            return false;
        }
        restaurant.addServiceBinding(role, pos, primary);
        serviceBlockOwners.put(pos.immutable(), restaurantId);
        setDirty();
        return true;
    }

    public boolean unbindServiceBlock(RestaurantServiceRole role, BlockPos pos) {
        if (role == null || pos == null) {
            return false;
        }
        UUID ownerId = serviceBlockOwners.get(pos);
        Restaurant owner = ownerId == null ? null : findById(ownerId).orElse(null);
        boolean changed = owner != null && owner.removeServiceBinding(role, pos);
        if (!changed) {
            for (Restaurant restaurant : restaurants) {
                if (restaurant.removeServiceBinding(role, pos)) {
                    changed = true;
                    break;
                }
            }
        }
        if (changed) {
            serviceBlockOwners.remove(pos);
            setDirty();
        }
        return changed;
    }

    public Optional<Restaurant> findForLayoutBlock(BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        return restaurants.stream()
                .filter(Restaurant::isActive)
                .filter(restaurant -> restaurant.getLayoutMode() == RestaurantLayoutMode.ROOM)
                .filter(restaurant -> restaurant.getBounds().inflate(LAYOUT_BIND_RANGE).contains(
                        center.x,
                        center.y,
                        center.z
                ))
                .min((first, second) -> Double.compare(
                        first.getBounds().getCenter().distanceToSqr(center),
                        second.getBounds().getCenter().distanceToSqr(center)
                ));
    }

    public void refreshLayoutBlocks(Restaurant restaurant, ServerLevel level) {
        if (restaurant == null || !restaurant.isActive()
                || restaurant.getLayoutMode() != RestaurantLayoutMode.ROOM) {
            return;
        }

        boolean needDoorBell = restaurant.getServiceBindings(RestaurantServiceRole.DOOR_BELL).isEmpty();
        boolean needCounter = restaurant.getServiceBindings(RestaurantServiceRole.CASH_REGISTER).isEmpty();
        if (!needDoorBell && !needCounter) {
            return;
        }

        Vec3 center = restaurant.getBounds().getCenter();
        AABB searchBounds = restaurant.getBounds().inflate(LAYOUT_BIND_RANGE);
        BlockPos min = BlockPos.containing(searchBounds.minX, searchBounds.minY, searchBounds.minZ);
        BlockPos max = BlockPos.containing(searchBounds.maxX, searchBounds.maxY, searchBounds.maxZ);

        BlockPos nearestDoorBell = null;
        BlockState nearestDoorBellState = null;
        double nearestDoorBellDistance = Double.MAX_VALUE;
        BlockPos nearestCounter = null;
        BlockState nearestCounterState = null;
        double nearestCounterDistance = Double.MAX_VALUE;

        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            BlockState state = level.getBlockState(pos);
            if (needDoorBell && state.is(ModBlocks.DOOR_BELL.get()) && belongsToRestaurant(pos, restaurant)) {
                double distance = Vec3.atCenterOf(pos).distanceToSqr(center);
                if (distance < nearestDoorBellDistance) {
                    nearestDoorBell = pos.immutable();
                    nearestDoorBellState = state;
                    nearestDoorBellDistance = distance;
                }
            } else if (needCounter && state.is(ModBlocks.CASH_REGISTER.get()) && belongsToRestaurant(pos, restaurant)) {
                double distance = Vec3.atCenterOf(pos).distanceToSqr(center);
                if (distance < nearestCounterDistance) {
                    nearestCounter = pos.immutable();
                    nearestCounterState = state;
                    nearestCounterDistance = distance;
                }
            }
        }

        if (nearestDoorBell != null) {
            bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, nearestDoorBell, true);
            Direction facing = nearestDoorBellState != null && nearestDoorBellState.hasProperty(DoorBellBlock.FACING)
                    ? nearestDoorBellState.getValue(DoorBellBlock.FACING)
                    : Direction.NORTH;
            RestaurantSeatingApi.markDoorBell(nearestDoorBell, facing, restaurant.getId(), level);
        }
        if (nearestCounter != null) {
            bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, nearestCounter, true);
            Direction facing = nearestCounterState != null && nearestCounterState.hasProperty(CashRegisterBlock.FACING)
                    ? nearestCounterState.getValue(CashRegisterBlock.FACING)
                    : Direction.NORTH;
            RestaurantSeatingApi.markCounter(nearestCounter, facing, restaurant.getId(), level);
        }
    }

    private boolean belongsToRestaurant(BlockPos pos, Restaurant restaurant) {
        UUID explicitOwner = serviceBlockOwners.get(pos);
        if (explicitOwner != null && !explicitOwner.equals(restaurant.getId())) {
            return false;
        }
        return findForLayoutBlock(pos)
                .map(owner -> owner.getId().equals(restaurant.getId()))
                .orElse(false);
    }

    public Optional<Restaurant> findForDoorBell(BlockPos bellPos) {
        return findForLayoutBlock(bellPos);
    }

    public Optional<Restaurant> assignDoorBell(BlockPos bellPos) {
        return assignRoomServiceBlock(RestaurantServiceRole.DOOR_BELL, bellPos);
    }

    public void clearDoorBell(BlockPos bellPos) {
        unbindServiceBlock(RestaurantServiceRole.DOOR_BELL, bellPos);
    }

    public Optional<Restaurant> assignCounter(BlockPos counterPos) {
        return assignRoomServiceBlock(RestaurantServiceRole.CASH_REGISTER, counterPos);
    }

    private Optional<Restaurant> assignRoomServiceBlock(RestaurantServiceRole role, BlockPos pos) {
        if (role == null || pos == null) {
            return Optional.empty();
        }
        UUID existingOwner = serviceBlockOwners.get(pos);
        if (existingOwner != null) {
            return findById(existingOwner).filter(owner -> owner.hasServiceBinding(role, pos));
        }
        Optional<Restaurant> owner = findForLayoutBlock(pos);
        if (owner.isEmpty()) {
            return Optional.empty();
        }
        Restaurant restaurant = owner.get();
        boolean makePrimary = restaurant.getServiceBindings(role).isEmpty();
        return bindServiceBlock(restaurant.getId(), role, pos, makePrimary) ? Optional.of(restaurant) : Optional.empty();
    }

    public void clearCounter(BlockPos counterPos) {
        unbindServiceBlock(RestaurantServiceRole.CASH_REGISTER, counterPos);
    }

    public Optional<Restaurant> linkSeatToTable(BlockPos chairPos, BlockPos tablePos) {
        Optional<Restaurant> chairRestaurant = findForLayoutBlock(chairPos);
        Optional<Restaurant> tableRestaurant = findForLayoutBlock(tablePos);
        if (chairRestaurant.isEmpty() || tableRestaurant.isEmpty()
                || !chairRestaurant.get().getId().equals(tableRestaurant.get().getId())) {
            return Optional.empty();
        }
        return linkSeatToTable(chairRestaurant.get().getId(), chairPos, tablePos);
    }

    /**
     * Links seating to an explicitly selected restaurant. Positions remain exclusive
     * across restaurants, while several chairs may intentionally share one table.
     */
    public Optional<Restaurant> linkSeatToTable(UUID restaurantId, BlockPos chairPos, BlockPos tablePos) {
        if (restaurantId == null || chairPos == null || tablePos == null || chairPos.equals(tablePos)) {
            return Optional.empty();
        }
        Restaurant restaurant = findById(restaurantId)
                .filter(Restaurant::isActive)
                .orElse(null);
        if (restaurant == null) {
            return Optional.empty();
        }

        for (Restaurant candidate : restaurants) {
            for (SeatTableLink link : candidate.getSeatTableLinks()) {
                if (!candidate.getId().equals(restaurantId)
                        && (link.contains(chairPos) || link.contains(tablePos))) {
                    return Optional.empty();
                }
                if (candidate.getId().equals(restaurantId)
                        && (link.getTablePos().equals(chairPos) || link.hasChair(tablePos))) {
                    return Optional.empty();
                }
            }
        }

        restaurant.addSeatTableLink(chairPos, tablePos);
        setDirty();
        return Optional.of(restaurant);
    }

    public Optional<Restaurant> findSeatTableOwner(BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        return restaurants.stream()
                .filter(restaurant -> restaurant.getSeatTableLinks().stream().anyMatch(link -> link.contains(pos)))
                .findFirst();
    }

    public boolean removeSeatTableLinkAt(BlockPos pos) {
        boolean changed = false;
        for (Restaurant restaurant : restaurants) {
            int before = restaurant.getSeatTableLinks().size();
            restaurant.removeSeatTableLinkAt(pos);
            if (restaurant.getSeatTableLinks().size() != before) {
                changed = true;
            }
        }
        if (changed) {
            setDirty();
        }
        return changed;
    }

    public boolean overlaps(AABB bounds) {
        return overlaps(bounds, null);
    }

    public boolean overlaps(AABB bounds, UUID ignoredRestaurantId) {
        return restaurants.stream()
                .filter(Restaurant::isActive)
                .filter(r -> ignoredRestaurantId == null || !r.getId().equals(ignoredRestaurantId))
                .anyMatch(r -> r.getBounds().intersects(bounds));
    }

    private void rebuildServiceBlockOwnerIndex() {
        serviceBlockOwners.clear();
        restaurants.forEach(this::indexServiceBindings);
    }

    private void indexServiceBindings(Restaurant restaurant) {
        if (restaurant == null) {
            return;
        }
        for (RestaurantServiceBinding binding : restaurant.getServiceBindings()) {
            serviceBlockOwners.putIfAbsent(binding.pos(), restaurant.getId());
        }
    }

    private void unindexServiceBindings(Restaurant restaurant) {
        if (restaurant == null) {
            return;
        }
        for (RestaurantServiceBinding binding : restaurant.getServiceBindings()) {
            serviceBlockOwners.remove(binding.pos(), restaurant.getId());
        }
    }

    @Override
    public CompoundTag save(CompoundTag compound) {
        compound.putInt("dataVersion", CURRENT_DATA_VERSION);
        ListTag list = new ListTag();
        for (Restaurant restaurant : restaurants) {
            restaurantToTag(list, restaurant);
        }
        compound.put("restaurants", list);
        return compound;
    }

    private static void restaurantToTag(ListTag list, Restaurant restaurant) {
        CompoundTag tag = new CompoundTag();
        restaurantToCompound(restaurant, tag);
        list.add(tag);
    }

    private static void restaurantToCompound(Restaurant restaurant, CompoundTag compound) {
        compound.putUUID("id", restaurant.getId());
        compound.put("signPos", NbtUtils.writeBlockPos(restaurant.getSignPos()));
        compound.put("bounds", writeAabb(restaurant.getBounds()));
        compound.putInt("reputation", restaurant.getReputation());
        compound.putInt("customersServed", restaurant.getCustomersServed());
        compound.putInt("ordersCompleted", restaurant.getOrdersCompleted());
        compound.putInt("ordersFailed", restaurant.getOrdersFailed());
        compound.putInt("customersLost", restaurant.getCustomersLost());
        compound.putInt("moneyEarned", restaurant.getMoneyEarned());
        compound.putBoolean("open", restaurant.isOpen());
        compound.putBoolean("active", restaurant.isActive());
        compound.putString("name", restaurant.getName());
        compound.putString("layoutMode", restaurant.getLayoutMode().name());
        if (restaurant.getOwnerUuid() != null) {
            compound.putUUID("ownerUuid", restaurant.getOwnerUuid());
        }
        compound.putString("ownerName", restaurant.getOwnerName());
        restaurant.getDoorBellPos().ifPresent(pos -> compound.put("doorBellPos", NbtUtils.writeBlockPos(pos)));
        restaurant.getCounterPos().ifPresent(pos -> compound.put("counterPos", NbtUtils.writeBlockPos(pos)));
        compound.put("serviceBindings", writeServiceBindings(restaurant.getServiceBindings()));
        compound.put("seatTableLinks", writeSeatTableLinks(restaurant.getSeatTableLinks()));
        compound.put("restrictedAreas", writeRestrictedAreas(restaurant.getRestrictedAreas()));
        compound.put("menus", writeMenus(restaurant.getMenus()));
        compound.putInt("discountPercent", restaurant.getDiscountPercent());
        compound.put("customPrices", writeCustomPrices(restaurant.getCustomPrices()));
    }

    private static Restaurant restaurantFromCompound(CompoundTag compound) {
        Restaurant restaurant = new Restaurant(
                compound.getUUID("id"),
                NbtUtils.readBlockPos(compound.getCompound("signPos")),
                readAabb(compound.getCompound("bounds")),
                compound.getInt("reputation"),
                compound.getInt("customersServed"),
                compound.getInt("ordersCompleted"),
                compound.getInt("ordersFailed"),
                compound.getInt("customersLost"),
                compound.getInt("moneyEarned"),
                !compound.contains("open") || compound.getBoolean("open"),
                !compound.contains("active") || compound.getBoolean("active"),
                compound.contains("name") ? compound.getString("name") : "Restaurant",
                compound.hasUUID("ownerUuid") ? compound.getUUID("ownerUuid") : null,
                compound.getString("ownerName"),
                readMenus(compound),
                RestaurantLayoutMode.byName(compound.getString("layoutMode")),
                readServiceBindings(compound),
                readSeatTableLinks(compound),
                readRestrictedAreas(compound)
        );
        restaurant.setDiscountPercent(compound.getInt("discountPercent"));
        restaurant.replaceCustomPrices(readCustomPrices(compound));
        return restaurant;
    }

    private static ListTag writeServiceBindings(List<RestaurantServiceBinding> bindings) {
        ListTag list = new ListTag();
        for (RestaurantServiceBinding binding : bindings) {
            CompoundTag tag = new CompoundTag();
            tag.putString("role", binding.role().name());
            tag.put("pos", NbtUtils.writeBlockPos(binding.pos()));
            tag.putBoolean("primary", binding.primary());
            list.add(tag);
        }
        return list;
    }

    private static List<RestaurantServiceBinding> readServiceBindings(CompoundTag compound) {
        List<RestaurantServiceBinding> bindings = new ArrayList<>();
        if (compound.contains("serviceBindings", Tag.TAG_LIST)) {
            ListTag list = compound.getList("serviceBindings", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag tag = list.getCompound(i);
                RestaurantServiceRole role = RestaurantServiceRole.byName(tag.getString("role"));
                if (role != null && tag.contains("pos", Tag.TAG_COMPOUND)) {
                    bindings.add(new RestaurantServiceBinding(
                            role,
                            NbtUtils.readBlockPos(tag.getCompound("pos")),
                            tag.getBoolean("primary")
                    ));
                }
            }
            return bindings;
        }

        if (compound.contains("doorBellPos", Tag.TAG_COMPOUND)) {
            bindings.add(new RestaurantServiceBinding(
                    RestaurantServiceRole.DOOR_BELL,
                    NbtUtils.readBlockPos(compound.getCompound("doorBellPos")),
                    true
            ));
        }
        if (compound.contains("counterPos", Tag.TAG_COMPOUND)) {
            BlockPos counterPos = NbtUtils.readBlockPos(compound.getCompound("counterPos"));
            if (bindings.stream().noneMatch(binding -> binding.pos().equals(counterPos))) {
                bindings.add(new RestaurantServiceBinding(RestaurantServiceRole.CASH_REGISTER, counterPos, true));
            }
        }
        return bindings;
    }

    private static ListTag writeSeatTableLinks(List<SeatTableLink> links) {
        ListTag list = new ListTag();
        for (SeatTableLink link : links) {
            CompoundTag tag = new CompoundTag();
            tag.put("chairPos", NbtUtils.writeBlockPos(link.getChairPos()));
            tag.put("tablePos", NbtUtils.writeBlockPos(link.getTablePos()));
            list.add(tag);
        }
        return list;
    }

    private static List<SeatTableLink> readSeatTableLinks(CompoundTag compound) {
        List<SeatTableLink> links = new ArrayList<>();
        if (!compound.contains("seatTableLinks", Tag.TAG_LIST)) {
            return links;
        }
        ListTag list = compound.getList("seatTableLinks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            if (tag.contains("chairPos") && tag.contains("tablePos")) {
                links.add(new SeatTableLink(
                        NbtUtils.readBlockPos(tag.getCompound("chairPos")),
                        NbtUtils.readBlockPos(tag.getCompound("tablePos"))
                ));
            }
        }
        return links;
    }

    private static ListTag writeRestrictedAreas(List<RestrictedArea> areas) {
        ListTag list = new ListTag();
        for (RestrictedArea area : areas) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("areaId", area.areaId());
            tag.put("minCorner", NbtUtils.writeBlockPos(area.minCorner()));
            tag.put("maxCorner", NbtUtils.writeBlockPos(area.maxCorner()));
            list.add(tag);
        }
        return list;
    }

    private static List<RestrictedArea> readRestrictedAreas(CompoundTag compound) {
        List<RestrictedArea> areas = new ArrayList<>();
        if (!compound.contains("restrictedAreas", Tag.TAG_LIST)) {
            return areas;
        }
        ListTag list = compound.getList("restrictedAreas", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            if (tag.contains("minCorner", Tag.TAG_COMPOUND) && tag.contains("maxCorner", Tag.TAG_COMPOUND)) {
                UUID areaId = tag.hasUUID("areaId") ? tag.getUUID("areaId") : UUID.randomUUID();
                areas.add(new RestrictedArea(
                        areaId,
                        NbtUtils.readBlockPos(tag.getCompound("minCorner")),
                        NbtUtils.readBlockPos(tag.getCompound("maxCorner"))
                ));
            }
        }
        return areas;
    }

    private static ListTag writeMenus(List<RestaurantMenu> menus) {
        ListTag list = new ListTag();
        for (RestaurantMenu menu : menus) {
            CompoundTag menuTag = new CompoundTag();
            menuTag.putString("title", menu.getTitle());
            menuTag.putString("category", menu.getCategory().name());
            menuTag.put("items", writeMenuItems(menu));
            list.add(menuTag);
        }
        return list;
    }

    private static ListTag writeMenuItems(RestaurantMenu menu) {
        ListTag list = new ListTag();
        for (ResourceLocation item : menu.getItems()) {
            CompoundTag itemTag = new CompoundTag();
            itemTag.putString("id", item.toString());
            list.add(itemTag);
        }
        return list;
    }

    private static List<RestaurantMenu> readMenus(CompoundTag compound) {
        List<RestaurantMenu> menus = new ArrayList<>();
        if (compound.contains("menus", Tag.TAG_LIST)) {
            ListTag menuList = compound.getList("menus", Tag.TAG_COMPOUND);
            for (int i = 0; i < menuList.size(); i++) {
                CompoundTag menuTag = menuList.getCompound(i);
                menus.add(new RestaurantMenu(
                        menuTag.getString("title"),
                        MenuCategory.byName(menuTag.getString("category")),
                        readMenuItems(menuTag.getList("items", Tag.TAG_COMPOUND))
                ));
            }
        } else {
            menus.add(new RestaurantMenu(
                    compound.getString("menuTitle"),
                    MenuCategory.MAIN_DISH,
                    readMenuItems(compound.getList("menu", Tag.TAG_COMPOUND))
            ));
        }
        return menus;
    }

    private static List<ResourceLocation> readMenuItems(ListTag list) {
        List<ResourceLocation> items = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(list.getCompound(i).getString("id"));
            if (id != null) {
                items.add(id);
            }
        }
        return items;
    }

    private static ListTag writeCustomPrices(Map<ResourceLocation, Integer> customPrices) {
        ListTag list = new ListTag();
        if (customPrices == null) {
            return list;
        }
        for (Map.Entry<ResourceLocation, Integer> entry : customPrices.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            CompoundTag tag = new CompoundTag();
            tag.putString("id", entry.getKey().toString());
            tag.putInt("price", RestaurantPricing.clampCustomPrice(entry.getValue()));
            list.add(tag);
        }
        return list;
    }

    private static Map<ResourceLocation, Integer> readCustomPrices(CompoundTag compound) {
        Map<ResourceLocation, Integer> prices = new HashMap<>();
        if (!compound.contains("customPrices", Tag.TAG_LIST)) {
            return prices;
        }
        ListTag list = compound.getList("customPrices", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            ResourceLocation id = ResourceLocation.tryParse(tag.getString("id"));
            if (id != null && tag.contains("price", Tag.TAG_INT)) {
                prices.put(id, RestaurantPricing.clampCustomPrice(tag.getInt("price")));
            }
        }
        return prices;
    }

    private static CompoundTag writeAabb(AABB bounds) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("minX", bounds.minX);
        tag.putDouble("minY", bounds.minY);
        tag.putDouble("minZ", bounds.minZ);
        tag.putDouble("maxX", bounds.maxX);
        tag.putDouble("maxY", bounds.maxY);
        tag.putDouble("maxZ", bounds.maxZ);
        return tag;
    }

    private static AABB readAabb(CompoundTag tag) {
        return new AABB(
                tag.getDouble("minX"),
                tag.getDouble("minY"),
                tag.getDouble("minZ"),
                tag.getDouble("maxX"),
                tag.getDouble("maxY"),
                tag.getDouble("maxZ")
        );
    }
}
