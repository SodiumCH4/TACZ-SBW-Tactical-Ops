package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientVehiclePaths;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchSetupData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

public class PacketVehiclePaths {
    private final Map<String, VehiclePathData> paths;

    public PacketVehiclePaths(Map<String, VehiclePathData> paths) {
        this.paths = Map.copyOf(paths);
    }

    public static void encode(PacketVehiclePaths packet, FriendlyByteBuf buffer) {
        buffer.writeVarInt(packet.paths.size());
        for (var entry : packet.paths.entrySet()) {
            buffer.writeUtf(entry.getKey());
            buffer.writeEnum(entry.getValue().team());
            buffer.writeResourceKey(entry.getValue().dimension());
            buffer.writeVarInt(entry.getValue().points().size());
            for (BlockPos pos : entry.getValue().points()) {
                buffer.writeBlockPos(pos);
            }
        }
    }

    public static PacketVehiclePaths decode(FriendlyByteBuf buffer) {
        int size = buffer.readVarInt();
        Map<String, VehiclePathData> paths = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            String name = buffer.readUtf();
            MatchManager.Team team = buffer.readEnum(MatchManager.Team.class);
            ResourceKey<Level> dimension = buffer.readResourceKey(net.minecraft.core.registries.Registries.DIMENSION);
            int pointCount = buffer.readVarInt();
            var points = new java.util.ArrayList<BlockPos>(pointCount);
            for (int j = 0; j < pointCount; j++) {
                points.add(buffer.readBlockPos());
            }
            paths.put(name, new VehiclePathData(team, dimension, points));
        }
        return new PacketVehiclePaths(paths);
    }

    public static void handle(PacketVehiclePaths packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientVehiclePaths.update(packet)));
        context.setPacketHandled(true);
    }

    public Map<String, VehiclePathData> paths() {
        return paths;
    }

    public record VehiclePathData(MatchManager.Team team, ResourceKey<Level> dimension, java.util.List<BlockPos> points) {
    }
}