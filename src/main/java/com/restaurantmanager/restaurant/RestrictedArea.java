package com.restaurantmanager.restaurant;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.util.Objects;
import java.util.UUID;

/** Bounded cuboid region that customers of the owning restaurant avoid. */
public record RestrictedArea(UUID areaId, BlockPos minCorner, BlockPos maxCorner) {
    public RestrictedArea {
        areaId = areaId == null ? UUID.randomUUID() : areaId;
        Objects.requireNonNull(minCorner, "minCorner");
        Objects.requireNonNull(maxCorner, "maxCorner");
        BlockPos normalizedMin = new BlockPos(
                Math.min(minCorner.getX(), maxCorner.getX()),
                Math.min(minCorner.getY(), maxCorner.getY()),
                Math.min(minCorner.getZ(), maxCorner.getZ())
        );
        BlockPos normalizedMax = new BlockPos(
                Math.max(minCorner.getX(), maxCorner.getX()),
                Math.max(minCorner.getY(), maxCorner.getY()),
                Math.max(minCorner.getZ(), maxCorner.getZ())
        );
        minCorner = normalizedMin;
        maxCorner = normalizedMax;
    }

    public boolean contains(BlockPos pos) {
        if (pos == null) {
            return false;
        }
        return contains(pos.getX(), pos.getY(), pos.getZ());
    }

    public boolean contains(int x, int y, int z) {
        return x >= minCorner.getX() && x <= maxCorner.getX()
                && y >= minCorner.getY() && y <= maxCorner.getY()
                && z >= minCorner.getZ() && z <= maxCorner.getZ();
    }

    /** True if the block is horizontally within 1 block of this cuboid at the same height range. */
    public boolean isHorizontallyAdjacent(int x, int y, int z) {
        return y >= minCorner.getY() && y <= maxCorner.getY()
                && x >= minCorner.getX() - 1 && x <= maxCorner.getX() + 1
                && z >= minCorner.getZ() - 1 && z <= maxCorner.getZ() + 1
                && !contains(x, y, z);
    }

    public boolean contains(double x, double y, double z) {
        return x >= minCorner.getX() && x < maxCorner.getX() + 1.0
                && y >= minCorner.getY() && y < maxCorner.getY() + 1.0
                && z >= minCorner.getZ() && z < maxCorner.getZ() + 1.0;
    }

    public AABB toAabb() {
        return new AABB(
                minCorner.getX(), minCorner.getY(), minCorner.getZ(),
                maxCorner.getX() + 1.0, maxCorner.getY() + 1.0, maxCorner.getZ() + 1.0
        );
    }

    public boolean intersects(AABB bounds) {
        return bounds != null && toAabb().intersects(bounds);
    }

    public long volume() {
        long dx = (long) maxCorner.getX() - minCorner.getX() + 1L;
        long dy = (long) maxCorner.getY() - minCorner.getY() + 1L;
        long dz = (long) maxCorner.getZ() - minCorner.getZ() + 1L;
        return dx * dy * dz;
    }

    public boolean allCornersWithinRange(BlockPos signPos, double maxDistanceSqr) {
        if (signPos == null) {
            return false;
        }
        int[] xs = {minCorner.getX(), maxCorner.getX()};
        int[] ys = {minCorner.getY(), maxCorner.getY()};
        int[] zs = {minCorner.getZ(), maxCorner.getZ()};
        for (int x : xs) {
            for (int y : ys) {
                for (int z : zs) {
                    if (signPos.distSqr(new BlockPos(x, y, z)) > maxDistanceSqr) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
