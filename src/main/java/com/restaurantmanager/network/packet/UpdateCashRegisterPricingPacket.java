package com.restaurantmanager.network.packet;

import com.restaurantmanager.entity.CustomerEntity;
import com.restaurantmanager.network.ModNetwork;
import com.restaurantmanager.restaurant.CashRegisterData;
import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantManager;
import com.restaurantmanager.restaurant.RestaurantPricing;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.function.Supplier;

public class UpdateCashRegisterPricingPacket {
    public enum Action {
        SET_ITEM_PRICE,
        RESET_ITEM_PRICE,
        SET_DISCOUNT,
        RESET_ALL_PRICES
    }

    private final BlockPos registerPos;
    private final BlockPos signPos;
    private final Action action;
    @Nullable
    private final ResourceLocation itemId;
    private final int value;

    public UpdateCashRegisterPricingPacket(BlockPos registerPos,
                                           BlockPos signPos,
                                           Action action,
                                           @Nullable ResourceLocation itemId,
                                           int value) {
        this.registerPos = registerPos;
        this.signPos = signPos;
        this.action = action == null ? Action.SET_DISCOUNT : action;
        this.itemId = itemId;
        this.value = value;
    }

    public static void encode(UpdateCashRegisterPricingPacket packet, FriendlyByteBuf buf) {
        buf.writeBlockPos(packet.registerPos);
        buf.writeBlockPos(packet.signPos);
        buf.writeEnum(packet.action);
        buf.writeBoolean(packet.itemId != null);
        if (packet.itemId != null) {
            buf.writeResourceLocation(packet.itemId);
        }
        buf.writeVarInt(packet.value);
    }

    public static UpdateCashRegisterPricingPacket decode(FriendlyByteBuf buf) {
        BlockPos registerPos = buf.readBlockPos();
        BlockPos signPos = buf.readBlockPos();
        Action action = buf.readEnum(Action.class);
        ResourceLocation itemId = buf.readBoolean() ? buf.readResourceLocation() : null;
        int value = buf.readVarInt();
        return new UpdateCashRegisterPricingPacket(registerPos, signPos, action, itemId, value);
    }

    public static void handle(UpdateCashRegisterPricingPacket packet, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel serverLevel)) {
                return;
            }
            if (player.distanceToSqr(packet.registerPos.getX() + 0.5,
                    packet.registerPos.getY() + 0.5,
                    packet.registerPos.getZ() + 0.5) > 64.0) {
                return;
            }

            RestaurantManager manager = RestaurantManager.get(serverLevel);
            Restaurant restaurant = manager.findServiceBlockOwner(packet.registerPos)
                    .or(() -> manager.findBySignPos(packet.signPos))
                    .orElse(null);
            if (restaurant == null || !restaurant.isActive()) {
                return;
            }
            if (!restaurant.isOwner(player.getUUID())) {
                player.displayClientMessage(Component.literal("Only the restaurant owner can edit prices."), true);
                return;
            }

            boolean changed = false;
            switch (packet.action) {
                case SET_ITEM_PRICE -> {
                    if (packet.itemId != null) {
                        int fair = RestaurantPricing.getFairBasePrice(packet.itemId);
                        int clamped = RestaurantPricing.clampCustomPrice(packet.value);
                        if (clamped == fair) {
                            changed = restaurant.clearCustomPrice(packet.itemId);
                        } else {
                            restaurant.setCustomPrice(packet.itemId, clamped);
                            changed = true;
                        }
                    }
                }
                case RESET_ITEM_PRICE -> {
                    if (packet.itemId != null) {
                        changed = restaurant.clearCustomPrice(packet.itemId);
                    }
                }
                case SET_DISCOUNT -> {
                    int clamped = RestaurantPricing.clampDiscountPercent(packet.value);
                    if (clamped != restaurant.getDiscountPercent()) {
                        restaurant.setDiscountPercent(clamped);
                        changed = true;
                    }
                }
                case RESET_ALL_PRICES -> {
                    if (!restaurant.getCustomPrices().isEmpty() || restaurant.getDiscountPercent() != 0) {
                        restaurant.clearAllCustomPrices();
                        restaurant.setDiscountPercent(0);
                        changed = true;
                    }
                }
            }

            if (changed) {
                manager.setDirty();
                refreshRestaurantCustomers(serverLevel, restaurant);
            }

            CashRegisterData updated = CashRegisterData.capture(
                    packet.registerPos, restaurant, serverLevel, player.getUUID());
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new OpenCashRegisterPacket(updated));
        });
        ctx.get().setPacketHandled(true);
    }

    private static void refreshRestaurantCustomers(ServerLevel level, Restaurant restaurant) {
        for (Entity entity : level.getEntities().getAll()) {
            if (entity instanceof CustomerEntity customer
                    && restaurant.getId().equals(customer.getRestaurantId())) {
                customer.refreshOrderDisplay();
            }
        }
    }
}
