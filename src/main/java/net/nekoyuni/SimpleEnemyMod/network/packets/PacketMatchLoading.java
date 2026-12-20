package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.network.ClientPacketHandler;

import java.util.function.Supplier;

public record PacketMatchLoading(long token, byte stage, String dimension,
                                 int chunkX, int chunkZ, int radius) {
    public static final byte PREPARE = 0;
    public static final byte DEPLOYED = 1;
    public static final byte FINISH = 2;

    public static PacketMatchLoading prepare(long token, String dimension, int chunkX, int chunkZ, int radius) {
        return new PacketMatchLoading(token, PREPARE, dimension, chunkX, chunkZ, radius);
    }

    public static PacketMatchLoading finish(long token) {
        return new PacketMatchLoading(token, FINISH, "", 0, 0, 0);
    }

    public static PacketMatchLoading deployed(long token, String dimension,
                                              int chunkX, int chunkZ, int radius) {
        return new PacketMatchLoading(token, DEPLOYED, dimension, chunkX, chunkZ, radius);
    }

    public static void encode(PacketMatchLoading packet, FriendlyByteBuf buffer) {
        buffer.writeLong(packet.token);
        buffer.writeByte(packet.stage);
        if (packet.stage == PREPARE || packet.stage == DEPLOYED) {
            buffer.writeUtf(packet.dimension, 128);
            buffer.writeInt(packet.chunkX);
            buffer.writeInt(packet.chunkZ);
            buffer.writeByte(packet.radius);
        }
    }

    public static PacketMatchLoading decode(FriendlyByteBuf buffer) {
        long token = buffer.readLong();
        byte stage = buffer.readByte();
        if (stage == FINISH) return finish(token);
        if (stage != PREPARE && stage != DEPLOYED) {
            throw new IllegalArgumentException("Invalid match loading stage.");
        }
        String dimension = buffer.readUtf(128);
        int chunkX = buffer.readInt();
        int chunkZ = buffer.readInt();
        int radius = buffer.readUnsignedByte();
        if (radius > 8) throw new IllegalArgumentException("Invalid match loading radius.");
        return stage == PREPARE
                ? prepare(token, dimension, chunkX, chunkZ, radius)
                : deployed(token, dimension, chunkX, chunkZ, radius);
    }

    public static void handle(PacketMatchLoading packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandler.handleMatchLoading(packet)));
        context.setPacketHandled(true);
    }
}
