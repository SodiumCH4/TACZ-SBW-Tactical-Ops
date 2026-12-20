package net.nekoyuni.SimpleEnemyMod.client.system;

import net.nekoyuni.SimpleEnemyMod.network.packets.PacketMatchState;

import java.util.List;
import java.util.Set;

public final class ClientMatchState {
    private static int mode;
    private static int configuredMode = 1;
    private static int round;
    private static int attackers;
    private static int defenders;
    private static int aliveAttackers;
    private static int aliveDefenders;
    private static int tickets;
    private static String sector = "";
    private static int captureProgress;
    private static int captureGoal;
    private static int winner = -1;
    private static List<PacketMatchState.Marker> friendlyRespawnMarkers = List.of();
    private static Set<Integer> friendlyEntityIds = Set.of();
    private static boolean matchTeamAssigned;
    private static int playerTeam = -1;
    private static int breakthroughSeconds;
    private static boolean kiaActive;
    private static int kiaSecondsRemaining;
    private static int spectateTargetId = -1;
    private static boolean spectating;

    private ClientMatchState() {
    }

    public static void update(int newMode, int newConfiguredMode, int newRound,
                              int newAttackers, int newDefenders, int newTickets,
                              int newAliveAttackers, int newAliveDefenders, String newSector,
                              int newCaptureProgress, int newCaptureGoal, int newWinner,
                              List<PacketMatchState.Marker> markers, List<Integer> entityIds,
                              boolean newMatchTeamAssigned, int newPlayerTeam, int newBreakthroughSeconds) {
        mode = newMode;
        configuredMode = newConfiguredMode;
        round = newRound;
        attackers = newAttackers;
        defenders = newDefenders;
        aliveAttackers = newAliveAttackers;
        aliveDefenders = newAliveDefenders;
        tickets = newTickets;
        sector = newSector;
        captureProgress = newCaptureProgress;
        captureGoal = newCaptureGoal;
        winner = newWinner;
        friendlyRespawnMarkers = List.copyOf(markers);
        friendlyEntityIds = Set.copyOf(entityIds);
        matchTeamAssigned = newMatchTeamAssigned;
        playerTeam = newPlayerTeam;
        breakthroughSeconds = newBreakthroughSeconds;
    }

    public static void clear() {
        update(0, 1, 0, 0, 0, 0, 0, 0, "", 0, 0, -1,
                List.of(), List.of(), false, -1, 0);
        updateKia(false, 0, -1, false);
    }

    public static int mode() { return mode; }
    public static int round() { return round; }
    public static int attackers() { return attackers; }
    public static int defenders() { return defenders; }
    public static int aliveAttackers() { return aliveAttackers; }
    public static int aliveDefenders() { return aliveDefenders; }
    public static int tickets() { return tickets; }
    public static String sector() { return sector; }
    public static int captureProgress() { return captureProgress; }
    public static int captureGoal() { return captureGoal; }
    public static int winner() { return winner; }
    public static List<PacketMatchState.Marker> friendlyRespawnMarkers() { return friendlyRespawnMarkers; }
    public static boolean isFriendlyEntity(int entityId) { return friendlyEntityIds.contains(entityId); }
    public static boolean matchTeamAssigned() { return matchTeamAssigned; }
    public static int playerTeam() { return playerTeam; }
    public static int breakthroughSeconds() { return breakthroughSeconds; }
    public static void updateKia(boolean active, int secondsRemaining, int targetId, boolean isSpectating) {
        kiaActive = active;
        kiaSecondsRemaining = secondsRemaining;
        spectateTargetId = targetId;
        spectating = isSpectating;
    }
    public static boolean kiaActive() { return kiaActive; }
    public static int kiaSecondsRemaining() { return kiaSecondsRemaining; }
    public static int spectateTargetId() { return spectateTargetId; }
    public static boolean spectating() { return spectating; }
    public static String modeName() {
        return switch (configuredMode) {
            case 1 -> "TDM";
            case 2 -> "OBJECTIVE";
            case 3 -> "SEARCH & DESTROY";
            case 4 -> "BREAKTHROUGH";
            default -> "OFF";
        };
    }
}
