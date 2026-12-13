package com.restaurantmanager.network.packet;

import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantSetupActions;
import com.restaurantmanager.restaurant.RestaurantSetupStatus;
import com.restaurantmanager.restaurant.RestaurantServiceRole;
import com.restaurantmanager.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/** Client-to-server request to change a restaurant's layout mode, primary doorbell, or bindings. */
public record RestaurantSetupActionPacket(
        BlockPos signPos,
        RestaurantSetupActions.SetupAction action,
        @Nullable RestaurantServiceRole role,
        BlockPos targetPos
) {
    public RestaurantSetupActionPacket(BlockPos signPos, RestaurantSetupActions.SetupAction action) {
        this(signPos, action, null, BlockPos.ZERO);
    }

    public static void encode(RestaurantSetupActionPacket packet, FriendlyByteBuf buffer) {
        buffer.writeBlockPos(packet.signPos);
        buffer.writeUtf(packet.action.name(), 48);
        buffer.writeBoolean(packet.role != null);
        if (packet.role != null) {
            buffer.writeUtf(packet.role.name(), 32);
        }
        buffer.writeBlockPos(packet.targetPos == null ? BlockPos.ZERO : packet.targetPos);
    }

    public static RestaurantSetupActionPacket decode(FriendlyByteBuf buffer) {
        BlockPos signPos = buffer.readBlockPos();
        RestaurantSetupActions.SetupAction action =
                RestaurantSetupActions.SetupAction.byName(buffer.readUtf(48));
        RestaurantServiceRole role = buffer.readBoolean()
                ? RestaurantServiceRole.byName(buffer.readUtf(32))
                : null;
        BlockPos targetPos = buffer.readBlockPos();
        return new RestaurantSetupActionPacket(signPos, action, role, targetPos);
    }

    public static void handle(RestaurantSetupActionPacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null || !(player.level() instanceof ServerLevel level)) {
                return;
            }
            RestaurantSetupActions.ActionResult result = RestaurantSetupActions.execute(
                    level, player, packet.signPos, packet.action, packet.role, packet.targetPos);
            player.displayClientMessage(Component.literal(result.message()), true);
            if (result.restaurant() != null) {
                ModNetwork.CHANNEL.send(
                        PacketDistributor.PLAYER.with(() -> player),
                        new OpenRestaurantManagementPacket(
                                packet.signPos,
                                result.restaurant(),
                                level,
                                player.getUUID(),
                                true,
                                result.message(),
                                result.success()
                        )
                );
            }
        });
        context.setPacketHandled(true);
    }
}
