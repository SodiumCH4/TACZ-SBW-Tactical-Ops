package net.nekoyuni.SimpleEnemyMod.compat.tacmap;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.network.ModNetworking;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = SimpleEnemyMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TacMapServerEvents {
    private static MinecraftServer trackedServer;
    private static int ticks;
    private static boolean wasActive;

    private TacMapServerEvents() {
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (trackedServer != server) {
            trackedServer = server;
            ticks = 0;
            wasActive = false;
        }

        boolean active = MatchManager.mode() != MatchManager.Mode.OFF;
        if (!active) {
            if (wasActive) {
                ModNetworking.sendToAll(new PacketFriendlyUnits(false, -1, List.of()));
                wasActive = false;
            }
            return;
        }
        wasActive = true;
        if (++ticks % 10 != 0) {
            return;
        }

        Map<MatchManager.Team, List<PacketFriendlyUnits.Entry>> snapshots =
                new EnumMap<>(MatchManager.Team.class);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR || player.getCamera() != player) {
                continue;
            }
            MatchManager.Team team = MatchManager.teamOf(player);
            if (team == null) {
                continue;
            }
            List<PacketFriendlyUnits.Entry> entries = snapshots.computeIfAbsent(team,
                    ignored -> TacMapSnapshotBuilder.forTeam(server, team));
            ModNetworking.sendToPlayer(new PacketFriendlyUnits(true, team.ordinal(), entries), player);
        }
    }
}
