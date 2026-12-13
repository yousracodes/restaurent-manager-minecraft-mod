package com.restaurantmanager.network.packet;

import com.restaurantmanager.entity.CustomerLifecycle;
import com.restaurantmanager.network.ModNetwork;
import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantManager;
import com.restaurantmanager.restaurant.RestaurantCapabilities;
import com.restaurantmanager.restaurant.RestaurantCustomerAccess;
import com.restaurantmanager.restaurant.RestaurantSetupStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.Optional;
import java.util.function.Supplier;

public class ToggleRestaurantOpenPacket {
    private final BlockPos signPos;
    private final boolean open;

    public ToggleRestaurantOpenPacket(BlockPos signPos, boolean open) {
        this.signPos = signPos;
        this.open = open;
    }

    public static void encode(ToggleRestaurantOpenPacket packet, FriendlyByteBuf buffer) {
        buffer.writeBlockPos(packet.signPos);
        buffer.writeBoolean(packet.open);
    }

    public static ToggleRestaurantOpenPacket decode(FriendlyByteBuf buffer) {
        return new ToggleRestaurantOpenPacket(buffer.readBlockPos(), buffer.readBoolean());
    }

    public static void handle(ToggleRestaurantOpenPacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null || !(player.level() instanceof ServerLevel level)) {
                return;
            }
            if (player.distanceToSqr(packet.signPos.getX() + 0.5, packet.signPos.getY() + 0.5, packet.signPos.getZ() + 0.5) > 64.0) {
                return;
            }

            RestaurantManager manager = RestaurantManager.get(level);
            Optional<Restaurant> restaurant = manager.findBySignPos(packet.signPos);
            if (restaurant.isEmpty()) {
                player.sendSystemMessage(Component.literal("No registered restaurant found for this sign."));
                return;
            }

            Restaurant value = restaurant.get();
            if (!value.isOwner(player.getUUID())) {
                player.displayClientMessage(Component.literal("Only the restaurant owner can change its setup."), true);
                ModNetwork.CHANNEL.send(
                        PacketDistributor.PLAYER.with(() -> player),
                        new OpenRestaurantManagementPacket(packet.signPos, value, level, player.getUUID(),
                                false, "Only the restaurant owner can change its setup.", false)
                );
                return;
            }
            if (packet.open) {
                RestaurantSetupStatus status = RestaurantSetupStatus.inspect(value, level);
                RestaurantCapabilities capabilities = RestaurantCustomerAccess.inspect(value, level).capabilities();
                if (!capabilities.canOpen()) {
                    String reason = status.readinessSummary();
                    player.displayClientMessage(Component.literal(reason), true);
                    ModNetwork.CHANNEL.send(
                            PacketDistributor.PLAYER.with(() -> player),
                            new OpenRestaurantManagementPacket(packet.signPos, value, level, player.getUUID(),
                                    true, reason, false)
                    );
                    return;
                }
                value.setOpen(true);
                manager.setDirty();
                player.displayClientMessage(Component.literal(status.readinessSummary()), true);
                player.sendSystemMessage(Component.literal("\"" + value.getName() + "\" restaurant is opened."));
                return;
            }
            value.setOpen(false);
            int leavingCustomers = CustomerLifecycle.makeRestaurantCustomersLeave(level, value.getId());
            manager.setDirty();
            player.sendSystemMessage(Component.literal("\"" + value.getName() + "\" restaurant is closed. "
                    + leavingCustomers + " customer(s) leaving."));
        });
        context.setPacketHandled(true);
    }

}
