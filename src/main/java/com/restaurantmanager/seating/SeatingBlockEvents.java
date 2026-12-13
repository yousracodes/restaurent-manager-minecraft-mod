package com.restaurantmanager.seating;

import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Protects restaurant-owned seating from non-owners and keeps persisted seating data in sync. */
public class SeatingBlockEvents {
    @SubscribeEvent
    public void onProtectSeatingBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled()
                || !(event.getPlayer() instanceof ServerPlayer player)
                || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = event.getPos();
        SeatingMarkSavedData data = SeatingMarkSavedData.get(level);
        if (!data.isSeat(pos) && !data.isTable(pos)) {
            return;
        }
        RestaurantManager manager = RestaurantManager.get(level);
        Restaurant owner = data.getRestaurantId(pos).flatMap(manager::findById)
                .or(() -> manager.findSeatTableOwner(pos))
                .orElse(null);
        if (owner != null && !owner.isOwner(player.getUUID())) {
            event.setCanceled(true);
            player.sendSystemMessage(Component.literal(
                    "Only the owner of " + owner.getName() + " can remove this registered seating block."));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level) {
            RestaurantSeatingApi.clearSeatTableGroupAt(event.getPos(), level);
        }
    }
}
