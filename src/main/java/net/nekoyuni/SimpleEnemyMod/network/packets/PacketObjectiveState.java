package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.network.ClientPacketHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public record PacketObjectiveState(List<Zone> zones, List<Site> sites, Pending pos1, Pending pos2,
                                   List<SetupMarker> setupMarkers, int activeIndex) {
    public PacketObjectiveState {
        zones = List.copyOf(zones);
        sites = List.copyOf(sites);
        setupMarkers = List.copyOf(setupMarkers);
    }

    public static void encode(PacketObjectiveState packet, FriendlyByteBuf buffer) {
        buffer.writeVarInt(packet.activeIndex);
        buffer.writeVarInt(packet.zones.size());
        for (Zone zone : packet.zones) {
            buffer.writeUtf(zone.label, 32);
            buffer.writeUtf(zone.dimension, 128);
            buffer.writeDouble(zone.minX);
            buffer.writeDouble(zone.maxX);
            buffer.writeDouble(zone.minZ);
            buffer.writeDouble(zone.maxZ);
            buffer.writeDouble(zone.y);
            buffer.writeByte(zone.progress);
            buffer.writeBoolean(zone.vital);
            buffer.writeByte(zone.priority);
            buffer.writeVarInt(zone.sectorPaths.size());
            for (BlockPos pos : zone.sectorPaths) {
                buffer.writeBlockPos(pos);
            }
        }
        buffer.writeVarInt(packet.sites.size());
        for (Site site : packet.sites) {
            buffer.writeUtf(site.label, 1);
            buffer.writeUtf(site.dimension, 128);
            buffer.writeInt(site.centerX);
            buffer.writeInt(site.centerY);
            buffer.writeInt(site.centerZ);
        }
        buffer.writeVarInt(packet.setupMarkers.size());
        for (SetupMarker marker : packet.setupMarkers) {
            buffer.writeUtf(marker.label, 32);
            buffer.writeUtf(marker.dimension, 128);
            buffer.writeDouble(marker.x);
            buffer.writeDouble(marker.y);
            buffer.writeDouble(marker.z);
            buffer.writeDouble(marker.radius);
        }
        writePending(buffer, packet.pos1);
        writePending(buffer, packet.pos2);
    }

    public static PacketObjectiveState decode(FriendlyByteBuf buffer) {
        int activeIndex = buffer.readVarInt();
        if (activeIndex < -1 || activeIndex > 128) throw new IllegalArgumentException("Invalid active sector index.");
        int zoneCount = buffer.readVarInt();
        if (zoneCount < 0 || zoneCount > 128) throw new IllegalArgumentException("Invalid objective zone count.");
        List<Zone> zones = new ArrayList<>(zoneCount);
        for (int i = 0; i < zoneCount; i++) {
            String label = buffer.readUtf(32);
            String dimension = buffer.readUtf(128);
            double minX = buffer.readDouble();
            double maxX = buffer.readDouble();
            double minZ = buffer.readDouble();
            double maxZ = buffer.readDouble();
            double y = buffer.readDouble();
            int progress = buffer.readByte();
            boolean vital = buffer.readBoolean();
            int priority = buffer.readByte();
            int pathCount = buffer.readVarInt();
            List<BlockPos> sectorPaths = new ArrayList<>(pathCount);
            for (int j = 0; j < pathCount; j++) {
                sectorPaths.add(buffer.readBlockPos());
            }
            zones.add(new Zone(label, dimension, minX, maxX, minZ, maxZ, y, progress, vital, priority, sectorPaths));
        }
        int siteCount = buffer.readVarInt();
        if (siteCount < 0 || siteCount > 2) throw new IllegalArgumentException("Invalid bomb site count.");
        List<Site> sites = new ArrayList<>(siteCount);
        for (int i = 0; i < siteCount; i++) {
            sites.add(new Site(buffer.readUtf(1), buffer.readUtf(128), buffer.readInt(), buffer.readInt(), buffer.readInt()));
        }
        int markerCount = buffer.readVarInt();
        if (markerCount < 0 || markerCount > 8) throw new IllegalArgumentException("Invalid setup marker count.");
        List<SetupMarker> setupMarkers = new ArrayList<>(markerCount);
        for (int i = 0; i < markerCount; i++) {
            setupMarkers.add(new SetupMarker(buffer.readUtf(32), buffer.readUtf(128),
                    buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));
        }
        return new PacketObjectiveState(zones, sites, readPending(buffer), readPending(buffer),
                setupMarkers, activeIndex);
    }

    public static void handle(PacketObjectiveState packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandler.handleObjectiveState(packet)));
        context.setPacketHandled(true);
    }

    private static void writePending(FriendlyByteBuf buffer, Pending pending) {
        buffer.writeBoolean(pending != null);
        if (pending == null) return;
        buffer.writeUtf(pending.dimension, 128);
        buffer.writeDouble(pending.x);
        buffer.writeDouble(pending.z);
    }

    private static Pending readPending(FriendlyByteBuf buffer) {
        return buffer.readBoolean()
                ? new Pending(buffer.readUtf(128), buffer.readDouble(), buffer.readDouble()) : null;
    }

    public record Zone(String label, String dimension, double minX, double maxX,
                       double minZ, double maxZ, double y, int progress, boolean vital, int priority,
                       List<BlockPos> sectorPaths) {
        public Zone(String label, String dimension, double minX, double maxX,
                    double minZ, double maxZ, int progress) {
            this(label, dimension, minX, maxX, minZ, maxZ, 0.0D, progress, false, 0, List.of());
        }
    }
    public record Site(String label, String dimension, int centerX, int centerY, int centerZ) { }
    public record SetupMarker(String label, String dimension, double x, double y, double z, double radius) { }
    public record Pending(String dimension, double x, double z) { }
}
