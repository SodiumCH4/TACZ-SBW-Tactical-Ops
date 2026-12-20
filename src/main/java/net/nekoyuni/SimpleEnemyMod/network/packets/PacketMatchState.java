package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.network.ClientPacketHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class PacketMatchState {
    private final int mode;
    private final int configuredMode;
    private final int round;
    private final int attackers;
    private final int defenders;
    private final int aliveAttackers;
    private final int aliveDefenders;
    private final int tickets;
    private final String sector;
    private final int captureProgress;
    private final int captureGoal;
    private final int winner;
    private final List<Marker> friendlyRespawnMarkers;
    private final List<Integer> friendlyEntityIds;
    private final boolean matchTeamAssigned;
    private final int playerTeam;
    private final int breakthroughSeconds;

    public PacketMatchState(int mode, int configuredMode, int round, int attackers, int defenders,
                            int aliveAttackers, int aliveDefenders, int tickets, String sector,
                            int captureProgress, int captureGoal, int winner, List<Marker> friendlyRespawnMarkers,
                            List<Integer> friendlyEntityIds, boolean matchTeamAssigned, int playerTeam,
                            int breakthroughSeconds) {
        this.mode = mode;
        this.configuredMode = configuredMode;
        this.round = round;
        this.attackers = attackers;
        this.defenders = defenders;
        this.aliveAttackers = aliveAttackers;
        this.aliveDefenders = aliveDefenders;
        this.tickets = tickets;
        this.sector = sector;
        this.captureProgress = captureProgress;
        this.captureGoal = captureGoal;
        this.winner = winner;
        this.friendlyRespawnMarkers = List.copyOf(friendlyRespawnMarkers);
        this.friendlyEntityIds = List.copyOf(friendlyEntityIds);
        this.matchTeamAssigned = matchTeamAssigned;
        this.playerTeam = playerTeam;
        this.breakthroughSeconds = breakthroughSeconds;
    }

    public static void encode(PacketMatchState packet, FriendlyByteBuf buffer) {
        buffer.writeVarInt(packet.mode);
        buffer.writeVarInt(packet.configuredMode);
        buffer.writeVarInt(packet.round);
        buffer.writeVarInt(packet.attackers);
        buffer.writeVarInt(packet.defenders);
        buffer.writeVarInt(packet.aliveAttackers);
        buffer.writeVarInt(packet.aliveDefenders);
        buffer.writeVarInt(packet.tickets);
        buffer.writeUtf(packet.sector, 128);
        buffer.writeVarInt(packet.captureProgress);
        buffer.writeVarInt(packet.captureGoal);
        buffer.writeInt(packet.winner);
        buffer.writeVarInt(packet.friendlyRespawnMarkers.size());
        for (Marker marker : packet.friendlyRespawnMarkers) {
            buffer.writeUtf(marker.dimension(), 128);
            buffer.writeDouble(marker.x());
            buffer.writeDouble(marker.y());
            buffer.writeDouble(marker.z());
        }
        buffer.writeVarInt(packet.friendlyEntityIds.size());
        packet.friendlyEntityIds.forEach(buffer::writeVarInt);
        buffer.writeBoolean(packet.matchTeamAssigned);
        buffer.writeByte(packet.playerTeam);
        buffer.writeVarInt(packet.breakthroughSeconds);
    }

    public static PacketMatchState decode(FriendlyByteBuf buffer) {
        int mode = buffer.readVarInt();
        int configuredMode = buffer.readVarInt();
        int round = buffer.readVarInt();
        int attackers = buffer.readVarInt();
        int defenders = buffer.readVarInt();
        int aliveAttackers = buffer.readVarInt();
        int aliveDefenders = buffer.readVarInt();
        int tickets = buffer.readVarInt();
        String sector = buffer.readUtf(128);
        int captureProgress = buffer.readVarInt();
        int captureGoal = buffer.readVarInt();
        int winner = buffer.readInt();
        int count = buffer.readVarInt();
        if (count < 0 || count > 128) throw new IllegalArgumentException("Invalid respawn marker count.");
        List<Marker> markers = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            markers.add(new Marker(buffer.readUtf(128), buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));
        }
        int friendlyCount = buffer.readVarInt();
        if (friendlyCount < 0 || friendlyCount > 512) {
            throw new IllegalArgumentException("Invalid friendly entity count.");
        }
        List<Integer> friendlyIds = new ArrayList<>(friendlyCount);
        for (int i = 0; i < friendlyCount; i++) friendlyIds.add(buffer.readVarInt());
        boolean teamAssigned = buffer.readBoolean();
        int playerTeam = buffer.readByte();
        int breakthroughSeconds = buffer.readVarInt();
        return new PacketMatchState(mode, configuredMode, round, attackers, defenders, aliveAttackers, aliveDefenders,
                tickets, sector, captureProgress, captureGoal, winner, markers, friendlyIds,
                teamAssigned, playerTeam, breakthroughSeconds);
    }

    public static void handle(PacketMatchState packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandler.handleMatchState(packet)));
        context.setPacketHandled(true);
    }

    public int mode() { return mode; }
    public int configuredMode() { return configuredMode; }
    public int round() { return round; }
    public int attackers() { return attackers; }
    public int defenders() { return defenders; }
    public int aliveAttackers() { return aliveAttackers; }
    public int aliveDefenders() { return aliveDefenders; }
    public int tickets() { return tickets; }
    public String sector() { return sector; }
    public int captureProgress() { return captureProgress; }
    public int captureGoal() { return captureGoal; }
    public int winner() { return winner; }

    public List<Marker> friendlyRespawnMarkers() { return friendlyRespawnMarkers; }
    public List<Integer> friendlyEntityIds() { return friendlyEntityIds; }
    public boolean matchTeamAssigned() { return matchTeamAssigned; }
    public int playerTeam() { return playerTeam; }
    public int breakthroughSeconds() { return breakthroughSeconds; }

    public record Marker(String dimension, double x, double y, double z) { }
}
