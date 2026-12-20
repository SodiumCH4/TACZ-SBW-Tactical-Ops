package net.nekoyuni.SimpleEnemyMod.client.system;

import net.nekoyuni.SimpleEnemyMod.network.packets.PacketObjectiveState;

import java.util.List;

public final class ClientObjectiveState {
    private static List<PacketObjectiveState.Zone> zones = List.of();
    private static List<PacketObjectiveState.Site> sites = List.of();
    private static List<PacketObjectiveState.SetupMarker> setupMarkers = List.of();
    private static PacketObjectiveState.Pending pos1;
    private static PacketObjectiveState.Pending pos2;
    private static int activeIndex = -1;

    private ClientObjectiveState() {
    }

    public static void update(PacketObjectiveState packet) {
        zones = packet.zones();
        sites = packet.sites();
        setupMarkers = packet.setupMarkers();
        pos1 = packet.pos1();
        pos2 = packet.pos2();
        activeIndex = packet.activeIndex();
    }

    public static List<PacketObjectiveState.Zone> zones() { return zones; }
    public static List<PacketObjectiveState.Site> sites() { return sites; }
    public static List<PacketObjectiveState.SetupMarker> setupMarkers() { return setupMarkers; }
    public static PacketObjectiveState.Pending pos1() { return pos1; }
    public static PacketObjectiveState.Pending pos2() { return pos2; }
    public static int activeIndex() { return activeIndex; }

    public static void clear() {
        zones = List.of();
        sites = List.of();
        setupMarkers = List.of();
        pos1 = null;
        pos2 = null;
        activeIndex = -1;
    }
}
