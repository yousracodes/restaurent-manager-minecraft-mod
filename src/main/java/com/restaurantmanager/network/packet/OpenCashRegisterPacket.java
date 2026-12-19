package com.restaurantmanager.network.packet;

import com.restaurantmanager.client.ClientRestaurantScreens;
import com.restaurantmanager.currency.CurrencyService;
import com.restaurantmanager.restaurant.CashRegisterData;
import com.restaurantmanager.restaurant.MenuCategory;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class OpenCashRegisterPacket {
    private static final int MAX_DENOMINATIONS = 64;
    private static final int MAX_MENUS = 16;
    private static final int MAX_ITEMS_PER_MENU = 256;

    private final CashRegisterData data;

    public OpenCashRegisterPacket(CashRegisterData data) {
        this.data = data;
    }

    public CashRegisterData getData() {
        return data;
    }

    public static void encode(OpenCashRegisterPacket packet, FriendlyByteBuf buf) {
        CashRegisterData d = packet.data;
        buf.writeBlockPos(d.registerPos());
        buf.writeBlockPos(d.signPos());
        buf.writeUtf(d.restaurantName(), 64);
        buf.writeVarInt(d.starRating());
        buf.writeVarInt(d.moneyEarned());
        buf.writeBoolean(d.canEdit());
        buf.writeVarInt(d.discountPercent());
        buf.writeVarInt(d.tipBonusPercent());
        buf.writeUtf(d.conditionsLabel(), 64);
        buf.writeDouble(d.averageMarkupRatio());
        buf.writeFloat(d.spawnMultiplier());

        CashRegisterData.CurrencySnapshot currency = d.currency();
        buf.writeBoolean(currency.customEnabled());
        buf.writeUtf(currency.currencyName(), 64);
        buf.writeDouble(currency.unitsPerEmerald());
        List<CurrencyService.Denomination> denoms = currency.denominations();
        int denomCount = Math.min(denoms.size(), MAX_DENOMINATIONS);
        buf.writeVarInt(denomCount);
        for (int i = 0; i < denomCount; i++) {
            CurrencyService.Denomination denom = denoms.get(i);
            buf.writeUtf(denom.itemId(), 128);
            buf.writeVarInt(denom.value());
        }

        List<CashRegisterData.MenuSection> menus = d.menus();
        int menuCount = Math.min(menus.size(), MAX_MENUS);
        buf.writeVarInt(menuCount);
        for (int i = 0; i < menuCount; i++) {
            CashRegisterData.MenuSection section = menus.get(i);
            buf.writeUtf(section.category().name(), 32);
            buf.writeUtf(section.title(), 64);
            List<CashRegisterData.DishPriceEntry> items = section.items();
            int itemCount = Math.min(items.size(), MAX_ITEMS_PER_MENU);
            buf.writeVarInt(itemCount);
            for (int j = 0; j < itemCount; j++) {
                CashRegisterData.DishPriceEntry entry = items.get(j);
                buf.writeResourceLocation(entry.itemId());
                buf.writeVarInt(entry.fairBasePrice());
                buf.writeVarInt(entry.customBasePrice());
            }
        }
    }

    public static OpenCashRegisterPacket decode(FriendlyByteBuf buf) {
        BlockPos registerPos = buf.readBlockPos();
        BlockPos signPos = buf.readBlockPos();
        String restaurantName = buf.readUtf(64);
        int starRating = buf.readVarInt();
        int moneyEarned = buf.readVarInt();
        boolean canEdit = buf.readBoolean();
        int discountPercent = buf.readVarInt();
        int tipBonusPercent = buf.readVarInt();
        String conditionsLabel = buf.readUtf(64);
        double averageMarkupRatio = buf.readDouble();
        float spawnMultiplier = buf.readFloat();

        boolean customEnabled = buf.readBoolean();
        String currencyName = buf.readUtf(64);
        double unitsPerEmerald = buf.readDouble();
        int denomCount = Math.max(0, Math.min(buf.readVarInt(), MAX_DENOMINATIONS));
        List<CurrencyService.Denomination> denoms = new ArrayList<>(denomCount);
        for (int i = 0; i < denomCount; i++) {
            String itemId = buf.readUtf(128);
            int value = buf.readVarInt();
            if (value > 0) {
                denoms.add(new CurrencyService.Denomination(itemId, value));
            }
        }
        CashRegisterData.CurrencySnapshot currency = new CashRegisterData.CurrencySnapshot(
                customEnabled, currencyName, unitsPerEmerald, List.copyOf(denoms));

        int menuCount = Math.max(0, Math.min(buf.readVarInt(), MAX_MENUS));
        List<CashRegisterData.MenuSection> menus = new ArrayList<>(menuCount);
        for (int i = 0; i < menuCount; i++) {
            MenuCategory category = MenuCategory.byName(buf.readUtf(32));
            String title = buf.readUtf(64);
            int itemCount = Math.max(0, Math.min(buf.readVarInt(), MAX_ITEMS_PER_MENU));
            List<CashRegisterData.DishPriceEntry> items = new ArrayList<>(itemCount);
            for (int j = 0; j < itemCount; j++) {
                ResourceLocation itemId = buf.readResourceLocation();
                int fairBasePrice = buf.readVarInt();
                int customBasePrice = buf.readVarInt();
                items.add(new CashRegisterData.DishPriceEntry(itemId, fairBasePrice, customBasePrice));
            }
            menus.add(new CashRegisterData.MenuSection(category, title, List.copyOf(items)));
        }

        return new OpenCashRegisterPacket(new CashRegisterData(
                registerPos,
                signPos,
                restaurantName,
                starRating,
                moneyEarned,
                canEdit,
                discountPercent,
                tipBonusPercent,
                conditionsLabel,
                averageMarkupRatio,
                spawnMultiplier,
                currency,
                List.copyOf(menus)
        ));
    }

    public static void handle(OpenCashRegisterPacket packet, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        ClientRestaurantScreens.openCashRegister(packet.data)));
        ctx.get().setPacketHandled(true);
    }
}
