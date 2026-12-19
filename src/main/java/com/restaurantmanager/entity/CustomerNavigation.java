package com.restaurantmanager.entity;

import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.seating.SeatingMarkSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Ground navigation that treats restaurant furniture and restricted areas as obstacles with low per-node overhead. */
public class CustomerNavigation extends GroundPathNavigation {
    private static final int DEFAULT_FAILED_REPATH_COOLDOWN = 15;
    private static final float RESTRICTED_BORDER_MALUS = 1.5F;

    private Vec3 exactTarget;
    private long nextAllowedRepathTick;

    public CustomerNavigation(Mob mob, Level level) {
        super(mob, level);
        // Gentle preference against hugging restricted-area boundaries when a wider walkway exists.
        mob.setPathfindingMalus(BlockPathTypes.RAIL, RESTRICTED_BORDER_MALUS);
    }

    /**
     * Moves toward a target while reusing the current path and throttling failed repath attempts
     * so customers do not rebuild A* every tick.
     */
    public boolean moveToThrottled(Vec3 target, double speed, int repathIntervalTicks) {
        if (target == null) {
            return false;
        }
        BlockPos destination = BlockPos.containing(target);
        if (this.path != null && !this.path.isDone() && this.path.canReach() && !this.isStuck()) {
            var end = this.path.getEndNode();
            if (end != null
                    && Math.abs(end.x - destination.getX()) <= 1
                    && Math.abs(end.z - destination.getZ()) <= 1
                    && Math.abs(end.y - destination.getY()) <= 1) {
                this.speedModifier = speed;
                return true;
            }
        }

        long now = this.level.getGameTime();
        if (now < this.nextAllowedRepathTick) {
            return this.path != null && !this.path.isDone();
        }
        this.nextAllowedRepathTick = now + Math.max(4, repathIntervalTicks);
        this.exactTarget = null;
        return this.moveTo(target.x, target.y, target.z, speed);
    }

    public boolean moveToExact(Vec3 target, double speed) {
        BlockPos destination = BlockPos.containing(target);
        // Preserve progress instead of rebuilding the same route every tick.
        if (this.path != null && !this.path.isDone() && this.path.canReach() && !this.isStuck()) {
            var end = this.path.getEndNode();
            if (end != null && end.x == destination.getX() && end.z == destination.getZ()
                    && Math.abs(end.y - target.y) < 1.0D) {
                this.exactTarget = target;
                this.speedModifier = speed;
                return true;
            }
        }
        long now = this.level.getGameTime();
        if (now < this.nextAllowedRepathTick) {
            return false;
        }
        // The coordinate moveTo overload uses accuracy=1, which can stop one
        // whole block short of the chair's approach block. Use accuracy=0.
        this.stop();
        var exactPath = this.createPath(destination, 0);
        if (exactPath == null || !exactPath.canReach()) {
            this.nextAllowedRepathTick = now + DEFAULT_FAILED_REPATH_COOLDOWN;
            return false;
        }
        this.exactTarget = target;
        return this.moveTo(exactPath, speed);
    }

    public void resetRepathCooldown() {
        this.nextAllowedRepathTick = 0L;
    }

    @Override
    protected void followThePath() {
        super.followThePath();
        if (exactTarget != null && this.path != null && this.path.isDone()) {
            // Vanilla may finish the last waypoint before reaching its center.
            // Keep walking the final approach rather than waiting for a push.
            if (Math.abs(this.mob.getX() - exactTarget.x) > 0.2
                    || Math.abs(this.mob.getZ() - exactTarget.z) > 0.2
                    || Math.abs(this.mob.getY() - exactTarget.y) > 0.6) {
                this.path.setNextNodeIndex(this.path.getNodeCount() - 1);
            }
        }
    }

    @Override
    public void stop() {
        super.stop();
        exactTarget = null;
    }

    public boolean hasArrivedAt(Vec3 target) {
        if (this.path == null || !this.path.isDone() || !this.path.canReach()) {
            return false;
        }
        var end = this.path.getEndNode();
        BlockPos destination = BlockPos.containing(target);
        return end != null && end.x == destination.getX() && end.z == destination.getZ()
                && Math.abs(end.y - target.y) < 1.0D
                && CustomerWaypoint.hasArrived(this.mob.getX(), this.mob.getY(), this.mob.getZ(),
                        end.x, end.y, end.z, this.mob.getBbWidth());
    }

    @Override
    protected PathFinder createPathFinder(int maxVisitedNodes) {
        this.nodeEvaluator = new WalkNodeEvaluator() {
            @Nullable
            private SeatingMarkSavedData cachedMarks;
            @Nullable
            private Restaurant cachedOwner;
            private boolean mobInsideRestricted;
            private final BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();

            @Override
            public void prepare(PathNavigationRegion region, Mob mob) {
                super.prepare(region, mob);
                if (mob.level() instanceof ServerLevel serverLevel) {
                    this.cachedMarks = SeatingMarkSavedData.get(serverLevel);
                    this.cachedOwner = mob instanceof CustomerEntity customer
                            ? customer.getAssignedRestaurant(serverLevel)
                            : null;
                    this.mobInsideRestricted = this.cachedOwner != null
                            && this.cachedOwner.isPositionRestricted(mob.blockPosition());
                } else {
                    this.cachedMarks = null;
                    this.cachedOwner = null;
                    this.mobInsideRestricted = false;
                }
            }

            @Override
            public void done() {
                super.done();
                this.cachedMarks = null;
                this.cachedOwner = null;
                this.mobInsideRestricted = false;
            }

            @Override
            public BlockPathTypes getBlockPathType(BlockGetter blocks, int x, int y, int z) {
                if (this.cachedMarks != null) {
                    mutablePos.set(x, y, z);
                    if (this.cachedMarks.isSeat(mutablePos) || this.cachedMarks.isTable(mutablePos)) {
                        return BlockPathTypes.BLOCKED;
                    }
                    mutablePos.set(x, y - 1, z);
                    if (this.cachedMarks.isSeat(mutablePos) || this.cachedMarks.isTable(mutablePos)) {
                        return BlockPathTypes.BLOCKED;
                    }
                }
                if (this.cachedOwner != null
                        && (this.cachedOwner.isPositionRestricted(x, y, z)
                        || this.cachedOwner.isPositionRestricted(x, y + 1, z))) {
                    return this.mobInsideRestricted
                            ? BlockPathTypes.DANGER_OTHER
                            : BlockPathTypes.BLOCKED;
                }

                BlockPathTypes type = super.getBlockPathType(blocks, x, y, z);
                if (type == BlockPathTypes.WALKABLE) {
                    if (needsFullCollisionCheck(blocks, x, y, z)) {
                        mutablePos.set(x, y, z);
                        double floor = WalkNodeEvaluator.getFloorLevel(blocks, mutablePos);
                        double halfWidth = mob.getBbWidth() / 2.0;
                        AABB bounds = new AABB(x + 0.5 - halfWidth, floor + 0.001,
                                z + 0.5 - halfWidth, x + 0.5 + halfWidth,
                                floor + mob.getBbHeight(), z + 0.5 + halfWidth);
                        if (!mob.level().noCollision(mob, bounds)) {
                            return BlockPathTypes.BLOCKED;
                        }
                    }
                    if (this.cachedOwner != null && !this.mobInsideRestricted
                            && this.cachedOwner.isAdjacentToRestrictedArea(x, y, z)) {
                        return BlockPathTypes.RAIL;
                    }
                }
                return type;
            }

            private boolean needsFullCollisionCheck(BlockGetter blocks, int x, int y, int z) {
                mutablePos.set(x, y, z);
                BlockState feet = blocks.getBlockState(mutablePos);
                if (!feet.isAir() && !feet.getCollisionShape(blocks, mutablePos).isEmpty()) {
                    return true;
                }
                mutablePos.set(x, y + 1, z);
                BlockState head = blocks.getBlockState(mutablePos);
                if (!head.isAir() && !head.getCollisionShape(blocks, mutablePos).isEmpty()) {
                    return true;
                }
                mutablePos.set(x, y - 1, z);
                BlockState floor = blocks.getBlockState(mutablePos);
                return !floor.isCollisionShapeFullBlock(blocks, mutablePos);
            }
        };
        this.nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }
}
