package com.restaurantmanager.block;

import com.restaurantmanager.restaurant.Restaurant;
import com.restaurantmanager.restaurant.RestaurantManager;
import com.restaurantmanager.setup.ModBlocks;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Prevents other players from breaking explicitly or automatically registered service blocks. */
public class RestaurantServiceProtectionEvents {
    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)
                || !(event.getLevel() instanceof ServerLevel level)
                || (!event.getState().is(ModBlocks.CASH_REGISTER.get())
                && !event.getState().is(ModBlocks.DOOR_BELL.get()))) {
            return;
        }
        Restaurant owner = RestaurantManager.get(level).findServiceBlockOwner(event.getPos()).orElse(null);
        if (owner != null && !owner.isOwner(player.getUUID())) {
            event.setCanceled(true);
            player.sendSystemMessage(Component.literal(
                    "Only the owner of " + owner.getName() + " can remove this registered service block."));
        }
    }
}
