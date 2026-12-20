package net.nekoyuni.SimpleEnemyMod.compat.tacmap;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientMatchState;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientObjectiveState;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class TacMapClientState {
    private static volatile boolean matchActive;
    private static volatile int teamId = -1;
    private static volatile List<PacketFriendlyUnits.Entry> entries = List.of();
    private static volatile Set<EntityKey> alliedEntities = Set.of();

    private TacMapClientState() {
    }

    public static void update(PacketFriendlyUnits packet) {
        matchActive = packet.matchActive();
        teamId = packet.teamId();
        entries = packet.entries();
        Set<EntityKey> newAllies = new HashSet<>();
        for (PacketFriendlyUnits.Entry entry : entries) {
            newAllies.add(new EntityKey(entry.id(), entry.dimension()));
        }
        alliedEntities = Set.copyOf(newAllies);
        if (!matchActive) {
            clearOverlays();
            ClientMatchState.clear();
        }
    }

    public static List<PacketFriendlyUnits.Entry> entries() {
        return entries;
    }

    public static int teamId() {
        return teamId;
    }

    public static boolean matchActive() {
        return matchActive || ClientMatchState.mode() != 0;
    }

    public static boolean isAlliedEntity(int id, String dimension) {
        return alliedEntities.contains(new EntityKey(id, dimension));
    }

    public static boolean shouldRenderEntity(Entity entity) {
        if (!matchActive()) {
            return true;
        }
        if (ClientMatchState.mode() != 0 && !ClientMatchState.matchTeamAssigned()) {
            return false;
        }
        if (!(entity instanceof Player || entity instanceof AbstractUnit || isVehicle(entity))) {
            return true;
        }
        return isAlliedEntity(entity.getId(), entity.level().dimension().location().toString());
    }

    public static void clear() {
        matchActive = false;
        teamId = -1;
        entries = List.of();
        alliedEntities = Set.of();
        clearOverlays();
        ClientMatchState.clear();
    }

    public static void clearForDimensionChange() {
        entries = List.of();
        alliedEntities = Set.of();
        clearOverlays();
        ClientMatchState.clear();
    }

    public static void clearForSpectator() {
        entries = List.of();
        alliedEntities = Set.of();
        teamId = -1;
    }

    private static void clearOverlays() {
        ClientObjectiveState.clear();
    }

    private static boolean isVehicle(Entity entity) {
        for (Class<?> type = entity.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().equals("com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity")) {
                return true;
            }
        }
        return false;
    }

    private record EntityKey(int id, String dimension) {
    }
}
