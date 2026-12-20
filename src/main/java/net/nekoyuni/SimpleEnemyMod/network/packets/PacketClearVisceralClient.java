package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.compat.visceral.VisceralCompat;

import java.util.function.Supplier;

public record PacketClearVisceralClient() {
    public static void encode(PacketClearVisceralClient packet, FriendlyByteBuf buffer) {
    }

    public static PacketClearVisceralClient decode(FriendlyByteBuf buffer) {
        return new PacketClearVisceralClient();
    }

    public static void handle(PacketClearVisceralClient packet,
                              Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(VisceralCompat::clearGoreClient);
        context.setPacketHandled(true);
    }
}
