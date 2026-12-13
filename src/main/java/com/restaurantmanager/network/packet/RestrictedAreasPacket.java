package com.restaurantmanager.network.packet;

import com.restaurantmanager.client.SeatingOutlines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** Dimension-specific snapshot of nearby restricted areas sent to players holding the Area Tool. */
public record RestrictedAreasPacket(ResourceLocation dimension, List<AreaEntry> areas) {
    public static final int MAX_AREAS = 512;

    public RestrictedAreasPacket {
        areas = List.copyOf(areas);
    }

    public record AreaEntry(UUID areaId, BlockPos minCorner, BlockPos maxCorner) {
        public AreaEntry {
            minCorner = minCorner.immutable();
            maxCorner = maxCorner.immutable();
        }
    }

    public static void encode(RestrictedAreasPacket packet, FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(packet.dimension);
        int count = Math.min(packet.areas.size(), MAX_AREAS);
        buffer.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            AreaEntry entry = packet.areas.get(i);
            buffer.writeUUID(entry.areaId());
            buffer.writeBlockPos(entry.minCorner());
            buffer.writeBlockPos(entry.maxCorner());
        }
    }

    public static RestrictedAreasPacket decode(FriendlyByteBuf buffer) {
        ResourceLocation dimension = buffer.readResourceLocation();
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_AREAS) {
            throw new IllegalArgumentException("Invalid restricted area count: " + count);
        }
        List<AreaEntry> areas = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            areas.add(new AreaEntry(buffer.readUUID(), buffer.readBlockPos(), buffer.readBlockPos()));
        }
        return new RestrictedAreasPacket(dimension, areas);
    }

    public static void handle(RestrictedAreasPacket packet, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> SeatingOutlines.acceptRestrictedAreas(packet)));
        context.setPacketHandled(true);
    }
}
