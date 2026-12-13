package com.restaurantmanager.seating;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;
import java.util.UUID;

public class MarkedPoint {
    private final BlockPos pos;
    private final ResourceKey<Level> dimension;
    private final MarkType type;
    private final Vec3 interactionPosition;
    private final UUID restaurantId;

    public MarkedPoint(BlockPos pos, ResourceKey<Level> dimension, MarkType type, Vec3 interactionPosition) {
        this(pos, dimension, type, interactionPosition, null);
    }

    public MarkedPoint(BlockPos pos, ResourceKey<Level> dimension, MarkType type, Vec3 interactionPosition,
                       UUID restaurantId) {
        this.pos = pos.immutable();
        this.dimension = dimension;
        this.type = type;
        this.interactionPosition = interactionPosition;
        this.restaurantId = restaurantId;
    }

    public BlockPos getPos() {
        return pos;
    }

    public ResourceKey<Level> getDimension() {
        return dimension;
    }

    public MarkType getType() {
        return type;
    }

    public Vec3 getInteractionPosition() {
        return interactionPosition;
    }

    public UUID getRestaurantId() {
        return restaurantId;
    }

    public MarkedPoint withRestaurantId(UUID restaurantId) {
        return new MarkedPoint(pos, dimension, type, interactionPosition, restaurantId);
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }
        if (!(object instanceof MarkedPoint other)) {
            return false;
        }
        return pos.equals(other.pos) && dimension.equals(other.dimension) && type == other.type
                && Objects.equals(restaurantId, other.restaurantId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(pos, dimension, type, restaurantId);
    }
}
