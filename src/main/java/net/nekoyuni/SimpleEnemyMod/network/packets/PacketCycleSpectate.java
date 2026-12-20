package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.match.SearchAndDestroyManager;

import java.util.function.Supplier;

public record PacketCycleSpectate(int direction) {
    public static void encode(PacketCycleSpectate packet, FriendlyByteBuf buffer) {
        buffer.writeByte(packet.direction);
    }

    public static PacketCycleSpectate decode(FriendlyByteBuf buffer) {
        return new PacketCycleSpectate(buffer.readByte());
    }

    public static void handle(PacketCycleSpectate packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            if (context.getSender() != null) SearchAndDestroyManager.cycleSpectator(
                    context.getSender(), packet.direction);
        });
        context.setPacketHandled(true);
    }
}
