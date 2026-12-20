package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.core.BlockPos;
import java.util.ArrayDeque;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.entity.unit.util.UnitFactionTags;
import net.nekoyuni.SimpleEnemyMod.entity.equipment.ArmorPresetRegistry;
import net.nekoyuni.SimpleEnemyMod.entity.equipment.LoadoutRegistry;
import net.nekoyuni.SimpleEnemyMod.entity.ai.goals.AntiAirJavelinGoal;
import net.nekoyuni.SimpleEnemyMod.entity.ai.goals.BreakthroughDefenderGoal;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketKiaState;
import net.nekoyuni.SimpleEnemyMod.registry.ModEntities;
import net.nekoyuni.SimpleEnemyMod.config.common.MatchConfig;
import net.nekoyuni.SimpleEnemyMod.config.common.MilitaryConfig;
import net.nekoyuni.SimpleEnemyMod.network.ModNetworking;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketMatchState;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketObjectiveState;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketMatchLoading;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketVehiclePaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class MatchManager {
    private static final Logger LOGGER = LoggerFactory.getLogger(MatchManager.class);

    public enum Mode { OFF, TDM, OBJECTIVE, SEARCH_AND_DESTROY, BREAKTHROUGH }
    public enum Team { ATTACKERS, DEFENDERS }

    private static final long RESPAWN_TICKS = 100L;
    private static final long OBJECTIVE_KIA_TICKS = 100L;
    private static final int MAX_SAFE_SPAWN_RADIUS = 32;
    private static final int MATCH_PREPARATION_CHUNK_RADIUS = 2;
    private static final long MATCH_PREPARATION_TIMEOUT_TICKS = 2_400L;
    public static final String ANTI_ARMOR_TAG = "simpleenemymod_match_anti_armor";
    public static final String ANTI_AIR_TAG = "simpleenemymod_match_anti_air";
    private static final int CAPTURE_TICKS = 100;
    private static final int CAPTURE_TICKET_BONUS = 70;
    private static final int MAX_TICKETS = 10_000;
    private static final int MAX_SEARCH_AND_DESTROY_ROUNDS = 5;
    private static final Map<String, Team> FACTION_TEAMS = new HashMap<>();
    private static final Map<UUID, Team> PLAYER_TEAMS = new HashMap<>();
    private static final java.util.Set<UUID> ACTIVE_PLAYERS = new java.util.HashSet<>();
    private static final Map<Team, SpawnPoint> SPAWNS = new EnumMap<>(Team.class);
    private static final List<ObjectiveZone> OBJECTIVES = new ArrayList<>();
    private static final List<AiRespawn> AI_RESPAWNS = new ArrayList<>();
    private static final Map<UUID, Long> PLAYER_RESPAWNS = new HashMap<>();
    private static final Map<UUID, ObjectivePlayerRespawn> OBJECTIVE_PLAYER_RESPAWNS = new HashMap<>();
    private static final Map<UUID, Long> PLAYER_PROTECTIONS = new HashMap<>();
    private static final Map<UUID, RespawnLock> PLAYER_LOCKS = new HashMap<>();
    private static final Map<UUID, SpawnProtection> SPAWN_PROTECTIONS = new HashMap<>();
    private static final Map<UUID, RecentAttacker> RECENT_ATTACKERS = new HashMap<>();
    private static final Map<UUID, DownedMarker> DOWNED_MARKERS = new HashMap<>();
    private static final List<UUID> MATCH_AI = new ArrayList<>();
    // LAGFIX-1: Stagger match-start AI and vehicle spawns across ticks to avoid 5s+ tick spikes.
    private static final ArrayDeque<Runnable> PENDING_MATCH_SPAWNS = new ArrayDeque<>();
    private static final int SPAWNS_PER_TICK = 4;
    // LAGFIX-4: Cache mostContestedSector for 20 ticks to avoid repeated getAllEntities() scans.
    @Nullable private static ObjectiveZone cachedContestedSector;
    private static long cachedContestedSectorTick = -1L;
    @Nullable private static PendingMatchPreparation pendingPreparation;
    private static long nextPreparationToken;

    private static Mode mode = Mode.OFF;
    private static int killLimit = 50;
    private static int attackerTickets = MatchSetupData.DEFAULT_ATTACKER_TICKETS;
    private static int attackerScore;
    private static int defenderScore;
    private static int activeSectorIndex;
    private static boolean allowDestructiveWeapons;
    private static long lastHudSyncTick;
    private static long pendingRoundResetTick = -1L;
    private static int searchAndDestroyRound;
    @Nullable private static Team winner;
    @Nullable private static Team pendingRoundWinner;
    private static Mode configuredMode = Mode.TDM;

    private MatchManager() {
    }

    public static void startTdm(ServerLevel level, int limit) {
        clearRoundState(level.getServer());
        mode = Mode.TDM;
        killLimit = limit;
        MatchSetupData setup = MatchSetupData.get(level.getServer());
        setup.setConfiguredMode(Mode.TDM.ordinal());
        setup.setKillLimit(limit);
        setDefaultFactions();
        sync(level.getServer());
    }

    private static void startBreakthrough(ServerLevel level) {
        clearRoundState(level.getServer());
        mode = Mode.BREAKTHROUGH;
        setDefaultFactions();
        BreakthroughManager.start();
        sync(level.getServer());
    }

    public static void startObjective(ServerLevel level, int tickets, boolean destructiveWeapons) {
        clearRoundState(level.getServer());
        mode = Mode.OBJECTIVE;
        attackerTickets = Math.min(MAX_TICKETS, tickets);
        allowDestructiveWeapons = destructiveWeapons;
        MatchSetupData setup = MatchSetupData.get(level.getServer());
        setup.setConfiguredMode(Mode.OBJECTIVE.ordinal());
        setup.setAttackerTickets(attackerTickets);
        setup.setAllowDestructiveWeapons(destructiveWeapons);
        OBJECTIVES.clear();
        OBJECTIVES.addAll(setup.objectives());
        OBJECTIVES.forEach(zone -> zone.setProgress(-100));
        setDefaultFactions();
        sync(level.getServer());
    }

    public static void selectMode(Mode selected, MinecraftServer server) {
        if (selected == Mode.OFF) return;
        configuredMode = selected;
        MatchSetupData.get(server).setConfiguredMode(selected.ordinal());
        sync(server);
    }

    public static Mode configuredMode(MinecraftServer server) {
        int configured = MatchSetupData.get(server).configuredMode();
        return configured > 0 && configured < Mode.values().length
                ? Mode.values()[configured] : Mode.TDM;
    }

    public static void configureTdm(int limit, MinecraftServer server) {
        MatchSetupData setup = MatchSetupData.get(server);
        setup.setConfiguredMode(Mode.TDM.ordinal());
        setup.setKillLimit(limit);
        sync(server);
    }

    public static void configureObjective(int tickets, boolean destructiveWeapons, MinecraftServer server) {
        MatchSetupData setup = MatchSetupData.get(server);
        setup.setConfiguredMode(Mode.OBJECTIVE.ordinal());
        setup.setAttackerTickets(tickets);
        setup.setAllowDestructiveWeapons(destructiveWeapons);
        sync(server);
    }

    public static boolean configureObjectiveBotsPerTeam(int count, MinecraftServer server) {
        if (isActive() || configuredMode(server) != Mode.OBJECTIVE) return false;
        return MatchSetupData.get(server).setObjectiveBotsPerTeam(count);
    }

    public static boolean configureObjectiveGroundVehicles(Team team, int count, MinecraftServer server) {
        if (isActive()) return false;
        boolean configured = MatchSetupData.get(server).setObjectiveGroundVehicles(team, count);
        if (configured) sync(server);
        return configured;
    }

    public static boolean configureSearchAndDestroyTeamSize(int count, MinecraftServer server) {
        if (isActive() || configuredMode(server) != Mode.SEARCH_AND_DESTROY) return false;
        boolean configured = MatchSetupData.get(server).setSearchAndDestroyTeamSize(count);
        if (configured) sync(server);
        return configured;
    }

    public static int searchAndDestroyTeamSize(MinecraftServer server) {
        return MatchSetupData.get(server).searchAndDestroyTeamSize();
    }

    public static boolean configureSearchAndDestroyGroundVehicles(Team team, int count,
                                                                    MinecraftServer server) {
        if (isActive() || configuredMode(server) != Mode.SEARCH_AND_DESTROY) return false;
        boolean configured = MatchSetupData.get(server).setSearchAndDestroyGroundVehicles(team, count);
        if (configured) sync(server);
        return configured;
    }

    public static boolean configureSearchAndDestroyAircraft(Team team, boolean enabled,
                                                             MinecraftServer server) {
        if (isActive() || configuredMode(server) != Mode.SEARCH_AND_DESTROY) return false;
        MatchSetupData.get(server).setSearchAndDestroyAircraft(team, enabled);
        sync(server);
        return true;
    }

    public static boolean configureTeamVehicle(Team team, String vehicleId, MinecraftServer server) {
        if (isActive() || (!MatchSetupData.NO_VEHICLE.equalsIgnoreCase(vehicleId)
                && !"off".equalsIgnoreCase(vehicleId)
                && !MatchVehicleSupport.isVehicleId(vehicleId, server))) return false;
        String selection = "off".equalsIgnoreCase(vehicleId) ? MatchSetupData.NO_VEHICLE : vehicleId;
        MatchSetupData.get(server).setVehicleId(team, selection);
        sync(server);
        return true;
    }

    public static List<String> configurableVehicleSuggestions() {
        return MatchVehicleSupport.configurableVehicleSuggestions();
    }

    public static boolean configureDestructiveWeapons(boolean enabled, MinecraftServer server) {
        if (isActive() && mode != Mode.OBJECTIVE) return false;
        MatchSetupData setup = MatchSetupData.get(server);
        setup.setAllowDestructiveWeapons(enabled);
        if (mode == Mode.OBJECTIVE) allowDestructiveWeapons = enabled;
        sync(server);
        return true;
    }

    public static StartResult tryStartConfiguredMatch(MinecraftServer server) {
        if (isActive()) return new StartResult(false, "A match is already active.");
        MatchSetupData setup = MatchSetupData.get(server);
        Mode selected = configuredMode(server);
        if (setup.spawn("lobby") == null) {
            return new StartResult(false, "Lobby spawn is not set. Run /df setspawn lobby.");
        }
        if (setup.spawn("attacker") == null) {
            return new StartResult(false, "Attacker spawn is not set. Run /df setspawn attacker.");
        }
        if (setup.spawn("defender") == null) {
            return new StartResult(false, "Defender spawn is not set. Run /df setspawn defender.");
        }
        if (selected == Mode.OBJECTIVE && setup.objectives().isEmpty()) {
            return new StartResult(false, "Objective mode has no sectors. Create one with /df setobjective.");
        }
        if (selected == Mode.SEARCH_AND_DESTROY
                && (setup.bombSite("A") == null || setup.bombSite("B") == null)) {
            return new StartResult(false, "Search & Destroy requires both bomb sites. Set them with /df snd setsite A and /df snd setsite B.");
        }
        if (selected == Mode.BREAKTHROUGH) {
            BombSiteZone site = setup.breakthroughBombSite();
            if (site == null) {
                return new StartResult(false,
                        "Breakthrough requires one bomb site. Set it with /df breakthrough setobjective.");
            }
            MatchSetupData.SpawnArea aaArea = setup.breakthroughAaArea();
            if (aaArea == null) {
                return new StartResult(false,
                        "Breakthrough requires an anti-air spawn area. Set it with /df breakthrough setaa.");
            }
            if (!aaArea.dimension().equals(site.dimension())) {
                return new StartResult(false,
                        "The Breakthrough anti-air area and bomb site must be in the same dimension.");
            }
            MatchSetupData.SpawnArea defenderArea = setup.breakthroughDefenderArea();
            ResourceKey<Level> defenderDimension = defenderArea == null
                    ? setup.spawn("defender").dimension() : defenderArea.dimension();
            if (!defenderDimension.equals(site.dimension())) {
                return new StartResult(false,
                        "The Breakthrough defender spawn area and bomb site must be in the same dimension.");
            }
            if (!setup.spawn("attacker").dimension().equals(site.dimension())) {
                return new StartResult(false,
                        "The Breakthrough attacker spawn and bomb site must be in the same dimension.");
            }
            MatchSetupData.Spawn heliSpawn = setup.breakthroughHeliSpawn();
            if (heliSpawn != null && !heliSpawn.dimension().equals(site.dimension())) {
                return new StartResult(false,
                        "The Breakthrough helicopter spawn and bomb site must be in the same dimension.");
            }
            String breakthroughFailure = BreakthroughManager.validateStartup(server);
            if (breakthroughFailure != null) return new StartResult(false, breakthroughFailure);
        }
        MatchSetupData.RestoreArea restoreArea = setup.restoreArea();
        String areaFailure = restorationAreaFailure(setup, selected, restoreArea);
        if (areaFailure != null) return new StartResult(false, areaFailure);
        if (!ArenaRestorationManager.capture(server, restoreArea)) {
            return new StartResult(false, "Could not snapshot the restoration area. Check the server log for details.");
        }

        ServerLevel level = server.overworld();
        switch (selected) {
            case TDM -> startTdm(level, setup.killLimit());
            case OBJECTIVE -> startObjective(level, setup.attackerTickets(), setup.allowDestructiveWeapons());
            case SEARCH_AND_DESTROY -> startSearchAndDestroy(level);
            case BREAKTHROUGH -> startBreakthrough(level);
            default -> {
                ArenaRestorationManager.discardSnapshot();
                return new StartResult(false, "Select a valid match mode first with /df mode.");
            }
        }
        beginMatchPreparation(server);
        return new StartResult(true, "Match preparation started. Players will deploy after the match area loads.");
    }

    public static boolean startConfiguredMatch(MinecraftServer server) {
        return tryStartConfiguredMatch(server).started();
    }

    public static void startSearchAndDestroy(ServerLevel level) {
        clearRoundState(level.getServer());
        mode = Mode.SEARCH_AND_DESTROY;
        searchAndDestroyRound = 1;
        allowDestructiveWeapons = false;
        setDefaultFactions();
        SearchAndDestroyManager.startRound(level.getServer());
        sync(level.getServer());
    }

    public static void end(MinecraftServer server, @Nullable Team matchWinner) {
        if (mode == Mode.SEARCH_AND_DESTROY && pendingPreparation == null && matchWinner != null) {
            // Never resolve a round from inside the event/tick that detected the win (a player's
            // LivingDeathEvent, a bomb timer, ...): the caller is still mid-way through its own state
            // changes. Record the result once and resolve it at the start of the next server tick.
            if (pendingRoundWinner == null) pendingRoundWinner = matchWinner;
            return;
        }
        pendingRoundWinner = null;
        finishMatch(server, matchWinner);
    }

    private static void resolveSearchAndDestroyRound(MinecraftServer server, Team roundWinner) {
        clearDroppedItems(server);
        SearchAndDestroyManager.broadcastMatchAlert(server,
                Component.literal(roundWinner == Team.ATTACKERS ? "ATTACKERS WIN" : "ATTACKERS LOSE"),
                roundWinner == Team.ATTACKERS
                        ? net.minecraft.sounds.SoundEvents.UI_TOAST_CHALLENGE_COMPLETE
                        : net.minecraft.sounds.SoundEvents.VILLAGER_NO);
        if (roundWinner == Team.ATTACKERS) attackerScore++;
        else defenderScore++;

        if (searchAndDestroyRound < MAX_SEARCH_AND_DESTROY_ROUNDS) {
            searchAndDestroyRound++;
            if (!startNextSearchAndDestroyRound(server)) return;
            pendingRoundResetTick = server.overworld().getGameTime() + 1L;
            return;
        }
        finishMatch(server, attackerScore > defenderScore ? Team.ATTACKERS : Team.DEFENDERS);
    }

    private static void finishMatch(MinecraftServer server, @Nullable Team matchWinner) {
        finishPreparationScreens(server);
        if (mode == Mode.SEARCH_AND_DESTROY) clearDroppedItems(server);
        winner = matchWinner;
        BreakthroughManager.stop(server);
        mode = Mode.OFF;
        clearTemporaryState(server);
        SearchAndDestroyManager.stop(server);
        SearchAndDestroyManager.clearPlayerBombTools(server);
        despawnMatchAi(server);
        returnPlayersToLobby(server);
        ArenaRestorationManager.restore(server, false);
        pendingRoundResetTick = -1L;
        net.nekoyuni.SimpleEnemyMod.compat.visceral.VisceralCompat.resetMatchState(server);
        sync(server);
    }

    private static boolean startNextSearchAndDestroyRound(MinecraftServer server) {
        SearchAndDestroyManager.stop(server);
        clearTemporaryState(server);
        despawnMatchAi(server);
        MatchSetupData.Spawn lobby = MatchSetupData.get(server).spawn("lobby");
        ServerLevel lobbyLevel = lobby == null ? null : server.getLevel(lobby.dimension());
        if (lobbyLevel == null) {
            finishMatch(server, null);
            return false;
        }
        // ACTIVE_PLAYERS is deliberately NOT cleared: teamOf() returns null for players missing from it,
        // which would make a participant look like a non-participant between rounds.

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!PLAYER_TEAMS.containsKey(player.getUUID())) continue;
            SearchAndDestroyManager.preparePlayerForNewRound(player);
            player.teleportTo(lobbyLevel, lobby.x(), lobby.y(), lobby.z(), lobby.yaw(), lobby.pitch());
        }
        if (!ArenaRestorationManager.restore(server, true)) {
            finishMatch(server, null);
            return false;
        }

        mode = Mode.SEARCH_AND_DESTROY;
        SearchAndDestroyManager.startRound(server);
        deployJoinedPlayers(server);
        spawnMatchAi(server);
        SearchAndDestroyManager.provisionPlayers(server);
        sync(server);
        return true;
    }

    public static void reset(MinecraftServer server) {
        BreakthroughManager.stop(server);
        finishPreparationScreens(server);
        clearRoundState(server);
        mode = Mode.OFF;
        OBJECTIVES.clear();
        FACTION_TEAMS.clear();
        PLAYER_TEAMS.clear();
        ACTIVE_PLAYERS.clear();
        SPAWNS.clear();
        pendingRoundWinner = null;
        SearchAndDestroyManager.stop(server);
        SearchAndDestroyManager.clearPlayerBombTools(server);
        despawnMatchAi(server);
        returnPlayersToLobby(server);
        ArenaRestorationManager.restore(server, false);
        pendingRoundResetTick = -1L;
        net.nekoyuni.SimpleEnemyMod.compat.visceral.VisceralCompat.resetMatchState(server);
        sync(server);
    }

    private static void clearRoundState(MinecraftServer server) {
        clearTemporaryState(server);
        attackerTickets = MAX_TICKETS;
        attackerScore = 0;
        defenderScore = 0;
        activeSectorIndex = 0;
        searchAndDestroyRound = 0;
        pendingRoundWinner = null;
        OBJECTIVES.forEach(zone -> zone.setProgress(0));
        allowDestructiveWeapons = false;
        winner = null;
    }

    private static void clearTemporaryState(MinecraftServer server) {
        java.util.HashSet<UUID> playerIds = new java.util.HashSet<>(PLAYER_RESPAWNS.keySet());
        playerIds.addAll(OBJECTIVE_PLAYER_RESPAWNS.keySet());
        playerIds.addAll(PLAYER_PROTECTIONS.keySet());
        for (UUID playerId : playerIds) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                ObjectivePlayerRespawn objectiveRespawn = OBJECTIVE_PLAYER_RESPAWNS.get(playerId);
                if (objectiveRespawn != null) {
                    player.setGameMode(objectiveRespawn.previousGameMode());
                    player.setHealth(player.getMaxHealth());
                    player.setCamera(player);
                    ModNetworking.sendToPlayer(new PacketKiaState(false, 0, player.getId(), false), player);
                }
                player.setInvulnerable(false);
                player.setInvisible(false);
                player.setNoGravity(false);
            }
        }
        for (SpawnProtection protection : SPAWN_PROTECTIONS.values()) {
            if (protection.unit.isAlive()) protection.unit.setInvulnerable(false);
        }
        AI_RESPAWNS.clear();
        PLAYER_RESPAWNS.clear();
        OBJECTIVE_PLAYER_RESPAWNS.clear();
        PLAYER_PROTECTIONS.clear();
        PLAYER_LOCKS.clear();
        SPAWN_PROTECTIONS.clear();
        // LAGFIX-1: Clear queued spawns on match reset/stop so spawns never leak into the next match.
        PENDING_MATCH_SPAWNS.clear();
        // LAGFIX-4: Reset sector cache on match reset.
        cachedContestedSector = null;
        cachedContestedSectorTick = -1L;
        RECENT_ATTACKERS.clear();
        DOWNED_MARKERS.clear();
    }

    private static void setDefaultFactions() {
        FACTION_TEAMS.put("RU", Team.ATTACKERS);
        FACTION_TEAMS.put("US", Team.DEFENDERS);
        FACTION_TEAMS.remove("PMC");
    }

    public static boolean assignFaction(String faction, Team team) {
        if (!faction.equals("US") && !faction.equals("RU") && !faction.equals("PMC")) {
            return false;
        }
        FACTION_TEAMS.put(faction, team);
        return true;
    }

    public static void assignPlayer(UUID player, Team team) {
        PLAYER_TEAMS.put(player, team);
    }

    @Nullable
    public static Team teamOf(@Nullable Entity entity) {
        if (entity == null) return null;
        if (entity instanceof Player player) {
            Team assigned = PLAYER_TEAMS.get(player.getUUID());
            if (assigned != null) {
                return isActive() && !ACTIVE_PLAYERS.contains(player.getUUID()) ? null : assigned;
            }
        }
        String faction = UnitFactionTags.isUsUnit(entity) ? "US"
                : UnitFactionTags.isRuUnit(entity) ? "RU"
                : UnitFactionTags.isPmcUnit(entity) ? "PMC" : null;
        Team factionTeam = faction == null ? null : FACTION_TEAMS.get(faction);
        return factionTeam == null ? MatchVehicleSupport.storedTeam(entity) : factionTeam;
    }

    /** Team a human player was assigned to, independent of whether they are currently deployed. */
    @Nullable
    public static Team assignedTeamOf(Player player) {
        return PLAYER_TEAMS.get(player.getUUID());
    }

    public static boolean areAllies(@Nullable Entity first, @Nullable Entity second) {
        if (!isActive() || first == null || second == null) return false;
        Team firstTeam = teamOf(first);
        return firstTeam != null && firstTeam == teamOf(second);
    }

    public static boolean isValidCombatTarget(Entity attacker,
                                              @Nullable net.minecraft.world.entity.LivingEntity target) {
        if (target == null || !target.isAlive() || areAllies(attacker, target)) return false;
        return !isExcludedFromCombat(target);
    }

    /** True for spectators and, in S&D, for players eliminated this round: nothing may target or hit them. */
    public static boolean isExcludedFromCombat(Entity entity) {
        if (entity.isSpectator()) return true;
        return (mode == Mode.SEARCH_AND_DESTROY
                || mode == Mode.BREAKTHROUGH && SearchAndDestroyManager.isBreakthroughRound())
                && SearchAndDestroyManager.isEliminated(entity);
    }

    public static boolean isAntiArmorUnit(Entity entity) {
        return entity instanceof AbstractUnit
                && entity.getPersistentData().getBoolean(ANTI_ARMOR_TAG);
    }

    public static boolean isAntiAirUnit(Entity entity) {
        return entity instanceof AbstractUnit
                && entity.getPersistentData().getBoolean(ANTI_AIR_TAG);
    }

    static void registerVehicleDriver(ServerLevel level, AbstractUnit driver) {
        UUID driverId = driver.getUUID();
        if (MATCH_AI.contains(driverId)) return;
        MATCH_AI.add(driverId);
        SPAWN_PROTECTIONS.put(driverId,
                new SpawnProtection(driver, level.getGameTime() + 60L));
    }

    static boolean isMatchAiUnit(AbstractUnit unit) {
        return MATCH_AI.contains(unit.getUUID());
    }

    public static List<AbstractUnit> livingMatchUnits(MinecraftServer server, Team team) {
        List<AbstractUnit> units = new ArrayList<>();
        for (UUID id : MATCH_AI) {
            for (ServerLevel level : server.getAllLevels()) {
                Entity entity = level.getEntity(id);
                if (entity instanceof AbstractUnit unit && unit.isAlive()
                        && teamOf(unit) == team && !MatchVehicleSupport.isBreakthroughVehicleCrew(unit)) {
                    units.add(unit);
                    break;
                }
            }
        }
        return List.copyOf(units);
    }

    public static void setSpawn(Team team, ServerLevel level, BlockPos position) {
        setSpawn(team, level, position, 0.0F, 0.0F);
    }

    public static void setSpawn(Team team, ServerLevel level, BlockPos position, float yaw, float pitch) {
        SPAWNS.put(team, new SpawnPoint(level.dimension(), position.immutable(), yaw, pitch));
        MatchSetupData.get(level.getServer()).setSpawn(
                team == Team.ATTACKERS ? "attacker" : "defender",
                level.dimension(), position.getX() + 0.5D, position.getY(), position.getZ() + 0.5D, yaw, pitch);
        sync(level.getServer());
    }

    public static void setLobbySpawn(ServerPlayer player) {
        setLobbySpawn(player.serverLevel(), player.position(), player.getYRot(), player.getXRot());
    }

    public static void setLobbySpawn(ServerLevel level, Vec3 position, float yaw, float pitch) {
        MatchSetupData.get(level.getServer()).setSpawn("lobby", level.dimension(),
                position.x, position.y, position.z, yaw, pitch);
        sync(level.getServer());
    }

    public static void setSpawn(Team team, ServerPlayer player) {
        setSpawn(team, player.serverLevel(), player.blockPosition(), player.getYRot(), player.getXRot());
    }

    public static boolean setVehicleSpawn(Team team, ServerPlayer player) {
        if (isActive()) return false;
        MatchSetupData.get(player.getServer()).setVehicleSpawn(team, player.serverLevel().dimension(),
                player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        sync(player.getServer());
        return true;
    }

    public static boolean clearVehicleSpawn(Team team, MinecraftServer server) {
        if (isActive()) return false;
        boolean removed = MatchSetupData.get(server).clearVehicleSpawn(team);
        if (removed) sync(server);
        return removed;
    }

    public static boolean setObjectivePosition(int index, ServerPlayer player) {
        return setObjectivePosition(index, player.serverLevel(), player.position());
    }

    public static boolean setObjectivePosition(int index, ServerLevel level, Vec3 position) {
        MatchSetupData.get(level.getServer()).setPendingPosition(index,
                level.dimension(), position.x, position.z);
        sync(level.getServer());
        return true;
    }

    public static boolean addObjective(String label, MinecraftServer server) {
        MatchSetupData data = MatchSetupData.get(server);
        boolean added = data.addObjective(label);
        if (added) {
            OBJECTIVES.clear();
            OBJECTIVES.addAll(data.objectives());
            sync(server);
        }
        return added;
    }

    public static boolean removeObjective(String label, MinecraftServer server) {
        boolean removed = MatchSetupData.get(server).removeObjective(label);
        if (removed) {
            OBJECTIVES.clear();
            OBJECTIVES.addAll(MatchSetupData.get(server).objectives());
            activeSectorIndex = Math.min(activeSectorIndex, Math.max(0, OBJECTIVES.size() - 1));
            sync(server);
        }
        return removed;
    }

    public static boolean setBombSite(String label, ServerPlayer player) {
        return setBombSite(label, player.serverLevel(), player.blockPosition());
    }

    public static boolean setBombSite(String label, ServerLevel level, BlockPos position) {
        if (isActive()) return false;
        boolean success = MatchSetupData.get(level.getServer()).setBombSite(label,
                level.dimension(), position);
        if (success) SearchAndDestroyManager.refreshSites(level.getServer());
        if (success) sync(level.getServer());
        return success;
    }

    public static boolean setBreakthroughBombSite(ServerLevel level, BlockPos position) {
        if (isActive()) return false;
        boolean success = MatchSetupData.get(level.getServer())
                .setBreakthroughBombSite(level.dimension(), position);
        if (success) sync(level.getServer());
        return success;
    }

    public static void syncSetup(MinecraftServer server) {
        sync(server);
    }

    public static boolean joinPlayer(ServerPlayer player, Team team) {
        if (PLAYER_TEAMS.get(player.getUUID()) != team) {
            if (isActive() && mode == Mode.SEARCH_AND_DESTROY
                    && activeTeamSize(team, player.getServer())
                    >= MatchSetupData.get(player.getServer()).searchAndDestroyTeamSize()) {
                return false;
            }
            if (!isActive() && configuredMode(player.getServer()) == Mode.SEARCH_AND_DESTROY
                    && assignedPlayerCount(team)
                    >= MatchSetupData.get(player.getServer()).searchAndDestroyTeamSize()) {
                return false;
            }
        }
        assignPlayer(player.getUUID(), team);
        if (isActive()) {
            if (pendingPreparation != null) {
                queuePlayerForPreparation(player);
            } else {
                deployPlayer(player);
            }
            if (mode == Mode.SEARCH_AND_DESTROY && pendingPreparation == null) {
                SearchAndDestroyManager.provisionPlayers(player.getServer());
            } else if (mode == Mode.BREAKTHROUGH && SearchAndDestroyManager.isBreakthroughRound()) {
                SearchAndDestroyManager.provisionPlayers(player.getServer());
            }
        }
        sync(player.getServer());
        return true;
    }

    private static int assignedPlayerCount(Team team) {
        int count = 0;
        for (Team assignedTeam : PLAYER_TEAMS.values()) {
            if (assignedTeam == team) count++;
        }
        return count;
    }

    public static boolean deployPlayer(ServerPlayer player) {
        if (!isActive()) return false;
        if (mode == Mode.SEARCH_AND_DESTROY && !SearchAndDestroyManager.isPreRoundFreeze()) return false;
        Team team = PLAYER_TEAMS.get(player.getUUID());
        if (team == null) return false;
        MatchSetupData.Spawn spawn = MatchSetupData.get(player.getServer()).spawn(teamSpawnName(team));
        if (spawn == null) return false;
        ObjectiveRespawn objectiveSpawn = mode == Mode.OBJECTIVE && team == Team.DEFENDERS
                ? initialDefenderObjectiveSpawn(player.getServer()) : null;

        if (mode == Mode.SEARCH_AND_DESTROY) {
            SearchAndDestroyManager.preparePlayerForNewRound(player);
        }
        ServerLevel destination = objectiveSpawn == null
                ? player.getServer().getLevel(spawn.dimension()) : objectiveSpawn.level();
        if (destination == null) return false;
        BlockPos position = objectiveSpawn == null ? null
                : safeSpawnInObjectiveZone(destination, objectiveSpawn.zone(), player);
        if (position == null && objectiveSpawn != null) {
            LOGGER.warn("No safe defender spawn found in objective sector; falling back to the configured defender spawn.");
            ServerLevel teamSpawnLevel = player.getServer().getLevel(spawn.dimension());
            if (teamSpawnLevel != null) {
                BlockPos fallback = safeSpawnForPlayer(teamSpawnLevel, spawn.blockPosition(), player);
                if (fallback != null) {
                    destination = teamSpawnLevel;
                    position = fallback;
                }
            }
        } else if (position == null) {
            position = safeSpawnForPlayer(destination, spawn.blockPosition(), player);
        }
        if (position == null) {
            LOGGER.error("No collision-free deployment position was found for {} on team {}; using their configured team spawn.",
                    player.getGameProfile().getName(), team);
            destination = player.getServer().getLevel(spawn.dimension());
            if (destination == null) return false;
            position = spawn.blockPosition();
        }
        player.teleportTo(destination, position.getX() + 0.5D, position.getY(), position.getZ() + 0.5D,
                spawn.yaw(), spawn.pitch());
        if (mode == Mode.SEARCH_AND_DESTROY) {
            player.connection.teleport(position.getX() + 0.5D, position.getY(),
                    position.getZ() + 0.5D, spawn.yaw(), spawn.pitch());
        }
        ACTIVE_PLAYERS.add(player.getUUID());
        LoadoutRegistry.equipPlayerLoadout(player, player.getRandom());
        if (mode == Mode.SEARCH_AND_DESTROY) SearchAndDestroyManager.provisionPlayer(player);
        player.setInvulnerable(true);
        PLAYER_PROTECTIONS.put(player.getUUID(), player.getServer().overworld().getGameTime() + 60L);
        return true;
    }

    private static void deployJoinedPlayers(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (PLAYER_TEAMS.containsKey(player.getUUID())) deployPlayer(player);
        }
    }

    private static void beginMatchPreparation(MinecraftServer server) {
        MatchSetupData setup = MatchSetupData.get(server);
        PendingMatchPreparation preparation = new PendingMatchPreparation(
                ++nextPreparationToken,
                server.overworld().getGameTime() + MATCH_PREPARATION_TIMEOUT_TICKS);
        pendingPreparation = preparation;
        LinkedHashSet<ChunkTarget> targets = new LinkedHashSet<>();
        for (Team team : Team.values()) {
            MatchSetupData.Spawn spawn = deploymentSpawn(server, team);
            if (spawn == null) {
                abortMatchPreparation(server, "A team spawn dimension is unavailable.");
                return;
            }
            addPreparationChunks(targets, spawn);
            MatchSetupData.Spawn configuredSpawn =
                    setup.spawn(team == Team.ATTACKERS ? "attacker" : "defender");
            if (configuredSpawn != null) addPreparationChunks(targets, configuredSpawn);
        }
        if (mode == Mode.BREAKTHROUGH) {
            MatchSetupData.SpawnArea aaArea = setup.breakthroughAaArea();
            if (aaArea != null) {
                addPreparationChunks(targets, new MatchSetupData.Spawn(
                        aaArea.dimension(), aaArea.x(), aaArea.y(), aaArea.z(), 0.0F, 0.0F));
            }
            BombSiteZone site = setup.breakthroughBombSite();
            if (site != null) {
                int radius = Math.max(32, MatchConfig.BREAKTHROUGH_DEFENDER_MAX_RING_DISTANCE.get());
                addPreparationAreaChunks(targets, site.dimension(), site.centerX(), site.centerZ(), radius);
            }
            ResourceKey<Level> pathDimension = setup.breakthroughJetPathDimension();
            if (pathDimension != null) {
                for (MatchSetupData.JetWaypoint waypoint : setup.breakthroughJetPath()) {
                    BlockPos point = BlockPos.containing(waypoint.x(), waypoint.y(), waypoint.z());
                    targets.add(new ChunkTarget(pathDimension,
                            point.getX() >> 4, point.getZ() >> 4));
                }
            }
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Team team = PLAYER_TEAMS.get(player.getUUID());
            if (team == null) continue;
            MatchSetupData.Spawn spawn = deploymentSpawn(server, team);
            if (spawn == null) {
                abortMatchPreparation(server, "A player deployment dimension is unavailable.");
                return;
            }
            addPreparationChunks(targets, spawn);
            preparation.players.add(player.getUUID());
            preparation.pendingDeployment.add(player.getUUID());
        }
        preparation.chunks.addAll(targets);
        pendingPreparation = preparation;
        for (UUID playerId : preparation.players) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) sendPreparationScreen(player, preparation, PacketMatchLoading.PREPARE);
        }
    }

    private static void queuePlayerForPreparation(ServerPlayer player) {
        PendingMatchPreparation preparation = pendingPreparation;
        if (preparation == null) return;
        UUID playerId = player.getUUID();
        preparation.players.add(playerId);
        preparation.pendingDeployment.add(playerId);
        preparation.deployedPlayers.remove(playerId);
        preparation.awaitingClient.remove(playerId);
        MatchSetupData.Spawn spawn = deploymentSpawn(player.getServer(), PLAYER_TEAMS.get(playerId));
        if (spawn == null) {
            abortMatchPreparation(player.getServer(), "A player deployment dimension is unavailable.");
            return;
        }
        sendPreparationScreen(player, preparation, PacketMatchLoading.PREPARE);
    }

    @Nullable
    private static MatchSetupData.Spawn deploymentSpawn(MinecraftServer server, @Nullable Team team) {
        if (team == null) return null;
        MatchSetupData.Spawn spawn = MatchSetupData.get(server).spawn(teamSpawnName(team));
        if (mode == Mode.OBJECTIVE && team == Team.DEFENDERS) {
            ObjectiveRespawn objectiveSpawn = initialDefenderObjectiveSpawn(server);
            if (objectiveSpawn != null) {
                return new MatchSetupData.Spawn(objectiveSpawn.level().dimension(),
                        objectiveSpawn.position().getX() + 0.5D, objectiveSpawn.position().getY(),
                        objectiveSpawn.position().getZ() + 0.5D,
                        spawn == null ? 0.0F : spawn.yaw(), spawn == null ? 0.0F : spawn.pitch());
            }
        }
        return spawn;
    }

    private static void addPreparationChunks(Set<ChunkTarget> targets, MatchSetupData.Spawn spawn) {
        int centerX = spawn.blockPosition().getX() >> 4;
        int centerZ = spawn.blockPosition().getZ() >> 4;
        for (int x = -MATCH_PREPARATION_CHUNK_RADIUS; x <= MATCH_PREPARATION_CHUNK_RADIUS; x++) {
            for (int z = -MATCH_PREPARATION_CHUNK_RADIUS; z <= MATCH_PREPARATION_CHUNK_RADIUS; z++) {
                targets.add(new ChunkTarget(spawn.dimension(), centerX + x, centerZ + z));
            }
        }
    }

    private static void addPreparationAreaChunks(Set<ChunkTarget> targets, ResourceKey<Level> dimension,
                                                  double x, double z, int radius) {
        int centerX = BlockPos.containing(x, 0.0D, z).getX() >> 4;
        int centerZ = BlockPos.containing(x, 0.0D, z).getZ() >> 4;
        int chunkRadius = Math.min(8, (int) Math.ceil(radius / 16.0D));
        for (int chunkX = -chunkRadius; chunkX <= chunkRadius; chunkX++) {
            for (int chunkZ = -chunkRadius; chunkZ <= chunkRadius; chunkZ++) {
                targets.add(new ChunkTarget(dimension, centerX + chunkX, centerZ + chunkZ));
            }
        }
    }

    private static void sendPreparationScreen(ServerPlayer player, PendingMatchPreparation preparation,
                                              byte stage) {
        MatchSetupData.Spawn spawn = stage == PacketMatchLoading.DEPLOYED
                ? new MatchSetupData.Spawn(player.serverLevel().dimension(), player.getX(), player.getY(),
                player.getZ(), player.getYRot(), player.getXRot())
                : deploymentSpawn(player.getServer(), PLAYER_TEAMS.get(player.getUUID()));
        if (spawn == null) return;
        PacketMatchLoading packet = stage == PacketMatchLoading.DEPLOYED
                ? PacketMatchLoading.deployed(preparation.token, spawn.dimension().location().toString(),
                spawn.blockPosition().getX() >> 4, spawn.blockPosition().getZ() >> 4,
                Math.min(MATCH_PREPARATION_CHUNK_RADIUS, 1))
                : PacketMatchLoading.prepare(preparation.token, spawn.dimension().location().toString(),
                spawn.blockPosition().getX() >> 4, spawn.blockPosition().getZ() >> 4,
                MATCH_PREPARATION_CHUNK_RADIUS);
        ModNetworking.sendToPlayer(packet, player);
    }

    private static void tickMatchPreparation(MinecraftServer server, long now) {
        PendingMatchPreparation preparation = pendingPreparation;
        if (preparation == null) return;
        if (mode == Mode.SEARCH_AND_DESTROY) {
            SearchAndDestroyManager.holdRoundClockForMatchPreparation();
        }
        if (now >= preparation.deadline) {
            abortMatchPreparation(server, "Match preparation timed out while loading the deployment area.");
            return;
        }
        if (preparation.nextChunk < preparation.chunks.size()) {
            ChunkTarget target = preparation.chunks.get(preparation.nextChunk++);
            ServerLevel level = server.getLevel(target.dimension());
            if (level == null) {
                abortMatchPreparation(server, "A deployment dimension became unavailable.");
                return;
            }
            level.getChunk(target.x(), target.z());
            return;
        }
        for (UUID playerId : List.copyOf(preparation.pendingDeployment)) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player == null) {
                preparation.players.remove(playerId);
                preparation.pendingDeployment.remove(playerId);
                continue;
            }
            if (!deployPlayer(player)) {
                abortMatchPreparation(server, "Could not safely deploy "
                        + player.getGameProfile().getName() + "; match start was cancelled.");
                return;
            }
            preparation.pendingDeployment.remove(playerId);
            preparation.deployedPlayers.add(playerId);
            preparation.awaitingClient.add(playerId);
            sendPreparationScreen(player, preparation, PacketMatchLoading.DEPLOYED);
        }
        if (preparation.pendingDeployment.isEmpty() && preparation.clientReadyDeadline < 0L
                && !preparation.awaitingClient.isEmpty()) {
            preparation.clientReadyDeadline = now + 100L;
        }
        if (preparation.pendingDeployment.isEmpty()
                && (preparation.awaitingClient.isEmpty() || now >= preparation.clientReadyDeadline)) {
            completeMatchPreparation(server, preparation);
        }
    }

    public static void clientChunksReady(@Nullable ServerPlayer player, long token) {
        PendingMatchPreparation preparation = pendingPreparation;
        if (player == null || preparation == null || preparation.token != token
                || !preparation.awaitingClient.contains(player.getUUID())) return;
        ServerLevel level = player.serverLevel();
        int chunkX = player.blockPosition().getX() >> 4;
        int chunkZ = player.blockPosition().getZ() >> 4;
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (!level.hasChunk(chunkX + x, chunkZ + z)) return;
            }
        }
        preparation.awaitingClient.remove(player.getUUID());
    }

    private static void completeMatchPreparation(MinecraftServer server,
                                                 PendingMatchPreparation preparation) {
        if (pendingPreparation != preparation) return;
        pendingPreparation = null;
        spawnMatchAi(server);
        if (mode == Mode.SEARCH_AND_DESTROY) SearchAndDestroyManager.provisionPlayers(server);
        clearVisceral(server);
        for (UUID playerId : preparation.players) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                ModNetworking.sendToPlayer(PacketMatchLoading.finish(preparation.token), player);
                player.displayClientMessage(Component.literal("Match ready."), true);
            }
        }
        sync(server);
    }

    private static void abortMatchPreparation(MinecraftServer server, String reason) {
        PendingMatchPreparation preparation = pendingPreparation;
        if (preparation == null) return;
        for (UUID playerId : preparation.players) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) player.displayClientMessage(Component.literal(reason), false);
        }
        LOGGER.warn("{}", reason);
        finishMatch(server, null);
    }

    private static void finishPreparationScreens(MinecraftServer server) {
        PendingMatchPreparation preparation = pendingPreparation;
        pendingPreparation = null;
        if (preparation == null) return;
        for (UUID playerId : preparation.players) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                ModNetworking.sendToPlayer(PacketMatchLoading.finish(preparation.token), player);
            }
        }
    }

    private static void spawnMatchAi(MinecraftServer server) {
        MatchSetupData setup = MatchSetupData.get(server);
        for (Team team : Team.values()) {
            MatchSetupData.Spawn spawn = setup.spawn(teamSpawnName(team));
            if (spawn == null) continue;
            MatchSetupData.SpawnArea defenderArea = mode == Mode.BREAKTHROUGH
                    && team == Team.DEFENDERS ? setup.breakthroughDefenderArea() : null;
            if (defenderArea != null) {
                spawn = new MatchSetupData.Spawn(defenderArea.dimension(), defenderArea.x(), defenderArea.y(),
                        defenderArea.z(), spawn.yaw(), spawn.pitch());
            } else if (mode == Mode.BREAKTHROUGH && team == Team.DEFENDERS) {
                defenderArea = new MatchSetupData.SpawnArea(spawn.dimension(),
                        spawn.x(), spawn.y(), spawn.z(), 24.0D);
            }
            ObjectiveRespawn objectiveSpawn = mode == Mode.OBJECTIVE && team == Team.DEFENDERS
                    ? initialDefenderObjectiveSpawn(server) : null;
            if (objectiveSpawn != null) {
                spawn = new MatchSetupData.Spawn(objectiveSpawn.level().dimension(),
                        objectiveSpawn.position().getX() + 0.5D, objectiveSpawn.position().getY(),
                        objectiveSpawn.position().getZ() + 0.5D, spawn.yaw(), spawn.pitch());
            }
            ServerLevel level = objectiveSpawn == null ? server.getLevel(spawn.dimension())
                    : objectiveSpawn.level();
            if (level == null) continue;
            EntityType<?> type = entityTypeFor(team);
            int aiCount;
            if (mode == Mode.OBJECTIVE) {
                aiCount = Math.max(2, setup.objectiveBotsPerTeam());
            } else if (mode == Mode.SEARCH_AND_DESTROY) {
                aiCount = Math.max(0,
                        setup.searchAndDestroyTeamSize() - activePlayerCount(team));
            } else if (mode == Mode.BREAKTHROUGH && team == Team.DEFENDERS) {
                aiCount = MatchConfig.BREAKTHROUGH_DEFENDER_NPC_COUNT.get();
            } else {
                aiCount = 4;
            }
            List<BlockPos> defenderPositions = List.of();
            if (mode == Mode.BREAKTHROUGH && team == Team.DEFENDERS) {
                BombSiteZone site = setup.breakthroughBombSite();
                ServerLevel siteLevel = site == null ? null : server.getLevel(site.dimension());
                if (siteLevel != null) {
                    defenderPositions = BreakthroughManager.defenderPositions(siteLevel,
                            new BlockPos(site.centerX(), site.centerY(), site.centerZ()), aiCount);
                    if (defenderPositions.size() < aiCount) {
                        LOGGER.warn("Only {} safe, separated Breakthrough defender zones were found for {} NPCs.",
                                defenderPositions.size(), aiCount);
                    }
                }
            }
            final List<BlockPos> defenderTargets = defenderPositions;
            Team opposingTeam = team == Team.ATTACKERS ? Team.DEFENDERS : Team.ATTACKERS;
            boolean needsAntiAir = mode == Mode.OBJECTIVE && team == Team.DEFENDERS
                    || mode == Mode.SEARCH_AND_DESTROY && setup.searchAndDestroyAircraft(opposingTeam)
                    || mode == Mode.BREAKTHROUGH && team == Team.DEFENDERS;

            int sniperCount = mode != Mode.BREAKTHROUGH && team == Team.DEFENDERS
                    ? MilitaryConfig.DEFENDER_SNIPER_COUNT.get() : 0;
            int javelinCount = mode != Mode.BREAKTHROUGH && team == Team.DEFENDERS
                    ? MilitaryConfig.DEFENDER_JAVELIN_COUNT.get() : 0;
            int antiAirCount = mode == Mode.BREAKTHROUGH && team == Team.DEFENDERS
                    ? Math.min(aiCount, MatchConfig.BREAKTHROUGH_JAVELIN_NPC_COUNT.get())
                    : needsAntiAir ? 2 : 0;
            int antiArmorCount = mode == Mode.OBJECTIVE && team == Team.ATTACKERS ? 2 : 0;

            int specialRolesAssigned = 0;

            for (int i = 0; i < aiCount; i++) {
                // LAGFIX-1: Enqueue each unit spawn instead of creating all units in a single tick.
                final int unitIndex = i;
                final MatchSetupData.Spawn teamSpawn = spawn;
                final ObjectiveRespawn objSpawn = objectiveSpawn;
                final MatchSetupData.SpawnArea spawnArea = defenderArea;
                final BlockPos defensePosition = unitIndex < defenderTargets.size()
                        ? defenderTargets.get(unitIndex) : null;
                final boolean assignSniper = team == Team.DEFENDERS && sniperCount > 0 && specialRolesAssigned < sniperCount;
                final boolean assignDefJavelin = !assignSniper && team == Team.DEFENDERS && javelinCount > 0
                        && specialRolesAssigned < sniperCount + javelinCount;
                final boolean assignAntiAir = !assignSniper && !assignDefJavelin && needsAntiAir && antiAirCount > 0
                        && specialRolesAssigned < sniperCount + javelinCount + antiAirCount;
                final boolean assignAntiArmor = !assignSniper && !assignDefJavelin && !assignAntiAir && antiArmorCount > 0
                        && specialRolesAssigned < sniperCount + javelinCount + antiAirCount + antiArmorCount;
                if (assignSniper || assignDefJavelin || assignAntiAir || assignAntiArmor) {
                    specialRolesAssigned++;
                }

                PENDING_MATCH_SPAWNS.add(() -> {
                    Entity created = type.create(level);
                    if (!(created instanceof AbstractUnit unit)) return;
                    int column = unitIndex % 8;
                    int row = unitIndex / 8;
                    BlockPos near = teamSpawn.blockPosition().offset((column - 3) * 8, 0, (row - 1) * 8);
                    BlockPos position;
                    if (spawnArea != null && mode == Mode.BREAKTHROUGH) {
                        double angle = 2.0D * Math.PI * unitIndex / Math.max(1, aiCount);
                        double radius = spawnArea.radius() * 0.6D;
                        BlockPos areaNear = BlockPos.containing(spawnArea.x() + Math.cos(angle) * radius,
                                spawnArea.y(), spawnArea.z() + Math.sin(angle) * radius);
                        position = safeSpawnWithinArea(level, areaNear, spawnArea, unit);
                    } else {
                        position = objSpawn == null
                                ? safeSpawnForEntity(level, near, unit)
                                : safeSpawnInObjectiveZone(level, objSpawn.zone(), unit, near);
                    }
                    if (position == null) {
                        unit.discard();
                        if (objSpawn == null) {
                            LOGGER.warn("No safe match spawn location found for team {}; skipping this unit.", team);
                        } else {
                            LOGGER.warn("No safe spawn found for team {} in sector '{}'; skipping this unit.",
                                    team, objSpawn.zone().label());
                        }
                        return;
                    }
                    unit.moveTo(position.getX() + 0.5D, position.getY(), position.getZ() + 0.5D,
                            teamSpawn.yaw(), teamSpawn.pitch());
                    unit.finalizeSpawn(level, level.getCurrentDifficultyAt(position),
                            MobSpawnType.COMMAND, null, null);
                    MatchFormation.assign(unit, unitIndex, aiCount);
                    if (mode == Mode.BREAKTHROUGH && team == Team.DEFENDERS && defensePosition != null) {
                        BreakthroughDefenderGoal.assign(unit, defensePosition);
                    }
                    // LAGFIX-12: Apply selected team armor kit (Ratnik / Us) on match AI spawn.
                    ArmorPresetRegistry.apply(unit);

                    if (assignSniper) {
                        unit.setMilitaryRole(AbstractUnit.MilitaryRole.SNIPER);
                        unit.setSniper(true);
                        unit.getPersistentData().putBoolean("sem_sniper", true);
                        if (!LoadoutRegistry.equipSniper(unit)) unit.equipRandomGun();
                    } else if (assignDefJavelin) {
                        unit.setMilitaryRole(AbstractUnit.MilitaryRole.ANTI_TANK);
                        unit.setAntiTank(true);
                        unit.setHasJavelin(true);
                        unit.getPersistentData().putBoolean(ANTI_ARMOR_TAG, true);
                        if (!LoadoutRegistry.equipAntiArmor(unit)) unit.equipRandomGun();
                    } else if (assignAntiAir) {
                        unit.setMilitaryRole(AbstractUnit.MilitaryRole.ANTI_AIR);
                        unit.setAntiAir(true);
                        unit.getPersistentData().putBoolean(ANTI_AIR_TAG, true);
                        boolean equipped = LoadoutRegistry.equipAntiAir(unit);
                        if (mode == Mode.BREAKTHROUGH) {
                            unit.setHasJavelin(equipped);
                            if (equipped) {
                                unit.goalSelector.addGoal(0, new AntiAirJavelinGoal(unit));
                            } else {
                                LOGGER.warn("Could not equip a Breakthrough defender with a Javelin; "
                                        + "ensure SuperbWarfare is installed.");
                                unit.equipRandomGun();
                            }
                        } else {
                            unit.setHasJavelin(true);
                            if (!equipped) unit.equipRandomGun();
                        }
                    } else if (assignAntiArmor) {
                        unit.setMilitaryRole(AbstractUnit.MilitaryRole.ANTI_TANK);
                        unit.setAntiTank(true);
                        unit.setHasJavelin(true);
                        unit.getPersistentData().putBoolean(ANTI_ARMOR_TAG, true);
                        if (!LoadoutRegistry.equipAntiArmor(unit)) unit.equipRandomGun();
                    } else {
                        unit.equipRandomGun();
                        LoadoutRegistry.equipOptionalSecondary(unit, unit.getRandom());
                    }

                    if (MilitaryConfig.ENABLE_ANTI_MINE.get() && unit.getVehicle() != null) {
                        unit.setHasAntiMine(true);
                    }

                    unit.setInvulnerable(true);
                    SPAWN_PROTECTIONS.put(unit.getUUID(),
                            new SpawnProtection(unit, server.overworld().getGameTime() + 60L));
                    if (level.addFreshEntity(unit)) MATCH_AI.add(unit.getUUID());
                });
            }
            if (mode == Mode.BREAKTHROUGH) continue;
            // LAGFIX-1: Queue vehicle spawning after this team's units.
            final MatchSetupData.Spawn vehicleSpawn = spawn;
            final MatchSetupData.Spawn vehicleSpawnOverride = setup.vehicleSpawn(team);
            PENDING_MATCH_SPAWNS.add(() -> MatchVehicleSupport.spawnForTeam(
                    server, team, vehicleSpawn, vehicleSpawnOverride, mode,
                    MatchSetupData.get(server).vehicleId(team),
                    MatchSetupData.get(server).objectiveGroundVehicles(team),
                    MatchSetupData.get(server).searchAndDestroyGroundVehicles(team),
                    MatchSetupData.get(server).searchAndDestroyAircraft(team)));
        }
    }

    private static int activePlayerCount(Team team) {
        int count = 0;
        for (UUID playerId : ACTIVE_PLAYERS) {
            if (PLAYER_TEAMS.get(playerId) == team) count++;
        }
        return count;
    }

    private static int activeTeamSize(Team team, MinecraftServer server) {
        int count = activePlayerCount(team);
        for (UUID unitId : MATCH_AI) {
            for (ServerLevel level : server.getAllLevels()) {
                Entity entity = level.getEntity(unitId);
                if (entity instanceof AbstractUnit unit && unit.isAlive() && teamOf(unit) == team) {
                    count++;
                    break;
                }
            }
        }
        return count;
    }

    static EntityType<?> entityTypeFor(Team team) {
        String faction = FACTION_TEAMS.entrySet().stream()
                .filter(entry -> entry.getValue() == team)
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(team == Team.ATTACKERS ? "RU" : "US");
        return switch (faction) {
            case "US" -> ModEntities.USUNIT.get();
            case "PMC" -> ModEntities.PMCUNIT.get();
            default -> ModEntities.RUUNIT.get();
        };
    }

    private static String teamSpawnName(Team team) {
        return team == Team.ATTACKERS ? "attacker" : "defender";
    }

    @Nullable
    private static String restorationAreaFailure(MatchSetupData setup, Mode selected,
                                                  @Nullable MatchSetupData.RestoreArea area) {
        if (area == null) {
            return "Restoration area is incomplete, crosses dimensions, or exceeds "
                    + MatchSetupData.MAX_RESTORE_AREA_COLUMNS
                    + " horizontal columns. Check /df restore status.";
        }
        MatchSetupData.Spawn attacker = setup.spawn("attacker");
        MatchSetupData.Spawn defender = setup.spawn("defender");
        MatchSetupData.Spawn lobby = setup.spawn("lobby");
        if (attacker == null || defender == null || lobby == null) {
            return "Set the lobby, attacker, and defender spawns before starting.";
        }
        if (!area.contains(attacker.dimension(), attacker.blockPosition())) {
            return "The selected restoration area does not contain the attacker spawn. Re-select its corners.";
        }
        if (!area.contains(defender.dimension(), defender.blockPosition())) {
            return "The selected restoration area does not contain the defender spawn. Re-select its corners.";
        }
        if (area.contains(lobby.dimension(), lobby.blockPosition())) {
            return "The lobby spawn is inside the restoration area. Move the lobby outside it with /df setspawn lobby.";
        }
        if (selected == Mode.OBJECTIVE) {
            for (ObjectiveZone zone : setup.objectives()) {
                if (!area.containsXZ(zone.dimension(), zone.minX(), zone.minZ())
                        || zone.maxX() > (double) area.max().getX() + 1.0D
                        || zone.maxZ() > (double) area.max().getZ() + 1.0D) {
                    return "The restoration area does not contain objective sector '" + zone.label()
                            + "'. Expand or re-select the restoration area.";
                }
            }
        } else if (selected == Mode.SEARCH_AND_DESTROY) {
            for (BombSiteZone site : setup.bombSites()) {
                if (!area.containsXZ(site.dimension(), site.centerX(), site.centerZ())) {
                    return "The restoration area does not contain bomb site " + site.label()
                            + ". Expand or re-select the restoration area.";
                }
            }
        } else if (selected == Mode.BREAKTHROUGH) {
            BombSiteZone site = setup.breakthroughBombSite();
            if (site == null || !area.containsXZ(site.dimension(), site.centerX(), site.centerZ())) {
                return "The restoration area does not contain the Breakthrough bomb site.";
            }
            MatchSetupData.SpawnArea aaArea = setup.breakthroughAaArea();
            if (aaArea == null || !areaContainsArea(area, aaArea.dimension(),
                    aaArea.x(), aaArea.z(), aaArea.radius())) {
                return "The restoration area must contain the full Breakthrough anti-air spawn area.";
            }
            MatchSetupData.SpawnArea defenderArea = setup.breakthroughDefenderArea();
            if (defenderArea != null && !areaContainsArea(area, defenderArea.dimension(),
                    defenderArea.x(), defenderArea.z(), defenderArea.radius())) {
                return "The restoration area must contain the full Breakthrough defender spawn area.";
            }
        }
        return null;
    }

    private static boolean areaContainsArea(MatchSetupData.RestoreArea area,
                                            ResourceKey<Level> dimension,
                                            double x, double z, double radius) {
        return area.containsXZ(dimension, x - radius, z - radius)
                && area.containsXZ(dimension, x + radius, z + radius);
    }

    public record StartResult(boolean started, String message) { }

    private static void despawnMatchAi(MinecraftServer server) {
        MatchVehicleSupport.despawn(server);
        for (UUID id : MATCH_AI) {
            for (ServerLevel level : server.getAllLevels()) {
                Entity entity = level.getEntity(id);
                if (entity != null) {
                    entity.discard();
                    break;
                }
            }
        }
        MATCH_AI.clear();
    }

    private static void returnPlayersToLobby(MinecraftServer server) {
        ACTIVE_PLAYERS.clear();
        MatchSetupData.Spawn lobby = MatchSetupData.get(server).spawn("lobby");
        if (lobby == null) return;
        ServerLevel destination = server.getLevel(lobby.dimension());
        if (destination == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (PLAYER_TEAMS.containsKey(player.getUUID())) player.setGameMode(GameType.SURVIVAL);
            player.setCamera(player);
            player.setInvisible(false);
            player.setNoGravity(false);
            player.setInvulnerable(false);
            player.teleportTo(destination, lobby.x(), lobby.y(), lobby.z(), lobby.yaw(), lobby.pitch());
        }
    }

    public static void playerLoggedOut(UUID playerId) {
        if (pendingPreparation != null) {
            pendingPreparation.players.remove(playerId);
            pendingPreparation.pendingDeployment.remove(playerId);
            pendingPreparation.deployedPlayers.remove(playerId);
            pendingPreparation.awaitingClient.remove(playerId);
        }
        ACTIVE_PLAYERS.remove(playerId);
        PLAYER_RESPAWNS.remove(playerId);
        OBJECTIVE_PLAYER_RESPAWNS.remove(playerId);
        PLAYER_PROTECTIONS.remove(playerId);
        PLAYER_LOCKS.remove(playerId);
    }

    private static void clearVisceral(MinecraftServer server) {
        net.nekoyuni.SimpleEnemyMod.compat.visceral.VisceralCompat.clearGore(server);
    }

    private static void clearDroppedItems(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            List<ItemEntity> items = new ArrayList<>();
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ItemEntity item) items.add(item);
            }
            for (ItemEntity item : items) item.discard();
        }
    }

    public static boolean setPendingSectorPosition(int index, ServerLevel level, BlockPos position) {
        MatchSetupData.get(level.getServer()).setPendingPosition(index, level.dimension(),
                position.getX(), position.getZ());
        sync(level.getServer());
        return true;
    }

    public static boolean addPendingSector(String name, MinecraftServer server) {
        return addObjective(name, server);
    }

    public static void onDeath(Entity victim, @Nullable Entity attacker, MinecraftServer server) {
        if (mode == Mode.OFF || winner != null) return;
        RecentAttacker recent = RECENT_ATTACKERS.remove(victim.getUUID());
        long now = server.overworld().getGameTime();
        if ((attacker == null || teamOf(attacker) == null) && recent != null
                && now - recent.tick <= 200L) {
            attacker = recent.attacker;
        }
        Team victimTeam = teamOf(victim);
        Team attackerTeam = attacker == null ? null : teamOf(attacker);
        if (victim instanceof AbstractUnit) MatchVehicleSupport.forgetUnit(victim.getUUID());
        if (victimTeam != null && attackerTeam != null && victimTeam != attackerTeam) {
            if (mode == Mode.TDM) {
                if (attackerTeam == Team.ATTACKERS) attackerScore++;
                else defenderScore++;
                if (attackerScore >= killLimit) {
                    end(server, Team.ATTACKERS);
                    return;
                }
                if (defenderScore >= killLimit) {
                    end(server, Team.DEFENDERS);
                    return;
                }
            }
        }
        if (mode == Mode.OBJECTIVE && victimTeam == Team.ATTACKERS) {
            attackerTickets = Math.max(0, attackerTickets - 1);
            if (attackerTickets == 0) {
                end(server, Team.DEFENDERS);
                return;
            }
        }

        if (mode != Mode.SEARCH_AND_DESTROY && mode != Mode.BREAKTHROUGH && victim instanceof AbstractUnit unit
                && victim.level() instanceof ServerLevel level) {
            Team team = teamOf(unit);
            if (team != null) {
                DOWNED_MARKERS.put(unit.getUUID(), new DownedMarker(level.dimension().location().toString(),
                        unit.position(), team, now + RESPAWN_TICKS));
            }
            AI_RESPAWNS.add(new AiRespawn(level, unit.getType(), unit.position(), unit.getYRot(),
                    unit.getXRot(), team, now + RESPAWN_TICKS,
                    MatchFormation.slot(unit), MatchFormation.size(unit),
                    isAntiArmorUnit(unit), isAntiAirUnit(unit)));
        } else if (mode == Mode.OBJECTIVE && victim instanceof ServerPlayer player && victimTeam != null) {
            long deadline = now + OBJECTIVE_KIA_TICKS;
            OBJECTIVE_PLAYER_RESPAWNS.put(player.getUUID(),
                    new ObjectivePlayerRespawn(deadline, player.serverLevel().dimension(),
                            player.position(), player.gameMode.getGameModeForPlayer()));
            player.setHealth(player.getMaxHealth());
            player.setGameMode(GameType.SPECTATOR);
            player.setCamera(player);
            player.setInvisible(true);
            player.setNoGravity(true);
            player.setInvulnerable(true);
            ModNetworking.sendToPlayer(new PacketKiaState(true, (int) (OBJECTIVE_KIA_TICKS / 20L),
                    player.getId(), false), player);
        } else if (mode != Mode.SEARCH_AND_DESTROY && mode != Mode.BREAKTHROUGH
                && victim instanceof ServerPlayer player) {
            PLAYER_RESPAWNS.put(player.getUUID(), now + RESPAWN_TICKS);
        }
        if (mode == Mode.SEARCH_AND_DESTROY
                || mode == Mode.BREAKTHROUGH && SearchAndDestroyManager.isBreakthroughRound()) {
            SearchAndDestroyManager.onDeath(victim, attacker, server);
        }
        sync(server);
    }

    public static void recordHit(Entity victim, @Nullable Entity attacker, MinecraftServer server) {
        if (!isActive() || attacker == null || attacker == victim || teamOf(attacker) == null) return;
        RECENT_ATTACKERS.put(victim.getUUID(),
                new RecentAttacker(attacker, server.overworld().getGameTime()));
    }

    public static void onPlayerRespawn(ServerPlayer player, MinecraftServer server) {
        if (!isActive() || mode == Mode.SEARCH_AND_DESTROY) {
            PLAYER_RESPAWNS.remove(player.getUUID());
            return;
        }
        LoadoutRegistry.equipPlayerLoadout(player, player.getRandom());
        Long deadline = PLAYER_RESPAWNS.get(player.getUUID());
        long now = server.overworld().getGameTime();
        Team team = teamOf(player);
        MatchSetupData.Spawn savedSpawn = team == null ? null
                : MatchSetupData.get(server).spawn(teamSpawnName(team));
        SpawnPoint spawn = team == null ? null : SPAWNS.get(team);
        ObjectiveRespawn objectiveSpawn = mode == Mode.OBJECTIVE && team != null
                ? objectiveRespawn(server, team, player.serverLevel().dimension(), player.position()) : null;
        ServerLevel destination = objectiveSpawn != null ? objectiveSpawn.level()
                : savedSpawn != null ? server.getLevel(savedSpawn.dimension())
                : spawn == null ? player.serverLevel() : server.getLevel(spawn.dimension);
        if (destination == null) destination = player.serverLevel();
        BlockPos near = objectiveSpawn != null ? objectiveSpawn.position()
                : savedSpawn != null ? savedSpawn.blockPosition()
                : spawn == null ? BlockPos.containing(player.position()) : spawn.position;
        BlockPos pos = objectiveSpawn != null && objectiveSpawn.zone() != null
                ? safeSpawnInObjectiveZone(destination, objectiveSpawn.zone(), player, near)
                : safeSpawnForEntity(destination, near, player);
        if (pos == null) {
            LOGGER.warn("No safe respawn found for {}; leaving the player at their current position.",
                    player.getGameProfile().getName());
            return;
        }
        player.teleportTo(destination, pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D,
                savedSpawn != null ? savedSpawn.yaw() : player.getYRot(),
                savedSpawn != null ? savedSpawn.pitch() : player.getXRot());

        if (deadline == null || deadline <= now) {
            PLAYER_RESPAWNS.remove(player.getUUID());
            player.setInvulnerable(true);
            PLAYER_PROTECTIONS.put(player.getUUID(), now + 60L);
            return;
        }
        player.setInvulnerable(true);
        player.setInvisible(true);
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        PLAYER_LOCKS.put(player.getUUID(), new RespawnLock(destination.dimension(), player.position(),
                player.getYRot(), player.getXRot()));
    }

    public static void tick(MinecraftServer server) {
        MatchVehiclePathRecorder.tick(server);
        long now = server.overworld().getGameTime();
        if (pendingRoundWinner != null) {
            Team roundWinner = pendingRoundWinner;
            pendingRoundWinner = null;
            if (mode == Mode.SEARCH_AND_DESTROY) resolveSearchAndDestroyRound(server, roundWinner);
        }
        if (pendingRoundResetTick >= 0L && now >= pendingRoundResetTick) {
            pendingRoundResetTick = -1L;
            net.nekoyuni.SimpleEnemyMod.compat.visceral.VisceralCompat.resetMatchState(server);
        }
        if (mode == Mode.OFF) ArenaRestorationManager.retryFailedRestore(server, now);
        if (mode == Mode.OFF || winner != null) return;
        if (pendingPreparation != null) {
            tickMatchPreparation(server, now);
            return;
        }
        // LAGFIX-1: Drain staggered match spawns at a bounded rate and hold round clock until done.
        if (!PENDING_MATCH_SPAWNS.isEmpty()) {
            if (mode == Mode.SEARCH_AND_DESTROY) {
                SearchAndDestroyManager.holdRoundClockForMatchPreparation();
            }
            for (int i = 0; i < SPAWNS_PER_TICK && !PENDING_MATCH_SPAWNS.isEmpty(); i++) {
                PENDING_MATCH_SPAWNS.poll().run();
            }
        }
        MatchVehicleSupport.tick(server, MATCH_AI);
        if (mode == Mode.BREAKTHROUGH
                && (BreakthroughManager.phase() != BreakthroughManager.Phase.PRE_ROUND
                || PENDING_MATCH_SPAWNS.isEmpty())) {
            BreakthroughManager.tick(server);
            if (mode == Mode.OFF) return;
        }
        RECENT_ATTACKERS.entrySet().removeIf(entry -> now - entry.getValue().tick > 200L);
        DOWNED_MARKERS.entrySet().removeIf(entry -> now >= entry.getValue().deadline);
        if (mode == Mode.SEARCH_AND_DESTROY && SearchAndDestroyManager.isPreRoundFreeze()) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (!PLAYER_TEAMS.containsKey(player.getUUID())
                        || SearchAndDestroyManager.isEliminated(player)) continue;
                if (!ACTIVE_PLAYERS.contains(player.getUUID())
                        || player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR
                        || player.getCamera() != player) {
                    deployPlayer(player);
                }
            }
        }
        if (now % 20L == 0L) {
            LoadoutRegistry.enforceMatchRestrictions(server);
        }

        Iterator<Map.Entry<UUID, SpawnProtection>> protectionIterator = SPAWN_PROTECTIONS.entrySet().iterator();
        while (protectionIterator.hasNext()) {
            SpawnProtection protection = protectionIterator.next().getValue();
            if (now >= protection.deadline) {
                if (protection.unit.isAlive()) protection.unit.setInvulnerable(false);
                protectionIterator.remove();
            }
        }

        ListIterator<AiRespawn> respawns = AI_RESPAWNS.listIterator();
        while (respawns.hasNext()) {
            AiRespawn respawn = respawns.next();
            if (now < respawn.deadline) continue;
            Entity created = respawn.type.create(respawn.level);
            if (!(created instanceof AbstractUnit unit)) {
                respawns.remove();
                continue;
            }
            MatchSetupData.Spawn savedSpawn = respawn.team == null ? null
                    : MatchSetupData.get(server).spawn(teamSpawnName(respawn.team));
            ObjectiveRespawn objectiveSpawn = mode == Mode.OBJECTIVE && respawn.team != null
                    ? objectiveRespawn(server, respawn.team, respawn.level.dimension(), respawn.position)
                    : null;
            ServerLevel spawnLevel = objectiveSpawn != null ? objectiveSpawn.level()
                    : savedSpawn == null ? respawn.level : server.getLevel(savedSpawn.dimension());
            if (spawnLevel == null) spawnLevel = respawn.level;
            BlockPos near = objectiveSpawn != null ? objectiveSpawn.position()
                    : savedSpawn == null ? BlockPos.containing(respawn.position) : savedSpawn.blockPosition();
            BlockPos pos = objectiveSpawn != null && objectiveSpawn.zone() != null
                    ? safeSpawnInObjectiveZone(spawnLevel, objectiveSpawn.zone(), unit, near)
                    : safeSpawnForEntity(spawnLevel, near, unit);
            if (pos == null) {
                unit.discard();
                LOGGER.warn("No safe respawn found for {} on team {}; retrying in 5 seconds.",
                        respawn.type, respawn.team);
                respawns.set(new AiRespawn(respawn.level, respawn.type, respawn.position,
                        respawn.yaw, respawn.pitch, respawn.team, now + 100L,
                        respawn.formationSlot, respawn.formationSize, respawn.antiArmor, respawn.antiAir));
                continue;
            }
            unit.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D,
                    savedSpawn == null ? respawn.yaw : savedSpawn.yaw(),
                    savedSpawn == null ? respawn.pitch : savedSpawn.pitch());
            unit.finalizeSpawn(spawnLevel, spawnLevel.getCurrentDifficultyAt(pos), MobSpawnType.TRIGGERED, null, null);
            MatchFormation.assign(unit, respawn.formationSlot, respawn.formationSize);
            unit.equipRandomGun();
            LoadoutRegistry.equipOptionalSecondary(unit, unit.getRandom());
            if (respawn.antiAir) {
                unit.getPersistentData().putBoolean(ANTI_AIR_TAG, true);
                if (!LoadoutRegistry.equipAntiAir(unit)) unit.equipRandomGun();
            } else if (respawn.antiArmor) {
                unit.getPersistentData().putBoolean(ANTI_ARMOR_TAG, true);
                if (!LoadoutRegistry.equipAntiArmor(unit)) unit.equipRandomGun();
            }
            unit.setInvulnerable(true);
            SPAWN_PROTECTIONS.put(unit.getUUID(), new SpawnProtection(unit, now + 60L));
            if (spawnLevel.addFreshEntity(unit)) {
                MATCH_AI.add(unit.getUUID());
                respawns.remove();
            } else {
                unit.discard();
                LOGGER.warn("World rejected respawning match unit {} for team {}; retrying in 5 seconds.",
                        respawn.type, respawn.team);
                respawns.set(new AiRespawn(respawn.level, respawn.type, respawn.position,
                        respawn.yaw, respawn.pitch, respawn.team, now + 100L,
                        respawn.formationSlot, respawn.formationSize, respawn.antiArmor, respawn.antiAir));
            }
        }

        Iterator<Map.Entry<UUID, ObjectivePlayerRespawn>> objectivePlayers =
                OBJECTIVE_PLAYER_RESPAWNS.entrySet().iterator();
        while (objectivePlayers.hasNext()) {
            Map.Entry<UUID, ObjectivePlayerRespawn> entry = objectivePlayers.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                objectivePlayers.remove();
                continue;
            }
            ObjectivePlayerRespawn respawn = entry.getValue();
            long remaining = respawn.deadline() - now;
            if (remaining > 0) {
                player.setGameMode(GameType.SPECTATOR);
                player.setHealth(player.getMaxHealth());
                player.setInvisible(true);
                player.setNoGravity(true);
                player.setInvulnerable(true);
                player.setDeltaMovement(Vec3.ZERO);
                if (now % 20L == 0L) {
                    ModNetworking.sendToPlayer(new PacketKiaState(true,
                            (int) Math.ceil(remaining / 20.0D), player.getId(), false), player);
                }
                continue;
            }
            Team team = PLAYER_TEAMS.get(player.getUUID());
            ObjectiveRespawn destination = team == null ? null
                    : objectiveRespawn(server, team, respawn.dimension(), respawn.position());
            if (destination != null) {
                BlockPos safe = destination.zone() == null
                        ? safeSpawnForEntity(destination.level(), destination.position(), player)
                        : safeSpawnInObjectiveZone(destination.level(), destination.zone(), player);
                if (safe != null) {
                    player.teleportTo(destination.level(), safe.getX() + 0.5D, safe.getY(),
                            safe.getZ() + 0.5D, player.getYRot(), player.getXRot());
                } else {
                    LOGGER.warn("No safe objective-sector respawn found for {}; leaving the player in place.",
                            player.getGameProfile().getName());
                }
            }
            player.setGameMode(respawn.previousGameMode());
            player.setHealth(player.getMaxHealth());
            player.setInvisible(false);
            player.setNoGravity(false);
            player.setDeltaMovement(Vec3.ZERO);
            player.setInvulnerable(true);
            PLAYER_PROTECTIONS.put(player.getUUID(), now + 60L);
            ModNetworking.sendToPlayer(new PacketKiaState(false, 0, player.getId(), false), player);
            objectivePlayers.remove();
        }

        Iterator<Map.Entry<UUID, Long>> players = PLAYER_RESPAWNS.entrySet().iterator();
        while (players.hasNext()) {
            Map.Entry<UUID, Long> entry = players.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (now < entry.getValue()) {
                if (player != null && player.isAlive()) {
                    player.setInvulnerable(true);
                    player.setInvisible(true);
                    player.setNoGravity(true);
                    player.setDeltaMovement(Vec3.ZERO);
                    RespawnLock lock = PLAYER_LOCKS.get(player.getUUID());
                    if (lock != null) {
                        ServerLevel lockLevel = server.getLevel(lock.dimension);
                        if (lockLevel != null) {
                            player.teleportTo(lockLevel, lock.position.x, lock.position.y, lock.position.z,
                                    lock.yaw, lock.pitch);
                        }
                    }
                }
            } else {
                if (player != null) {
                    player.setInvulnerable(true);
                    player.setInvisible(false);
                    player.setNoGravity(false);
                    player.setDeltaMovement(Vec3.ZERO);
                    PLAYER_PROTECTIONS.put(player.getUUID(), now + 60L);
                }
                PLAYER_LOCKS.remove(entry.getKey());
                players.remove();
            }
        }

        Iterator<Map.Entry<UUID, Long>> protectionPlayers = PLAYER_PROTECTIONS.entrySet().iterator();
        while (protectionPlayers.hasNext()) {
            Map.Entry<UUID, Long> entry = protectionPlayers.next();
            if (now < entry.getValue()) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) player.setInvulnerable(false);
            protectionPlayers.remove();
        }

        if (mode == Mode.OBJECTIVE) tickCapture(server);
        if (mode == Mode.SEARCH_AND_DESTROY) {
            SearchAndDestroyManager.clearInvalidUnitTargets(server);
            SearchAndDestroyManager.tick(server);
        }
        if (now - lastHudSyncTick >= 10L) {
            lastHudSyncTick = now;
            sync(server);
        }
    }

    private static void tickCapture(MinecraftServer server) {
        if (OBJECTIVES.isEmpty()) return;
        if (server.overworld().getGameTime() % 5L != 0L) return;
        if (activeSectorIndex >= OBJECTIVES.size()) {
            end(server, Team.ATTACKERS);
            return;
        }
        for (int index = 0; index < OBJECTIVES.size(); index++) {
            ObjectiveZone zone = OBJECTIVES.get(index);
            ServerLevel level = server.getLevel(zone.dimension());
            if (level == null) continue;
            int attackers = 0;
            int defenders = 0;
            AABB sectorBounds = new AABB(zone.minX(), level.getMinBuildHeight(), zone.minZ(),
                    zone.maxX(), level.getMaxBuildHeight(), zone.maxZ());
            for (Entity entity : level.getEntitiesOfClass(
                    net.minecraft.world.entity.LivingEntity.class, sectorBounds)) {
                if (!entity.isAlive() || !zone.contains(entity)) continue;
                if (!(entity instanceof AbstractUnit || entity instanceof Player)) continue;
                Team team = teamOf(entity);
                if (team == Team.ATTACKERS) attackers++;
                else if (team == Team.DEFENDERS) defenders++;
            }
            if (attackers == defenders) continue;
            int multiplier = Math.min(MatchConfig.OBJECTIVE_MAX_CAPTURE_MULTIPLIER.get(),
                    Math.abs(attackers - defenders));
            int delta = multiplier * MatchConfig.OBJECTIVE_BASE_CAPTURE_RATE.get() * 5;
            int previous = zone.progress();
            int next = Math.max(-100, Math.min(100,
                    previous + (attackers > defenders ? delta : -delta)));
            zone.setProgress(next);
            if (previous < 100 && next == 100) {
                attackerTickets = Math.min(MAX_TICKETS, attackerTickets + CAPTURE_TICKET_BONUS);
            }
        }
        activeSectorIndex = 0;
        while (activeSectorIndex < OBJECTIVES.size()
                && OBJECTIVES.get(activeSectorIndex).progress() == 100) activeSectorIndex++;
        if (activeSectorIndex == OBJECTIVES.size()) end(server, Team.ATTACKERS);
    }

    private static BlockPos safeSpawnForEntity(ServerLevel level, BlockPos near, Entity entity) {
        for (int radius = 0; radius <= MAX_SAFE_SPAWN_RADIUS; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = near.getX() + dx;
                    int z = near.getZ() + dz;
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    BlockPos candidate = new BlockPos(x, y, z);
                    if (isSafeSpawnForEntity(level, candidate, entity)) return candidate;
                }
            }
        }
        return null;
    }

    @Nullable
    private static BlockPos safeSpawnWithinArea(ServerLevel level, BlockPos near,
                                                MatchSetupData.SpawnArea area, Entity entity) {
        int searchRadius = Math.min(MAX_SAFE_SPAWN_RADIUS, (int) Math.ceil(area.radius()));
        for (int radius = 0; radius <= searchRadius; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = near.getX() + dx;
                    int z = near.getZ() + dz;
                    double offsetX = x + 0.5D - area.x();
                    double offsetZ = z + 0.5D - area.z();
                    if (offsetX * offsetX + offsetZ * offsetZ > area.radius() * area.radius()) continue;
                    if (!level.hasChunkAt(new BlockPos(x, level.getMinBuildHeight(), z))) continue;
                    BlockPos candidate = new BlockPos(x,
                            level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                    if (isSafeSpawnForEntity(level, candidate, entity)) return candidate;
                }
            }
        }
        return null;
    }

    private static BlockPos safeSpawnForPlayer(ServerLevel level, BlockPos near, ServerPlayer player) {
        BlockPos normal = safeSpawnForEntity(level, near, player);
        if (normal != null) return normal;
        for (int radius = 0; radius <= MAX_SAFE_SPAWN_RADIUS; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = near.getX() + dx;
                    int z = near.getZ() + dz;
                    if (!level.hasChunkAt(new BlockPos(x, level.getMinBuildHeight(), z))) continue;
                    BlockPos candidate = new BlockPos(x,
                            level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
                    if (hasCollisionFreePlayerSpawn(level, candidate, player)) return candidate;
                }
            }
        }
        return null;
    }

    private static boolean hasCollisionFreePlayerSpawn(ServerLevel level, BlockPos position,
                                                        ServerPlayer player) {
        if (!level.isInWorldBounds(position) || position.getY() >= level.getMaxBuildHeight()
                || level.getBlockState(position.below()).getCollisionShape(level, position.below()).isEmpty()
                || !level.getFluidState(position).isEmpty()
                || !level.getFluidState(position.above()).isEmpty()) return false;
        var box = player.getBoundingBox().move(position.getX() + 0.5D - player.getX(),
                position.getY() - player.getY(), position.getZ() + 0.5D - player.getZ());
        return level.noCollision(player, box);
    }

    @Nullable
    private static BlockPos safeSpawnInObjectiveZone(ServerLevel level, ObjectiveZone zone, Entity entity) {
        return safeSpawnInObjectiveZone(level, zone, entity, zone.center());
    }

    @Nullable
    private static BlockPos safeSpawnInObjectiveZone(ServerLevel level, ObjectiveZone zone, Entity entity,
                                                      BlockPos near) {
        if (!zone.dimension().equals(level.dimension())) return null;
        for (int radius = 0; radius <= MAX_SAFE_SPAWN_RADIUS; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = near.getX() + dx;
                    int z = near.getZ() + dz;
                    double centerX = x + 0.5D;
                    double centerZ = z + 0.5D;
                    if (centerX < zone.minX() || centerX >= zone.maxX()
                            || centerZ < zone.minZ() || centerZ >= zone.maxZ()) continue;
                    BlockPos candidate = new BlockPos(x,
                            level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                    if (isSafeSpawnForEntity(level, candidate, entity)) return candidate;
                }
            }
        }
        return null;
    }

    private static boolean isSafeSpawnForEntity(ServerLevel level, BlockPos position, Entity entity) {
        if (!level.isInWorldBounds(position) || position.getY() >= level.getMaxBuildHeight()
                || !level.getBlockState(position.below()).isSolidRender(level, position.below())
                || !level.getBlockState(position).isAir()
                || !level.getBlockState(position.above()).isAir()) return false;
        double x = position.getX() + 0.5D;
        double y = position.getY();
        double z = position.getZ() + 0.5D;
        var box = entity.getBoundingBox().move(x - entity.getX(), y - entity.getY(), z - entity.getZ());
        return level.noCollision(entity, box)
                && level.getEntities(entity, box.inflate(3.0D, 0.5D, 3.0D),
                other -> other.isAlive() && !other.isSpectator()).isEmpty();
    }

    @Nullable
    private static ObjectiveRespawn objectiveRespawn(MinecraftServer server, Team team,
                                                     net.minecraft.resources.ResourceKey<Level> preferredDimension,
                                                     Vec3 origin) {
        List<ObjectiveZone> owned = OBJECTIVES.stream()
                .filter(zone -> (zone.progress() >= 100 && team == Team.ATTACKERS)
                        || (zone.progress() <= -100 && team == Team.DEFENDERS))
                .toList();
        List<ObjectiveZone> candidates = owned.isEmpty() ? OBJECTIVES : owned;
        boolean hasPreferredDimension = candidates.stream()
                .anyMatch(zone -> zone.dimension().equals(preferredDimension));
        
        // Sort by: vital first, then priority (highest first), then distance
        candidates.sort((a, b) -> {
            if (a.isVital() != b.isVital()) return a.isVital() ? -1 : 1;
            if (a.priority() != b.priority()) return Integer.compare(b.priority(), a.priority());
            double dxA = (a.minX() + a.maxX()) * 0.5D - origin.x;
            double dzA = (a.minZ() + a.maxZ()) * 0.5D - origin.z;
            double distA = dxA * dxA + dzA * dzA;
            double dxB = (b.minX() + b.maxX()) * 0.5D - origin.x;
            double dzB = (b.minZ() + b.maxZ()) * 0.5D - origin.z;
            double distB = dxB * dxB + dzB * dzB;
            return Double.compare(distA, distB);
        });
        
        for (ObjectiveZone zone : candidates) {
            if (hasPreferredDimension && !zone.dimension().equals(preferredDimension)) continue;
            ServerLevel level = server.getLevel(zone.dimension());
            if (level != null) {
                BlockPos center = zone.center();
                return new ObjectiveRespawn(level,
                        level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center), zone);
            }
        }
        MatchSetupData.Spawn teamSpawn = MatchSetupData.get(server).spawn(teamSpawnName(team));
        if (teamSpawn == null) return null;
        ServerLevel level = server.getLevel(teamSpawn.dimension());
        return level == null ? null : new ObjectiveRespawn(level, teamSpawn.blockPosition(), null);
    }

    @Nullable
    private static ObjectiveRespawn initialDefenderObjectiveSpawn(MinecraftServer server) {
        MatchSetupData.Spawn attackerSpawn = MatchSetupData.get(server).spawn("attacker");
        if (attackerSpawn == null) return null;
        return objectiveRespawn(server, Team.DEFENDERS, attackerSpawn.dimension(),
                new Vec3(attackerSpawn.x(), attackerSpawn.y(), attackerSpawn.z()));
    }

    public static boolean isDestructiveWeaponsAllowed() {
        return mode == Mode.OBJECTIVE && allowDestructiveWeapons;
    }

    public static boolean canUseDestructiveWeapons() {
        return isDestructiveWeaponsAllowed();
    }

    public static boolean isWeaponAllowed(String itemId) {
        return isWeaponAllowed(itemId, null);
    }

    public static boolean isWeaponAllowed(String itemId, @Nullable Entity user) {
        if (itemId.equals("tacz:m320")) return false;
        if (itemId.equals("tacz:rpg7") && isAntiArmorUnit(user)) return true;
        boolean configurableDestructive = itemId.equals("tacz:rpg7")
                || itemId.equals("tacz:minigun");
        return !configurableDestructive || !isActive() || isDestructiveWeaponsAllowed();
    }

    public static boolean isActive() {
        return mode != Mode.OFF && winner == null;
    }

    public static boolean isTdmActive() {
        return isActive() && mode == Mode.TDM;
    }

    public static Mode mode() {
        return mode;
    }

    public static int searchAndDestroyRound() {
        return mode == Mode.SEARCH_AND_DESTROY ? searchAndDestroyRound : 0;
    }

    public static int activeSectorIndex() {
        return mode == Mode.OBJECTIVE ? activeSectorIndex : -1;
    }

    @Nullable
    public static ObjectiveZone activeSector() {
        return mode == Mode.OBJECTIVE && activeSectorIndex < OBJECTIVES.size()
                ? OBJECTIVES.get(activeSectorIndex) : null;
    }

    public static List<ObjectiveZone> objectives() {
        return List.copyOf(OBJECTIVES);
    }

    @Nullable
    public static ObjectiveZone mostContestedSector(MinecraftServer server) {
        // LAGFIX-4: Return cached result if within 20 ticks.
        long now = server.overworld().getGameTime();
        if (cachedContestedSectorTick >= 0L && now - cachedContestedSectorTick < 20L) {
            return cachedContestedSector;
        }
        ObjectiveZone mostContested = null;
        int highestCount = 0;
        for (ObjectiveZone zone : OBJECTIVES) {
            ServerLevel level = server.getLevel(zone.dimension());
            if (level == null) continue;
            int count = 0;
            for (Entity entity : level.getAllEntities()) {
                if (!entity.isAlive() || !zone.contains(entity)
                        || !(entity instanceof AbstractUnit || entity instanceof Player)
                        || teamOf(entity) == null) continue;
                count++;
            }
            if (count > highestCount) {
                highestCount = count;
                mostContested = zone;
            }
        }
        cachedContestedSector = mostContested == null ? activeSector() : mostContested;
        cachedContestedSectorTick = now;
        return cachedContestedSector;
    }

    public static String status() {
        if (mode == Mode.OFF) return winner == null ? "No active match." : "Match ended: " + winner;
        if (mode == Mode.TDM) return "TDM " + attackerScore + "-" + defenderScore + " (limit " + killLimit + ")";
        if (mode == Mode.BREAKTHROUGH) {
            return "Breakthrough: " + BreakthroughManager.phase().name().replace('_', ' ');
        }
        if (mode == Mode.SEARCH_AND_DESTROY) {
            return "Round " + searchAndDestroyRound + "/" + MAX_SEARCH_AND_DESTROY_ROUNDS
                    + " - " + SearchAndDestroyManager.status()
                    + " (" + attackerScore + "-" + defenderScore + ")";
        }
        String sector = activeSectorIndex < OBJECTIVES.size() ? OBJECTIVES.get(activeSectorIndex).label() : "complete";
        return "Objective: tickets " + attackerTickets + ", sector " + sector + " ("
                + (activeSector() == null ? 100 : activeSector().progress()) + "%)";
    }

    public static String status(MinecraftServer server) {
        return mode == Mode.BREAKTHROUGH ? BreakthroughManager.status(server) : status();
    }

    private static void sync(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ModNetworking.sendToPlayer(statePacket(player), player);
            ModNetworking.sendToPlayer(objectivePacket(server), player);
            ModNetworking.sendToPlayer(vehiclePathsPacket(server), player);
        }
    }

    public static void syncPlayer(ServerPlayer player) {
        ModNetworking.sendToPlayer(statePacket(player), player);
        ModNetworking.sendToPlayer(objectivePacket(player.getServer()), player);
        ModNetworking.sendToPlayer(vehiclePathsPacket(player.getServer()), player);
    }

    private static PacketVehiclePaths vehiclePathsPacket(MinecraftServer server) {
        MatchSetupData setup = MatchSetupData.get(server);
        Map<String, PacketVehiclePaths.VehiclePathData> paths = new LinkedHashMap<>();
        for (MatchManager.Team team : MatchManager.Team.values()) {
            for (var entry : setup.vehiclePaths(team).entrySet()) {
                MatchSetupData.VehiclePath path = entry.getValue();
                paths.put(entry.getKey(), new PacketVehiclePaths.VehiclePathData(
                        path.team(), path.dimension(), path.points()));
            }
        }
        if (setup.breakthroughJetPathDimension() != null && setup.breakthroughJetPath().size() >= 2) {
            paths.put("sem_breakthrough_jet", new PacketVehiclePaths.VehiclePathData(
                    Team.ATTACKERS, setup.breakthroughJetPathDimension(),
                    setup.breakthroughJetPath().stream()
                            .map(point -> BlockPos.containing(point.x(), point.y(), point.z()))
                            .toList()));
        }
        return new PacketVehiclePaths(paths);
    }

    private static PacketObjectiveState objectivePacket(MinecraftServer server) {
        MatchSetupData setup = MatchSetupData.get(server);
        List<ObjectiveZone> zones = OBJECTIVES.isEmpty() ? setup.objectives() : OBJECTIVES;
        List<PacketObjectiveState.Zone> zoneMarkers = zones.stream().limit(128)
                .map(zone -> new PacketObjectiveState.Zone(zone.label(),
                        zone.dimension().location().toString(), zone.minX(), zone.maxX(),
                        zone.minZ(), zone.maxZ(), 0.0D, zone.progress(), zone.isVital(), zone.priority(),
                        zone.sectorPaths()))
                .toList();
        List<PacketObjectiveState.Site> siteMarkers = setup.bombSites().stream()
                .map(site -> new PacketObjectiveState.Site(site.label(),
                        site.dimension().location().toString(), site.centerX(), site.centerY(), site.centerZ()))
                .toList();
        List<PacketObjectiveState.SetupMarker> setupMarkers = new ArrayList<>();
        MatchSetupData.Spawn heliSpawn = setup.breakthroughHeliSpawn();
        if (heliSpawn != null) {
            setupMarkers.add(new PacketObjectiveState.SetupMarker("BT HELI",
                    heliSpawn.dimension().location().toString(), heliSpawn.x(), heliSpawn.y(),
                    heliSpawn.z(), 0.0D));
        }
        MatchSetupData.Spawn jetSpawn = setup.breakthroughJetSpawn();
        if (jetSpawn != null) {
            setupMarkers.add(new PacketObjectiveState.SetupMarker("BT JET",
                    jetSpawn.dimension().location().toString(), jetSpawn.x(), jetSpawn.y(),
                    jetSpawn.z(), 0.0D));
        }
        MatchSetupData.SpawnArea aaArea = setup.breakthroughAaArea();
        if (aaArea != null) {
            setupMarkers.add(new PacketObjectiveState.SetupMarker("BT AA",
                    aaArea.dimension().location().toString(), aaArea.x(), aaArea.y(),
                    aaArea.z(), aaArea.radius()));
        }
        MatchSetupData.SpawnArea defenderArea = setup.breakthroughDefenderArea();
        if (defenderArea != null) {
            setupMarkers.add(new PacketObjectiveState.SetupMarker("BT DEF",
                    defenderArea.dimension().location().toString(), defenderArea.x(), defenderArea.y(),
                    defenderArea.z(), defenderArea.radius()));
        } else {
            MatchSetupData.Spawn defenderSpawn = setup.spawn("defender");
            if (defenderSpawn != null) {
                setupMarkers.add(new PacketObjectiveState.SetupMarker("BT DEF",
                        defenderSpawn.dimension().location().toString(), defenderSpawn.x(), defenderSpawn.y(),
                        defenderSpawn.z(), 24.0D));
            }
        }
        BombSiteZone breakthroughSite = setup.breakthroughBombSite();
        if (breakthroughSite != null) {
            setupMarkers.add(new PacketObjectiveState.SetupMarker("BT SITE",
                    breakthroughSite.dimension().location().toString(), breakthroughSite.centerX(),
                    breakthroughSite.centerY(), breakthroughSite.centerZ(), 0.0D));
        }
        MatchSetupData.PendingPosition first = setup.pos1();
        MatchSetupData.PendingPosition second = setup.pos2();
        return new PacketObjectiveState(zoneMarkers, siteMarkers,
                first == null ? null : new PacketObjectiveState.Pending(
                        first.dimension().location().toString(), first.x(), first.z()),
                second == null ? null : new PacketObjectiveState.Pending(
                        second.dimension().location().toString(), second.x(), second.z()),
                setupMarkers, activeSectorIndex());
    }

    private static PacketMatchState statePacket(ServerPlayer player) {
        String sector = mode == Mode.SEARCH_AND_DESTROY ? SearchAndDestroyManager.status()
                : mode == Mode.BREAKTHROUGH && SearchAndDestroyManager.isPlanted() ? "BOMB PLANTED"
                : mode == Mode.BREAKTHROUGH ? BreakthroughManager.phase().name().replace('_', ' ')
                : activeSectorIndex < OBJECTIVES.size() ? OBJECTIVES.get(activeSectorIndex).label() : "";
        List<PacketMatchState.Marker> markers = new ArrayList<>();
        List<Integer> friendlyEntityIds = new ArrayList<>();
        Team playerTeam = teamOf(player);
        if (isActive() && playerTeam != null) {
            for (AbstractUnit unit : player.level().getEntitiesOfClass(AbstractUnit.class,
                    player.getBoundingBox().inflate(128.0D))) {
                if (teamOf(unit) == playerTeam) {
                    friendlyEntityIds.add(unit.getId());
                    if (friendlyEntityIds.size() == 512) break;
                }
            }
            for (ServerPlayer teammate : player.serverLevel().players()) {
                if (teammate != player && teamOf(teammate) == playerTeam
                        && teammate.distanceToSqr(player) <= 128.0D * 128.0D) {
                    friendlyEntityIds.add(teammate.getId());
                    if (friendlyEntityIds.size() == 512) break;
                }
            }
            for (DownedMarker marker : DOWNED_MARKERS.values()) {
                if (marker.team == playerTeam && player.level().dimension().location().toString()
                        .equals(marker.dimension) && player.position().distanceToSqr(marker.position) <= 128.0D * 128.0D) {
                    markers.add(new PacketMatchState.Marker(marker.dimension, marker.position.x,
                            marker.position.y, marker.position.z));
                    if (markers.size() == 128) break;
                }
            }
        }
        int aliveAttackers = mode == Mode.SEARCH_AND_DESTROY
                ? SearchAndDestroyManager.countLiving(Team.ATTACKERS, player.getServer()) : 0;
        int aliveDefenders = mode == Mode.SEARCH_AND_DESTROY
                ? SearchAndDestroyManager.countLiving(Team.DEFENDERS, player.getServer()) : 0;
        return new PacketMatchState(mode.ordinal(), MatchSetupData.get(player.getServer()).configuredMode(),
                searchAndDestroyRound(), attackerScore, defenderScore,
                aliveAttackers, aliveDefenders, attackerTickets, sector,
                activeSector() == null ? 0 : activeSector().progress(), 100,
                winner == null ? -1 : winner.ordinal(),
                markers, friendlyEntityIds, isActive() && playerTeam != null,
                playerTeam == null ? -1 : playerTeam.ordinal(),
                mode == Mode.BREAKTHROUGH ? BreakthroughManager.attackSecondsRemaining(player.getServer()) : 0);
    }

    private record SpawnPoint(net.minecraft.resources.ResourceKey<Level> dimension, BlockPos position,
                              float yaw, float pitch) { }
    private record AiRespawn(ServerLevel level, EntityType<?> type, Vec3 position, float yaw, float pitch,
                             @Nullable Team team, long deadline, int formationSlot, int formationSize,
                             boolean antiArmor, boolean antiAir) { }
    private record ObjectivePlayerRespawn(long deadline, net.minecraft.resources.ResourceKey<Level> dimension,
                                          Vec3 position, GameType previousGameMode) { }
    private record ObjectiveRespawn(ServerLevel level, BlockPos position, @Nullable ObjectiveZone zone) { }
    private record SpawnProtection(AbstractUnit unit, long deadline) { }
    private record RecentAttacker(Entity attacker, long tick) { }
    private record DownedMarker(String dimension, Vec3 position, Team team, long deadline) { }
    private record RespawnLock(net.minecraft.resources.ResourceKey<Level> dimension, Vec3 position,
                               float yaw, float pitch) { }
    private record ChunkTarget(ResourceKey<Level> dimension, int x, int z) { }

    private static final class PendingMatchPreparation {
        private final long token;
        private final long deadline;
        private final List<ChunkTarget> chunks = new ArrayList<>();
        private final Set<UUID> players = new java.util.HashSet<>();
        private final Set<UUID> pendingDeployment = new java.util.HashSet<>();
        private final Set<UUID> deployedPlayers = new java.util.HashSet<>();
        private final Set<UUID> awaitingClient = new java.util.HashSet<>();
        private int nextChunk;
        private long clientReadyDeadline = -1L;

        private PendingMatchPreparation(long token, long deadline) {
            this.token = token;
            this.deadline = deadline;
        }
    }
}
