package net.nekoyuni.SimpleEnemyMod.compat.tacmap;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public record PacketFriendlyUnits(boolean matchActive, int teamId, List<Entry> entries) {
    private static final int MAX_ENTRIES = 2048;

    public PacketFriendlyUnits {
        if (entries.size() > MAX_ENTRIES) {
            throw new IllegalArgumentException("Too many friendly unit entries.");
        }
        entries = List.copyOf(entries);
    }

    public static void encode(PacketFriendlyUnits packet, FriendlyByteBuf buffer) {
        buffer.writeBoolean(packet.matchActive);
        buffer.writeByte(packet.teamId);
        buffer.writeVarInt(packet.entries.size());
        for (Entry entry : packet.entries) {
            buffer.writeVarInt(entry.id);
            buffer.writeUtf(entry.kind, 16);
            buffer.writeInt(entry.x);
            buffer.writeInt(entry.z);
            buffer.writeFloat(entry.yaw);
            buffer.writeUtf(entry.dimension, 128);
            buffer.writeByte(entry.healthPercent);
        }
    }

    public static PacketFriendlyUnits decode(FriendlyByteBuf buffer) {
        boolean active = buffer.readBoolean();
        int teamId = buffer.readByte();
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IllegalArgumentException("Invalid friendly unit count.");
        }
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(new Entry(buffer.readVarInt(), buffer.readUtf(16), buffer.readInt(),
                    buffer.readInt(), buffer.readFloat(), buffer.readUtf(128), buffer.readUnsignedByte()));
        }
        return new PacketFriendlyUnits(active, teamId, entries);
    }

    public static void handle(PacketFriendlyUnits packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> TacMapClientState.update(packet)));
        context.setPacketHandled(true);
    }

    public record Entry(int id, String kind, int x, int z, float yaw, String dimension, int healthPercent) {
        public Entry {
            if (kind.length() > 16 || dimension.length() > 128
                    || healthPercent < 0 || healthPercent > 100) {
                throw new IllegalArgumentException("Invalid friendly unit entry.");
            }
        }
    }
}
