package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MatchVehiclePathRecorder {
    private static final int MAX_POINTS = 512;
    private static final double MIN_POINT_DISTANCE_SQR = 16.0D;
    private static final double MAX_POINT_DISTANCE_SQR = 256.0D;
    private static final Map<UUID, Recording> RECORDINGS = new HashMap<>();
    private static final Map<UUID, JetRecording> JET_RECORDINGS = new HashMap<>();

    private MatchVehiclePathRecorder() {
    }

    public static boolean start(ServerPlayer player, MatchManager.Team team, String name) {
        if (!MatchSetupData.isValidVehiclePathName(name) || RECORDINGS.containsKey(player.getUUID())
                || JET_RECORDINGS.containsKey(player.getUUID())) return false;
        List<BlockPos> points = new ArrayList<>();
        points.add(player.blockPosition().immutable());
        RECORDINGS.put(player.getUUID(), new Recording(name, team, player.level().dimension(), points));
        return true;
    }

    public static int stop(ServerPlayer player, MinecraftServer server) {
        RecordingData data = stopRecording(player);
        if (data == null) return -1;
        if (!MatchSetupData.get(server).setVehiclePath(
                data.name(), data.team(), data.dimension(), data.points())) return -1;
        return data.points().size();
    }

    /** Removes the recording without saving it; returns its data or null. */
    public static RecordingData stopRecording(ServerPlayer player) {
        Recording recording = RECORDINGS.remove(player.getUUID());
        if (recording == null) return null;
        if (!recording.dimension.equals(player.level().dimension())) return null;
        if (recording.points.size() < 2) return new RecordingData(recording.name, recording.team,
                recording.dimension, List.of());
        return new RecordingData(recording.name, recording.team, recording.dimension,
                List.copyOf(recording.points));
    }

    public static boolean isRecording(ServerPlayer player) {
        return RECORDINGS.containsKey(player.getUUID()) || JET_RECORDINGS.containsKey(player.getUUID());
    }

    /** Adds an explicit point (map cursor / command) to the current recording. */
    public static boolean addPoint(ServerPlayer player, BlockPos pos) {
        Recording recording = RECORDINGS.get(player.getUUID());
        if (recording == null) return false;
        if (!recording.dimension.equals(player.level().dimension())) return false;
        if (recording.points.size() >= MAX_POINTS) return false;
        BlockPos last = recording.points.get(recording.points.size() - 1);
        if (last.equals(pos)) return false;
        recording.points.add(pos.immutable());
        return true;
    }

    public static boolean startBreakthroughJet(ServerPlayer player) {
        UUID playerId = player.getUUID();
        if (RECORDINGS.containsKey(playerId) || JET_RECORDINGS.containsKey(playerId)) return false;
        List<MatchSetupData.JetWaypoint> points = new ArrayList<>();
        points.add(new MatchSetupData.JetWaypoint(player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot()));
        JET_RECORDINGS.put(playerId, new JetRecording(player.level().dimension(), points));
        return true;
    }

    public static boolean addBreakthroughJetPoint(ServerPlayer player, BlockPos pos) {
        JetRecording recording = JET_RECORDINGS.get(player.getUUID());
        if (recording == null || !recording.dimension.equals(player.level().dimension())
                || recording.points.size() >= MAX_POINTS) return false;
        MatchSetupData.JetWaypoint last = recording.points.get(recording.points.size() - 1);
        double dx = pos.getX() - last.x();
        double dy = pos.getY() - last.y();
        double dz = pos.getZ() - last.z();
        if (dx * dx + dy * dy + dz * dz < MIN_POINT_DISTANCE_SQR) return false;
        recording.points.add(new MatchSetupData.JetWaypoint(pos.getX(), pos.getY(), pos.getZ(),
                player.getYRot(), player.getXRot()));
        return true;
    }

    public static int stopBreakthroughJet(ServerPlayer player, MinecraftServer server) {
        JetRecording recording = JET_RECORDINGS.remove(player.getUUID());
        if (recording == null || !recording.dimension.equals(player.level().dimension())
                || recording.points.size() < 2) return -1;
        if (!MatchSetupData.get(server).setBreakthroughJetPath(recording.dimension, recording.points)) return -1;
        return recording.points.size();
    }

    public static void discardBreakthroughJetRecording(ServerPlayer player) {
        JET_RECORDINGS.remove(player.getUUID());
    }

    public record RecordingData(String name, MatchManager.Team team,
                                net.minecraft.resources.ResourceKey<Level> dimension,
                                List<BlockPos> points) {}

    public static void tick(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Recording>> iterator = RECORDINGS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Recording> entry = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                iterator.remove();
                continue;
            }
            Recording recording = entry.getValue();
            if (!recording.dimension.equals(player.level().dimension())) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "Vehicle path recording cancelled because you changed dimensions."));
                iterator.remove();
                continue;
            }
            BlockPos current = player.blockPosition().immutable();
            BlockPos last = recording.points.get(recording.points.size() - 1);
            double dx = current.getX() - last.getX();
            double dy = current.getY() - last.getY();
            double dz = current.getZ() - last.getZ();
            double distanceSqr = dx * dx + dy * dy + dz * dz;
            if (distanceSqr < MIN_POINT_DISTANCE_SQR || distanceSqr > MAX_POINT_DISTANCE_SQR) continue;
            if (recording.points.size() < MAX_POINTS) {
                recording.points.add(current);
            } else if (!recording.limitReached) {
                recording.limitReached = true;
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "Vehicle path recording reached its 512-point limit. Stop now to save the recorded section."));
            }
        }
        Iterator<Map.Entry<UUID, JetRecording>> jetIterator = JET_RECORDINGS.entrySet().iterator();
        while (jetIterator.hasNext()) {
            Map.Entry<UUID, JetRecording> entry = jetIterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                jetIterator.remove();
                continue;
            }
            JetRecording recording = entry.getValue();
            if (!recording.dimension.equals(player.level().dimension())) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "Breakthrough jet path recording cancelled because you changed dimensions."));
                jetIterator.remove();
                continue;
            }
            if (recording.points.size() >= MAX_POINTS) {
                if (!recording.limitReached) {
                    recording.limitReached = true;
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                            "Breakthrough jet path reached its 512-point limit. Save the recorded section now."));
                }
                continue;
            }
            MatchSetupData.JetWaypoint last = recording.points.get(recording.points.size() - 1);
            double dx = player.getX() - last.x();
            double dy = player.getY() - last.y();
            double dz = player.getZ() - last.z();
            double distanceSqr = dx * dx + dy * dy + dz * dz;
            if (distanceSqr >= MIN_POINT_DISTANCE_SQR && distanceSqr <= MAX_POINT_DISTANCE_SQR) {
                recording.points.add(new MatchSetupData.JetWaypoint(player.getX(), player.getY(), player.getZ(),
                        player.getYRot(), player.getXRot()));
            }
        }
    }

    public static void clear() {
        RECORDINGS.clear();
        JET_RECORDINGS.clear();
    }

    private static final class Recording {
        private final String name;
        private final MatchManager.Team team;
        private final net.minecraft.resources.ResourceKey<Level> dimension;
        private final List<BlockPos> points;
        private boolean limitReached;

        private Recording(String name, MatchManager.Team team, net.minecraft.resources.ResourceKey<Level> dimension,
                          List<BlockPos> points) {
            this.name = name;
            this.team = team;
            this.dimension = dimension;
            this.points = points;
        }
    }

    private static final class JetRecording {
        private final net.minecraft.resources.ResourceKey<Level> dimension;
        private final List<MatchSetupData.JetWaypoint> points;
        private boolean limitReached;

        private JetRecording(net.minecraft.resources.ResourceKey<Level> dimension,
                             List<MatchSetupData.JetWaypoint> points) {
            this.dimension = dimension;
            this.points = points;
        }
    }
}
