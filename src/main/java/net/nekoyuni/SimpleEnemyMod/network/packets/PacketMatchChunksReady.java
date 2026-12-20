package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;

import java.util.function.Supplier;

public record PacketMatchChunksReady(long token) {
    public static void encode(PacketMatchChunksReady packet, FriendlyByteBuf buffer) {
        buffer.writeLong(packet.token);
    }

    public static PacketMatchChunksReady decode(FriendlyByteBuf buffer) {
        return new PacketMatchChunksReady(buffer.readLong());
    }

    public static void handle(PacketMatchChunksReady packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        context.enqueueWork(() -> MatchManager.clientChunksReady(player, packet.token));
        context.setPacketHandled(true);
    }
}
