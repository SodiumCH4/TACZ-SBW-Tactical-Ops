package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.config.common.MatchConfig;
import net.nekoyuni.SimpleEnemyMod.compat.curios.BreakthroughParachuteSupport;
import net.nekoyuni.SimpleEnemyMod.entity.ai.awareness.TacticalCalloutManager;
import net.nekoyuni.SimpleEnemyMod.network.ModNetworking;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketBreakthroughCutscene;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class BreakthroughManager {
    public enum Phase {
        PRE_ROUND,
        JET_START_FADE_OUT,
        JET_CUTSCENE,
        JET_END_FADE_OUT,
        FADE_IN,
        JET_CUTSCENE_COMPLETE,
        HELI_BOARDING,
        HELI_INSERTION,
        PARADROP,
        ATTACK_TIMER,
        ROUND_END
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(BreakthroughManager.class);
    private static final double JET_SPEED_BLOCKS_PER_TICK = 1.0D;
    private static final double HELICOPTER_SPEED_BLOCKS_PER_TICK = 0.55D;
    private static final double JET_MISSILE_RANGE = 512.0D;
    private static final int JET_MISSILE_INTERVAL_TICKS = 20;
    private static final int TITLE_HOLD_TICKS = 40;
    private static final String BREAKTHROUGH_PROJECTILE_TAG = "simpleenemymod_breakthrough_projectile";
    private static final int BREAKTHROUGH_AA_VEHICLE_COUNT = 2;
    private static final Map<UUID, PlayerSnapshot> PREVIOUS_GAME_MODES = new LinkedHashMap<>();
    private static final Map<UUID, Entity> MISSILES = new LinkedHashMap<>();
    private static final List<HelicopterTrack> helicopters = new ArrayList<>();
    private static final List<AaTruckTrack> aaTrucks = new ArrayList<>();
    private static final Set<UUID> JET_MISSILE_IDS = new HashSet<>();
    private static final Set<UUID> SEEN_JET_MISSILE_IDS = new HashSet<>();
    private static final Set<UUID> ALERTED_HELICOPTERS = new HashSet<>();
    private static final Deque<Long> PENDING_JET_SHOTS = new ArrayDeque<>();

    private static Phase phase = Phase.PRE_ROUND;
    @Nullable private static UUID jetId;
    @Nullable private static Entity jetEntity;
    @Nullable private static UUID cinematicCameraId;
    @Nullable private static Entity cinematicCamera;
    @Nullable private static UUID pilotId;
    @Nullable private static Vec3 scriptedCrashOrigin;
    private static List<Vec3> flightPath = List.of();
    private static int flightSegment;
    private static double segmentDistance;
    private static int jetMissilesFired;
    private static long lastJetShotTick = -JET_MISSILE_INTERVAL_TICKS;
    private static long nextAaShotTick;
    private static long aaReloadAt;
    private static int aaMissilesRemaining = 4;
    private static long phaseDeadline;
    private static long cutsceneDeadline;
    private static long nextBoardingAttemptTick;
    private static long nextBoardingNoticeTick;
    private static long scriptedAaBeatTick;
    private static long scriptedCrashStartedAt;
    private static boolean scriptedAaBeatDone;
    private static long attackStartedAt;
    private static long lastJetFireFailureLog;

    private BreakthroughManager() {
    }

    public static String validateStartup(MinecraftServer server) {
        MatchSetupData setup = MatchSetupData.get(server);
        MatchSetupData.SpawnArea aaArea = setup.breakthroughAaArea();
        BombSiteZone site = setup.breakthroughBombSite();
        ResourceKey<Level> pathDimension = setup.breakthroughJetPathDimension();
        List<MatchSetupData.JetWaypoint> path = setup.breakthroughJetPath();
        if (pathDimension == null || path.size() < 2) {
            return "Breakthrough requires a saved jet path with at least two points. Record one with /df breakthrough jetpath record, then /df breakthrough jetpath save.";
        }
        if (aaArea == null || site == null) {
            return "Breakthrough requires its bomb site and anti-air spawn area.";
        }
        if (!pathDimension.equals(aaArea.dimension()) || !pathDimension.equals(site.dimension())) {
            return "The Breakthrough jet path, anti-air area, and bomb site must use the same dimension.";
        }
        ServerLevel routeLevel = server.getLevel(pathDimension);
        if (routeLevel == null) return "The Breakthrough jet path dimension is unavailable.";
        for (MatchSetupData.JetWaypoint waypoint : path) {
            if (!Double.isFinite(waypoint.x()) || !Double.isFinite(waypoint.y())
                    || !Double.isFinite(waypoint.z())) {
                return "The saved Breakthrough jet path contains an invalid waypoint.";
            }
            if (waypoint.y() >= routeLevel.getMaxBuildHeight()) {
                return "A Breakthrough jet waypoint is above the build limit.";
            }
        }

        double approachRange = JET_MISSILE_RANGE + aaArea.radius();
        boolean approachesAa = path.stream().anyMatch(waypoint -> {
            double dx = waypoint.x() - aaArea.x();
            double dz = waypoint.z() - aaArea.z();
            return dx * dx + dz * dz <= approachRange * approachRange;
        });
        if (!approachesAa) {
            return "The saved jet path does not pass within AGM-65 range of the configured anti-air area.";
        }
        String jetModel = MatchConfig.BREAKTHROUGH_JET_MODEL_ID.get();
        if (!MatchVehicleSupport.isBreakthroughVehicleModel(server, jetModel, "Missile")) {
            return "The configured Breakthrough jet must be a SuperbWarfare vehicle with a passenger seat and a Missile weapon (default: superbwarfare:a_10a).";
        }
        String truckModel = MatchConfig.BREAKTHROUGH_AA_TRUCK_MODEL_ID.get();
        if (!MatchVehicleSupport.isBreakthroughVehicleModel(server, truckModel, null)) {
            return "The configured Breakthrough anti-air truck must be a SuperbWarfare vehicle with a passenger seat (default: superbwarfare:lav_ad).";
        }
        return null;
    }

    public static void start() {
        clearRuntimeState();
        phase = Phase.PRE_ROUND;
    }

    public static void stop(MinecraftServer server) {
        restoreSpectators(server);
        sendCutscenePacket(server, PacketBreakthroughCutscene.clear());
        discardTrackedEntities(server);
        clearRuntimeState();
        phase = Phase.PRE_ROUND;
    }

    public static void onPlayerLoggedOut(ServerPlayer player) {
        restorePlayer(player.getServer(), player.getUUID());
        PREVIOUS_GAME_MODES.remove(player.getUUID());
        BreakthroughParachuteSupport.removeGranted(player);
        ModNetworking.sendToPlayer(PacketBreakthroughCutscene.clear(), player);
    }

    public static Phase phase() {
        return phase;
    }

    public static boolean isJetCutsceneActive() {
        return phase == Phase.JET_CUTSCENE;
    }

    public static boolean isOpeningSequenceActive() {
        return phase == Phase.JET_START_FADE_OUT || phase == Phase.JET_CUTSCENE
                || phase == Phase.JET_END_FADE_OUT;
    }

    public static boolean isTrackedJet(Entity entity) {
        return isJetCutsceneActive() && jetId != null && jetId.equals(entity.getUUID());
    }

    public static boolean isTrackedHelicopter(Entity entity) {
        return helicopters.stream().anyMatch(track -> track.entity.getUUID().equals(entity.getUUID()));
    }

    public static void onHelicopterSpotted(MinecraftServer server, Entity helicopter,
                                           net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit observer) {
        if (MatchManager.mode() != MatchManager.Mode.BREAKTHROUGH
                || !ALERTED_HELICOPTERS.add(helicopter.getUUID())) return;
        SearchAndDestroyManager.broadcastMatchAlert(server,
                net.minecraft.network.chat.Component.literal("ALERT: ATTACKER TRANSPORT HELICOPTER SPOTTED"),
                net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value());
        TacticalCalloutManager.announce(observer, "Transport helicopter inbound. Cover the approach.",
                TacticalCalloutManager.Callout.CONTACT);
        reactToHelicopterApproach(server, helicopter);
    }

    public static void onHelicopterMissileLaunched(MinecraftServer server, Entity helicopter,
                                                   net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit shooter) {
        onHelicopterSpotted(server, helicopter, shooter);
    }

    public static void trackMissile(Projectile missile) {
        missile.getPersistentData().putBoolean(BREAKTHROUGH_PROJECTILE_TAG, true);
        MISSILES.put(missile.getUUID(), missile);
    }

    public static boolean skipOpeningSequence(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (phase == Phase.JET_START_FADE_OUT || phase == Phase.JET_CUTSCENE
                || phase == Phase.JET_END_FADE_OUT || phase == Phase.FADE_IN
                || phase == Phase.JET_CUTSCENE_COMPLETE) {
            restoreSpectators(server);
            sendCutscenePacket(server, PacketBreakthroughCutscene.clear());
            cleanupJetAndMissiles(server);
            cleanupDestroyedAaTrucks(server);
            beginHelicopterBoarding(server, now);
            return true;
        }
        if (phase == Phase.HELI_BOARDING) {
            tickHelicopterBoarding(server, now);
            return true;
        }
        if (phase == Phase.HELI_INSERTION) {
            for (HelicopterTrack track : helicopters) {
                if (track.path.isEmpty()) continue;
                Vec3 end = track.path.get(track.path.size() - 1);
                track.entity.setPos(end.x, end.y, end.z);
                track.entity.setDeltaMovement(Vec3.ZERO);
                track.arrived = true;
            }
            phase = Phase.PARADROP;
            phaseDeadline = now + 1_200L;
            preparePassengersForDrop(server);
            return true;
        }
        if (phase == Phase.PARADROP) {
            phaseDeadline = now;
            tickParadrop(server, now);
            return true;
        }
        if (phase == Phase.ATTACK_TIMER) {
            MatchManager.end(server, MatchManager.Team.DEFENDERS);
            return true;
        }
        return false;
    }

    public static void tick(MinecraftServer server) {
        if (MatchManager.mode() != MatchManager.Mode.BREAKTHROUGH) return;
        long now = server.overworld().getGameTime();
        if (attackStartedAt != 0L && SearchAndDestroyManager.isBreakthroughRound()) {
            SearchAndDestroyManager.tick(server);
            if (MatchManager.mode() != MatchManager.Mode.BREAKTHROUGH) return;
        }
        if (phase == Phase.PRE_ROUND) {
            startOpeningSequence(server, now);
            return;
        }
        if (phase == Phase.JET_START_FADE_OUT) {
            if (now >= phaseDeadline) {
                phase = Phase.JET_CUTSCENE;
                cutsceneDeadline = now + Math.min(60,
                        MatchConfig.BREAKTHROUGH_CUTSCENE_TIMEOUT_SECONDS.get()) * 20L;
                sendCutscenePacket(server, PacketBreakthroughCutscene.cutscene(
                        MatchConfig.BREAKTHROUGH_FADE_IN_TICKS.get()));
            }
            return;
        }
        if (phase == Phase.JET_CUTSCENE) {
            if (now >= cutsceneDeadline) {
                beginEnding(server, "the cutscene timeout was reached");
                return;
            }
            Entity jet = resolveTrackedEntity(server, jetId, jetEntity);
            if (jet != null) jetEntity = jet;
            List<AaTruckTrack> activeTrucks = resolveActiveAaTrucks(server);
            if (jet == null || scriptedCrashStartedAt == 0L && MatchVehicleSupport.isVehicleDestroyed(jet)) {
                if (isTemporarilyUnloaded(jetEntity)) return;
                beginEnding(server, "the A-10 was destroyed");
                return;
            }
            if (activeTrucks.isEmpty() && !hasTemporarilyUnloadedAaTruck()) {
                beginEnding(server, "the anti-air truck was destroyed");
                return;
            }
            trackJetMissiles(server, jet);
            flyJet(jet);
            updateCinematicCamera(jet);
            if (!scriptedAaBeatDone && now >= scriptedAaBeatTick) {
                performScriptedAaBeat(server, jet, activeTrucks, now);
            }
            pinDisabledAaVehicles();
            if (scriptedCrashStartedAt > 0L) {
                fireJetMissilesAtAaTruck(jet, activeTrucks, now);
                if (tickScriptedJetCrash(jet, now)) {
                    beginEnding(server, "the A-10 was hit by the anti-air truck and crashed");
                }
                return;
            }
            return;
        }
        if (phase == Phase.JET_END_FADE_OUT) {
            if (now >= phaseDeadline) {
                restoreSpectators(server);
                cleanupJetAndMissiles(server);
                cleanupDestroyedAaTrucks(server);
                phase = Phase.FADE_IN;
                phaseDeadline = now + MatchConfig.BREAKTHROUGH_FADE_IN_TICKS.get() + TITLE_HOLD_TICKS;
                sendCutscenePacket(server, PacketBreakthroughCutscene.fadeIn(
                        MatchConfig.BREAKTHROUGH_FADE_IN_TICKS.get(), true));
            }
            return;
        }
        if (phase == Phase.FADE_IN && now >= phaseDeadline) {
            sendCutscenePacket(server, PacketBreakthroughCutscene.clear());
            phase = Phase.JET_CUTSCENE_COMPLETE;
            beginHelicopterBoarding(server, now);
            return;
        }
        if (phase == Phase.HELI_BOARDING) {
            tickHelicopterBoarding(server, now);
            return;
        }
        if (phase == Phase.HELI_INSERTION) {
            tickParachutes(server);
            tickHelicopterInsertion(server, now);
            fireTruckMissileAtHelicopters(server, now);
            return;
        }
        if (phase == Phase.PARADROP) {
            tickParachutes(server);
            tickParadrop(server, now);
            fireTruckMissileAtHelicopters(server, now);
        }
    }

    public static String status(MinecraftServer server) {
        MatchSetupData setup = MatchSetupData.get(server);
        List<String> lines = new ArrayList<>();
        lines.add("Breakthrough phase: " + phase.name().replace('_', ' '));
        lines.add("Bomb site: " + (setup.breakthroughBombSite() == null ? "missing" : "set"));
        lines.add("Anti-air area: " + describe(setup.breakthroughAaArea()));
        lines.add("Defender area: " + (setup.breakthroughDefenderArea() == null
                ? setup.spawn("defender") == null ? "missing" : "using /df setspawn defender (24-block default radius)"
                : describe(setup.breakthroughDefenderArea())));
        lines.add("Helicopter spawn: " + (setup.breakthroughHeliSpawn() == null ? "missing" : "set"));
        lines.add("Jet path: " + (setup.breakthroughJetPath().isEmpty()
                ? "missing" : setup.breakthroughJetPath().size() + " points"));
        lines.add("Opening jet missiles: " + jetMissilesFired + "/"
                + MatchConfig.BREAKTHROUGH_JET_MISSILE_COUNT.get());
        lines.add("Jet entity: " + entityStatus(jetId, jetEntity));
        lines.add("AA vehicles alive: " + resolveActiveAaTrucks(server).size()
                + "/" + BREAKTHROUGH_AA_VEHICLE_COUNT);
        lines.add("AA missiles ready: " + aaMissilesRemaining + "/4");
        lines.add("Tracked missiles: " + MISSILES.size());
        if (phase == Phase.PRE_ROUND) {
            String validation = validateStartup(server);
            lines.add("Start validation: " + (validation == null ? "ready" : validation));
        } else if (phase == Phase.HELI_BOARDING || phase == Phase.HELI_INSERTION || phase == Phase.PARADROP) {
            lines.add("Transport helicopters: " + helicopters.size());
            lines.add("Attackers aboard: " + helicopterPassengersRemaining(server));
            lines.add(phase == Phase.HELI_BOARDING ? "Waiting for all attackers to board"
                    : "Insertion timeout in " + Math.max(0L, (phaseDeadline
                    - server.overworld().getGameTime()) / 20L) + "s");
        } else if (phase == Phase.JET_CUTSCENE) {
            lines.add("Cutscene timeout in " + Math.max(0L,
                    (cutsceneDeadline - server.overworld().getGameTime()) / 20L) + "s");
        } else if (phaseDeadline > server.overworld().getGameTime()) {
            lines.add("Phase timeout in " + Math.max(0L,
                    (phaseDeadline - server.overworld().getGameTime()) / 20L) + "s");
        }
        if (SearchAndDestroyManager.isBreakthroughRound()) {
            lines.add("Attack time remaining: " + SearchAndDestroyManager.roundSecondsRemaining(server) + "s");
            lines.add("Bomb: " + SearchAndDestroyManager.status());
        } else {
            lines.add("Attack timer: waiting for first attacker to land");
        }
        return String.join("\n", lines);
    }

    private static String entityStatus(@Nullable UUID id, @Nullable Entity entity) {
        if (id == null) return "not spawned";
        if (entity == null || entity.isRemoved()) return "unloaded or removed";
        return entity.isAlive() ? "alive" : "destroyed";
    }

    public static int attackSecondsRemaining(MinecraftServer server) {
        return SearchAndDestroyManager.isBreakthroughRound()
                ? SearchAndDestroyManager.roundSecondsRemaining(server) : 0;
    }

    public static List<BlockPos> defenderPositions(ServerLevel level, BlockPos site, int count) {
        List<BlockPos> positions = new ArrayList<>(count);
        int minRadius = MatchConfig.BREAKTHROUGH_DEFENDER_MIN_RING_DISTANCE.get();
        int maxRadius = Math.max(minRadius, MatchConfig.BREAKTHROUGH_DEFENDER_MAX_RING_DISTANCE.get());
        int spacing = MatchConfig.BREAKTHROUGH_DEFENDER_MIN_SPACING.get();
        for (int i = 0; i < count; i++) {
            BlockPos selected = null;
            BlockPos safeFallback = null;
            for (int attempt = 0; attempt < 32 && selected == null; attempt++) {
                double angle = 2.0D * Math.PI * (i + attempt * 0.38196601125D) / Math.max(1, count);
                double radius = minRadius + (maxRadius - minRadius)
                        * ((i + attempt) % 4) / 3.0D;
                int x = site.getX() + (int) Math.round(Math.cos(angle) * radius);
                int z = site.getZ() + (int) Math.round(Math.sin(angle) * radius);
                if (!level.hasChunkAt(new BlockPos(x, level.getMinBuildHeight(), z))) continue;
                BlockPos candidate = new BlockPos(x,
                        level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                if (!level.isInWorldBounds(candidate) || candidate.getY() >= level.getMaxBuildHeight()
                        || !net.nekoyuni.SimpleEnemyMod.entity.ai.navigation.TacticalHazardHelper
                        .isSafeStandable(level, candidate)
                        || !level.getFluidState(candidate).isEmpty()
                        || !level.getFluidState(candidate.above()).isEmpty()) continue;
                boolean spaced = positions.stream().allMatch(previous -> {
                    long dx = previous.getX() - candidate.getX();
                    long dz = previous.getZ() - candidate.getZ();
                    return dx * dx + dz * dz >= (long) spacing * spacing;
                });
                if (!spaced) continue;
                if (safeFallback == null) safeFallback = candidate;
                if (net.nekoyuni.SimpleEnemyMod.entity.ai.goals.utils.TerrainScanner
                        .isWall(level, candidate, 4)) selected = candidate;
            }
            if (selected == null) selected = safeFallback;
            if (selected != null) positions.add(selected);
        }
        return List.copyOf(positions);
    }

    private static void startOpeningSequence(MinecraftServer server, long now) {
        MatchSetupData setup = MatchSetupData.get(server);
        ResourceKey<Level> dimension = setup.breakthroughJetPathDimension();
        ServerLevel level = dimension == null ? null : server.getLevel(dimension);
        List<MatchSetupData.JetWaypoint> savedPath = setup.breakthroughJetPath();
        if (level == null || savedPath.size() < 2) {
            abortStartup(server, "The saved jet route or its dimension is unavailable.");
            return;
        }
        flightPath = buildFlightPath(level, savedPath);
        if (flightPath.size() < 2) {
            abortStartup(server, "The saved jet route does not contain a flyable path.");
            return;
        }
        Vec3 first = flightPath.get(0);
        Vec3 second = flightPath.get(1);
        float yaw = routeYaw(first, second);
        float pitch = routePitch(first, second);
        Entity jet = MatchVehicleSupport.spawnBreakthroughVehicle(server, MatchManager.Team.ATTACKERS,
                MatchConfig.BREAKTHROUGH_JET_MODEL_ID.get(), first.x, first.y, first.z,
                yaw, pitch, true, null);
        if (jet == null) {
            abortStartup(server, "The configured A-10 could not be spawned at the saved jet route.");
            return;
        }
        jetId = jet.getUUID();
        jetEntity = jet;
        Entity pilot = jet.getFirstPassenger();
        if (!(pilot instanceof LivingEntity)) {
            abortStartup(server, "The spawned A-10 has no seated NPC pilot.");
            return;
        }
        pilotId = pilot.getUUID();
        if (!createCinematicCamera(jet)) {
            abortStartup(server, "The jet cutscene camera could not be created.");
            return;
        }

        MatchSetupData.SpawnArea aaArea = setup.breakthroughAaArea();
        MatchSetupData.Spawn defenderSpawn = setup.spawn("defender");
        float truckYaw = defenderSpawn == null ? 0.0F : defenderSpawn.yaw();
        aaTrucks.clear();
        for (int i = 0; i < BREAKTHROUGH_AA_VEHICLE_COUNT; i++) {
            Entity truck = aaArea == null ? null : MatchVehicleSupport.spawnBreakthroughVehicle(
                    server, MatchManager.Team.DEFENDERS, MatchConfig.BREAKTHROUGH_AA_TRUCK_MODEL_ID.get(),
                    aaArea.x(), aaArea.y(), aaArea.z(), truckYaw, 0.0F, false, aaArea);
            if (truck == null) {
                abortStartup(server, "Both anti-air vehicles must spawn safely inside /df breakthrough setaa.");
                return;
            }
            Entity crew = truck.getFirstPassenger();
            if (!(crew instanceof net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit)) {
                abortStartup(server, "An anti-air vehicle has no seated defender NPC crew member.");
                return;
            }
            aaTrucks.add(new AaTruckTrack(truck, crew.getUUID()));
        }

        phase = Phase.JET_START_FADE_OUT;
        phaseDeadline = now + MatchConfig.BREAKTHROUGH_FADE_IN_TICKS.get();
        jetMissilesFired = 0;
        lastJetShotTick = now - JET_MISSILE_INTERVAL_TICKS;
        nextAaShotTick = now;
        aaMissilesRemaining = 4;
        aaReloadAt = 0L;
        ALERTED_HELICOPTERS.clear();
        flightSegment = 0;
        segmentDistance = 0.0D;
        scriptedAaBeatDone = false;
        scriptedAaBeatTick = now + 20L;
        scriptedCrashStartedAt = 0L;
        PREVIOUS_GAME_MODES.clear();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (MatchManager.assignedTeamOf(player) != MatchManager.Team.ATTACKERS) continue;
            PREVIOUS_GAME_MODES.put(player.getUUID(),
                    new PlayerSnapshot(player.gameMode.getGameModeForPlayer(), player.getCamera()));
            player.setGameMode(GameType.SPECTATOR);
            player.setCamera(cinematicCamera);
        }
        sendCutscenePacket(server, PacketBreakthroughCutscene.fadeToBlack(
                MatchConfig.BREAKTHROUGH_FADE_IN_TICKS.get()));
        broadcast(server, "Breakthrough opening cutscene started.");
    }

    private static boolean createCinematicCamera(Entity jet) {
        if (!(jet.level() instanceof ServerLevel level)) return false;
        ArmorStand camera = new ArmorStand(level, jet.getX(), jet.getY(), jet.getZ());
        camera.setInvisible(true);
        camera.setNoGravity(true);
        camera.setInvulnerable(true);
        camera.setSilent(true);
        if (!level.addFreshEntity(camera)) {
            camera.discard();
            LOGGER.error("The server rejected the Breakthrough cutscene camera entity.");
            return false;
        }
        cinematicCamera = camera;
        cinematicCameraId = camera.getUUID();
        updateCinematicCamera(jet);
        return true;
    }

    private static void updateCinematicCamera(Entity jet) {
        Entity camera = cinematicCamera;
        if (camera == null || camera.isRemoved() || camera.level() != jet.level()) return;
        double yawRadians = Math.toRadians(jet.getYRot());
        Vec3 cameraPosition = jet.position().add(Math.sin(yawRadians) * 22.0D,
                8.0D, -Math.cos(yawRadians) * 22.0D);
        Vec3 direction = jet.position().add(0.0D, 2.0D, 0.0D).subtract(cameraPosition);
        Vec3 previous = camera.position();
        camera.setPos(cameraPosition.x, cameraPosition.y, cameraPosition.z);
        camera.setYRot(routeYaw(Vec3.ZERO, direction));
        camera.setXRot(routePitch(Vec3.ZERO, direction));
        camera.setDeltaMovement(cameraPosition.subtract(previous));
    }

    private static void prepareHelicopterInsertion(MinecraftServer server) {
        MatchSetupData setup = MatchSetupData.get(server);
        BombSiteZone site = setup.breakthroughBombSite();
        if (site == null) {
            abortStartup(server, "The Breakthrough bomb site is not configured.");
            return;
        }
        ServerLevel level = server.getLevel(site.dimension());
        if (level == null) {
            abortStartup(server, "The Breakthrough bomb-site dimension is unavailable.");
            return;
        }

        List<ServerPlayer> players = server.getPlayerList().getPlayers().stream()
                .filter(player -> MatchManager.assignedTeamOf(player) == MatchManager.Team.ATTACKERS
                        && player.isAlive() && !player.isSpectator())
                .toList();
        List<net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit> ai =
                MatchManager.livingMatchUnits(server, MatchManager.Team.ATTACKERS);
        List<Entity> passengers = new ArrayList<>(players.size() + ai.size());
        passengers.addAll(players);
        passengers.addAll(ai);
        if (passengers.isEmpty()) {
            MatchManager.end(server, MatchManager.Team.DEFENDERS);
            return;
        }

        String configured = MatchConfig.BREAKTHROUGH_HELICOPTER_MODEL_ID.get();
        String model = MatchVehicleSupport.resolveBreakthroughHelicopterModel(server, configured);
        if (model == null) {
            abortStartup(server, "No configured or fallback AshVehicle transport with usable seats is available.");
            return;
        }
        if (!model.equals(configured)) {
            LOGGER.warn("Configured Breakthrough helicopter '{}' is unavailable; using '{}'.", configured, model);
        }

        MatchSetupData.Spawn spawn = setup.breakthroughHeliSpawn();
        Entity firstAttacker = passengers.get(0);
        double startX = spawn == null ? firstAttacker.getX() : spawn.x();
        double startZ = spawn == null ? firstAttacker.getZ() : spawn.z();
        float yaw = spawn == null ? firstAttacker.getYRot() : spawn.yaw();
        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(startX), Mth.floor(startZ));
        double startY = Math.max(spawn == null ? groundY + 28.0D : spawn.y(), groundY + 12.0D);
        Entity first = MatchVehicleSupport.spawnBreakthroughVehicle(server, MatchManager.Team.ATTACKERS,
                model, startX, startY, startZ, yaw, 0.0F, true, null);
        if (first == null) {
            abortStartup(server, "The first transport helicopter could not spawn.");
            return;
        }
        int seatCount = MatchVehicleSupport.breakthroughSeatCount(first);
        int passengerCapacity = seatCount - 1;
        if (passengerCapacity < 1) {
            abortStartup(server, "The transport helicopter has no seats after its NPC pilot seat.");
            return;
        }
        int requiredHelicopters = Math.max(1,
                (passengers.size() + passengerCapacity - 1) / passengerCapacity);
        helicopters.clear();

        List<Entity> fleet = new ArrayList<>(requiredHelicopters);
        fleet.add(first);
        for (int i = 1; i < requiredHelicopters; i++) {
            double angle = yaw * Mth.DEG_TO_RAD + Math.PI / 2.0D;
            double offset = ((i + 1) / 2) * 22.0D * (i % 2 == 0 ? 1.0D : -1.0D);
            double x = startX + Math.cos(angle) * offset;
            double z = startZ + Math.sin(angle) * offset;
            Entity vehicle = MatchVehicleSupport.spawnBreakthroughVehicle(server,
                    MatchManager.Team.ATTACKERS, model, x, startY, z, yaw, 0.0F, true, null);
            if (vehicle == null) {
                abortStartup(server, "Could not safely spawn every required transport helicopter.");
                return;
            }
            fleet.add(vehicle);
        }

        int passengerIndex = 0;
        BlockPos objective = new BlockPos(site.centerX(),
                level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, site.centerX(), site.centerZ()),
                site.centerZ());
        for (Entity vehicle : fleet) {
            Entity pilot = vehicle.getFirstPassenger();
            if (!(pilot instanceof net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit)
                    || MatchVehicleSupport.breakthroughSeatCount(vehicle) < 2) {
                abortStartup(server, "A transport helicopter did not create its NPC pilot in seat 1.");
                return;
            }
            int capacity = MatchVehicleSupport.breakthroughSeatCount(vehicle) - 1;
            List<UUID> onboard = new ArrayList<>(capacity);
            for (int seat = 0; seat < capacity && passengerIndex < passengers.size(); seat++) {
                Entity passenger = passengers.get(passengerIndex++);
                onboard.add(passenger.getUUID());
            }
            List<Vec3> route = buildHelicopterPath(level, vehicle.position(),
                    new Vec3(objective.getX() + 0.5D, objective.getY(), objective.getZ() + 0.5D));
            if (route.size() < 2) {
                abortStartup(server, "Could not build a safe terrain-aware helicopter route.");
                return;
            }
            vehicle.setNoGravity(true);
            vehicle.setDeltaMovement(Vec3.ZERO);
            helicopters.add(new HelicopterTrack(vehicle, pilot.getUUID(), onboard, route, vehicle.position()));
        }

        broadcast(server, "Transport aircraft staged. Boarding attackers before insertion.");
    }

    private static void beginHelicopterBoarding(MinecraftServer server, long now) {
        helicopters.clear();
        prepareHelicopterInsertion(server);
        if (MatchManager.mode() != MatchManager.Mode.BREAKTHROUGH) return;
        phase = Phase.HELI_BOARDING;
        phaseDeadline = 0L;
        nextBoardingAttemptTick = now;
        nextBoardingNoticeTick = now;
        tickHelicopterBoarding(server, now);
    }

    private static void tickHelicopterBoarding(MinecraftServer server, long now) {
        pinStagedHelicopters();
        if (now >= nextBoardingAttemptTick) {
            reboardUnseatedAttackers(server);
            nextBoardingAttemptTick = now + 10L;
        }
        if (!allAttackersSeated(server)) {
            if (now >= nextBoardingNoticeTick) {
                broadcast(server, "Waiting for all attacker passengers to board: "
                        + helicopterPassengersRemaining(server) + " confirmed.");
                nextBoardingNoticeTick = now + 100L;
            }
            return;
        }
        phase = Phase.HELI_INSERTION;
        phaseDeadline = now + 1_200L;
        for (HelicopterTrack track : helicopters) track.boarded = true;
        broadcast(server, "Transport insertion underway: " + helicopters.size() + " helicopter(s).");
    }

    private static boolean allAttackersSeated(MinecraftServer server) {
        for (HelicopterTrack track : helicopters) {
            for (UUID passengerId : track.passengerIds) {
                Entity passenger = findEntity(server, passengerId);
                if (passenger instanceof LivingEntity living && living.isAlive()
                        && MatchManager.teamOf(passenger) == MatchManager.Team.ATTACKERS
                        && passenger.getVehicle() != track.entity) return false;
            }
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (MatchManager.assignedTeamOf(player) == MatchManager.Team.ATTACKERS
                    && player.isAlive() && !player.isSpectator()
                    && !isSeatedInTrackedHelicopter(player)) return false;
        }
        return !helicopters.isEmpty();
    }

    private static boolean isSeatedInTrackedHelicopter(Entity passenger) {
        Entity vehicle = passenger.getVehicle();
        return vehicle != null && helicopters.stream().anyMatch(track ->
                track.entity == vehicle && track.passengerIds.contains(passenger.getUUID()));
    }

    private static void reboardUnseatedAttackers(MinecraftServer server) {
        for (HelicopterTrack track : helicopters) {
            for (int i = 0; i < track.passengerIds.size(); i++) {
                Entity passenger = findEntity(server, track.passengerIds.get(i));
                if (!(passenger instanceof LivingEntity living) || !living.isAlive()
                        || living.getVehicle() == track.entity) continue;
                if (passenger instanceof ServerPlayer player) {
                    if (player.isSpectator()) player.setGameMode(GameType.SURVIVAL);
                    player.teleportTo((ServerLevel) track.entity.level(), track.entity.getX(),
                            track.entity.getY() + 1.0D, track.entity.getZ(), track.entity.getYRot(), 0.0F);
                } else {
                    passenger.teleportTo(track.entity.getX(), track.entity.getY() + 1.0D, track.entity.getZ());
                }
                int seatNumber = i + 2;
                boolean seated = MatchVehicleSupport.seatBreakthroughPassenger(track.entity, passenger, seatNumber);
                if (passenger.getVehicle() != track.entity) {
                    passenger.startRiding(track.entity, true);
                }
                if (!seated && passenger.getVehicle() != track.entity) {
                    LOGGER.warn("Attacker {} is not mounted yet; boarding will retry.",
                            passenger.getName().getString());
                }
            }
        }
    }

    private static void pinStagedHelicopters() {
        for (HelicopterTrack track : helicopters) {
            if (track.boarded) continue;
            track.entity.setNoGravity(true);
            track.entity.setPos(track.boardingPosition.x, track.boardingPosition.y, track.boardingPosition.z);
            track.entity.setDeltaMovement(Vec3.ZERO);
        }
    }

    private static void pinDisabledAaVehicles() {
        for (AaTruckTrack track : aaTrucks) {
            if (!track.disabled || track.disabledPosition == null || track.entity.isRemoved()) continue;
            track.entity.setPos(track.disabledPosition.x, track.disabledPosition.y, track.disabledPosition.z);
            track.entity.setDeltaMovement(Vec3.ZERO);
        }
    }

    private static List<Vec3> buildHelicopterPath(ServerLevel level, Vec3 start, Vec3 objective) {
        double dx = objective.x - start.x;
        double dz = objective.z - start.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < 1.0D) return List.of();
        double dropDistance = Math.min(MatchConfig.BREAKTHROUGH_PARADROP_DISTANCE.get(),
                Math.max(8.0D, distance - 8.0D));
        double fraction = (distance - dropDistance) / distance;
        double dropX = start.x + dx * fraction;
        double dropZ = start.z + dz * fraction;
        int points = Math.max(8, (int) Math.ceil(Math.hypot(dropX - start.x, dropZ - start.z) / 8.0D));
        List<Vec3> raw = new ArrayList<>(points + 1);
        for (int i = 0; i <= points; i++) {
            double t = i / (double) points;
            double x = Mth.lerp(t, start.x, dropX);
            double z = Mth.lerp(t, start.z, dropZ);
            int blockX = Mth.floor(x);
            int blockZ = Mth.floor(z);
            BlockPos column = new BlockPos(blockX, level.getMinBuildHeight(), blockZ);
            if (!level.hasChunkAt(column)) level.getChunkAt(column);
            int terrainY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, blockX, blockZ);
            double eased = t * t * (3.0D - 2.0D * t);
            double climbY = Mth.lerp(eased, start.y, Math.max(start.y, terrainY + 32.0D));
            raw.add(new Vec3(x, Math.max(terrainY + 28.0D, climbY), z));
        }
        List<Vec3> smoothed = new ArrayList<>(raw.size());
        for (int i = 0; i < raw.size(); i++) {
            Vec3 point = raw.get(i);
            if (i == 0 || i == raw.size() - 1) {
                smoothed.add(point);
            } else {
                double y = Math.max(point.y, (raw.get(i - 1).y + 2.0D * point.y + raw.get(i + 1).y) / 4.0D);
                smoothed.add(new Vec3(point.x, y, point.z));
            }
        }
        return List.copyOf(smoothed);
    }

    private static void tickHelicopterInsertion(MinecraftServer server, long now) {
        boolean allArrived = true;
        for (HelicopterTrack track : List.copyOf(helicopters)) {
            Entity vehicle = resolveTrackedEntity(server, track.entity.getUUID(), track.entity);
            if (vehicle == null || MatchVehicleSupport.isVehicleDestroyed(vehicle)) {
                track.emergency = true;
                continue;
            }
            track.entity = vehicle;
            MatchVehicleSupport.evadeBreakthroughMissile(vehicle);
            if (vehicle.isOnFire() || MatchVehicleSupport.isBreakthroughVehicleDamaged(vehicle, 0.95D)) {
                if (!track.emergency) track.emergencySince = now;
                track.emergency = true;
            }
            if (track.emergency) {
                track.arrived = true;
                vehicle.setDeltaMovement(Vec3.ZERO);
                Entity nextAi = track.passengerIds.stream()
                        .map(id -> findEntity(server, id))
                        .filter(entity -> entity instanceof net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit
                                && entity.getVehicle() == vehicle)
                        .findFirst().orElse(null);
                if (nextAi instanceof LivingEntity living && now >= track.nextReleaseTick) {
                    releasePassenger(living, vehicle);
                    track.nextReleaseTick = now + 10L + Math.floorMod(living.getUUID().hashCode(), 11);
                }
                if (now - track.emergencySince >= 100L) {
                    for (UUID id : track.passengerIds) {
                        Entity passenger = findEntity(server, id);
                        if (passenger instanceof LivingEntity living && living.isAlive()
                                && living.getVehicle() == vehicle) releasePassenger(living, vehicle);
                    }
                }
            } else if (!track.arrived) {
                flyHelicopter(track);
                allArrived &= track.arrived;
            }
        }
        if (now >= phaseDeadline) {
            for (HelicopterTrack track : helicopters) {
                if (!track.arrived) {
                    if (!track.emergency) track.emergencySince = now;
                    track.emergency = true;
                }
            }
            phase = Phase.PARADROP;
            phaseDeadline = now + 1_200L;
            preparePassengersForDrop(server);
            return;
        }
        if (allArrived && !helicopters.isEmpty()) {
            phase = Phase.PARADROP;
            phaseDeadline = now + 1_200L;
            preparePassengersForDrop(server);
        }
    }

    private static void preparePassengersForDrop(MinecraftServer server) {
        for (HelicopterTrack track : helicopters) {
            for (UUID id : track.passengerIds) {
                Entity passenger = findEntity(server, id);
                if (passenger instanceof LivingEntity living) prepareParachute(living);
            }
        }
    }

    private static void tickParadrop(MinecraftServer server, long now) {
        boolean allAiReleased = true;
        boolean allPassengersLanded = true;
        boolean forceRelease = now >= phaseDeadline;
        for (HelicopterTrack track : List.copyOf(helicopters)) {
            Entity vehicle = resolveTrackedEntity(server, track.entity.getUUID(), track.entity);
            if (vehicle != null && !MatchVehicleSupport.isVehicleDestroyed(vehicle)) {
                track.entity = vehicle;
                MatchVehicleSupport.evadeBreakthroughMissile(vehicle);
                if ((vehicle.isOnFire() || MatchVehicleSupport.isBreakthroughVehicleDamaged(vehicle, 0.95D))
                        && !track.emergency) {
                    track.emergency = true;
                    track.emergencySince = now;
                }
                Entity nextAi = null;
                Entity nextPlayer = null;
                for (UUID id : track.passengerIds) {
                    Entity passenger = findEntity(server, id);
                    if (!(passenger instanceof LivingEntity living) || !living.isAlive()) continue;
                    if (living instanceof net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit
                            && living.getVehicle() == vehicle) {
                        nextAi = living;
                        allAiReleased = false;
                    }
                    if (living instanceof ServerPlayer && living.getVehicle() == vehicle
                            && nextPlayer == null) nextPlayer = living;
                    if (living.getVehicle() == vehicle || !living.onGround()) allPassengersLanded = false;
                }
                if (nextAi instanceof LivingEntity living && now >= track.nextReleaseTick) {
                    releasePassenger(living, vehicle);
                    track.nextReleaseTick = now + 10L + Math.floorMod(living.getUUID().hashCode(), 11);
                } else if (nextPlayer instanceof LivingEntity living
                        && (forceRelease || track.emergency && now - track.emergencySince >= 100L)
                        && now >= track.nextReleaseTick) {
                    releasePassenger(living, vehicle);
                    track.nextReleaseTick = now + 10L + Math.floorMod(living.getUUID().hashCode(), 11);
                }
            } else {
                track.emergency = true;
                Entity nextPassenger = null;
                for (UUID id : track.passengerIds) {
                    Entity passenger = findEntity(server, id);
                    if (!(passenger instanceof LivingEntity living) || !living.isAlive()
                            || living.getVehicle() != track.entity) continue;
                    allPassengersLanded = false;
                    if (living instanceof net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit) {
                        allAiReleased = false;
                        nextPassenger = living;
                        break;
                    }
                    if (nextPassenger == null) nextPassenger = living;
                }
                if (nextPassenger instanceof LivingEntity living && now >= track.nextReleaseTick) {
                    releasePassenger(living, track.entity);
                    track.nextReleaseTick = now + 10L + Math.floorMod(living.getUUID().hashCode(), 11);
                }
            }
        }

        if (!hasLivingPassenger(server)) {
            MatchManager.end(server, MatchManager.Team.DEFENDERS);
            return;
        }
        if (attackStartedAt == 0L && hasLandedAttacker(server)) {
            attackStartedAt = now;
            BombSiteZone site = MatchSetupData.get(server).breakthroughBombSite();
            if (site == null) {
                abortStartup(server, "The Breakthrough bomb site disappeared before the attack began.");
                return;
            }
            SearchAndDestroyManager.startBreakthroughRound(server, site,
                    MatchConfig.BREAKTHROUGH_ATTACK_SECONDS.get());
            broadcast(server, "Breakthrough attack phase started: "
                    + MatchConfig.BREAKTHROUGH_ATTACK_SECONDS.get() + " seconds.");
        }
        if (forceRelease && attackStartedAt == 0L) {
            phaseDeadline = now + 200L;
        }
        if (attackStartedAt != 0L && allAiReleased && allPassengersLanded) {
            phase = Phase.ATTACK_TIMER;
        }
    }

    private static void releasePassenger(LivingEntity passenger, Entity vehicle) {
        passenger.stopRiding();
        passenger.setPos(vehicle.getX(), vehicle.getY() - 2.0D, vehicle.getZ());
        passenger.setDeltaMovement(new Vec3(0.0D, -0.15D, 0.0D));
        passenger.resetFallDistance();
        prepareParachute(passenger);
    }

    private static void tickParachutes(MinecraftServer server) {
        for (HelicopterTrack track : helicopters) {
            for (UUID id : track.passengerIds) {
                Entity entity = findEntity(server, id);
                if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isPassenger()) continue;
                double groundY = living.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        Mth.floor(living.getX()), Mth.floor(living.getZ()));
                if (living.getY() - groundY < 8.0D || living.getDeltaMovement().y >= 0.0D) continue;
                BreakthroughParachuteSupport.equipIfMissing(living);
                BreakthroughParachuteSupport.openIfEquipped(living);
                Vec3 movement = living.getDeltaMovement();
                living.setDeltaMovement(movement.x, Math.max(movement.y, -0.22D), movement.z);
                living.resetFallDistance();
            }
        }
    }

    private static void prepareParachute(LivingEntity passenger) {
        if (BreakthroughParachuteSupport.equipIfMissing(passenger)) {
            BreakthroughParachuteSupport.openIfEquipped(passenger);
        }
    }

    private static boolean hasLandedAttacker(MinecraftServer server) {
        for (HelicopterTrack track : helicopters) {
            for (UUID id : track.passengerIds) {
                Entity entity = findEntity(server, id);
                if (entity instanceof LivingEntity living && living.isAlive()
                        && !living.isPassenger() && living.onGround()) return true;
            }
        }
        return false;
    }

    private static boolean hasLivingPassenger(MinecraftServer server) {
        return helicopters.stream().flatMap(track -> track.passengerIds.stream())
                .map(id -> findEntity(server, id))
                .anyMatch(entity -> entity instanceof LivingEntity living && living.isAlive());
    }

    private static void flyHelicopter(HelicopterTrack track) {
        if (track.path.size() < 2) {
            track.arrived = true;
            return;
        }
        Vec3 previous = track.entity.position();
        double remaining = HELICOPTER_SPEED_BLOCKS_PER_TICK;
        while (remaining > 0.0D && track.segment < track.path.size() - 1) {
            Vec3 from = track.path.get(track.segment);
            Vec3 to = track.path.get(track.segment + 1);
            double length = from.distanceTo(to);
            if (length < 0.001D) {
                track.segment++;
                track.segmentDistance = 0.0D;
                continue;
            }
            double step = Math.min(remaining, length - track.segmentDistance);
            track.segmentDistance += step;
            remaining -= step;
            if (track.segmentDistance >= length) {
                track.segment++;
                track.segmentDistance = 0.0D;
            }
        }
        Vec3 position;
        Vec3 direction;
        if (track.segment >= track.path.size() - 1) {
            position = track.path.get(track.path.size() - 1);
            direction = position.subtract(track.path.get(track.path.size() - 2));
            track.arrived = true;
        } else {
            Vec3 from = track.path.get(track.segment);
            Vec3 to = track.path.get(track.segment + 1);
            position = from.lerp(to, track.segmentDistance / Math.max(0.001D, from.distanceTo(to)));
            direction = to.subtract(from);
        }
        Entity heli = track.entity;
        heli.setPos(position.x, position.y, position.z);
        heli.setYRot(Mth.rotLerp(0.2F, heli.getYRot(), routeYaw(Vec3.ZERO, direction)));
        heli.setXRot(Mth.rotLerp(0.2F, heli.getXRot(), routePitch(Vec3.ZERO, direction)));
        heli.setDeltaMovement(position.subtract(previous));
        if (track.arrived) heli.setDeltaMovement(Vec3.ZERO);
    }

    private static int helicopterPassengersRemaining(MinecraftServer server) {
        int remaining = 0;
        for (HelicopterTrack track : helicopters) {
            for (UUID id : track.passengerIds) {
                Entity passenger = findEntity(server, id);
                if (passenger != null && passenger.getVehicle() == track.entity) remaining++;
            }
        }
        return remaining;
    }

    private static void fireTruckMissileAtHelicopters(MinecraftServer server, long now) {
        if (aaTrucks.isEmpty() || now < nextAaShotTick) return;
        if (!canFireAaMissile(now)) return;
        for (AaTruckTrack track : resolveActiveAaTrucks(server)) {
            Entity truck = track.entity;
            Entity target = helicopters.stream()
                    .map(candidate -> resolveTrackedEntity(server, candidate.entity.getUUID(), candidate.entity))
                    .filter(candidate -> candidate != null && candidate.isAlive() && !candidate.isRemoved()
                            && candidate.level() == truck.level()
                            && truck.distanceToSqr(candidate)
                            <= (double) MatchConfig.BREAKTHROUGH_AA_MISSILE_RANGE.get()
                            * MatchConfig.BREAKTHROUGH_AA_MISSILE_RANGE.get()
                            && MatchVehicleSupport.hasLineOfSight(truck, candidate))
                    .min(java.util.Comparator.comparingDouble(truck::distanceToSqr))
                    .orElse(null);
            if (target == null) continue;
            Entity crew = findPassenger(truck, track.crewId);
            if (!(crew instanceof net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit gunner)) continue;
            onHelicopterSpotted(server, target, gunner);
            if (launchAaMissile(gunner, target, now)) {
                onHelicopterMissileLaunched(server, target, gunner);
                return;
            }
        }
    }

    private static boolean canFireAaMissile(long now) {
        if (aaMissilesRemaining > 0) return true;
        if (now < aaReloadAt) return false;
        aaMissilesRemaining = 4;
        return true;
    }

    private static boolean launchAaMissile(net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit gunner,
                                           Entity target, long now) {
        if (MatchVehicleSupport.launchAntiAirMissile(gunner, target)) {
            aaMissilesRemaining--;
            nextAaShotTick = now + MatchConfig.BREAKTHROUGH_AA_FIRE_INTERVAL_TICKS.get();
            if (aaMissilesRemaining == 0) aaReloadAt = nextAaShotTick + 200L;
            return true;
        }
        nextAaShotTick = now + 20L;
        return false;
    }

    private static void reactToHelicopterApproach(MinecraftServer server, Entity helicopter) {
        HelicopterTrack track = helicopters.stream()
                .filter(candidate -> candidate.entity.getUUID().equals(helicopter.getUUID()))
                .findFirst().orElse(null);
        if (track == null || track.path.isEmpty()) return;
        Vec3 approach = track.path.get(track.path.size() - 1);
        Vec3 direction = track.path.size() > 1
                ? track.path.get(track.path.size() - 1).subtract(track.path.get(track.path.size() - 2))
                .multiply(1.0D, 0.0D, 1.0D).normalize()
                : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 flank = new Vec3(-direction.z, 0.0D, direction.x);
        List<net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit> defenders =
                MatchManager.livingMatchUnits(server, MatchManager.Team.DEFENDERS).stream()
                        .filter(unit -> !unit.isPassenger() && unit.getTarget() == null)
                        .sorted(java.util.Comparator.comparingDouble(unit -> unit.distanceToSqr(approach)))
                        .limit(2).toList();
        for (int i = 0; i < defenders.size(); i++) {
            var defender = defenders.get(i);
            Vec3 position = approach.add(flank.scale(i == 0 ? -14.0D : 14.0D));
            int x = Mth.floor(position.x);
            int z = Mth.floor(position.z);
            int y = defender.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            defender.getNavigation().moveTo(x + 0.5D, y, z + 0.5D, 0.9D);
        }
    }

    private static List<Vec3> buildFlightPath(ServerLevel level, List<MatchSetupData.JetWaypoint> savedPath) {
        List<Vec3> result = new ArrayList<>(savedPath.size());
        for (MatchSetupData.JetWaypoint waypoint : savedPath) {
            int x = Mth.floor(waypoint.x());
            int z = Mth.floor(waypoint.z());
            BlockPos column = new BlockPos(x, level.getMinBuildHeight(), z);
            if (!level.hasChunkAt(column)) level.getChunkAt(column);
            int terrainY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            double safeY = Math.max(waypoint.y(), terrainY + 24.0D);
            if (safeY >= level.getMaxBuildHeight() - 6.0D) return List.of();
            result.add(new Vec3(waypoint.x(), safeY, waypoint.z()));
        }
        return List.copyOf(result);
    }

    private static void flyJet(Entity jet) {
        if (!(jet.level() instanceof ServerLevel level) || flightPath.size() < 2) return;
        Vec3 previous = jet.position();
        double remaining = JET_SPEED_BLOCKS_PER_TICK;
        while (remaining > 0.0D && flightSegment < flightPath.size() - 1) {
            Vec3 from = flightPath.get(flightSegment);
            Vec3 to = flightPath.get(flightSegment + 1);
            double length = from.distanceTo(to);
            if (length < 0.001D) {
                flightSegment++;
                segmentDistance = 0.0D;
                continue;
            }
            double step = Math.min(remaining, length - segmentDistance);
            segmentDistance += step;
            remaining -= step;
            if (segmentDistance >= length) {
                flightSegment++;
                segmentDistance = 0.0D;
            }
        }
        Vec3 position;
        Vec3 direction;
        if (flightSegment >= flightPath.size() - 1) {
            position = flightPath.get(flightPath.size() - 1);
            direction = flightPath.get(flightPath.size() - 1)
                    .subtract(flightPath.get(flightPath.size() - 2));
        } else {
            Vec3 from = flightPath.get(flightSegment);
            Vec3 to = flightPath.get(flightSegment + 1);
            double length = Math.max(0.001D, from.distanceTo(to));
            position = from.lerp(to, segmentDistance / length);
            direction = to.subtract(from);
        }
        BlockPos current = BlockPos.containing(position);
        if (!level.hasChunkAt(current)) level.getChunkAt(current);
        float yaw = Mth.rotLerp(0.18F, jet.getYRot(), routeYaw(Vec3.ZERO, direction));
        float pitch = Mth.rotLerp(0.18F, jet.getXRot(), routePitch(Vec3.ZERO, direction));
        jet.setPos(position.x, position.y, position.z);
        jet.setYRot(yaw);
        jet.setXRot(pitch);
        jet.setDeltaMovement(position.subtract(previous));
    }

    private static void fireJetMissilesAtAaTruck(Entity jet, List<AaTruckTrack> activeTrucks, long now) {
        int missileLimit = MatchConfig.BREAKTHROUGH_JET_MISSILE_COUNT.get();
        if (jetMissilesFired >= missileLimit || now - lastJetShotTick < JET_MISSILE_INTERVAL_TICKS
                || !(findPassenger(jet, pilotId) instanceof LivingEntity pilot)) return;
        AaTruckTrack targetTrack = activeTrucks.stream().filter(track -> !track.disabled)
                .min(java.util.Comparator.comparingDouble(track -> track.entity.distanceToSqr(jet)))
                .orElse(null);
        if (targetTrack == null) return;
        Entity truck = targetTrack.entity;
        if (jet.distanceToSqr(truck) > JET_MISSILE_RANGE * JET_MISSILE_RANGE) return;
        double hitChance = MatchConfig.BREAKTHROUGH_JET_MISSILE_HIT_CHANCE.get();
        boolean hit = jet.level().getRandom().nextDouble() < hitChance;
        Vec3 targetPoint = truck.position();
        if (!hit) {
            Vec3 forward = truck.position().subtract(jet.position()).multiply(1.0D, 0.0D, 1.0D).normalize();
            if (forward.lengthSqr() < 0.001D) forward = new Vec3(0.0D, 0.0D, 1.0D);
            Vec3 lateral = new Vec3(-forward.z, 0.0D, forward.x)
                    .scale(jet.level().getRandom().nextBoolean() ? 14.0D : -14.0D);
            targetPoint = truck.position().add(forward.scale(8.0D)).add(lateral);
        }
        if (MatchVehicleSupport.fireBreakthroughJetMissile(jet, pilot, truck, hit, targetPoint)) {
            jetMissilesFired++;
            lastJetShotTick = now;
            PENDING_JET_SHOTS.addLast(now);
        } else if (now - lastJetFireFailureLog >= 100L) {
            lastJetFireFailureLog = now;
            LOGGER.warn("Breakthrough A-10 could not fire its configured Missile weapon; it will retry.");
        }
    }

    private static void performScriptedAaBeat(MinecraftServer server, Entity jet,
                                              List<AaTruckTrack> activeTrucks, long now) {
        if (activeTrucks.size() < 2) {
            LOGGER.error("Breakthrough scripted AA beat requires both AA vehicles; found {}.",
                    activeTrucks.size());
            return;
        }
        AaTruckTrack disabled = activeTrucks.get(0);
        Entity disabledCrew = findPassenger(disabled.entity, disabled.crewId);
        MatchVehicleSupport.disableBreakthroughAaVehicle(disabled.entity,
                disabledCrew instanceof net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit unit ? unit : null);
        disabled.disabled = true;
        disabled.disabledPosition = disabled.entity.position();

        AaTruckTrack shooter = activeTrucks.get(1);
        Entity shooterCrew = findPassenger(shooter.entity, shooter.crewId);
        boolean fired = shooterCrew instanceof net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit gunner
                && MatchVehicleSupport.fireBreakthroughAaWeapon(shooter.entity, gunner, jet);
        if (!fired && shooterCrew instanceof net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit gunner) {
            fired = MatchVehicleSupport.launchAntiAirMissile(gunner, jet);
        }
        if (!fired && shooterCrew instanceof LivingEntity gunner) {
            Vec3 direction = jet.getBoundingBox().getCenter().subtract(gunner.getEyePosition()).normalize();
            SmallFireball fallback = new SmallFireball(gunner.level(), gunner,
                    direction.x, direction.y, direction.z);
            fallback.setOwner(gunner);
            fallback.setPos(gunner.getX(), gunner.getEyeY() - 0.1D, gunner.getZ());
            fired = gunner.level().addFreshEntity(fallback);
            if (fired) trackMissile(fallback);
        }
        if (!fired) LOGGER.error("Breakthrough AA truck could not create its scripted A-10 hit projectile.");

        jet.setInvulnerable(true);
        jet.level().playSound(null, jet.blockPosition(), net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,
                net.minecraft.sounds.SoundSource.HOSTILE, 1.5F, 0.75F);
        if (jet.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.EXPLOSION, jet.getX(), jet.getY(), jet.getZ(),
                    2, 1.2D, 0.8D, 1.2D, 0.0D);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, jet.getX(), jet.getY(), jet.getZ(),
                    16, 1.0D, 1.0D, 1.0D, 0.04D);
        }
        scriptedCrashOrigin = jet.position();
        scriptedCrashStartedAt = Math.max(1L, now);
        scriptedAaBeatDone = true;
        broadcast(server, "AA hit! A-10 taking damage and going down.");
    }

    private static boolean tickScriptedJetCrash(Entity jet, long now) {
        if (scriptedCrashOrigin == null || !(jet.level() instanceof ServerLevel level)) return true;
        long elapsed = Math.max(0L, now - scriptedCrashStartedAt);
        double progress = Mth.clamp(elapsed / 80.0D, 0.0D, 1.0D);
        double radians = Math.toRadians(jet.getYRot());
        double forwardX = -Math.sin(radians);
        double forwardZ = Math.cos(radians);
        double impactX = scriptedCrashOrigin.x + forwardX * 55.0D * progress;
        double impactZ = scriptedCrashOrigin.z + forwardZ * 55.0D * progress;
        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(impactX), Mth.floor(impactZ));
        double impactY = groundY + 1.0D;
        double eased = progress * progress;
        double y = Mth.lerp(eased, scriptedCrashOrigin.y, impactY);
        jet.setNoGravity(true);
        jet.setPos(impactX, y, impactZ);
        jet.setXRot(Mth.rotLerp(0.15F, jet.getXRot(), 65.0F));
        jet.setDeltaMovement(new Vec3(forwardX * 0.7D, -0.5D, forwardZ * 0.7D));
        updateCinematicCamera(jet);
        level.sendParticles(ParticleTypes.FLAME, jet.getX(), jet.getY(), jet.getZ(),
                5, 0.8D, 0.6D, 0.8D, 0.02D);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, jet.getX(), jet.getY(), jet.getZ(),
                8, 1.0D, 0.8D, 1.0D, 0.03D);
        if (progress < 1.0D) return false;
        jet.setPos(impactX, impactY, impactZ);
        jet.setDeltaMovement(Vec3.ZERO);
        jet.setSecondsOnFire(20);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, impactX, impactY, impactZ,
                1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, impactX, impactY + 1.0D, impactZ,
                24, 1.5D, 1.5D, 1.5D, 0.08D);
        level.playSound(null, BlockPos.containing(impactX, impactY, impactZ),
                net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,
                net.minecraft.sounds.SoundSource.HOSTILE, 4.0F, 0.65F);
        return true;
    }

    private static void trackJetMissiles(MinecraftServer server, Entity jet) {
        if (!(jet.level() instanceof ServerLevel level)) return;
        Entity pilot = findEntity(server, pilotId);
        for (Entity entity : level.getEntities(jet, jet.getBoundingBox().inflate(512.0D),
                candidate -> candidate instanceof Projectile
                        && "superbwarfare:agm_65".equals(
                        BuiltInRegistries.ENTITY_TYPE.getKey(candidate.getType()).toString()))) {
            if (!(entity instanceof Projectile missile) || SEEN_JET_MISSILE_IDS.contains(entity.getUUID())) continue;
            Entity owner = missile.getOwner();
            if (owner != null && owner != jet && (pilot == null || !owner.getUUID().equals(pilot.getUUID()))) continue;
            if (owner == null && PENDING_JET_SHOTS.isEmpty()) continue;
            SEEN_JET_MISSILE_IDS.add(entity.getUUID());
            if (!PENDING_JET_SHOTS.isEmpty()) PENDING_JET_SHOTS.removeFirst();
            JET_MISSILE_IDS.add(entity.getUUID());
            trackMissile(missile);
        }
    }

    private static void beginEnding(MinecraftServer server, String reason) {
        if (phase != Phase.JET_START_FADE_OUT && phase != Phase.JET_CUTSCENE) return;
        phase = Phase.JET_END_FADE_OUT;
        phaseDeadline = server.overworld().getGameTime() + MatchConfig.BREAKTHROUGH_FADE_IN_TICKS.get();
        sendCutscenePacket(server, PacketBreakthroughCutscene.fadeToBlack(
                MatchConfig.BREAKTHROUGH_FADE_IN_TICKS.get()));
        broadcast(server, "Breakthrough opening cutscene ending: " + reason + ".");
    }

    private static void abortStartup(MinecraftServer server, String reason) {
        LOGGER.error("Breakthrough opening cutscene could not start: {}", reason);
        broadcast(server, "Breakthrough opening cutscene could not start: " + reason);
        MatchManager.end(server, null);
    }

    private static void restoreSpectators(MinecraftServer server) {
        for (UUID id : List.copyOf(PREVIOUS_GAME_MODES.keySet())) restorePlayer(server, id);
        PREVIOUS_GAME_MODES.clear();
    }

    private static void restorePlayer(@Nullable MinecraftServer server, UUID playerId) {
        PlayerSnapshot snapshot = PREVIOUS_GAME_MODES.get(playerId);
        if (snapshot == null || server == null) return;
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null) return;
        player.setGameMode(snapshot.gameMode());
        Entity camera = snapshot.camera();
        player.setCamera(camera != null && camera.isAlive() && !camera.isRemoved() ? camera : player);
    }

    private static void cleanupJetAndMissiles(MinecraftServer server) {
        discardTrackedEntity(server, jetId, jetEntity);
        discardTrackedEntity(server, cinematicCameraId, cinematicCamera);
        discardEntity(server, pilotId);
        for (Map.Entry<UUID, Entity> entry : List.copyOf(MISSILES.entrySet())) {
            discardTrackedEntity(server, entry.getKey(), entry.getValue());
        }
        jetId = null;
        jetEntity = null;
        cinematicCameraId = null;
        cinematicCamera = null;
        pilotId = null;
        MISSILES.clear();
        JET_MISSILE_IDS.clear();
        SEEN_JET_MISSILE_IDS.clear();
        PENDING_JET_SHOTS.clear();
        ALERTED_HELICOPTERS.clear();
        aaMissilesRemaining = 4;
        aaReloadAt = 0L;
    }

    private static void cleanupAaTruck(MinecraftServer server) {
        for (AaTruckTrack track : List.copyOf(aaTrucks)) {
            discardTrackedEntity(server, track.entity.getUUID(), track.entity);
            discardEntity(server, track.crewId);
        }
        aaTrucks.clear();
    }

    private static List<AaTruckTrack> resolveActiveAaTrucks(MinecraftServer server) {
        cleanupDestroyedAaTrucks(server);
        return aaTrucks.stream().filter(track -> track.entity.isAlive() && !track.entity.isRemoved()).toList();
    }

    private static void cleanupDestroyedAaTrucks(MinecraftServer server) {
        for (AaTruckTrack track : List.copyOf(aaTrucks)) {
            Entity vehicle = resolveTrackedEntity(server, track.entity.getUUID(), track.entity);
            if (vehicle != null) track.entity = vehicle;
            if (vehicle == null && isTemporarilyUnloaded(track.entity)) continue;
            if (vehicle == null || MatchVehicleSupport.isVehicleDestroyed(vehicle)) {
                discardTrackedEntity(server, track.entity.getUUID(), track.entity);
                discardEntity(server, track.crewId);
                aaTrucks.remove(track);
            }
        }
    }

    private static boolean hasTemporarilyUnloadedAaTruck() {
        return aaTrucks.stream().anyMatch(track -> isTemporarilyUnloaded(track.entity));
    }

    private static void discardTrackedEntities(MinecraftServer server) {
        cleanupJetAndMissiles(server);
        cleanupAaTruck(server);
        for (HelicopterTrack track : List.copyOf(helicopters)) {
            for (UUID id : track.passengerIds) {
                Entity passenger = findEntity(server, id);
                if (passenger instanceof LivingEntity living) {
                    BreakthroughParachuteSupport.removeGranted(living);
                }
                if (passenger != null && passenger.getVehicle() == track.entity) passenger.stopRiding();
            }
            discardEntity(server, track.pilotId);
            discardTrackedEntity(server, track.entity.getUUID(), track.entity);
        }
        helicopters.clear();
    }

    private static void clearRuntimeState() {
        PREVIOUS_GAME_MODES.clear();
        MISSILES.clear();
        helicopters.clear();
        JET_MISSILE_IDS.clear();
        SEEN_JET_MISSILE_IDS.clear();
        PENDING_JET_SHOTS.clear();
        ALERTED_HELICOPTERS.clear();
        jetId = null;
        jetEntity = null;
        cinematicCameraId = null;
        cinematicCamera = null;
        pilotId = null;
        aaTrucks.clear();
        flightPath = List.of();
        flightSegment = 0;
        segmentDistance = 0.0D;
        jetMissilesFired = 0;
        lastJetShotTick = -JET_MISSILE_INTERVAL_TICKS;
        nextAaShotTick = 0L;
        aaReloadAt = 0L;
        aaMissilesRemaining = 4;
        phaseDeadline = 0L;
        cutsceneDeadline = 0L;
        nextBoardingAttemptTick = 0L;
        nextBoardingNoticeTick = 0L;
        scriptedAaBeatTick = 0L;
        scriptedCrashStartedAt = 0L;
        scriptedCrashOrigin = null;
        scriptedAaBeatDone = false;
        attackStartedAt = 0L;
        lastJetFireFailureLog = 0L;
    }

    @Nullable
    private static Entity findEntity(MinecraftServer server, @Nullable UUID id) {
        if (id == null) return null;
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(id);
            if (entity != null) return entity;
        }
        return null;
    }

    @Nullable
    private static Entity resolveTrackedEntity(MinecraftServer server, @Nullable UUID id,
                                               @Nullable Entity previous) {
        if (previous != null && isTemporarilyUnloaded(previous)
                && previous.level() instanceof ServerLevel level) {
            level.getChunkAt(previous.blockPosition());
        }
        Entity loaded = findEntity(server, id);
        if (loaded != null) return loaded;
        return previous != null && !previous.isRemoved() ? previous : null;
    }

    private static boolean isTemporarilyUnloaded(@Nullable Entity entity) {
        if (entity == null || !entity.isRemoved()) return false;
        Entity.RemovalReason reason = entity.getRemovalReason();
        return reason == Entity.RemovalReason.UNLOADED_TO_CHUNK
                || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER;
    }

    @Nullable
    private static Entity findPassenger(Entity vehicle, @Nullable UUID id) {
        if (id == null) return null;
        return vehicle.getPassengers().stream()
                .filter(passenger -> id.equals(passenger.getUUID()))
                .findFirst().orElse(null);
    }

    private static void discardEntity(MinecraftServer server, @Nullable UUID id) {
        Entity entity = findEntity(server, id);
        if (entity != null) entity.discard();
    }

    private static void discardTrackedEntity(MinecraftServer server, @Nullable UUID id,
                                             @Nullable Entity previous) {
        Entity entity = resolveTrackedEntity(server, id, previous);
        if (entity != null && !entity.isRemoved()) entity.discard();
    }

    private static void sendCutscenePacket(MinecraftServer server, PacketBreakthroughCutscene packet) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ModNetworking.sendToPlayer(packet, player);
        }
    }

    private static void broadcast(MinecraftServer server, String message) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (MatchManager.assignedTeamOf(player) != null) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal(message));
            }
        }
    }

    private static float routeYaw(Vec3 from, Vec3 to) {
        Vec3 direction = to.subtract(from);
        return (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
    }

    private static float routePitch(Vec3 from, Vec3 to) {
        Vec3 direction = to.subtract(from);
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        return (float) -Math.toDegrees(Math.atan2(direction.y, horizontal));
    }

    private static String describe(MatchSetupData.SpawnArea area) {
        return area == null ? "missing" : "set (radius " + Math.round(area.radius()) + ")";
    }

    private record PlayerSnapshot(GameType gameMode, @Nullable Entity camera) { }

    private static final class AaTruckTrack {
        private Entity entity;
        private final UUID crewId;
        private boolean disabled;
        @Nullable private Vec3 disabledPosition;

        private AaTruckTrack(Entity entity, UUID crewId) {
            this.entity = entity;
            this.crewId = crewId;
        }
    }

    private static final class HelicopterTrack {
        private Entity entity;
        private final UUID pilotId;
        private final List<UUID> passengerIds;
        private final List<Vec3> path;
        private final Vec3 boardingPosition;
        private int segment;
        private double segmentDistance;
        private long nextReleaseTick;
        private boolean arrived;
        private boolean emergency;
        private long emergencySince;
        private boolean boarded;

        private HelicopterTrack(Entity entity, UUID pilotId, List<UUID> passengerIds, List<Vec3> path,
                               Vec3 boardingPosition) {
            this.entity = entity;
            this.pilotId = pilotId;
            this.passengerIds = List.copyOf(passengerIds);
            this.path = path;
            this.boardingPosition = boardingPosition;
        }
    }
}
