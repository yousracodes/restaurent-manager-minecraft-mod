package com.restaurantmanager.entity;

import com.restaurantmanager.client.ClientCustomerScreens;
import com.restaurantmanager.block.CashRegisterBlock;
import com.restaurantmanager.block.PlateBlockEntity;
import com.restaurantmanager.currency.CurrencyService;
import com.restaurantmanager.food.FoodRegistryScanner;
import com.restaurantmanager.food.FoodRequest;
import com.restaurantmanager.item.PlateItem;
import com.restaurantmanager.item.TakeoutPackageItem;
import com.restaurantmanager.network.ModNetwork;
import com.restaurantmanager.network.packet.OpenCustomerSuggestionPacket;
import com.restaurantmanager.network.packet.OpenTakeoutNegotiationPacket;
import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantCustomerAccess;
import com.restaurantmanager.restaurant.RestaurantLayoutMode;
import com.restaurantmanager.restaurant.RestaurantMenu;
import com.restaurantmanager.restaurant.RestaurantManager;
import com.restaurantmanager.restaurant.RestaurantPricing;
import com.restaurantmanager.restaurant.RestaurantServiceConditions;
import com.restaurantmanager.restaurant.SeatTableLink;
import com.restaurantmanager.restaurant.WeatherCondition;
import com.restaurantmanager.seating.MarkedPoint;
import com.restaurantmanager.seating.RestaurantSeatingApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

public abstract class CustomerEntity extends PathfinderMob {
    private static final EntityDataAccessor<String> ORDER_SUMMARY =
            SynchedEntityData.defineId(CustomerEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> ORDER_ITEM_IDS =
            SynchedEntityData.defineId(CustomerEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> SYNCED_SERVICE_TYPE =
            SynchedEntityData.defineId(CustomerEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> SYNCED_STATE =
            SynchedEntityData.defineId(CustomerEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> SYNCED_PATIENCE =
            SynchedEntityData.defineId(CustomerEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> ORDER_START_INDEX =
            SynchedEntityData.defineId(CustomerEntity.class, EntityDataSerializers.INT);
    private static final Random REQUEST_RANDOM = new Random();
    private static final int TICKS_PER_MINUTE = 20 * 60;
    private static final int HAPPY_TO_NEUTRAL_TICKS = TICKS_PER_MINUTE * 8;
    private static final int NEUTRAL_TO_IMPATIENT_TICKS = TICKS_PER_MINUTE * 18;
    private static final int IMPATIENT_TO_ANGRY_TICKS = TICKS_PER_MINUTE * 28;
    protected static final int ANGRY_TO_LEAVE_TICKS = TICKS_PER_MINUTE * 38;
    protected static final int NO_SEAT_TO_IMPATIENT_TICKS = 0;
    protected static final int NO_SEAT_TO_LEAVE_TICKS = TICKS_PER_MINUTE * 3;
    protected static final int EATING_TICKS = 20 * 10;
    protected static final int PLATE_SCAN_INTERVAL = 20;
    protected static final int TAKEOUT_NEGOTIATION_CHANCE_PERCENT = 20;
    protected static final int STAR_PRICE_STEP_PERCENT = 25;
    private static final int CLOSED_RESTAURANT_DESPAWN_TICKS = TICKS_PER_MINUTE;
    private static final int CLOSED_RESTAURANT_SEARCH_INTERVAL = 20 * 5;
    private static final int RESTAURANT_SEARCH_INTERVAL = 20;
    protected static final int RESERVATION_SEARCH_INTERVAL = 10;
    private static final double LEAVING_REACHED_DISTANCE_SQR = 4.0;
    private static final double COUNTER_REACHED_DISTANCE_SQR = 1.5;
    private static final double COUNTER_BLOCK_REACHED_DISTANCE_SQR = 4.0;
    private static final int REPATH_INTERVAL_TICKS = 15;
    private static final int LEAVING_TIMEOUT_TICKS = 20 * 25;
    private static final int STUCK_REPATH_TICKS = 40;
    private static final int STUCK_APPROACH_GIVE_UP_TICKS = 160;
    private static final int STUCK_LEAVE_DISCARD_TICKS = 160;
    private static final double MIN_WALK_SPEED_MODIFIER = 0.88;
    private static final double WALK_SPEED_VARIATION = 0.18;
    private static final int TAKEOUT_COUNTER_SLOT_COUNT = 2;
    private static final Map<CounterSlotKey, UUID[]> TAKEOUT_COUNTER_SLOTS = new HashMap<>();

    protected final List<FoodRequest> requests = new ArrayList<>();
    protected int currentRequestIndex;
    private UUID restaurantId;
    protected Restaurant restaurant;
    protected CustomerState state = CustomerState.SPAWN;
    protected CustomerServiceType serviceType = CustomerServiceType.DINE_IN;
    private CustomerServiceType forcedServiceType;
    private CustomerPatience patience = CustomerPatience.HAPPY;
    protected int waitTimer;
    protected int noSeatWaitTimer;
    protected int eatingTimer;
    protected int plateScanTimer;
    protected int wrongOrderCooldown;
    private int closedRestaurantLeaveTimer;
    private int restaurantSearchCooldown;
    protected int seatSearchCooldown;
    protected int counterSearchCooldown;
    private int conditionSyncCooldown;
    private int movementPauseTicks;
    private int leavingTicks;
    private int stuckTicks;
    private double lastStuckCheckX;
    private double lastStuckCheckZ;
    private int yieldCheckCooldown;
    private int lastDisplayedTipBonus = -1;
    private WeatherCondition lastDisplayedExposure = WeatherCondition.CLEAR;
    private boolean leavingClosedRestaurant;
    private boolean reachedLeavingExit;
    private boolean complainedAboutPrice;
    protected BlockPos reservedSeatPos;
    protected BlockPos reservedQueuePos;
    protected BlockPos reservedCounterPos;
    private int reservedCounterSlot = -1;
    protected BlockPos assignedTablePos;
    protected BlockPos servedPlatePos;
    private Vec3 entranceTarget;
    private Vec3 exitTarget;
    private Vec3 finalLeaveTarget;
    private BlockPos routeServicePos;
    protected Vec3 seatTarget;
    protected Vec3 queueTarget;
    protected Vec3 counterTarget;

    public CustomerEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        this.serviceType = getConfiguredServiceType();
    }

    protected abstract CustomerServiceType getConfiguredServiceType();

    @Override
    protected PathNavigation createNavigation(Level level) {
        CustomerNavigation navigation = new CustomerNavigation(this, level);
        navigation.setCanOpenDoors(true);
        return navigation;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(ORDER_SUMMARY, "");
        this.entityData.define(ORDER_ITEM_IDS, "");
        this.entityData.define(SYNCED_SERVICE_TYPE, getConfiguredServiceType().name());
        this.entityData.define(SYNCED_STATE, CustomerState.SPAWN.name());
        this.entityData.define(SYNCED_PATIENCE, CustomerPatience.HAPPY.name());
        this.entityData.define(ORDER_START_INDEX, 0);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 10.0)
                .add(Attributes.MOVEMENT_SPEED, 0.2)
                .add(Attributes.FOLLOW_RANGE, 64.0);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        if (restaurantId != null) {
            compound.putUUID("RestaurantId", restaurantId);
        }
        compound.putString("State", state.name());
        compound.putString("ServiceType", serviceType.name());
        if (forcedServiceType != null) {
            compound.putString("ForcedServiceType", forcedServiceType.name());
        }
        compound.putInt("WaitTimer", waitTimer);
        compound.putInt("EatingTimer", eatingTimer);
        compound.putInt("ClosedRestaurantLeaveTimer", closedRestaurantLeaveTimer);
        compound.putBoolean("LeavingClosedRestaurant", leavingClosedRestaurant);
        compound.putBoolean("ReachedLeavingExit", reachedLeavingExit);
        compound.putInt("CurrentRequestIndex", currentRequestIndex);
        compound.put("Requests", writeRequests());
        if (reservedSeatPos != null) {
            compound.put("ReservedSeat", NbtUtils.writeBlockPos(reservedSeatPos));
        }
        if (reservedQueuePos != null) {
            compound.put("ReservedQueue", NbtUtils.writeBlockPos(reservedQueuePos));
        }
        if (reservedCounterPos != null) {
            compound.put("ReservedCounter", NbtUtils.writeBlockPos(reservedCounterPos));
            compound.putInt("ReservedCounterSlot", reservedCounterSlot);
        }
        if (assignedTablePos != null) {
            compound.put("AssignedTable", NbtUtils.writeBlockPos(assignedTablePos));
        }
        if (servedPlatePos != null) {
            compound.put("ServedPlate", NbtUtils.writeBlockPos(servedPlatePos));
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        restaurantId = compound.hasUUID("RestaurantId") ? compound.getUUID("RestaurantId") : null;
        if (compound.contains("State")) {
            state = readState(compound.getString("State"));
        }
        if (compound.contains("ServiceType")) {
            serviceType = readServiceType(compound.getString("ServiceType"));
        }
        if (compound.contains("ForcedServiceType")) {
            forcedServiceType = readServiceType(compound.getString("ForcedServiceType"));
            serviceType = forcedServiceType;
        } else if (compound.contains("force_takeout") && compound.getBoolean("force_takeout")) {
            forcedServiceType = CustomerServiceType.TAKEOUT;
            serviceType = forcedServiceType;
        }
        this.entityData.set(SYNCED_SERVICE_TYPE, serviceType.name());
        waitTimer = compound.getInt("WaitTimer");
        eatingTimer = compound.getInt("EatingTimer");
        closedRestaurantLeaveTimer = compound.getInt("ClosedRestaurantLeaveTimer");
        leavingClosedRestaurant = compound.getBoolean("LeavingClosedRestaurant");
        reachedLeavingExit = compound.getBoolean("ReachedLeavingExit");
        currentRequestIndex = compound.getInt("CurrentRequestIndex");
        readRequests(compound);
        reservedSeatPos = compound.contains("ReservedSeat") ? NbtUtils.readBlockPos(compound.getCompound("ReservedSeat")) : null;
        reservedQueuePos = compound.contains("ReservedQueue") ? NbtUtils.readBlockPos(compound.getCompound("ReservedQueue")) : null;
        reservedCounterPos = compound.contains("ReservedCounter") ? NbtUtils.readBlockPos(compound.getCompound("ReservedCounter")) : null;
        reservedCounterSlot = compound.contains("ReservedCounterSlot") ? compound.getInt("ReservedCounterSlot") : -1;
        assignedTablePos = compound.contains("AssignedTable") ? NbtUtils.readBlockPos(compound.getCompound("AssignedTable")) : null;
        servedPlatePos = compound.contains("ServedPlate") ? NbtUtils.readBlockPos(compound.getCompound("ServedPlate")) : null;
        seatTarget = reservedSeatPos == null ? null : getSeatTarget(reservedSeatPos);
        queueTarget = reservedQueuePos == null ? null : Vec3.atBottomCenterOf(reservedQueuePos);
        counterTarget = null;
        restorePatienceFromSavedState();
        updateRequestName();
    }

    private ListTag writeRequests() {
        ListTag requestList = new ListTag();
        for (FoodRequest request : requests) {
            CompoundTag requestTag = new CompoundTag();
            if (request == null) {
                requestTag.putBoolean("Unavailable", true);
            } else {
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(request.getItem());
                if (id != null) {
                    requestTag.putString("Item", id.toString());
                }
            }
            requestList.add(requestTag);
        }
        return requestList;
    }

    private void readRequests(CompoundTag compound) {
        requests.clear();
        if (!compound.contains("Requests", Tag.TAG_LIST)) {
            currentRequestIndex = 0;
            return;
        }

        ListTag requestList = compound.getList("Requests", Tag.TAG_COMPOUND);
        for (int i = 0; i < requestList.size(); i++) {
            CompoundTag requestTag = requestList.getCompound(i);
            if (requestTag.getBoolean("Unavailable")) {
                requests.add(null);
                continue;
            }

            ResourceLocation id = ResourceLocation.tryParse(requestTag.getString("Item"));
            if (id != null && ForgeRegistries.ITEMS.containsKey(id)) {
                ItemStack stack = new ItemStack(ForgeRegistries.ITEMS.getValue(id));
                requests.add(stack.isEdible() ? FoodRegistryScanner.createRequest(stack.getItem()) : null);
            } else {
                requests.add(null);
            }
        }
        currentRequestIndex = Math.max(0, Math.min(currentRequestIndex, requests.size()));
    }

    private CustomerState readState(String savedState) {
        try {
            return CustomerState.valueOf(savedState);
        } catch (IllegalArgumentException exception) {
            return CustomerState.SPAWN;
        }
    }

    private CustomerServiceType readServiceType(String savedServiceType) {
        try {
            return CustomerServiceType.valueOf(savedServiceType);
        } catch (IllegalArgumentException exception) {
            return CustomerServiceType.DINE_IN;
        }
    }

    private CustomerPatience readPatience(String savedPatience) {
        if (savedPatience == null || savedPatience.isBlank()) {
            return CustomerPatience.HAPPY;
        }
        try {
            return CustomerPatience.valueOf(savedPatience);
        } catch (IllegalArgumentException exception) {
            return CustomerPatience.HAPPY;
        }
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        this.goalSelector.addGoal(2, new EnterRestaurantGoal(this));
        this.goalSelector.addGoal(3, new CounterGoal(this));
        this.goalSelector.addGoal(4, new WaitForFoodGoal(this));
        this.goalSelector.addGoal(5, new CustomerRandomStrollGoal(this));
        this.goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            handleState();
            if (!shouldStaySeated()) {
                this.noPhysics = false;
            }
            syncState();
            syncPatience();
        }
    }

    private void handleState() {
        tickSearchCooldowns();

        if (restaurant == null) {
            findRestaurant();
        }
        if (restaurant != null && needsRequestRecovery()) {
            createRequests();
        }

        if (restaurant != null && state != CustomerState.LEAVING && (!restaurant.isActive() || !restaurant.isOpen())) {
            redirectOrLeaveClosedRestaurant();
            return;
        }

        if (restaurant != null && state != CustomerState.LEAVING
                && state != CustomerState.SERVED && state != CustomerState.PAYING
                && this.level() instanceof ServerLevel serverLevel) {
            RestaurantCustomerAccess access = RestaurantCustomerAccess.inspect(restaurant, serverLevel);
            if (!access.supports(serviceType)) {
                leaveUnserved("Leaving: restaurant service is no longer available.");
                releaseAllReservations();
                return;
            }
            validateReservedTargets(access, serverLevel);
        }

        if (state == CustomerState.SPAWN && restaurant != null) {
            setConfiguredServiceType();
            createRequests();
            state = serviceType == CustomerServiceType.TAKEOUT ? CustomerState.MOVING_TO_COUNTER : CustomerState.ENTERING;
            movementPauseTicks = 10 + this.random.nextInt(15);
            if (entranceTarget != null) {
                this.getLookControl().setLookAt(entranceTarget.x, entranceTarget.y + 1.2, entranceTarget.z);
            }
            resetPatience();
        }

        if (state == CustomerState.REQUESTING || state == CustomerState.WAITING_FOR_PLATE) {
            holdSeatPosition();
            WeatherCondition exposedWeather = getExposedWeather();
            waitTimer += exposedWeather.exposedPatienceTickRate();
            if (exposedWeather.isAdverse()) {
                spawnOutdoorWeatherParticles(exposedWeather);
            }
            if (wrongOrderCooldown > 0) {
                wrongOrderCooldown--;
            }
            refreshConditionsDisplayIfNeeded();
            updateFoodWaitPatience();
            if (state == CustomerState.WAITING_FOR_PLATE) {
                scanForPlateMeal();
            }
            if (waitTimer >= ANGRY_TO_LEAVE_TICKS) {
                leaveUnserved("Leaving: waited too long.");
            }
        }

        if (state == CustomerState.WAITING_FOR_PACKAGE) {
            holdCounterPosition();
            waitTimer++;
            if (wrongOrderCooldown > 0) {
                wrongOrderCooldown--;
            }
            refreshConditionsDisplayIfNeeded();
            updateFoodWaitPatience();
            if (waitTimer >= ANGRY_TO_LEAVE_TICKS) {
                leaveUnserved("Leaving: waited too long.");
            }
        }

        if (state == CustomerState.WAITING_IN_QUEUE) {
            if (serviceType == CustomerServiceType.TAKEOUT && canLeaveQueueForCounter()) {
                releaseReservedQueueSpot();
                state = CustomerState.MOVING_TO_COUNTER;
            } else if (serviceType == CustomerServiceType.DINE_IN && canLeaveQueueForSeat()) {
                releaseReservedQueueSpot();
                state = CustomerState.ENTERING;
            } else if (moveForwardInQueue()) {
                state = CustomerState.JOINING_QUEUE;
            } else {
                holdQueuePosition();
                updateNoSeatPatience();
            }
        }

        if (state == CustomerState.WAITING_AT_COUNTER) {
            holdCounterPosition();
            state = CustomerState.WAITING_FOR_PACKAGE;
            waitTimer = 0;
            updateRequestName();
        }

        if (state == CustomerState.EATING) {
            holdSeatPosition();
            eatingTimer++;
            if (eatingTimer >= EATING_TICKS) {
                finishEating();
            }
        }

        if (state == CustomerState.SERVED) {
            processService();
            state = CustomerState.PAYING;
        }

        if (state == CustomerState.PAYING) {
            leavingClosedRestaurant = false;
            closedRestaurantLeaveTimer = 0;
            reachedLeavingExit = false;
            leavingTicks = 0;
            stuckTicks = 0;
            movementPauseTicks = 12 + this.random.nextInt(10);
            prepareToLeave();
            state = CustomerState.LEAVING;
            this.setCustomName(Component.literal("Leaving"));
            this.setCustomNameVisible(true);
        }

        if (state == CustomerState.LEAVING && restaurant != null) {
            releaseAllReservations();
            if (leavingClosedRestaurant && handleClosedRestaurantLeaving()) {
                return;
            }
            if ((exitTarget == null && finalLeaveTarget == null) && this.level() instanceof ServerLevel serverLevel) {
                updateRestaurantTargets(serverLevel);
            }
            moveAlongLeavingRoute();
        }
    }

    private boolean needsRequestRecovery() {
        return requests.isEmpty()
                && state != CustomerState.SPAWN
                && state != CustomerState.SERVED
                && state != CustomerState.PAYING
                && state != CustomerState.LEAVING;
    }

    private void tickSearchCooldowns() {
        if (restaurantSearchCooldown > 0) {
            restaurantSearchCooldown--;
        }
        if (seatSearchCooldown > 0) {
            seatSearchCooldown--;
        }
        if (counterSearchCooldown > 0) {
            counterSearchCooldown--;
        }
        if (movementPauseTicks > 0) {
            movementPauseTicks--;
        }
        if (yieldCheckCooldown > 0) {
            yieldCheckCooldown--;
        }
    }

    /** Deterministic per-customer walk speed variation so customers don't march in identical lockstep. */
    protected double getNaturalWalkSpeed() {
        long bits = Math.abs(this.getUUID().getLeastSignificantBits() % 1000L);
        return MIN_WALK_SPEED_MODIFIER + (bits / 1000.0) * WALK_SPEED_VARIATION;
    }

    protected boolean isMovementPaused() {
        return movementPauseTicks > 0;
    }

    /**
     * Lightweight local doorway yielding: if another moving customer is right in front of us,
     * the higher-ID customer pauses briefly so they pass cleanly without shoving.
     */
    protected boolean checkYieldOrPause() {
        if (movementPauseTicks > 0) {
            this.getNavigation().stop();
            return true;
        }
        if (yieldCheckCooldown > 0) {
            return false;
        }
        yieldCheckCooldown = 5;
        AABB probe = this.getBoundingBox().inflate(0.55, 0.25, 0.55);
        List<CustomerEntity> nearby = this.level().getEntitiesOfClass(
                CustomerEntity.class,
                probe,
                other -> other != this && other.isAlive() && !other.shouldStaySeated()
                        && !other.getNavigation().isDone() && other.getId() < this.getId()
        );
        if (!nearby.isEmpty()) {
            movementPauseTicks = 10 + this.random.nextInt(7);
            this.getNavigation().stop();
            return true;
        }
        return false;
    }

    protected void trackWalkingProgress() {
        double dx = this.getX() - lastStuckCheckX;
        double dz = this.getZ() - lastStuckCheckZ;
        if (dx * dx + dz * dz < 0.03 * 0.03) {
            stuckTicks++;
            if (stuckTicks > 0 && stuckTicks % STUCK_REPATH_TICKS == 0) {
                if (this.getNavigation() instanceof CustomerNavigation navigation) {
                    navigation.resetRepathCooldown();
                }
                this.getNavigation().stop();
                onMovementStuck();
            }
        } else {
            stuckTicks = 0;
            lastStuckCheckX = this.getX();
            lastStuckCheckZ = this.getZ();
        }
    }

    protected void onMovementStuck() {
    }

    protected boolean moveTowards(Vec3 target, double speed) {
        if (this.getNavigation() instanceof CustomerNavigation navigation) {
            return navigation.moveToThrottled(target, speed, REPATH_INTERVAL_TICKS);
        }
        return this.getNavigation().moveTo(target.x, target.y, target.z, speed);
    }

    private void moveAlongLeavingRoute() {
        leavingTicks++;
        if (leavingTicks >= LEAVING_TIMEOUT_TICKS || stuckTicks >= STUCK_LEAVE_DISCARD_TICKS) {
            this.discard();
            return;
        }
        if (checkYieldOrPause()) {
            return;
        }
        Optional<Vec3> leavingTarget = getLeavingTarget();
        if (leavingTarget.isEmpty()) {
            this.discard();
            return;
        }

        Vec3 target = leavingTarget.get();
        moveTowards(target, getNaturalWalkSpeed());
        trackWalkingProgress();
        if (this.distanceToSqr(target.x, target.y, target.z) > LEAVING_REACHED_DISTANCE_SQR) {
            return;
        }

        if (!reachedLeavingExit && exitTarget != null && finalLeaveTarget != null) {
            reachedLeavingExit = true;
            stuckTicks = 0;
            this.getNavigation().stop();
            return;
        }
        this.discard();
    }

    private Optional<Vec3> getLeavingTarget() {
        if (!reachedLeavingExit && exitTarget != null) {
            return Optional.of(exitTarget);
        }
        if (finalLeaveTarget != null) {
            return Optional.of(finalLeaveTarget);
        }
        return Optional.empty();
    }

    private boolean handleClosedRestaurantLeaving() {
        closedRestaurantLeaveTimer++;
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return false;
        }

        if (closedRestaurantLeaveTimer == 1 || closedRestaurantLeaveTimer % CLOSED_RESTAURANT_SEARCH_INTERVAL == 0) {
            Optional<Restaurant> nextRestaurant = findNearbyOpenRestaurant(serverLevel);
            if (nextRestaurant.isPresent()) {
                assignRestaurant(nextRestaurant.get());
                updateRestaurantTargets(serverLevel);
                releaseAllReservations();
                resetPatience();
                reachedLeavingExit = false;
                leavingClosedRestaurant = false;
                closedRestaurantLeaveTimer = 0;
                state = serviceType == CustomerServiceType.TAKEOUT
                        ? CustomerState.MOVING_TO_COUNTER
                        : CustomerState.ENTERING;
                updateRequestName();
                return true;
            }
        }

        if (closedRestaurantLeaveTimer >= CLOSED_RESTAURANT_DESPAWN_TICKS) {
            releaseAllReservations();
            this.discard();
            return true;
        }
        return false;
    }

    private void findRestaurant() {
        if (restaurantSearchCooldown > 0) {
            return;
        }

        if (this.level() instanceof ServerLevel serverLevel) {
            RestaurantManager manager = RestaurantManager.get(serverLevel);
            this.restaurant = restaurantId == null
                    ? findNearbyOpenRestaurant(serverLevel).orElse(null)
                    : manager.findById(restaurantId)
                    .filter(Restaurant::isActive)
                    .filter(Restaurant::isOpen)
                    .orElseGet(() -> findNearbyOpenRestaurant(serverLevel).orElse(null));
            if (restaurant != null) {
                this.restaurantId = restaurant.getId();
                updateRestaurantTargets(serverLevel);
                restoreReservedCounterAfterLoad();
                if (state == CustomerState.SPAWN && restaurant.isPositionRestricted(this.blockPosition())) {
                    if (entranceTarget != null && !restaurant.isPositionRestricted(BlockPos.containing(entranceTarget))) {
                        this.setPos(entranceTarget.x, entranceTarget.y, entranceTarget.z);
                    } else {
                        this.setPos(restaurant.getSignPos().getX() + 1.5, restaurant.getSignPos().getY(), restaurant.getSignPos().getZ() + 0.5);
                    }
                }
                updateRequestName();
            } else {
                restaurantSearchCooldown = staggeredCooldown(RESTAURANT_SEARCH_INTERVAL);
            }
        }
    }

    protected int staggeredCooldown(int interval) {
        return interval + Math.floorMod(this.getId(), interval);
    }

    private void updateRestaurantTargets(ServerLevel level) {
        if (restaurant == null) {
            entranceTarget = null;
            exitTarget = null;
            finalLeaveTarget = null;
            routeServicePos = null;
            return;
        }
        BlockPos center = BlockPos.containing(restaurant.getBounds().getCenter());
        double radius = Math.max(16.0, Math.max(restaurant.getBounds().getXsize(), restaurant.getBounds().getZsize()) + 8.0);
        RestaurantCustomerAccess access = RestaurantCustomerAccess.inspect(restaurant, level);
        Optional<Vec3> doorBellTarget = access.doorBells().stream().findFirst()
                .flatMap(pos -> RestaurantSeatingApi.getPoint(pos, level))
                .map(MarkedPoint::getInteractionPosition)
                .or(() -> access.doorBells().stream().findFirst().map(Vec3::atBottomCenterOf));
        Optional<Vec3> takeoutArrival = serviceType == CustomerServiceType.TAKEOUT
                ? access.cashRegisters().stream().findFirst()
                .flatMap(pos -> getCounterTarget(pos, level))
                : Optional.empty();
        routeServicePos = !access.doorBells().isEmpty()
                ? access.doorBells().get(0)
                : serviceType == CustomerServiceType.TAKEOUT && !access.cashRegisters().isEmpty()
                ? access.cashRegisters().get(0)
                : restaurant.getSignPos();
        Optional<Vec3> roomEntrance = restaurant.getLayoutMode() == RestaurantLayoutMode.ROOM
                ? RestaurantSeatingApi.findNearestEntrance(center, radius, level).map(MarkedPoint::getInteractionPosition)
                : Optional.empty();
        Vec3 signExitTarget = getSignLeavingTarget(center, level);
        entranceTarget = doorBellTarget.or(() -> roomEntrance)
                .orElse(signExitTarget);
        exitTarget = doorBellTarget.orElse(signExitTarget);
        finalLeaveTarget = access.pickApproachPos(this.random)
                .map(Vec3::atBottomCenterOf)
                .orElse(signExitTarget);
    }

    private void validateReservedTargets(RestaurantCustomerAccess access, ServerLevel level) {
        BlockPos desiredRouteService = !access.doorBells().isEmpty()
                ? access.doorBells().get(0)
                : serviceType == CustomerServiceType.TAKEOUT && !access.cashRegisters().isEmpty()
                ? access.cashRegisters().get(0)
                : restaurant.getSignPos();
        if (!desiredRouteService.equals(routeServicePos)) {
            updateRestaurantTargets(level);
        }
        if (reservedCounterPos != null && !access.containsCounter(reservedCounterPos)) {
            releaseReservedCounter();
            if (serviceType == CustomerServiceType.TAKEOUT) {
                state = CustomerState.MOVING_TO_COUNTER;
            }
        }
        if (reservedSeatPos != null && !access.containsSeat(reservedSeatPos)) {
            prepareToLeave();
            releaseReservedSeat();
            if (serviceType == CustomerServiceType.DINE_IN) {
                state = CustomerState.ENTERING;
            }
        }
    }

    private Vec3 getSignLeavingTarget(BlockPos restaurantCenter, ServerLevel level) {
        BlockPos signPos = restaurant.getSignPos();
        if (level.hasChunkAt(signPos)) {
            net.minecraft.core.Direction facing = com.restaurantmanager.restaurant.RestaurantAreaValidation.resolveAnchorFacing(level, signPos);
            BlockPos front = findGroundedLeavingPos(signPos.relative(facing), level);
            if (!restaurant.isPositionRestricted(front) && !restaurant.isPositionRestricted(front.above())) {
                return Vec3.atBottomCenterOf(front);
            }
        }
        int dx = Integer.compare(signPos.getX(), restaurantCenter.getX());
        int dz = Integer.compare(signPos.getZ(), restaurantCenter.getZ());
        BlockPos target = Math.abs(signPos.getX() - restaurantCenter.getX()) >= Math.abs(signPos.getZ() - restaurantCenter.getZ())
                ? signPos.offset(dx == 0 ? 1 : dx, 0, 0)
                : signPos.offset(0, 0, dz == 0 ? 1 : dz);
        return Vec3.atBottomCenterOf(findGroundedLeavingPos(target, level));
    }

    protected boolean handleStuckApproachTimeout() {
        if (stuckTicks >= STUCK_APPROACH_GIVE_UP_TICKS) {
            releaseAllReservations();
            stuckTicks = 0;
            leaveUnserved("Leaving: path is blocked.");
            return true;
        }
        return false;
    }

    private BlockPos findGroundedLeavingPos(BlockPos pos, ServerLevel level) {
        BlockPos target = pos;
        for (int i = 0; i < 8 && target.getY() > level.getMinBuildHeight(); i++) {
            if (!level.getBlockState(target.below()).getCollisionShape(level, target.below()).isEmpty()) {
                return target;
            }
            target = target.below();
        }
        return pos;
    }

    public void assignRestaurant(Restaurant restaurant) {
        this.restaurant = restaurant;
        this.restaurantId = restaurant == null ? null : restaurant.getId();
    }

    public UUID getRestaurantId() {
        return restaurantId;
    }

    @javax.annotation.Nullable
    public Restaurant getAssignedRestaurant(ServerLevel level) {
        if (this.restaurant == null && this.restaurantId != null && level != null) {
            this.restaurant = RestaurantManager.get(level).findById(this.restaurantId).orElse(null);
        }
        return this.restaurant;
    }

    public void invalidatePathForRestrictedAreas() {
        if (this.getNavigation() instanceof CustomerNavigation navigation) {
            navigation.resetRepathCooldown();
        }
        this.getNavigation().stop();
        this.seatSearchCooldown = 0;
        this.counterSearchCooldown = 0;
        this.stuckTicks = 0;
    }

    public void leaveBecauseRestaurantClosed() {
        leavingClosedRestaurant = true;
        closedRestaurantLeaveTimer = 0;
        reachedLeavingExit = false;
        if (state == CustomerState.LEAVING) {
            return;
        }
        prepareToLeave();
        releaseAllReservations();
        if (state == CustomerState.SERVED || state == CustomerState.PAYING) {
            state = CustomerState.LEAVING;
            this.setCustomName(Component.literal("Leaving: restaurant closed."));
            this.setCustomNameVisible(true);
            return;
        }
        leaveUnserved("Leaving: restaurant closed.");
    }

    public String getOrderSummary() {
        return this.entityData.get(ORDER_SUMMARY);
    }

    public List<ItemStack> getOrderItemStacks() {
        String ids = this.entityData.get(ORDER_ITEM_IDS);
        if (ids.isBlank()) {
            return List.of();
        }

        List<ItemStack> stacks = new ArrayList<>();
        for (String rawId : ids.split("\\|")) {
            if ("-".equals(rawId)) {
                stacks.add(ItemStack.EMPTY);
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(rawId);
            if (id != null && ForgeRegistries.ITEMS.containsKey(id)) {
                stacks.add(new ItemStack(ForgeRegistries.ITEMS.getValue(id)));
            }
        }
        return stacks;
    }

    public boolean isTakeoutCustomer() {
        return CustomerServiceType.TAKEOUT.name().equals(this.entityData.get(SYNCED_SERVICE_TYPE));
    }

    public boolean isSeatedForRendering() {
        CustomerState syncedState = readState(this.entityData.get(SYNCED_STATE));
        return !isTakeoutCustomer()
                && (syncedState == CustomerState.SEATED
                || syncedState == CustomerState.REQUESTING
                || syncedState == CustomerState.WAITING_FOR_PLATE
                || syncedState == CustomerState.EATING);
    }

    public CustomerPatience getPatienceForRendering() {
        return readPatience(this.entityData.get(SYNCED_PATIENCE));
    }

    public String getStateLabelForRendering() {
        return readState(this.entityData.get(SYNCED_STATE)).getDisplayName();
    }

    public int getOrderStartIndex() {
        return this.entityData.get(ORDER_START_INDEX);
    }

    private void syncState() {
        String stateName = state.name();
        if (!stateName.equals(this.entityData.get(SYNCED_STATE))) {
            this.entityData.set(SYNCED_STATE, stateName);
        }
    }

    private void syncPatience() {
        String patienceName = patience.name();
        if (!patienceName.equals(this.entityData.get(SYNCED_PATIENCE))) {
            this.entityData.set(SYNCED_PATIENCE, patienceName);
        }
    }

    private void processService() {
        if (restaurant != null) {
            if (isOrderComplete()) {
                restaurant.addCustomerServed();
                int rep = getServiceReputationReward() + restaurant.getVarietyReputationBonus();
                if (complainedAboutPrice) {
                    rep = Math.max(0, rep - 1);
                }
                restaurant.addReputation(rep);
            }
            if (this.level() instanceof ServerLevel serverLevel) {
                RestaurantManager.get(serverLevel).setDirty();
            }
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        releaseAllReservations();
        super.remove(reason);
    }

    private void setConfiguredServiceType() {
        if (forcedServiceType != null) {
            serviceType = forcedServiceType;
            this.entityData.set(SYNCED_SERVICE_TYPE, serviceType.name());
            return;
        }
        serviceType = getConfiguredServiceType();
        this.entityData.set(SYNCED_SERVICE_TYPE, serviceType.name());
    }

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return !shouldStaySeated() && super.isPushable();
    }

    @Override
    public int getAmbientSoundInterval() {
        return 120;
    }

    public boolean serveFromInventory(Player player) {
        if (serviceType == CustomerServiceType.TAKEOUT) {
            player.displayClientMessage(Component.literal("This customer wants a takeout package."), false);
            return false;
        }
        FoodRequest request = getCurrentRequest();
        if (request == null) {
            player.displayClientMessage(Component.literal("I'm still deciding what to order."), false);
            return false;
        }

        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.getItem() == request.getItem()) {
                stack.shrink(1);
                int reward = getScaledReward(request);
                String response = buildPaymentFeedback(request, reward, "Thank you! Here's your change.");
                completeCurrentRequest(player, reward, response);
                return true;
            }
        }

        player.displayClientMessage(Component.literal("You don't have: " + request.getDescription()), false);
        return false;
    }

    public boolean receiveTakeoutPackage(Player player, ItemStack packageStack) {
        if (serviceType != CustomerServiceType.TAKEOUT || state != CustomerState.WAITING_FOR_PACKAGE) {
            player.displayClientMessage(Component.literal("This customer is not waiting for takeout."), false);
            return false;
        }
        List<ItemStack> foods = TakeoutPackageItem.getFoods(packageStack);
        if (foods.isEmpty()) {
            player.displayClientMessage(Component.literal("The package is empty."), false);
            return false;
        }
        Optional<FoodRequest> missingRequest = findMissingTakeoutRequest(foods);
        if (missingRequest.isPresent()) {
            String message = "Package is missing: " + missingRequest.get().getDescription();
            player.displayClientMessage(Component.literal(message), false);
            reactToWrongOrder(message);
            wrongOrderCooldown = 20 * 4;
            return false;
        }

        int reward = requests.stream()
                .filter(java.util.Objects::nonNull)
                .mapToInt(this::getScaledReward)
                .sum();
        if (player instanceof ServerPlayer serverPlayer && reward > 0) {
            CurrencyService.payToPlayer(serverPlayer, reward);
        }
        String response = buildPaymentFeedback(getCurrentRequest(), reward, "Takeout accepted. Here's your change.");
        player.displayClientMessage(Component.literal(response), false);
        TakeoutPackageItem.isolatePackage(player, packageStack);
        packageStack.shrink(1);
        completeOrderFromContainer();
        releaseReservedCounter();
        return true;
    }

    public boolean receivePlate(Player player, ItemStack plateStack) {
        player.displayClientMessage(Component.literal("This customer is not waiting for dine-in food."), false);
        return false;
    }

    public boolean serveTakeoutFromHeldPackage(Player player) {
        ItemStack mainHand = player.getMainHandItem();
        if (mainHand.getItem() instanceof TakeoutPackageItem) {
            return receiveTakeoutPackage(player, mainHand);
        }
        ItemStack offHand = player.getOffhandItem();
        if (offHand.getItem() instanceof TakeoutPackageItem) {
            return receiveTakeoutPackage(player, offHand);
        }
        player.displayClientMessage(Component.literal("Hold a takeout package to serve this order."), false);
        return false;
    }

    public boolean serveDineInFromHeldPlate(Player player) {
        player.displayClientMessage(Component.literal("Hold a plate to serve this order."), false);
        return false;
    }

    public boolean serveSuggestionFromInventory(Player player, String suggestedFood) {
        FoodRequest request = getCurrentRequest();
        if (request == null) {
            player.displayClientMessage(Component.literal("I'm still deciding what to order."), false);
            return false;
        }

        ItemStack suggestedStack = FoodRegistryScanner.findFoodStack(suggestedFood);
        if (suggestedStack.isEmpty()) {
            player.displayClientMessage(Component.literal("I don't recognize that food."), false);
            return false;
        }

        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.getItem() == suggestedStack.getItem()) {
                stack.shrink(1);
                int reward = getScaledReward(FoodRegistryScanner.calculateReward(suggestedStack));
                completeCurrentRequest(player, reward, "That works. Thanks for the suggestion!");
                return true;
            }
        }

        player.displayClientMessage(Component.literal("You don't have: " + suggestedStack.getHoverName().getString()), false);
        return false;
    }

    public void markCurrentRequestUnavailable(Player player) {
        FoodRequest request = getCurrentRequest();
        if (request == null) {
            return;
        }

        if (REQUEST_RANDOM.nextBoolean()) {
            player.displayClientMessage(Component.literal("Customer asks: What can you suggest instead?"), false);
            if (player instanceof ServerPlayer serverPlayer) {
                ModNetwork.CHANNEL.send(
                        PacketDistributor.PLAYER.with(() -> serverPlayer),
                        new OpenCustomerSuggestionPacket(this.getId(), this.getDisplayName().getString())
                );
            }
            return;
        }

        if (restaurant != null) {
            restaurant.addOrderFailed();
            if (this.level() instanceof ServerLevel serverLevel) {
                RestaurantManager.get(serverLevel).setDirty();
            }
        }
        player.displayClientMessage(Component.literal("Customer skipped that request."), false);
        advanceUnavailableRequest();
    }

    public void startUnavailableNegotiation(Player player, int requestIndex) {
        if (requestIndex < currentRequestIndex || requestIndex >= requests.size()) {
            player.displayClientMessage(Component.literal("That order item is no longer active."), false);
            return;
        }

        FoodRequest request = requests.get(requestIndex);
        if (request == null) {
            player.displayClientMessage(Component.literal("That item is already unavailable."), false);
            updateRequestName();
            return;
        }

        if (REQUEST_RANDOM.nextInt(100) >= TAKEOUT_NEGOTIATION_CHANCE_PERCENT) {
            cancelTakeoutRequestReplacement(player, requestIndex);
            return;
        }

        player.displayClientMessage(Component.literal("Customer asks: What can you suggest instead?"), false);
        this.setCustomName(Component.literal("Negotiating: " + request.getDescription() + " unavailable"));
        this.setCustomNameVisible(true);
        if (player instanceof ServerPlayer serverPlayer) {
            ModNetwork.CHANNEL.send(
                    PacketDistributor.PLAYER.with(() -> serverPlayer),
                    new OpenTakeoutNegotiationPacket(
                            this.getId(),
                            this.getDisplayName().getString(),
                            requestIndex,
                            request.getDescription()
                    )
            );
        }
    }

    public void replaceTakeoutRequest(Player player, int requestIndex, String suggestedFood) {
        if (requestIndex < currentRequestIndex || requestIndex >= requests.size()) {
            player.displayClientMessage(Component.literal("That order item is no longer active."), false);
            return;
        }

        ItemStack suggestedStack = FoodRegistryScanner.findFoodStack(suggestedFood);
        if (suggestedStack.isEmpty()) {
            player.displayClientMessage(Component.literal("I don't recognize that replacement."), false);
            return;
        }

        requests.set(requestIndex, FoodRegistryScanner.createRequest(suggestedStack.getItem()));
        player.displayClientMessage(Component.literal("Customer accepted: " + suggestedStack.getHoverName().getString()), false);
        updateRequestName();
    }

    public void cancelTakeoutRequestReplacement(Player player, int requestIndex) {
        if (requestIndex < currentRequestIndex || requestIndex >= requests.size()) {
            player.displayClientMessage(Component.literal("That order item is no longer active."), false);
            return;
        }

        requests.set(requestIndex, null);
        if (restaurant != null) {
            restaurant.addOrderFailed();
            if (this.level() instanceof ServerLevel serverLevel) {
                RestaurantManager.get(serverLevel).setDirty();
            }
        }
        player.displayClientMessage(Component.literal("Customer skipped that unavailable item."), false);
        leaveIfNoAvailableRequests("Leaving: everything requested was unavailable.");
        if (state != CustomerState.LEAVING) {
            updateRequestName();
        }
    }

    public void loseRequest(Player player) {
        player.displayClientMessage(Component.literal("Customer cancelled the order."), false);
        leaveUnserved("Leaving: order cancelled.");
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (this.level().isClientSide()) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientCustomerScreens.open(this.getId()));
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.CONSUME;
    }

    @Nullable
    protected FoodRequest getCurrentRequest() {
        if (currentRequestIndex < 0 || currentRequestIndex >= requests.size()) {
            return null;
        }
        for (int i = currentRequestIndex; i < requests.size(); i++) {
            FoodRequest request = requests.get(i);
            if (request != null) {
                return request;
            }
        }
        return null;
    }

    protected boolean isOrderComplete() {
        if (requests.isEmpty()) {
            return false;
        }
        for (int i = currentRequestIndex; i < requests.size(); i++) {
            if (requests.get(i) != null) {
                return false;
            }
        }
        return true;
    }

    protected boolean hasAvailableRemainingRequest() {
        for (int i = currentRequestIndex; i < requests.size(); i++) {
            if (requests.get(i) != null) {
                return true;
            }
        }
        return false;
    }

    private void createRequests() {
        requests.clear();
        int requestCount = 1 + REQUEST_RANDOM.nextInt(3);
        for (int i = 0; i < requestCount; i++) {
            requests.add(createRestaurantRequest());
        }
        currentRequestIndex = 0;
        updateRequestName();
    }

    private FoodRequest createRestaurantRequest() {
        if (restaurant != null && restaurant.hasMenuItems()) {
            List<net.minecraft.resources.ResourceLocation> menuItems = new ArrayList<>();
            for (RestaurantMenu menu : restaurant.getMenus()) {
                menuItems.addAll(menu.getItems());
            }
            net.minecraft.resources.ResourceLocation itemId = menuItems.get(REQUEST_RANDOM.nextInt(menuItems.size()));
            if (ForgeRegistries.ITEMS.containsKey(itemId)) {
                ItemStack stack = new ItemStack(ForgeRegistries.ITEMS.getValue(itemId));
                if (stack.isEdible()) {
                    return FoodRegistryScanner.createRequest(stack.getItem());
                }
            }
        }
        return FoodRegistryScanner.createRequest();
    }

    protected void completeCurrentRequest(Player player, int reward, String message) {
        CurrencyService.dropAtEntity(this, reward);
        if (restaurant != null) {
            restaurant.addOrderCompleted();
            restaurant.addMoneyEarned(reward);
            if (this.level() instanceof ServerLevel serverLevel) {
                RestaurantManager.get(serverLevel).setDirty();
            }
        }
        advanceRequest();
        player.displayClientMessage(Component.literal(message), false);
    }

    protected void completeCurrentRequestFromPlate(int reward) {
        CurrencyService.dropAtEntity(this, reward);
        if (restaurant != null) {
            restaurant.addOrderCompleted();
            restaurant.addMoneyEarned(reward);
            if (this.level() instanceof ServerLevel serverLevel) {
                RestaurantManager.get(serverLevel).setDirty();
            }
        }
        advanceRequest();
    }

    protected int findMatchingRemainingRequestIndex(List<ItemStack> foods) {
        for (int i = currentRequestIndex; i < requests.size(); i++) {
            FoodRequest request = requests.get(i);
            if (request == null) {
                continue;
            }
            for (ItemStack food : foods) {
                if (!food.isEmpty() && food.getItem() == request.getItem()) {
                    return i;
                }
            }
        }
        return -1;
    }

    private void completePlateRequest(Player player, ItemStack plateStack, List<ItemStack> foods, int requestIndex) {
        FoodRequest request = requests.get(requestIndex);
        if (request == null) {
            return;
        }

        int reward = getScaledReward(request);
        CurrencyService.dropAtEntity(this, reward);
        if (restaurant != null) {
            restaurant.addOrderCompleted();
            restaurant.addMoneyEarned(reward);
            if (this.level() instanceof ServerLevel serverLevel) {
                RestaurantManager.get(serverLevel).setDirty();
            }
        }

        removeServedFoodFromPlate(plateStack, foods, request);
        requests.set(requestIndex, null);
        while (currentRequestIndex < requests.size() && requests.get(currentRequestIndex) == null) {
            currentRequestIndex++;
        }

        if (isOrderComplete()) {
            state = CustomerState.SERVED;
            this.setCustomName(Component.literal("Order complete"));
            this.setCustomNameVisible(true);
            releaseReservedSeat();
        } else {
            state = CustomerState.WAITING_FOR_PLATE;
            waitTimer = 0;
            noSeatWaitTimer = 0;
            patience = CustomerPatience.HAPPY;
            updateRequestName();
        }
        player.displayClientMessage(Component.literal("Plate accepted. Here's your change."), false);
    }

    protected void removeServedFoodFromPlate(ItemStack plateStack, List<ItemStack> foods, FoodRequest request) {
        List<ItemStack> remainingFoods = foods.stream()
                .map(ItemStack::copy)
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        for (int i = 0; i < remainingFoods.size(); i++) {
            if (remainingFoods.get(i).getItem() == request.getItem()) {
                remainingFoods.remove(i);
                break;
            }
        }
        PlateItem.setFoods(plateStack, remainingFoods);
    }

    protected Optional<FoodRequest> findMissingTakeoutRequest(List<ItemStack> foods) {
        List<ItemStack> remainingFoods = foods.stream().map(ItemStack::copy).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        for (int i = currentRequestIndex; i < requests.size(); i++) {
            FoodRequest request = requests.get(i);
            if (request == null) {
                continue;
            }
            Optional<ItemStack> matchingFood = remainingFoods.stream()
                    .filter(food -> !food.isEmpty() && food.getItem() == request.getItem())
                    .findFirst();
            if (matchingFood.isEmpty()) {
                return Optional.of(request);
            }
            remainingFoods.remove(matchingFood.get());
        }
        return Optional.empty();
    }

    protected Optional<ItemStack> findUnexpectedFood(List<ItemStack> foods) {
        List<FoodRequest> unmatchedRequests = new ArrayList<>();
        for (int i = currentRequestIndex; i < requests.size(); i++) {
            FoodRequest request = requests.get(i);
            if (request != null) {
                unmatchedRequests.add(request);
            }
        }

        for (ItemStack food : foods) {
            if (food.isEmpty()) {
                continue;
            }
            boolean matched = false;
            for (int i = 0; i < unmatchedRequests.size(); i++) {
                if (food.getItem() == unmatchedRequests.get(i).getItem()) {
                    unmatchedRequests.remove(i);
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return Optional.of(food);
            }
        }
        return Optional.empty();
    }

    protected void completeOrderFromContainer() {
        int totalReward = 0;
        int completedRequests = 0;
        for (int i = currentRequestIndex; i < requests.size(); i++) {
            FoodRequest request = requests.get(i);
            if (request == null) {
                continue;
            }
            totalReward += getScaledReward(request);
            completedRequests++;
        }

        if (totalReward > 0) {
            CurrencyService.dropAtEntity(this, totalReward);
        }
        if (restaurant != null) {
            for (int i = 0; i < completedRequests; i++) {
                restaurant.addOrderCompleted();
            }
            restaurant.addMoneyEarned(totalReward);
            if (this.level() instanceof ServerLevel serverLevel) {
                RestaurantManager.get(serverLevel).setDirty();
            }
        }

        currentRequestIndex = requests.size();
        state = CustomerState.SERVED;
        updateRequestName();
    }

    protected void scanForPlateMeal() {
    }

    private Optional<PlateBlockEntity> findLinkedTablePlateWithCompleteOrder() {
        return getPlateScanPositions().stream()
                .map(pos -> this.level().getBlockEntity(pos))
                .filter(PlateBlockEntity.class::isInstance)
                .map(PlateBlockEntity.class::cast)
                .filter(PlateBlockEntity::hasMeals)
                .filter(plate -> findMissingTakeoutRequest(plate.getMeals()).isEmpty())
                .findFirst();
    }

    private Optional<PlateBlockEntity> findLinkedTablePlateWithMeals() {
        return getPlateScanPositions().stream()
                .map(pos -> this.level().getBlockEntity(pos))
                .filter(PlateBlockEntity.class::isInstance)
                .map(PlateBlockEntity.class::cast)
                .filter(PlateBlockEntity::hasMeals)
                .findFirst();
    }

    private List<BlockPos> getPlateScanPositions() {
        List<BlockPos> positions = new ArrayList<>();
        addScanPosition(positions, assignedTablePos);
        addScanPosition(positions, assignedTablePos.above());
        addScanPosition(positions, assignedTablePos.above(2));
        return positions;
    }

    private void addScanPosition(List<BlockPos> positions, BlockPos pos) {
        if (!positions.contains(pos)) {
            positions.add(pos);
        }
    }

    protected void reactToWrongOrder(String message) {
        waitTimer = Math.max(waitTimer + TICKS_PER_MINUTE * 7, NEUTRAL_TO_IMPATIENT_TICKS);
        setPatience(getFoodWaitPatience());
        this.setCustomName(Component.literal(message));
        this.setCustomNameVisible(true);
    }

    protected void finishEating() {
    }

    protected void advanceRequest() {
        currentRequestIndex++;
        if (isOrderComplete()) {
            state = CustomerState.SERVED;
            this.setCustomName(Component.literal("Order complete"));
            this.setCustomNameVisible(true);
            return;
        }
        state = serviceType == CustomerServiceType.TAKEOUT ? CustomerState.WAITING_FOR_PACKAGE : CustomerState.WAITING_FOR_PLATE;
        waitTimer = 0;
        noSeatWaitTimer = 0;
        patience = CustomerPatience.HAPPY;
        updateRequestName();
    }

    protected void advanceUnavailableRequest() {
        currentRequestIndex++;
        leaveIfNoAvailableRequests("Leaving: everything requested was unavailable.");
        if (state == CustomerState.LEAVING) {
            return;
        }
        state = serviceType == CustomerServiceType.TAKEOUT ? CustomerState.WAITING_FOR_PACKAGE : CustomerState.WAITING_FOR_PLATE;
        waitTimer = 0;
        noSeatWaitTimer = 0;
        patience = CustomerPatience.HAPPY;
        updateRequestName();
    }

    protected boolean findAndReserveSeat() {
        return false;
    }

    protected Vec3 getSeatTarget(BlockPos seatPos) {
        return new Vec3(seatPos.getX() + 0.5, seatPos.getY() - 0.1, seatPos.getZ() + 0.5);
    }

    protected Vec3 getSeatApproachTarget() {
        if (reservedSeatPos == null) {
            return seatTarget;
        }
        return new Vec3(reservedSeatPos.getX() + 0.5, reservedSeatPos.getY() + 0.5, reservedSeatPos.getZ() + 0.5);
    }

    protected boolean canSitFromHere(Vec3 approachTarget) {
        return seatTarget != null && (distanceToSqr(approachTarget) <= 0.36
                || (getNavigation() instanceof CustomerNavigation navigation
                && navigation.hasArrivedAt(approachTarget)));
    }

    protected boolean findAndReserveQueueSpot() {
        if (restaurant == null || reservedQueuePos != null) {
            return reservedQueuePos != null;
        }

        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return false;
        }

        AABB bounds = restaurant.getBounds();
        BlockPos center = BlockPos.containing(bounds.getCenter());
        double roomRadius = restaurant.getLayoutMode() == RestaurantLayoutMode.ROOM
                ? Math.max(8.0, Math.max(bounds.getXsize(), bounds.getZsize()) + 4.0)
                : 0.0;
        Optional<MarkedPoint> queueSpot = RestaurantSeatingApi.findNearestAvailableQueueSpot(
                center,
                64.0,
                roomRadius,
                restaurant.getId(),
                point -> !restaurant.isPositionRestricted(point.getPos())
                        && !restaurant.isPositionRestricted(BlockPos.containing(point.getInteractionPosition())),
                serverLevel
        );
        if (queueSpot.isEmpty()) {
            return false;
        }

        MarkedPoint point = queueSpot.get();
        if (restaurant.isPositionRestricted(point.getPos())
                || restaurant.isPositionRestricted(BlockPos.containing(point.getInteractionPosition()))) {
            return false;
        }
        if (!RestaurantSeatingApi.occupyQueueSpot(point.getPos(), this.getUUID(), serverLevel)) {
            return false;
        }
        reservedQueuePos = point.getPos();
        queueTarget = point.getInteractionPosition();
        return true;
    }

    protected boolean findAndReserveCounter() {
        if (!(this.level() instanceof ServerLevel serverLevel) || restaurant == null) {
            return false;
        }
        RestaurantCustomerAccess access = RestaurantCustomerAccess.inspect(restaurant, serverLevel);
        if (reservedCounterPos != null) {
            if (access.containsCounter(reservedCounterPos)) {
                refreshCounterTarget();
                return true;
            }
            releaseReservedCounter();
        }
        if (counterSearchCooldown > 0) {
            return false;
        }

        for (BlockPos counterPos : access.cashRegisters()) {
            RestaurantSeatingApi.markCounter(counterPos, serverLevel);
            if (reserveTakeoutCounterSlot(counterPos)) {
                reservedCounterPos = counterPos;
                refreshCounterTarget();
                counterSearchCooldown = 0;
                return true;
            }
        }

        if (restaurant.getLayoutMode() == RestaurantLayoutMode.MANUAL) {
            counterSearchCooldown = staggeredCooldown(RESERVATION_SEARCH_INTERVAL);
            return false;
        }

        AABB bounds = restaurant.getBounds();
        BlockPos center = BlockPos.containing(bounds.getCenter());
        double radius = Math.max(8.0, Math.max(bounds.getXsize(), bounds.getZsize()) + 4.0);
        Optional<MarkedPoint> counter = RestaurantSeatingApi.findNearestAvailableCounter(center, radius, serverLevel);
        if (counter.isEmpty()) {
            counterSearchCooldown = staggeredCooldown(RESERVATION_SEARCH_INTERVAL);
            return false;
        }

        MarkedPoint point = counter.get();
        if (!reserveTakeoutCounterSlot(point.getPos())) {
            counterSearchCooldown = staggeredCooldown(RESERVATION_SEARCH_INTERVAL);
            return false;
        }
        reservedCounterPos = point.getPos();
        counterTarget = getCounterTarget(point.getPos(), serverLevel)
                .orElse(point.getInteractionPosition());
        counterSearchCooldown = 0;
        return true;
    }

    protected Optional<Vec3> getCounterTarget(BlockPos pos, ServerLevel serverLevel) {
        return getCashRegisterInteractionPosition(pos, serverLevel)
                .or(() -> RestaurantSeatingApi.getPoint(pos, serverLevel)
                        .map(MarkedPoint::getInteractionPosition));
    }

    protected Optional<Vec3> getCashRegisterInteractionPosition(BlockPos pos, ServerLevel serverLevel) {
        var state = serverLevel.getBlockState(pos);
        if (!state.is(com.restaurantmanager.setup.ModBlocks.CASH_REGISTER.get()) || !state.hasProperty(CashRegisterBlock.FACING)) {
            return Optional.empty();
        }
        return Optional.of(RestaurantSeatingApi.getCounterInteractionPosition(pos, state.getValue(CashRegisterBlock.FACING), serverLevel));
    }

    protected void refreshCounterTarget() {
        if (!(this.level() instanceof ServerLevel serverLevel) || reservedCounterPos == null) {
            return;
        }
        if (restaurant == null || !RestaurantCustomerAccess.inspect(restaurant, serverLevel).containsCounter(reservedCounterPos)) {
            releaseReservedCounter();
            return;
        }
        if (!RestaurantSeatingApi.isCounter(reservedCounterPos, serverLevel)) {
            RestaurantSeatingApi.markCounter(reservedCounterPos, serverLevel);
        }
        Vec3 baseTarget = getCounterTarget(reservedCounterPos, serverLevel)
                .orElse(Vec3.atBottomCenterOf(reservedCounterPos.above()));
        counterTarget = offsetCounterTargetForSlot(baseTarget, reservedCounterPos, serverLevel);
    }

    private void restoreReservedCounterAfterLoad() {
        if (restaurant == null || reservedCounterPos == null || serviceType != CustomerServiceType.TAKEOUT) {
            return;
        }

        CounterSlotKey key = new CounterSlotKey(restaurant.getId(), reservedCounterPos);
        UUID[] slots = TAKEOUT_COUNTER_SLOTS.computeIfAbsent(key, ignored -> new UUID[TAKEOUT_COUNTER_SLOT_COUNT]);
        UUID customerId = this.getUUID();
        if (reservedCounterSlot >= 0 && reservedCounterSlot < slots.length) {
            UUID occupant = slots[reservedCounterSlot];
            if (occupant == null || customerId.equals(occupant)) {
                slots[reservedCounterSlot] = customerId;
                refreshCounterTarget();
                return;
            }
        }

        reservedCounterSlot = -1;
        reserveTakeoutCounterSlot(reservedCounterPos);
        refreshCounterTarget();
    }

    protected boolean canLeaveQueueForSeat() {
        return false;
    }

    protected boolean canLeaveQueueForCounter() {
        return restaurant != null && findAndReserveCounter();
    }

    protected boolean reserveTakeoutCounterSlot(BlockPos counterPos) {
        if (restaurant == null) {
            return false;
        }
        CounterSlotKey key = new CounterSlotKey(restaurant.getId(), counterPos);
        UUID[] slots = TAKEOUT_COUNTER_SLOTS.computeIfAbsent(key, ignored -> new UUID[TAKEOUT_COUNTER_SLOT_COUNT]);
        UUID customerId = this.getUUID();
        for (int i = 0; i < slots.length; i++) {
            if (customerId.equals(slots[i])) {
                reservedCounterSlot = i;
                return true;
            }
        }
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == null) {
                slots[i] = customerId;
                reservedCounterSlot = i;
                return true;
            }
        }
        return false;
    }

    private void releaseTakeoutCounterSlot() {
        if (restaurant == null || reservedCounterPos == null || reservedCounterSlot < 0) {
            reservedCounterSlot = -1;
            return;
        }
        CounterSlotKey key = new CounterSlotKey(restaurant.getId(), reservedCounterPos);
        UUID[] slots = TAKEOUT_COUNTER_SLOTS.get(key);
        if (slots != null && reservedCounterSlot < slots.length && this.getUUID().equals(slots[reservedCounterSlot])) {
            slots[reservedCounterSlot] = null;
            if (java.util.Arrays.stream(slots).allMatch(java.util.Objects::isNull)) {
                TAKEOUT_COUNTER_SLOTS.remove(key);
            }
        }
        reservedCounterSlot = -1;
    }

    protected Vec3 offsetCounterTargetForSlot(Vec3 baseTarget, BlockPos counterPos, ServerLevel serverLevel) {
        if (reservedCounterSlot <= 0) {
            return baseTarget;
        }
        Vec3 counterCenter = Vec3.atCenterOf(counterPos);
        double dx = baseTarget.x - counterCenter.x;
        double dz = baseTarget.z - counterCenter.z;
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 0.001) {
            return baseTarget;
        }
        double sideX = -dz / length;
        double sideZ = dx / length;
        Vec3 primaryOffset = new Vec3(baseTarget.x + sideX, baseTarget.y, baseTarget.z + sideZ);
        if (isCounterSlotStandable(primaryOffset, serverLevel)) {
            return primaryOffset;
        }
        Vec3 alternateOffset = new Vec3(baseTarget.x - sideX, baseTarget.y, baseTarget.z - sideZ);
        if (isCounterSlotStandable(alternateOffset, serverLevel)) {
            return alternateOffset;
        }
        return baseTarget;
    }

    private boolean isCounterSlotStandable(Vec3 candidate, ServerLevel serverLevel) {
        BlockPos feet = BlockPos.containing(candidate);
        if (!serverLevel.hasChunkAt(feet)) {
            return false;
        }
        if (restaurant != null && (restaurant.isPositionRestricted(feet) || restaurant.isPositionRestricted(feet.above()))) {
            return false;
        }
        return serverLevel.getBlockState(feet).getCollisionShape(serverLevel, feet).isEmpty()
                && serverLevel.getBlockState(feet.above()).getCollisionShape(serverLevel, feet.above()).isEmpty()
                && !serverLevel.getBlockState(feet.below()).getCollisionShape(serverLevel, feet.below()).isEmpty();
    }

    protected boolean moveForwardInQueue() {
        return false;
    }

    private void resetPatience() {
        this.waitTimer = 0;
        this.noSeatWaitTimer = 0;
        this.patience = CustomerPatience.HAPPY;
    }

    private void updateFoodWaitPatience() {
        setPatience(getFoodWaitPatience());
    }

    protected void updateNoSeatPatience() {
        waitTimer++;
        noSeatWaitTimer = waitTimer;
        if (waitTimer >= NO_SEAT_TO_LEAVE_TICKS) {
            leaveUnserved("Leaving: no available seats.");
        } else if (waitTimer >= NO_SEAT_TO_IMPATIENT_TICKS) {
            setPatience(CustomerPatience.IMPATIENT);
        } else {
            setPatience(CustomerPatience.HAPPY);
        }
    }

    private void restorePatienceFromSavedState() {
        if (state == CustomerState.REQUESTING
                || state == CustomerState.WAITING_FOR_PLATE
                || state == CustomerState.WAITING_FOR_PACKAGE) {
            patience = getFoodWaitPatience();
        } else if (state == CustomerState.WAITING_IN_QUEUE) {
            noSeatWaitTimer = waitTimer;
            patience = waitTimer >= NO_SEAT_TO_IMPATIENT_TICKS ? CustomerPatience.IMPATIENT : CustomerPatience.HAPPY;
        } else if (state == CustomerState.LEAVING) {
            patience = CustomerPatience.LEAVING;
        } else {
            patience = CustomerPatience.HAPPY;
        }
        this.entityData.set(SYNCED_PATIENCE, patience.name());
    }

    private CustomerPatience getFoodWaitPatience() {
        if (waitTimer >= IMPATIENT_TO_ANGRY_TICKS) {
            return CustomerPatience.ANGRY;
        }
        if (waitTimer >= NEUTRAL_TO_IMPATIENT_TICKS) {
            return CustomerPatience.IMPATIENT;
        }
        if (waitTimer >= HAPPY_TO_NEUTRAL_TICKS) {
            return CustomerPatience.NEUTRAL;
        }
        return CustomerPatience.HAPPY;
    }

    private int getServiceReputationReward() {
        return switch (patience) {
            case HAPPY -> 5;
            case NEUTRAL -> 3;
            case IMPATIENT -> 1;
            case ANGRY, LEAVING -> 0;
        };
    }

    protected int getScaledReward(FoodRequest request) {
        if (request == null) {
            return 1;
        }
        int configuredBase = RestaurantPricing.getConfiguredBasePrice(restaurant, request.getItem(), request.getReward());
        return getScaledReward(configuredBase);
    }

    protected int getScaledReward(int baseReward) {
        int stars = restaurant == null ? 1 : restaurant.getStarRating();
        int tipBonusPercent = getActiveTipBonusPercent();
        int discountPercent = restaurant == null ? 0 : restaurant.getDiscountPercent();
        return RestaurantPricing.calculateEffectivePrice(baseReward, stars, tipBonusPercent, discountPercent);
    }

    protected double getRequestMarkupRatio(FoodRequest request) {
        if (request == null || restaurant == null) {
            return 1.0;
        }
        int fairBase = Math.max(1, request.getReward());
        int configuredBase = RestaurantPricing.getConfiguredBasePrice(restaurant, request.getItem(), fairBase);
        return RestaurantPricing.calculateMarkupRatio(fairBase, configuredBase, restaurant.getDiscountPercent());
    }

    private String buildPaymentFeedback(FoodRequest request, int reward, String defaultMessage) {
        double markup = getRequestMarkupRatio(request);
        RestaurantPricing.PriceTier tier = RestaurantPricing.classifyMarkup(markup);
        if (tier == RestaurantPricing.PriceTier.OVERPRICED) {
            complainedAboutPrice = true;
            return "Paid " + CurrencyService.formatAmount(reward) + "... way too expensive! I might not come back.";
        }
        if (tier == RestaurantPricing.PriceTier.HIGH) {
            complainedAboutPrice = true;
            return "Here's " + CurrencyService.formatAmount(reward) + ", though your prices are pretty steep.";
        }
        if (tier == RestaurantPricing.PriceTier.GREAT_DEAL && restaurant != null && restaurant.getDiscountPercent() > 0) {
            return "Great deal with the " + restaurant.getDiscountPercent() + "% discount! Thank you!";
        }
        return defaultMessage;
    }

    private void maybeComplainAboutHighPrice(FoodRequest request, int reward) {
        if (complainedAboutPrice || request == null || restaurant == null || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (state != CustomerState.WAITING_FOR_PLATE && state != CustomerState.WAITING_FOR_PACKAGE) {
            return;
        }
        double markup = getRequestMarkupRatio(request);
        float chance = RestaurantPricing.complaintChance(markup);
        if (chance <= 0.0F) {
            return;
        }
        complainedAboutPrice = true;
        if (markup > RestaurantPricing.OVERPRICED_THRESHOLD) {
            waitTimer += TICKS_PER_MINUTE * 2;
        }
        if (this.random.nextFloat() > chance) {
            return;
        }

        String formattedPrice = CurrencyService.formatAmount(reward);
        String complaint = markup > RestaurantPricing.OVERPRICED_THRESHOLD
                ? "Customer complains: \"" + request.getDescription() + " for " + formattedPrice + "?! These prices are way too high!\""
                : "Customer grumbles: \"" + request.getDescription() + " at " + formattedPrice + " feels a bit overpriced...\"";

        double maxDistSqr = 16.0 * 16.0;
        for (ServerPlayer player : serverLevel.players()) {
            if (player.isAlive() && !player.isSpectator() && player.distanceToSqr(this) <= maxDistSqr) {
                player.displayClientMessage(Component.literal(complaint), false);
            }
        }
        serverLevel.sendParticles(
                ParticleTypes.ANGRY_VILLAGER,
                this.getX(),
                this.getY() + this.getBbHeight() + 0.3,
                this.getZ(),
                4,
                0.25,
                0.2,
                0.25,
                0.02
        );
        this.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 0.8F, 1.0F);
    }

    protected int getActiveTipBonusPercent() {
        return RestaurantServiceConditions.tipBonusForCustomer(this.level(), restaurant, reservedSeatPos, serviceType);
    }

    protected WeatherCondition getExposedWeather() {
        if (serviceType != CustomerServiceType.DINE_IN || reservedSeatPos == null) {
            return WeatherCondition.CLEAR;
        }
        return RestaurantServiceConditions.getExposedWeather(this.level(), reservedSeatPos);
    }

    private void refreshConditionsDisplayIfNeeded() {
        if (++conditionSyncCooldown < 40) {
            return;
        }
        conditionSyncCooldown = 0;
        int currentTipBonus = getActiveTipBonusPercent();
        WeatherCondition currentExposure = getExposedWeather();
        if (currentTipBonus != lastDisplayedTipBonus || currentExposure != lastDisplayedExposure) {
            updateRequestName();
        }
    }

    private void spawnOutdoorWeatherParticles(WeatherCondition exposedWeather) {
        if (this.tickCount % 30 != 0 || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        double x = this.getX();
        double y = this.getY() + this.getBbHeight() + 0.25;
        double z = this.getZ();
        if (exposedWeather == WeatherCondition.SNOW) {
            serverLevel.sendParticles(ParticleTypes.SNOWFLAKE, x, y, z, 2, 0.2, 0.1, 0.2, 0.01);
        } else {
            serverLevel.sendParticles(ParticleTypes.SPLASH, x, y, z, 3, 0.2, 0.1, 0.2, 0.02);
        }
        if (patience == CustomerPatience.IMPATIENT || patience == CustomerPatience.ANGRY) {
            serverLevel.sendParticles(ParticleTypes.ANGRY_VILLAGER, x, y + 0.1, z, 1, 0.15, 0.1, 0.15, 0.0);
        }
    }

    private void setPatience(CustomerPatience patience) {
        if (this.patience != patience) {
            this.patience = patience;
            updateRequestName();
        }
    }

    private void leaveIfNoAvailableRequests(String message) {
        if (!hasAvailableRemainingRequest()) {
            leaveUnserved(message);
        }
    }

    private void leaveUnserved(String message) {
        if (state == CustomerState.LEAVING) {
            return;
        }
        prepareToLeave();
        reachedLeavingExit = false;
        this.patience = CustomerPatience.LEAVING;
        if (restaurant != null) {
            restaurant.addCustomerLost();
            restaurant.addOrderFailed();
            restaurant.addReputation(-1);
            if (this.level() instanceof ServerLevel serverLevel) {
                RestaurantManager.get(serverLevel).setDirty();
            }
        }
        state = CustomerState.LEAVING;
        this.setCustomName(Component.literal(message));
        this.setCustomNameVisible(true);
    }

    protected void releaseReservedSeat() {
    }

    protected void releaseReservedQueueSpot() {
        if (reservedQueuePos != null && this.level() instanceof ServerLevel serverLevel) {
            RestaurantSeatingApi.releaseQueueSpot(reservedQueuePos, this.getUUID(), serverLevel);
        }
        reservedQueuePos = null;
        queueTarget = null;
    }

    protected void releaseReservedCounter() {
        if (reservedCounterPos != null && this.level() instanceof ServerLevel serverLevel) {
            releaseTakeoutCounterSlot();
            RestaurantSeatingApi.releaseCounter(reservedCounterPos, this.getUUID(), serverLevel);
            reservedCounterPos = null;
            counterTarget = null;
        } else {
            releaseTakeoutCounterSlot();
        }
    }

    protected void releaseAllReservations() {
        releaseReservedSeat();
        releaseReservedQueueSpot();
        releaseReservedCounter();
    }

    protected void prepareToLeave() {
    }

    private void redirectOrLeaveClosedRestaurant() {
        leaveBecauseRestaurantClosed();
    }

    private Optional<Restaurant> findNearbyOpenRestaurant(ServerLevel level) {
        RestaurantManager manager = RestaurantManager.get(level);
        return manager.getRestaurants().stream()
                .filter(Restaurant::isActive)
                .filter(Restaurant::isOpen)
                .filter(Restaurant::hasMenuItems)
                .filter(candidate -> RestaurantCustomerAccess.inspect(candidate, level).supports(serviceType))
                .filter(restaurant -> restaurantId == null || !restaurant.getId().equals(restaurantId))
                .filter(restaurant -> restaurant.getSignPos().distSqr(this.blockPosition()) <= 96.0 * 96.0)
                .min((first, second) -> Double.compare(
                        first.getSignPos().distSqr(this.blockPosition()),
                        second.getSignPos().distSqr(this.blockPosition())
                ));
    }

    protected void holdSeatPosition() {
    }

    protected void holdQueuePosition() {
        if (queueTarget == null) {
            return;
        }
        this.getNavigation().stop();
        double distSqr = this.distanceToSqr(queueTarget.x, queueTarget.y, queueTarget.z);
        if (distSqr > 2.25) {
            this.setPos(queueTarget.x, queueTarget.y, queueTarget.z);
            this.setDeltaMovement(Vec3.ZERO);
        } else if (distSqr > 0.12) {
            this.getMoveControl().setWantedPosition(queueTarget.x, queueTarget.y, queueTarget.z, 0.7);
        } else {
            this.setDeltaMovement(Vec3.ZERO);
        }
    }

    protected void holdCounterPosition() {
        if (counterTarget == null) {
            return;
        }
        this.getNavigation().stop();
        double distSqr = this.distanceToSqr(counterTarget.x, counterTarget.y, counterTarget.z);
        if (distSqr > 2.25) {
            this.setPos(counterTarget.x, counterTarget.y, counterTarget.z);
            this.setDeltaMovement(Vec3.ZERO);
        } else if (distSqr > 0.12) {
            this.getMoveControl().setWantedPosition(counterTarget.x, counterTarget.y, counterTarget.z, 0.7);
        } else {
            this.setDeltaMovement(Vec3.ZERO);
        }
        faceReservedCounter();
    }

    protected boolean shouldStaySeated() {
        return false;
    }

    protected void faceReservedCounter() {
        if (reservedCounterPos == null) {
            return;
        }

        Vec3 counterCenter = Vec3.atCenterOf(reservedCounterPos);
        this.getLookControl().setLookAt(counterCenter.x, counterCenter.y + 0.5, counterCenter.z, 18.0F, 18.0F);
    }

    protected void faceAssignedTable() {
    }

    public void refreshOrderDisplay() {
        updateRequestName();
    }

    protected void updateRequestName() {
        FoodRequest request = getCurrentRequest();
        if (request == null) {
            this.entityData.set(ORDER_SUMMARY, "");
            this.entityData.set(ORDER_ITEM_IDS, "");
            this.entityData.set(ORDER_START_INDEX, currentRequestIndex);
            return;
        }
        String serviceLabel = serviceType == CustomerServiceType.TAKEOUT ? "Takeout" : "Dine-in";
        int stars = restaurant == null ? 1 : restaurant.getStarRating();
        int reward = getScaledReward(request);
        WeatherCondition exposure = getExposedWeather();
        lastDisplayedTipBonus = getActiveTipBonusPercent();
        lastDisplayedExposure = exposure;
        String weatherTag = exposure.isAdverse() ? " [In " + exposure.displayName() + "]" : "";
        double markup = getRequestMarkupRatio(request);
        String priceTag = "";
        if (markup > RestaurantPricing.OVERPRICED_THRESHOLD) {
            priceTag = " [Overpriced!]";
        } else if (markup > RestaurantPricing.HIGH_PRICE_THRESHOLD) {
            priceTag = " [Pricey]";
        } else if (restaurant != null && restaurant.getDiscountPercent() > 0) {
            priceTag = " [-" + restaurant.getDiscountPercent() + "%]";
        }
        this.setCustomName(Component.literal(serviceLabel + " - " + patience.getDisplayName() + weatherTag + priceTag
                + " - " + stars + " stars"
                + " - Request " + (currentRequestIndex + 1) + "/" + requests.size()
                + ": " + request.getDescription()
                + " (" + CurrencyService.formatAmount(reward) + ")"));
        this.setCustomNameVisible(true);
        this.entityData.set(ORDER_SUMMARY, buildOrderSummary());
        this.entityData.set(ORDER_ITEM_IDS, buildOrderItemIds());
        this.entityData.set(ORDER_START_INDEX, currentRequestIndex);
        maybeComplainAboutHighPrice(request, reward);
    }

    private String buildOrderSummary() {
        if (requests.isEmpty()) {
            return "";
        }

        List<String> lines = new ArrayList<>();
        for (int i = currentRequestIndex; i < requests.size(); i++) {
            FoodRequest order = requests.get(i);
            if (order == null) {
                lines.add((i + 1) + ". Unavailable");
                continue;
            }
            lines.add((i + 1) + ". " + order.getDescription() + " (" + CurrencyService.formatAmount(getScaledReward(order)) + ")");
        }
        return String.join("\n", lines);
    }

    private String buildOrderItemIds() {
        if (requests.isEmpty()) {
            return "";
        }

        List<String> ids = new ArrayList<>();
        for (int i = currentRequestIndex; i < requests.size(); i++) {
            FoodRequest request = requests.get(i);
            if (request == null) {
                ids.add("-");
                continue;
            }
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(request.getItem());
            if (id != null) {
                ids.add(id.toString());
            }
        }
        return String.join("|", ids);
    }

    private static class EnterRestaurantGoal extends Goal {
        private final CustomerEntity customer;

        public EnterRestaurantGoal(CustomerEntity customer) {
            this.customer = customer;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return (customer.state == CustomerState.ENTERING
                    || customer.state == CustomerState.MOVING_TO_SEAT
                    || customer.state == CustomerState.JOINING_QUEUE) && customer.restaurant != null;
        }

        @Override
        public void start() {
            if (customer.state == CustomerState.ENTERING && customer.findAndReserveSeat()) {
                customer.state = CustomerState.MOVING_TO_SEAT;
            } else if (customer.state == CustomerState.ENTERING && customer.findAndReserveQueueSpot()) {
                customer.state = CustomerState.JOINING_QUEUE;
            }
        }

        @Override
        public void tick() {
            if (customer.restaurant == null) {
                return;
            }

            if (customer.checkYieldOrPause()) {
                return;
            }

            if (customer.state == CustomerState.JOINING_QUEUE) {
                if (customer.queueTarget == null && !customer.findAndReserveQueueSpot()) {
                    customer.updateNoSeatPatience();
                    return;
                }
                customer.moveTowards(customer.queueTarget, customer.getNaturalWalkSpeed());
                customer.trackWalkingProgress();
                if (customer.handleStuckApproachTimeout()) {
                    return;
                }
                if (customer.distanceToSqr(customer.queueTarget.x, customer.queueTarget.y, customer.queueTarget.z) <= 1.0) {
                    customer.getNavigation().stop();
                    customer.stuckTicks = 0;
                    customer.state = CustomerState.WAITING_IN_QUEUE;
                    customer.waitTimer = 0;
                }
                return;
            }

            if (customer.seatTarget == null && !customer.findAndReserveSeat()) {
                if (customer.findAndReserveQueueSpot()) {
                    customer.state = CustomerState.JOINING_QUEUE;
                    return;
                }
                customer.updateNoSeatPatience();
                return;
            }

            Vec3 approachTarget = customer.getSeatApproachTarget();
            if (approachTarget == null) {
                customer.releaseReservedSeat();
                customer.seatSearchCooldown = RESERVATION_SEARCH_INTERVAL;
                customer.updateNoSeatPatience();
                return;
            }
            double targetX = approachTarget.x;
            double targetY = approachTarget.y;
            double targetZ = approachTarget.z;
            // Check the completed path before moveTo can replace it with a new path.
            boolean reachedSeat = customer.canSitFromHere(approachTarget);
            if (!reachedSeat) {
                double speed = customer.getNaturalWalkSpeed();
                if (customer.getNavigation() instanceof CustomerNavigation navigation) {
                    navigation.moveToExact(approachTarget, speed);
                } else {
                    customer.getNavigation().moveTo(targetX, targetY, targetZ, speed);
                }
                customer.trackWalkingProgress();
                if (customer.handleStuckApproachTimeout()) {
                    return;
                }
            }
            if (reachedSeat) {
                customer.holdSeatPosition();
                customer.getNavigation().stop();
                customer.stuckTicks = 0;
                customer.state = CustomerState.SEATED;
                customer.waitTimer = 0;
                customer.state = CustomerState.WAITING_FOR_PLATE;
                customer.updateRequestName();
            }
        }
    }

    private static class WaitForFoodGoal extends Goal {
        private final CustomerEntity customer;

        public WaitForFoodGoal(CustomerEntity customer) {
            this.customer = customer;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return customer.state == CustomerState.WAITING_FOR_PLATE || customer.state == CustomerState.WAITING_FOR_PACKAGE;
        }

        @Override
        public void start() {
            customer.updateRequestName();
        }

        @Override
        public void tick() {
            if (customer.restaurant == null) {
                return;
            }
            if (customer.state == CustomerState.WAITING_FOR_PLATE) {
                customer.holdSeatPosition();
            } else if (customer.state == CustomerState.WAITING_FOR_PACKAGE) {
                customer.holdCounterPosition();
            }
        }
    }

    private static class CounterGoal extends Goal {
        private final CustomerEntity customer;

        public CounterGoal(CustomerEntity customer) {
            this.customer = customer;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return customer.state == CustomerState.MOVING_TO_COUNTER && customer.restaurant != null;
        }

        @Override
        public void start() {
            customer.findAndReserveCounter();
        }

        @Override
        public void tick() {
            if (customer.checkYieldOrPause()) {
                return;
            }
            customer.refreshCounterTarget();
            if (customer.counterTarget == null && !customer.findAndReserveCounter()) {
                if (customer.findAndReserveQueueSpot()) {
                    customer.state = CustomerState.JOINING_QUEUE;
                    return;
                }
                customer.updateNoSeatPatience();
                return;
            }

            boolean moving = customer.moveTowards(customer.counterTarget, customer.getNaturalWalkSpeed());
            customer.trackWalkingProgress();
            if (customer.handleStuckApproachTimeout()) {
                return;
            }
            boolean reachedTarget = customer.distanceToSqr(customer.counterTarget.x, customer.counterTarget.y, customer.counterTarget.z) <= COUNTER_REACHED_DISTANCE_SQR;
            boolean reachedCounterBlock = customer.reservedCounterPos != null
                    && customer.distanceToSqr(Vec3.atCenterOf(customer.reservedCounterPos)) <= COUNTER_BLOCK_REACHED_DISTANCE_SQR;
            if (reachedTarget || (!moving && reachedCounterBlock) || (customer.getNavigation().isDone() && reachedCounterBlock)) {
                customer.getNavigation().stop();
                customer.stuckTicks = 0;
                customer.state = CustomerState.WAITING_AT_COUNTER;
                customer.waitTimer = 0;
                customer.updateRequestName();
            }
        }
    }

    private static class CustomerRandomStrollGoal extends RandomStrollGoal {
        private final CustomerEntity customer;

        public CustomerRandomStrollGoal(CustomerEntity customer) {
            super(customer, 0.6);
            this.customer = customer;
        }

        @Override
        public boolean canUse() {
            return customer.state == CustomerState.SPAWN && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return customer.state == CustomerState.SPAWN && super.canContinueToUse();
        }
    }

    private record CounterSlotKey(UUID restaurantId, BlockPos counterPos) {
    }
}
