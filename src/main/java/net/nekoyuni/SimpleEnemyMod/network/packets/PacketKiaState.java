package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.network.ClientPacketHandler;

import java.util.function.Supplier;

public record PacketKiaState(boolean active, int secondsRemaining, int targetEntityId, boolean spectating) {
    public static void encode(PacketKiaState packet, FriendlyByteBuf buffer) {
        buffer.writeBoolean(packet.active);
        buffer.writeVarInt(packet.secondsRemaining);
        buffer.writeVarInt(packet.targetEntityId);
        buffer.writeBoolean(packet.spectating);
    }

    public static PacketKiaState decode(FriendlyByteBuf buffer) {
        return new PacketKiaState(buffer.readBoolean(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readBoolean());
    }

    public static void handle(PacketKiaState packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandler.handleKiaState(packet)));
        context.setPacketHandled(true);
    }
}
