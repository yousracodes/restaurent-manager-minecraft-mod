package com.restaurantmanager.network;

import com.restaurantmanager.network.packet.OpenCashRegisterPacket;
import com.restaurantmanager.network.packet.OpenRestaurantManagementPacket;
import com.restaurantmanager.network.packet.OpenRestaurantMenuEditorPacket;
import com.restaurantmanager.network.packet.OpenRestaurantMenuPacket;
import com.restaurantmanager.network.packet.OpenCustomerSuggestionPacket;
import com.restaurantmanager.network.packet.OpenTakeoutNegotiationPacket;
import com.restaurantmanager.network.packet.ApplyRestaurantMenuItemPacket;
import com.restaurantmanager.network.packet.RenameRestaurantPacket;
import com.restaurantmanager.network.packet.RemoveRestaurantMenuPacket;
import com.restaurantmanager.network.packet.RequestRestaurantMenuPacket;
import com.restaurantmanager.network.packet.RestaurantSetupActionPacket;
import com.restaurantmanager.network.packet.RestrictedAreasPacket;
import com.restaurantmanager.network.packet.SaveMenuItemPacket;
import com.restaurantmanager.network.packet.SaveRestaurantMenuPacket;
import com.restaurantmanager.network.packet.ServeCustomerPacket;
import com.restaurantmanager.network.packet.ToggleRestaurantOpenPacket;
import com.restaurantmanager.network.packet.UpdateCashRegisterPricingPacket;
import com.restaurantmanager.network.packet.UpdateRestaurantMenuPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.NetworkDirection;
import com.restaurantmanager.network.packet.SeatingOutlinesPacket;
import java.util.Optional;
import net.minecraftforge.network.simple.SimpleChannel;
import com.restaurantmanager.RestaurantManagerMod;

public class ModNetwork {
    private static final String PROTOCOL_VERSION = "4";
    public static SimpleChannel CHANNEL;
    private static int packetId = 0;

    private static int nextId() {
        return packetId++;
    }

    public static void setup() {
        CHANNEL = NetworkRegistry.newSimpleChannel(
                new ResourceLocation(RestaurantManagerMod.MODID, "main"),
                () -> PROTOCOL_VERSION,
                PROTOCOL_VERSION::equals,
                PROTOCOL_VERSION::equals
        );

        CHANNEL.registerMessage(
                nextId(),
                ServeCustomerPacket.class,
                ServeCustomerPacket::encode,
                ServeCustomerPacket::decode,
                ServeCustomerPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                ToggleRestaurantOpenPacket.class,
                ToggleRestaurantOpenPacket::encode,
                ToggleRestaurantOpenPacket::decode,
                ToggleRestaurantOpenPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                OpenRestaurantManagementPacket.class,
                OpenRestaurantManagementPacket::encode,
                OpenRestaurantManagementPacket::decode,
                OpenRestaurantManagementPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                OpenCustomerSuggestionPacket.class,
                OpenCustomerSuggestionPacket::encode,
                OpenCustomerSuggestionPacket::decode,
                OpenCustomerSuggestionPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                OpenTakeoutNegotiationPacket.class,
                OpenTakeoutNegotiationPacket::encode,
                OpenTakeoutNegotiationPacket::decode,
                OpenTakeoutNegotiationPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                RequestRestaurantMenuPacket.class,
                RequestRestaurantMenuPacket::encode,
                RequestRestaurantMenuPacket::decode,
                RequestRestaurantMenuPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                OpenRestaurantMenuPacket.class,
                OpenRestaurantMenuPacket::encode,
                OpenRestaurantMenuPacket::decode,
                OpenRestaurantMenuPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                OpenRestaurantMenuEditorPacket.class,
                OpenRestaurantMenuEditorPacket::encode,
                OpenRestaurantMenuEditorPacket::decode,
                OpenRestaurantMenuEditorPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                UpdateRestaurantMenuPacket.class,
                UpdateRestaurantMenuPacket::encode,
                UpdateRestaurantMenuPacket::decode,
                UpdateRestaurantMenuPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                SaveMenuItemPacket.class,
                SaveMenuItemPacket::encode,
                SaveMenuItemPacket::decode,
                SaveMenuItemPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                SaveRestaurantMenuPacket.class,
                SaveRestaurantMenuPacket::encode,
                SaveRestaurantMenuPacket::decode,
                SaveRestaurantMenuPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                RenameRestaurantPacket.class,
                RenameRestaurantPacket::encode,
                RenameRestaurantPacket::decode,
                RenameRestaurantPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                ApplyRestaurantMenuItemPacket.class,
                ApplyRestaurantMenuItemPacket::encode,
                ApplyRestaurantMenuItemPacket::decode,
                ApplyRestaurantMenuItemPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                RemoveRestaurantMenuPacket.class,
                RemoveRestaurantMenuPacket::encode,
                RemoveRestaurantMenuPacket::decode,
                RemoveRestaurantMenuPacket::handle
        );
        CHANNEL.registerMessage(
                nextId(),
                SeatingOutlinesPacket.class,
                SeatingOutlinesPacket::encode,
                SeatingOutlinesPacket::decode,
                SeatingOutlinesPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );
        CHANNEL.registerMessage(
                nextId(),
                RestaurantSetupActionPacket.class,
                RestaurantSetupActionPacket::encode,
                RestaurantSetupActionPacket::decode,
                RestaurantSetupActionPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );
        CHANNEL.registerMessage(
                nextId(),
                RestrictedAreasPacket.class,
                RestrictedAreasPacket::encode,
                RestrictedAreasPacket::decode,
                RestrictedAreasPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );
        CHANNEL.registerMessage(
                nextId(),
                OpenCashRegisterPacket.class,
                OpenCashRegisterPacket::encode,
                OpenCashRegisterPacket::decode,
                OpenCashRegisterPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );
        CHANNEL.registerMessage(
                nextId(),
                UpdateCashRegisterPricingPacket.class,
                UpdateCashRegisterPricingPacket::encode,
                UpdateCashRegisterPricingPacket::decode,
                UpdateCashRegisterPricingPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );
    }
}
