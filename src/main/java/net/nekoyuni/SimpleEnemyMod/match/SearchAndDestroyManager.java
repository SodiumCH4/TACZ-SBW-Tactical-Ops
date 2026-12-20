package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.compat.visceral.VisceralCompat;
import net.nekoyuni.SimpleEnemyMod.entity.ai.awareness.TacticalCalloutManager;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.network.ModNetworking;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketKiaState;
import net.nekoyuni.SimpleEnemyMod.registry.ModItems;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketSndBombSiren;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SearchAndDestroyManager {
    private static final Logger LOGGER = LoggerFactory.getLogger(SearchAndDestroyManager.class);
    private static final long FREEZE_TICKS = 100L;
    // LAGFIX-13: Round live time 380s (7600 ticks); bomb fuse 75s (1500 ticks).
    private static final long ROUND_TICKS = 7600L;
    private static final long BOMB_FUSE_TICKS = 1500L;
    private static final long BOMB_SIREN_DELAY_TICKS = 100L;
    private static final long KIA_TICKS = 60L;
    private static final Map<String, BombSiteZone> SITES = new HashMap<>();
    private static final Set<UUID> ELIMINATED = new HashSet<>();
    private static final Map<UUID, Long> KIA_DEADLINES = new HashMap<>();
    private static final Map<UUID, GameType> PREVIOUS_GAME_MODES = new HashMap<>();

    @Nullable private static MinecraftServer server;
    @Nullable private static String plantedSite;
    @Nullable private static UUID bombCarrier;
    @Nullable private static UUID aiPlanting;
    private static long freezeDeadline;
    private static long roundDeadline;
    private static long bombDeadline;
    private static long aiPlantStart;
    private static long aiDefuseStart;
    private static long sirenStartAt;
    private static boolean sirenPlaying;
    private static boolean active;
    private static boolean breakthroughRound;
    private static long lastEliminationCheckTick;

    private SearchAndDestroyManager() {
    }

    public static void refreshSites(MinecraftServer currentServer) {
        SITES.clear();
        for (BombSiteZone site : MatchSetupData.get(currentServer).bombSites()) {
            SITES.put(site.label(), site);
        }
    }

    public static void startRound(MinecraftServer currentServer) {
        stop(currentServer);
        server = currentServer;
        refreshSites(currentServer);
        long now = currentServer.overworld().getGameTime();
        freezeDeadline = now + FREEZE_TICKS;
        roundDeadline = now + ROUND_TICKS;
        active = true;
    }

    public static void startBreakthroughRound(MinecraftServer currentServer, BombSiteZone site, int attackSeconds) {
        stop(currentServer);
        server = currentServer;
        SITES.put(site.label(), site);
        long now = currentServer.overworld().getGameTime();
        freezeDeadline = now;
        roundDeadline = now + Math.max(1, attackSeconds) * 20L;
        breakthroughRound = true;
        active = true;
        provisionPlayers(currentServer);
    }

    public static void stop(MinecraftServer currentServer) {
        if (sirenStartAt != 0L || sirenPlaying) {
            ModNetworking.sendToAll(PacketSndBombSiren.stop());
        }
        Set<UUID> flagged = new HashSet<>(PREVIOUS_GAME_MODES.keySet());
        flagged.addAll(ELIMINATED);
        flagged.addAll(KIA_DEADLINES.keySet());
        for (UUID playerId : flagged) {
            ServerPlayer player = currentServer.getPlayerList().getPlayer(playerId);
            if (player != null) {
                GameType restore = PREVIOUS_GAME_MODES.getOrDefault(playerId, GameType.SURVIVAL);
                if (restore == GameType.SPECTATOR) restore = GameType.SURVIVAL;
                sendKiaState(player, false, 0, player.getId(), false);
                player.setCamera(player);
                player.setInvisible(false);
                player.setNoGravity(false);
                player.setInvulnerable(false);
                player.setHealth(player.getMaxHealth());
                player.setGameMode(restore);
            }
        }
        PREVIOUS_GAME_MODES.clear();
        KIA_DEADLINES.clear();
        ELIMINATED.clear();
        SITES.clear();
        plantedSite = null;
        aiPlanting = null;
        bombCarrier = null;
        aiPlantStart = 0L;
        aiDefuseStart = 0L;
        sirenStartAt = 0L;
        sirenPlaying = false;
        active = false;
        breakthroughRound = false;
        lastEliminationCheckTick = 0L;
        server = null;
    }

    public static void clearPlayerBombTools(MinecraftServer currentServer) {
        for (ServerPlayer player : currentServer.getPlayerList().getPlayers()) {
            removeBombTool(player);
        }
    }

    public static boolean isPreRoundFreeze() {
        return active && server != null && server.overworld().getGameTime() < freezeDeadline;
    }

    public static void holdRoundClockForMatchPreparation() {
        if (!active || server == null) return;
        freezeDeadline++;
        roundDeadline++;
    }

    public static boolean isEliminated(Entity entity) {
        return ELIMINATED.contains(entity.getUUID());
    }

    public static void onDeath(Entity victim, @Nullable Entity attacker, MinecraftServer currentServer) {
        if (!active) return;
        MatchManager.Team victimTeam = MatchManager.teamOf(victim);
        MatchManager.Team attackerTeam = attacker == null ? null : MatchManager.teamOf(attacker);
        if (victimTeam != null && attackerTeam != null && victimTeam != attackerTeam) {
            if (victim.getUUID().equals(bombCarrier)) assignBombCarrier(currentServer);
        }
        checkEliminationWin(currentServer, true);
    }

    public static void onLogout(ServerPlayer player) {
        if (active) {
            ELIMINATED.add(player.getUUID());
            MinecraftServer currentServer = player.getServer();
            if (currentServer != null) checkEliminationWin(currentServer, true);
        }
        KIA_DEADLINES.remove(player.getUUID());
        PREVIOUS_GAME_MODES.remove(player.getUUID());
    }

    /**
     * Single entry point for a lethal hit on a human player in S&D. Returns what the caller must do;
     * anything other than IGNORE means the vanilla death has to be cancelled.
     */
    public static SndDeathPolicy.Outcome handlePlayerDeath(ServerPlayer player) {
        SndDeathPolicy.Outcome outcome = SndDeathPolicy.decide(active,
                MatchManager.assignedTeamOf(player) != null, isPreRoundFreeze(),
                ELIMINATED.contains(player.getUUID()));
        switch (outcome) {
            case HEAL_ONLY -> {
                // Freeze: nobody can be eliminated. Whatever killed the player (typically leftover Visceral /
                // Overhaul state from the previous round) is cleared and the player stays in Survival.
                player.setHealth(player.getMaxHealth());
                VisceralCompat.resetPlayerState(player);
            }
            case ALREADY_ELIMINATED -> player.setHealth(player.getMaxHealth());
            case ELIMINATE -> enterKia(player);
            default -> { }
        }
        return outcome;
    }

    private static void enterKia(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        // Elimination is recorded atomically with the game-mode change so the two can never disagree.
        ELIMINATED.add(player.getUUID());
        if (player.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
            PREVIOUS_GAME_MODES.putIfAbsent(player.getUUID(), player.gameMode.getGameModeForPlayer());
        }
        KIA_DEADLINES.put(player.getUUID(), now + KIA_TICKS);
        player.setHealth(player.getMaxHealth());
        player.setGameMode(GameType.SPECTATOR);
        player.setCamera(player);
        player.setInvisible(true);
        player.setNoGravity(true);
        player.setInvulnerable(true);
        sendKiaState(player, true, 3, player.getId(), false);
    }

    public static void preparePlayerForNewRound(ServerPlayer player) {
        UUID playerId = player.getUUID();
        ELIMINATED.remove(playerId);
        KIA_DEADLINES.remove(playerId);
        PREVIOUS_GAME_MODES.remove(playerId);
        // Order matters: clear external (Visceral / Overhaul) death state while the player is still safe
        // in spectator, and only then switch to Survival.
        player.setHealth(player.getMaxHealth());
        VisceralCompat.resetPlayerState(player);
        player.setCamera(player);
        player.setGameMode(GameType.SURVIVAL);
        player.setDeltaMovement(Vec3.ZERO);
        player.setInvisible(false);
        player.setNoGravity(false);
        player.setInvulnerable(false);
        sendKiaState(player, false, 0, player.getId(), false);
    }

    public static void tick(MinecraftServer currentServer) {
        if (!active) return;
        server = currentServer;
        long now = currentServer.overworld().getGameTime();
        for (ServerPlayer player : currentServer.getPlayerList().getPlayers()) {
            if (ELIMINATED.contains(player.getUUID())) {
                enforceEliminatedState(player);
            } else if (MatchManager.teamOf(player) != null) {
                if (now % 20L == 0L) {
                    sendKiaState(player, false, 0, player.getId(), false);
                }
            }
        }
        if (now >= roundDeadline && (breakthroughRound || plantedSite == null)) {
            MatchManager.end(currentServer, MatchManager.Team.DEFENDERS);
            return;
        }
        if (plantedSite != null && now >= bombDeadline) {
            MatchManager.end(currentServer, MatchManager.Team.ATTACKERS);
            return;
        }
        tickBombSiren(currentServer, now);

        for (var entry : new ArrayList<>(KIA_DEADLINES.entrySet())) {
            ServerPlayer player = currentServer.getPlayerList().getPlayer(entry.getKey());
            if (player == null) continue;
            long remaining = entry.getValue() - player.serverLevel().getGameTime();
            if (remaining > 0) {
                if (now % 20L == 0L) {
                    sendKiaState(player, true, (int) Math.ceil(remaining / 20.0D), player.getId(), false);
                }
            } else {
                player.setCamera(player);
                sendKiaState(player, true, 0, player.getId(), false);
                KIA_DEADLINES.remove(entry.getKey());
            }
        }

        if (now % 20L == 0L) {
            for (ServerPlayer player : currentServer.getPlayerList().getPlayers()) {
                if (!canInteract(player)) continue;
                String key = shouldDefuse(player)
                        ? "message.simpleenemymod.snd_defuse_prompt"
                        : "message.simpleenemymod.snd_plant_prompt";
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable(key), true);
            }
        }

        tickAiInteractions(currentServer, now);
        checkEliminationWin(currentServer, false);
    }

    public static void clearInvalidUnitTargets(MinecraftServer currentServer) {
        for (ServerLevel level : currentServer.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof AbstractUnit unit)) continue;
                Entity target = unit.getTarget();
                if (target instanceof Player player
                        && (ELIMINATED.contains(player.getUUID())
                        || player.isSpectator())) {
                    unit.setTarget(null);
                }
            }
        }
    }

    private static void enforceEliminatedState(ServerPlayer player) {
        if (!player.isAlive() || player.getHealth() < player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
        player.setInvulnerable(true);
        if (player.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
            player.setGameMode(GameType.SPECTATOR);
        }
    }

    public static boolean canInteract(Player player) {
        if (!active || isPreRoundFreeze()) return false;
        if (player.getItemInHand(InteractionHand.MAIN_HAND).getItem() != ModItems.MATCH_BOMB_TOOL.get()
                && player.getItemInHand(InteractionHand.OFF_HAND).getItem() != ModItems.MATCH_BOMB_TOOL.get()) {
            if (!(player instanceof ServerPlayer serverPlayer) || !hasBombTool(serverPlayer)) return false;
        }
        MatchManager.Team team = MatchManager.teamOf(player);
        if (team == MatchManager.Team.ATTACKERS) {
            return plantedSite == null && containingSite(player) != null;
        }
        return team == MatchManager.Team.DEFENDERS && plantedSite != null
                && containingSite(player) != null;
    }

    public static boolean beginPlayerInteraction(ServerPlayer player) {
        if (!canInteract(player)) return false;
        if (player.isUsingItem()) {
            if (player.getUseItem().is(ModItems.MATCH_BOMB_TOOL.get())) return false;
            player.stopUsingItem();
        }
        InteractionHand hand;
        if (player.getMainHandItem().is(ModItems.MATCH_BOMB_TOOL.get())) {
            hand = InteractionHand.MAIN_HAND;
        } else if (player.getOffhandItem().is(ModItems.MATCH_BOMB_TOOL.get())) {
            hand = InteractionHand.OFF_HAND;
        } else {
            int slot = -1;
            for (int index = 0; index < player.getInventory().items.size(); index++) {
                if (player.getInventory().items.get(index).is(ModItems.MATCH_BOMB_TOOL.get())) {
                    slot = index;
                    break;
                }
            }
            if (slot < 0) return false;
            player.getInventory().selected = slot;
            hand = InteractionHand.MAIN_HAND;
        }
        player.getItemInHand(hand).getOrCreateTag().putBoolean("df_defusing", shouldDefuse(player));
        player.startUsingItem(hand);
        return true;
    }

    public static boolean shouldDefuse(Player player) {
        return MatchManager.teamOf(player) == MatchManager.Team.DEFENDERS && plantedSite != null;
    }

    public static boolean isPlanted() {
        return plantedSite != null;
    }

    public static boolean isActive() {
        return active;
    }

    public static boolean isBreakthroughRound() {
        return active && breakthroughRound;
    }

    public static int roundSecondsRemaining(MinecraftServer currentServer) {
        if (!active || server == null) return 0;
        return (int) Math.max(0L,
                (roundDeadline - currentServer.overworld().getGameTime() + 19L) / 20L);
    }

    // LAGFIX-13: Extend active bomb fuse (or round timer if not planted) by the given seconds.
    public static boolean extendBombTime(int seconds) {
        if (!active || seconds <= 0) return false;
        long delta = seconds * 20L;
        if (plantedSite != null) {
            bombDeadline += delta;
        } else {
            roundDeadline += delta;
        }
        return true;
    }

    @Nullable
    public static BlockPos objectivePosition(AbstractUnit unit) {
        MatchManager.Team team = MatchManager.teamOf(unit);
        if (team == null) return null;
        BombSiteZone site = objectiveSite(team, unit.getUUID().getLeastSignificantBits());
        BlockPos center = objectivePosition(unit.level(), site);
        if (center == null) return null;
        net.minecraft.world.phys.Vec3 point = MatchFormation.positionInRectangle(unit,
                site.centerX() - 3.0D, site.centerX() + 3.0D,
                site.centerZ() - 3.0D, site.centerZ() + 3.0D);
        int x = net.minecraft.core.BlockPos.containing(point).getX();
        int z = net.minecraft.core.BlockPos.containing(point).getZ();
        int y = unit.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new BlockPos(x, y, z);
    }

    @Nullable
    public static BlockPos vehicleObjectivePosition(MatchManager.Team team, ServerLevel level, long selector) {
        if (!active || team == null) return null;
        return objectivePosition(level, objectiveSite(team, selector));
    }

    @Nullable
    private static BombSiteZone objectiveSite(MatchManager.Team team, long selector) {
        if (team == null) return null;
        if (breakthroughRound) return SITES.values().stream().findFirst().orElse(null);
        if (plantedSite != null) return SITES.get(plantedSite);
        return SITES.get((selector & 1L) == 0L ? "A" : "B");
    }

    @Nullable
    private static BlockPos objectivePosition(Level level, @Nullable BombSiteZone site) {
        if (site == null) return null;
        if (!site.dimension().equals(level.dimension())) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, site.centerX(), site.centerZ());
        return new BlockPos(site.centerX(), y, site.centerZ());
    }

    public static void completeInteraction(Player player, boolean defusing) {
        if (!active || !(player instanceof ServerPlayer serverPlayer)) return;
        BombSiteZone site = containingSite(player);
        if (site == null) return;
        MatchManager.Team team = MatchManager.teamOf(player);
        if (defusing && team == MatchManager.Team.DEFENDERS && site.label().equals(plantedSite)) {
            broadcastMatchAlert(serverPlayer.getServer(), Component.literal("BOMB DEFUSED"),
                    SoundEvents.NOTE_BLOCK_CHIME.value());
            MatchManager.end(serverPlayer.getServer(), MatchManager.Team.DEFENDERS);
        } else if (!defusing && team == MatchManager.Team.ATTACKERS && plantedSite == null) {
            plant(serverPlayer.getServer(), site.label());
        }
    }

    public static void cycleSpectator(ServerPlayer player, int direction) {
        if (!active || !ELIMINATED.contains(player.getUUID())) return;
        List<Entity> targets = teammates(player);
        if (targets.isEmpty()) return;
        Entity current = player.getCamera();
        int nextIndex = direction < 0 ? targets.size() - 1 : 0;
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).getId() == current.getId()) {
                nextIndex = Math.floorMod(i + (direction < 0 ? -1 : 1), targets.size());
                break;
            }
        }
        Entity target = targets.get(nextIndex);
        player.setCamera(target);
        sendKiaState(player, true, 0, target.getId(), true);
    }

    public static String status() {
        if (!active) return "Search & Destroy inactive.";
        if (plantedSite != null) {
            long fuseSeconds = server == null ? 0L
                    : (Math.max(0L, bombDeadline - server.overworld().getGameTime()) + 19L) / 20L;
            return "S&D BOMB " + plantedSite + " | DETONATION " + String.format("%02d:%02d",
                    fuseSeconds / 60L, fuseSeconds % 60L);
        }
        long remaining = server == null ? 0L : Math.max(0L, roundDeadline - server.overworld().getGameTime());
        return "S&D " + (isPreRoundFreeze() ? "freeze" : "live") + ", " + remaining / 20L + "s remaining.";
    }

    public static void provisionPlayers(MinecraftServer currentServer) {
        for (ServerPlayer player : currentServer.getPlayerList().getPlayers()) provisionPlayer(player);
        assignBombCarrier(currentServer);
    }

    public static void provisionPlayer(ServerPlayer player) {
        if (!active) return;
        MatchManager.Team team = MatchManager.teamOf(player);
        if (team == MatchManager.Team.DEFENDERS) giveBombTool(player);
    }

    @Nullable
    private static BombSiteZone containingSite(Entity entity) {
        return SITES.values().stream().filter(site -> site.contains(entity)).findFirst().orElse(null);
    }

    private static void plant(MinecraftServer currentServer, String site) {
        if (plantedSite != null) return;
        plantedSite = site;
        bombDeadline = currentServer.overworld().getGameTime() + BOMB_FUSE_TICKS;
        sirenStartAt = currentServer.overworld().getGameTime() + BOMB_SIREN_DELAY_TICKS;
        sirenPlaying = false;
        aiPlanting = null;
        aiDefuseStart = 0L;
        broadcastMatchAlert(currentServer, Component.literal("BOMB PLANTED AT SITE " + site),
                SoundEvents.NOTE_BLOCK_PLING.value());
    }

    private static void tickBombSiren(MinecraftServer currentServer, long now) {
        if (!active || plantedSite == null || sirenPlaying || sirenStartAt == 0L || now < sirenStartAt) return;
        BombSiteZone site = SITES.get(plantedSite);
        if (site == null) {
            LOGGER.warn("Cannot play the S&D bomb siren because bomb site '{}' is no longer configured.",
                    plantedSite);
            sirenStartAt = 0L;
            return;
        }
        ServerLevel level = currentServer.getLevel(site.dimension());
        if (level == null) {
            LOGGER.warn("Cannot play the S&D bomb siren because bomb site '{}' dimension '{}' is unavailable.",
                    plantedSite, site.dimension().location());
            sirenStartAt = 0L;
            return;
        }
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, site.centerX(), site.centerZ());
        Vec3 soundPosition = new Vec3(site.centerX() + 0.5D, surfaceY + 5.0D, site.centerZ() + 0.5D);
        ModNetworking.sendToAll(PacketSndBombSiren.start(site.dimension().location(), soundPosition));
        sirenPlaying = true;
    }

    public static void broadcastMatchAlert(MinecraftServer currentServer, Component message, SoundEvent sound) {
        for (ServerPlayer player : currentServer.getPlayerList().getPlayers()) {
            player.sendSystemMessage(message);
            player.playNotifySound(sound, SoundSource.MASTER, 1.0F, 1.0F);
        }
    }

    private static void tickAiInteractions(MinecraftServer currentServer, long now) {
        if (now < freezeDeadline) return;
        if (plantedSite == null) {
            AbstractUnit carrier = findUnitInSites(currentServer, MatchManager.Team.ATTACKERS, bombCarrier);
            if (carrier == null) {
                carrier = findUnitAtAnySite(currentServer, MatchManager.Team.ATTACKERS);
            }
            if (carrier == null) {
                aiPlanting = null;
                return;
            }
            if (aiPlanting == null || !aiPlanting.equals(carrier.getUUID())) {
                aiPlanting = carrier.getUUID();
                aiPlantStart = now;
            } else if (now - aiPlantStart >= 80L) {
                BombSiteZone site = containingSite(carrier);
                if (site != null) {
                    TacticalCalloutManager.announce(carrier, "Planting at site " + site.label() + ".",
                            TacticalCalloutManager.Callout.OBJECTIVE);
                    plant(currentServer, site.label());
                }
            }
        } else {
            AbstractUnit defuser = findUnitInSite(currentServer, MatchManager.Team.DEFENDERS, plantedSite);
            if (defuser == null) {
                aiDefuseStart = 0L;
                return;
            }
            if (aiDefuseStart == 0L) aiDefuseStart = now;
            else if (now - aiDefuseStart >= 100L) {
                TacticalCalloutManager.announce(defuser, "Defusing the bomb.",
                        TacticalCalloutManager.Callout.SUPPORT);
                broadcastMatchAlert(currentServer, Component.literal("BOMB DEFUSED"),
                        SoundEvents.NOTE_BLOCK_CHIME.value());
                MatchManager.end(currentServer, MatchManager.Team.DEFENDERS);
            }
        }
    }

    @Nullable
    private static AbstractUnit findUnitInSites(MinecraftServer currentServer, MatchManager.Team team,
                                                @Nullable UUID requiredId) {
        if (requiredId == null) return null;
        for (ServerLevel level : currentServer.getAllLevels()) {
            Entity entity = level.getEntity(requiredId);
            if (entity instanceof AbstractUnit unit && unit.isAlive() && !ELIMINATED.contains(unit.getUUID())
                    && MatchManager.teamOf(unit) == team && containingSite(unit) != null) return unit;
        }
        return null;
    }

    @Nullable
    private static AbstractUnit findUnitAtAnySite(MinecraftServer currentServer, MatchManager.Team team) {
        if (breakthroughRound) {
            return MatchManager.livingMatchUnits(currentServer, team).stream()
                    .filter(unit -> containingSite(unit) != null)
                    .findFirst().orElse(null);
        }
        for (ServerLevel level : currentServer.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof AbstractUnit unit && unit.isAlive()
                        && !ELIMINATED.contains(unit.getUUID())
                        && MatchManager.teamOf(unit) == team && containingSite(unit) != null) {
                    return unit;
                }
            }
        }
        return null;
    }

    private static void assignBombCarrier(MinecraftServer currentServer) {
        if (!active || plantedSite != null) return;
        if (bombCarrier != null) {
            Entity previous = findEntity(currentServer, bombCarrier);
            if (previous instanceof ServerPlayer player) {
                removeBombTool(player);
            } else if (previous instanceof AbstractUnit unit
                    && unit.getOffhandItem().is(ModItems.MATCH_BOMB_TOOL.get())) {
                unit.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            }
        }
        bombCarrier = currentServer.getPlayerList().getPlayers().stream()
                .filter(player -> player.isAlive() && !ELIMINATED.contains(player.getUUID())
                        && MatchManager.teamOf(player) == MatchManager.Team.ATTACKERS)
                .map(ServerPlayer::getUUID).findFirst().orElse(null);
        if (bombCarrier == null) {
            for (ServerLevel level : currentServer.getAllLevels()) {
                for (Entity entity : level.getAllEntities()) {
                    if (entity instanceof AbstractUnit unit && unit.isAlive()
                            && !ELIMINATED.contains(unit.getUUID())
                            && MatchManager.teamOf(unit) == MatchManager.Team.ATTACKERS) {
                        bombCarrier = unit.getUUID();
                        return;
                    }
                }
            }
        } else {
            ServerPlayer carrier = currentServer.getPlayerList().getPlayer(bombCarrier);
            if (carrier != null) {
                giveBombTool(carrier);
            }
        }
    }

    @Nullable
    private static Entity findEntity(MinecraftServer currentServer, UUID entityId) {
        for (ServerLevel level : currentServer.getAllLevels()) {
            Entity entity = level.getEntity(entityId);
            if (entity != null) return entity;
        }
        return null;
    }

    private static void giveBombTool(ServerPlayer player) {
        if (hasBombTool(player)) return;
        ItemStack tool = new ItemStack(ModItems.MATCH_BOMB_TOOL.get());
        if (player.getOffhandItem().isEmpty()) {
            player.setItemInHand(InteractionHand.OFF_HAND, tool);
        } else if (!player.getInventory().add(tool)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    "No room for the bomb / defuse kit; clear an inventory slot and rejoin the round."), true);
        }
    }

    private static boolean hasBombTool(ServerPlayer player) {
        if (player.getMainHandItem().is(ModItems.MATCH_BOMB_TOOL.get())
                || player.getOffhandItem().is(ModItems.MATCH_BOMB_TOOL.get())) return true;
        return player.getInventory().items.stream()
                .anyMatch(stack -> stack.is(ModItems.MATCH_BOMB_TOOL.get()));
    }

    private static void removeBombTool(ServerPlayer player) {
        if (player.getMainHandItem().is(ModItems.MATCH_BOMB_TOOL.get())) {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        if (player.getOffhandItem().is(ModItems.MATCH_BOMB_TOOL.get())) {
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        }
        player.getInventory().items.replaceAll(stack ->
                stack.is(ModItems.MATCH_BOMB_TOOL.get()) ? ItemStack.EMPTY : stack);
    }

    @Nullable
    private static AbstractUnit findUnitInSite(MinecraftServer currentServer, MatchManager.Team team, String label) {
        BombSiteZone site = SITES.get(label);
        if (site == null) return null;
        if (breakthroughRound) {
            return MatchManager.livingMatchUnits(currentServer, team).stream()
                    .filter(site::contains).findFirst().orElse(null);
        }
        ServerLevel level = currentServer.getLevel(site.dimension());
        if (level == null) return null;
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof AbstractUnit unit && unit.isAlive()
                    && MatchManager.teamOf(unit) == team && site.contains(unit)) return unit;
        }
        return null;
    }

    private static void checkEliminationWin(MinecraftServer currentServer, boolean force) {
        if (!active || isPreRoundFreeze()) return;
        long now = currentServer.overworld().getGameTime();
        if (breakthroughRound && !force && now - lastEliminationCheckTick < 20L) return;
        lastEliminationCheckTick = now;
        int attackers = countLiving(MatchManager.Team.ATTACKERS, currentServer);
        int defenders = countLiving(MatchManager.Team.DEFENDERS, currentServer);
        if (defenders == 0) MatchManager.end(currentServer, MatchManager.Team.ATTACKERS);
        else if (attackers == 0 && (breakthroughRound || plantedSite == null)) {
            MatchManager.end(currentServer, MatchManager.Team.DEFENDERS);
        }
    }

    public static int countLiving(MatchManager.Team team, MinecraftServer currentServer) {
        int count = 0;
        for (ServerLevel level : currentServer.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity.isAlive() && !ELIMINATED.contains(entity.getUUID())
                        && (!(entity instanceof ServerPlayer player)
                        || player.gameMode.getGameModeForPlayer() != GameType.SPECTATOR)
                        && (entity instanceof AbstractUnit || entity instanceof Player)
                        && MatchManager.teamOf(entity) == team) count++;
            }
        }
        return count;
    }

    @Nullable
    private static Entity findSpectateTarget(ServerPlayer player) {
        return teammates(player).stream().findFirst().orElse(null);
    }

    private static List<Entity> teammates(ServerPlayer player) {
        MatchManager.Team team = MatchManager.teamOf(player);
        if (team == null) return List.of();
        List<Entity> targets = new ArrayList<>();
        for (Entity entity : player.serverLevel().getAllEntities()) {
            if (entity != player && entity.isAlive() && !ELIMINATED.contains(entity.getUUID())
                    && (entity instanceof AbstractUnit || entity instanceof Player)
                    && MatchManager.teamOf(entity) == team) targets.add(entity);
        }
        targets.sort(java.util.Comparator.comparing(Entity::getUUID));
        return targets;
    }

    private static void sendKiaState(ServerPlayer player, boolean kia, int seconds, int targetId,
                                     boolean spectating) {
        ModNetworking.sendToPlayer(new PacketKiaState(kia, seconds, targetId, spectating), player);
    }
}
