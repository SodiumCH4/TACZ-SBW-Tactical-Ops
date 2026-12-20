package net.nekoyuni.SimpleEnemyMod.client.system;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchSetupData;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketVehiclePaths;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ClientVehiclePaths {
    private static final Map<String, VehiclePathData> paths = new HashMap<>();

    private ClientVehiclePaths() {
    }

    public static void update(PacketVehiclePaths packet) {
        paths.clear();
        for (var entry : packet.paths().entrySet()) {
            paths.put(entry.getKey(), new VehiclePathData(entry.getValue().team(), entry.getValue().dimension(), entry.getValue().points()));
        }
    }

    public static Map<String, VehiclePathData> getPaths() {
        return paths;
    }

    public static void clear() {
        paths.clear();
    }

    public record VehiclePathData(MatchManager.Team team, ResourceKey<Level> dimension, List<BlockPos> points) {
    }
}