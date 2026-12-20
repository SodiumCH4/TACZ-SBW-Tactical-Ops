package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.config.common.MilitaryConfig;
import net.nekoyuni.SimpleEnemyMod.config.common.MatchConfig;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.UUID;

public final class MatchVehicleSupport {
    private static final Logger LOGGER = LoggerFactory.getLogger(MatchVehicleSupport.class);
    private static final String VEHICLE_CLASS = "com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity";
    private static final String TEAM_TAG = "simpleenemymod_match_vehicle_team";
    private static final String AIRCRAFT_TAG = "simpleenemymod_match_aircraft";
    private static final String BREAKTHROUGH_VEHICLE_TAG = "simpleenemymod_breakthrough_vehicle";
    private static final String JAVELIN_MISSILE_CLASS =
            "com.atsuishio.superbwarfare.entity.projectile.JavelinMissileEntity";
    private static final double VEHICLE_TARGET_RANGE = 192.0D;
    private static final long VEHICLE_TARGET_REFRESH_TICKS = 20L;
    private static final long ANTI_AIR_SCAN_TICKS = 10L;
    private static final long ANTI_AIR_FIRE_COOLDOWN = 100L;
    private static final long AIRCRAFT_ROCKET_COOLDOWN = 60L;
    private static final long AIRCRAFT_CANNON_COOLDOWN = 6L;
    private static final long AIRCRAFT_REARM_TICKS = 1_200L;
    private static final List<UUID> VEHICLES = new ArrayList<>();
    private static final Map<UUID, VehicleTrack> VEHICLE_TRACKS = new LinkedHashMap<>();
    private static final Map<UUID, CachedVehicleTarget> VEHICLE_TARGETS = new LinkedHashMap<>();
    private static final Map<UUID, Long> ANTI_AIR_NEXT_FIRE = new LinkedHashMap<>();
    private static final Map<UUID, Long> AIRCRAFT_NEXT_FIRE = new LinkedHashMap<>();
    private static final Map<UUID, Long> AIRCRAFT_REARM_AT = new LinkedHashMap<>();
    private static final Map<UUID, CachedThreat> AIRCRAFT_THREATS = new LinkedHashMap<>();
    private static final Map<UUID, Long> BREAKTHROUGH_DECOY_AT = new LinkedHashMap<>();
    private static final List<PendingVehicleRespawn> VEHICLE_RESPAWNS = new ArrayList<>();
    private static final Set<String> ADAPTER_ERRORS = new HashSet<>();
    private static boolean missingModWarned;
    private static final List<String> OBJECTIVE_GROUND_POOL = List.of(
            "superbwarfare:bmp_2",
            "superbwarfare:lav_150",
            "superbwarfare:lav_25",
            "superbwarfare:bradley",
            "superbwarfare:ztz_99a",
            "superbwarfare:t_90a",
            "superbwarfare:m_1a_2",
            "superbwarfare:plz_05",
            "superbwarfare:type_63"
    );
    private static final Set<String> CONFIGURABLE_GROUND_VEHICLES = Set.of(
            "superbwarfare:lav_ad",
            "superbwarfare:yx_100",
            "superbwarfare:prism_tank",
            "superbwarfare:tow",
            "superbwarfare:wheel_chair",
            "superbwarfare:sodayo_pick_up",
            "superbwarfare:sodayo_pick_up_hmg",
            "superbwarfare:sodayo_pick_up_rocket",
            "superbwarfare:sodayo_pick_up_tow",
            "superbwarfare:mortar"
    );
    private static final int VEHICLE_RESPAWN_TICKS = 40 * 20;
    private static final long DRIVER_RETRY_TICKS = 100L;
    private static final Map<UUID, Long> DRIVER_RETRY_AT = new HashMap<>();
    // LAGFIX-2: Cap newly spawned drivers per vehicle to prevent infinite driver loops on destroyed/bugged vehicles.
    private static final Map<UUID, Integer> DRIVER_SPAWN_COUNT = new HashMap<>();
    private static final int MAX_DRIVERS_PER_VEHICLE = 2;
    // LAGFIX-4: Cache lowercased entity type IDs to avoid per-candidate registry/string allocations in nearestEnemy.
    private static final Map<EntityType<?>, String> ENTITY_ID_CACHE = new HashMap<>();
    private static final Set<String> DRIVER_ERRORS = new HashSet<>();

    private MatchVehicleSupport() {
    }

    static void forgetUnit(UUID unitId) {
        ANTI_AIR_NEXT_FIRE.remove(unitId);
    }

    static void warnIfUnavailable() {
        if (!ModList.get().isLoaded("superbwarfare") && !missingModWarned) {
            missingModWarned = true;
            LOGGER.warn("SuperbWarfare is not installed; match vehicle support will be skipped.");
        }
    }

    static boolean isVehicleId(String value, MinecraftServer server) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id == null || !id.getNamespace().equals("superbwarfare")
                || !ModList.get().isLoaded("superbwarfare")) return false;
        if (!OBJECTIVE_GROUND_POOL.contains(id.toString())
                && !CONFIGURABLE_GROUND_VEHICLES.contains(id.toString())) return false;
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null) return false;
        Entity probe = type.create(server.overworld());
        if (probe == null) return false;
        boolean vehicle = isVehicleEntity(probe);
        probe.discard();
        return vehicle;
    }

    static boolean isBreakthroughVehicleModel(MinecraftServer server, String value, @Nullable String requiredWeapon) {
        if (!ModList.get().isLoaded("superbwarfare")) return false;
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id != null && id.getNamespace().equals("ashvehicle")
                && !ModList.get().isLoaded("ashvehicle")) return false;
        EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        Entity probe = type == null ? null : type.create(server.overworld());
        if (probe == null) return false;
        try {
            if (!isVehicleEntity(probe)
                    || !(invoke(probe, "getMaxPassengers") instanceof Integer passengerCount)
                    || passengerCount < 1) return false;
            if (requiredWeapon == null) return true;
            Object computed = invoke(probe, "computed");
            Object seatResult = invoke(computed, "seats");
            if (!(seatResult instanceof List<?> seats) || seats.isEmpty()) return false;
            Object weaponResult = invoke(seats.get(0), "weapons");
            return weaponResult instanceof List<?> weapons && weapons.contains(requiredWeapon);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.error("Unable to validate Breakthrough vehicle '{}'.", value, exception);
            return false;
        } finally {
            probe.discard();
        }
    }

    static List<String> configurableVehicleSuggestions() {
        return Stream.concat(OBJECTIVE_GROUND_POOL.stream(), CONFIGURABLE_GROUND_VEHICLES.stream())
                .distinct()
                .sorted()
                .toList();
    }

    static void spawnForTeam(MinecraftServer server, MatchManager.Team team, MatchSetupData.Spawn spawn,
                             @Nullable MatchSetupData.Spawn vehicleSpawnOverride,
                             MatchManager.Mode mode, String configuredVehicle,
                             int objectiveGroundVehicleCount, int searchAndDestroyGroundVehicleCount,
                             boolean searchAndDestroyAircraftEnabled) {
        if (!ModList.get().isLoaded("superbwarfare")) {
            warnIfUnavailable();
            return;
        }
        ServerLevel level = server.getLevel(spawn.dimension());
        if (level == null) return;
        MatchSetupData.Spawn vehicleSpawn = vehicleSpawnOverride != null
                ? vehicleSpawnOverride : vehicleSpawnAheadOfInfantry(level, spawn);
        ServerLevel vehicleLevel = server.getLevel(vehicleSpawn.dimension());
        if (vehicleLevel == null) {
            LOGGER.warn("Configured vehicle spawn dimension '{}' is unavailable for {}.",
                    vehicleSpawn.dimension().location(), team);
            return;
        }

        List<String> groundVehicles = new ArrayList<>();
        if (mode == MatchManager.Mode.OBJECTIVE) {
            boolean groundVehicleConfigured = !MatchSetupData.NO_VEHICLE.equalsIgnoreCase(configuredVehicle)
                    && !"off".equalsIgnoreCase(configuredVehicle);
            if (groundVehicleConfigured && objectiveGroundVehicleCount > 0) {
                groundVehicles.add(configuredVehicle);
            }
            if (groundVehicleConfigured && objectiveGroundVehicleCount > 1
                    && !"superbwarfare:lav_ad".equals(configuredVehicle)) {
                groundVehicles.add("superbwarfare:lav_ad");
            }
            List<String> choices = new ArrayList<>(OBJECTIVE_GROUND_POOL);
            choices.remove(configuredVehicle);
            choices.remove("superbwarfare:lav_ad");
            while (groundVehicleConfigured && groundVehicles.size() < objectiveGroundVehicleCount
                    && !choices.isEmpty()) {
                groundVehicles.add(choices.remove(level.getRandom().nextInt(choices.size())));
            }
        } else if (mode == MatchManager.Mode.SEARCH_AND_DESTROY) {
            if (!MatchSetupData.NO_VEHICLE.equalsIgnoreCase(configuredVehicle)
                    && !"off".equalsIgnoreCase(configuredVehicle)) {
                for (int i = 0; i < searchAndDestroyGroundVehicleCount; i++) {
                    groundVehicles.add(configuredVehicle);
                }
            }
        } else if (!MatchSetupData.NO_VEHICLE.equalsIgnoreCase(configuredVehicle)
                && !"off".equalsIgnoreCase(configuredVehicle)) {
            groundVehicles.add(configuredVehicle);
        }

        int ordinal = 0;
        for (String id : groundVehicles) {
            spawnVehicle(vehicleLevel, team, vehicleSpawn, id, ordinal++, false);
        }
        boolean aircraftEnabled = mode == MatchManager.Mode.OBJECTIVE
                && team == MatchManager.Team.ATTACKERS
                || mode == MatchManager.Mode.SEARCH_AND_DESTROY && searchAndDestroyAircraftEnabled;
        if (aircraftEnabled && !hasTrackedAircraft(team)) {
            spawnVehicle(vehicleLevel, team, vehicleSpawn, "superbwarfare:ah_6", ordinal, true);
        }
    }

    private static MatchSetupData.Spawn vehicleSpawnAheadOfInfantry(ServerLevel level,
                                                                     MatchSetupData.Spawn spawn) {
        double yaw = Math.toRadians(spawn.yaw());
        double x = spawn.x() - Math.sin(yaw) * 20.0D;
        double z = spawn.z() + Math.cos(yaw) * 20.0D;
        int blockX = net.minecraft.core.BlockPos.containing(x, spawn.y(), z).getX();
        int blockZ = net.minecraft.core.BlockPos.containing(x, spawn.y(), z).getZ();
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, blockX, blockZ);
        return new MatchSetupData.Spawn(spawn.dimension(), x, y, z, spawn.yaw(), spawn.pitch());
    }

    private static boolean hasTrackedAircraft(MatchManager.Team team) {
        for (VehicleTrack track : VEHICLE_TRACKS.values()) {
            if (track.aircraft() && track.team() == team && !track.entity().isRemoved()) return true;
        }
        return false;
    }

    private static boolean spawnVehicle(ServerLevel level, MatchManager.Team team, MatchSetupData.Spawn spawn,
                                        String value, int ordinal, boolean aircraft) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id == null) return false;
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        Entity vehicle = type == null ? null : type.create(level);
        if (vehicle == null || !isVehicleEntity(vehicle)) {
            if (vehicle != null) vehicle.discard();
            LOGGER.warn("Could not spawn configured SuperbWarfare vehicle '{}' for {}.", value, team);
            return false;
        }

        BlockPos position = safeVehiclePosition(level, vehicle, spawn.blockPosition(), spawn.yaw(), ordinal, aircraft);
        if (position == null) {
            vehicle.discard();
            LOGGER.warn("No clear spawn position for SuperbWarfare vehicle '{}' near the {} spawn.", value, team);
            return false;
        }
        vehicle.moveTo(position.getX() + 0.5D, position.getY(), position.getZ() + 0.5D,
                spawn.yaw(), 0.0F);
        vehicle.setNoGravity(aircraft);
        vehicle.getPersistentData().putString(TEAM_TAG, team.name());
        if (aircraft) vehicle.getPersistentData().putBoolean(AIRCRAFT_TAG, true);
        if (!level.addFreshEntity(vehicle)) {
            vehicle.discard();
            LOGGER.warn("World rejected SuperbWarfare vehicle '{}' for {}.", value, team);
            return false;
        }
        VEHICLES.add(vehicle.getUUID());
        VEHICLE_TRACKS.put(vehicle.getUUID(),
                new VehicleTrack(vehicle, team, spawn, value, aircraft));
        VEHICLE_TARGETS.remove(vehicle.getUUID());
        if (aircraft) {
            AIRCRAFT_NEXT_FIRE.remove(vehicle.getUUID());
            AIRCRAFT_REARM_AT.put(vehicle.getUUID(), level.getGameTime() + AIRCRAFT_REARM_TICKS);
        }
        provisionVehicleAmmo(vehicle);
        provisionVehicleEnergy(vehicle);
        assignVehicleDriver(level, vehicle, team, level.getGameTime());
        return true;
    }

    @Nullable
    static Entity spawnBreakthroughVehicle(MinecraftServer server, MatchManager.Team team, String value,
                                           double x, double y, double z, float yaw, float pitch,
                                           boolean aircraft, @Nullable MatchSetupData.SpawnArea allowedArea) {
        if (!ModList.get().isLoaded("superbwarfare")) {
            LOGGER.error("Cannot start Breakthrough: SuperbWarfare is required for its jet and AA truck.");
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id != null && id.getNamespace().equals("ashvehicle")
                && !ModList.get().isLoaded("ashvehicle")) {
            LOGGER.error("Cannot spawn Breakthrough vehicle '{}': AshVehicle is not installed.", value);
            return null;
        }
        EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        ServerLevel level = allowedArea == null ? null : server.getLevel(allowedArea.dimension());
        if (level == null) {
            MatchSetupData setup = MatchSetupData.get(server);
            ResourceKey<Level> pathDimension = setup.breakthroughJetPathDimension();
            level = pathDimension == null ? null : server.getLevel(pathDimension);
        }
        if (level == null) {
            LOGGER.error("Cannot spawn Breakthrough vehicle '{}': its configured dimension is unavailable.", value);
            return null;
        }
        Entity vehicle = type == null ? null : type.create(level);
        if (vehicle == null || !isVehicleEntity(vehicle)) {
            if (vehicle != null) vehicle.discard();
            LOGGER.error("Cannot spawn Breakthrough vehicle '{}': it is not a SuperbWarfare vehicle entity.", value);
            return null;
        }

        if (allowedArea != null) {
            BlockPos safePosition = safeVehiclePositionWithinArea(level, vehicle, allowedArea, yaw);
            if (safePosition == null) {
                vehicle.discard();
                LOGGER.error("No clear position for Breakthrough AA vehicle '{}' inside its configured area.", value);
                return null;
            }
            x = safePosition.getX() + 0.5D;
            y = safePosition.getY();
            z = safePosition.getZ() + 0.5D;
        } else {
            BlockPos spawnPos = BlockPos.containing(x, y, z);
            if (!level.hasChunkAt(spawnPos)) level.getChunkAt(spawnPos);
            vehicle.setPos(x, y, z);
            if (!level.isInWorldBounds(spawnPos) || !level.noCollision(vehicle, vehicle.getBoundingBox())) {
                vehicle.discard();
                LOGGER.error("Breakthrough aircraft '{}' has no clear collision-free jetpath start.", value);
                return null;
            }
        }

        vehicle.moveTo(x, y, z, yaw, pitch);
        vehicle.setNoGravity(aircraft);
        vehicle.getPersistentData().putString(TEAM_TAG, team.name());
        vehicle.getPersistentData().putBoolean(BREAKTHROUGH_VEHICLE_TAG, true);
        if (aircraft) vehicle.getPersistentData().putBoolean(AIRCRAFT_TAG, true);
        if (!level.addFreshEntity(vehicle)) {
            vehicle.discard();
            LOGGER.error("World rejected Breakthrough vehicle '{}'.", value);
            return null;
        }

        VEHICLES.add(vehicle.getUUID());
        MatchSetupData.Spawn trackSpawn = new MatchSetupData.Spawn(
                level.dimension(), x, y, z, yaw, pitch);
        VEHICLE_TRACKS.put(vehicle.getUUID(),
                new VehicleTrack(vehicle, team, trackSpawn, value, aircraft));
        provisionVehicleAmmo(vehicle);
        provisionVehicleEnergy(vehicle);

        AbstractUnit crew = createVehicleDriver(level, vehicle, team);
        if (crew == null || !crew.startRiding(vehicle)) {
            if (crew != null) crew.discard();
            removeTrackedVehicle(vehicle);
            vehicle.discard();
            LOGGER.error("Could not seat a {} NPC crew member in Breakthrough vehicle '{}'.", team, value);
            return null;
        }
        crew.getNavigation().stop();
        MatchManager.registerVehicleDriver(level, crew);
        DRIVER_SPAWN_COUNT.put(vehicle.getUUID(), 1);
        DRIVER_RETRY_AT.put(vehicle.getUUID(), level.getGameTime() + DRIVER_RETRY_TICKS);
        return vehicle;
    }

    @Nullable
    static String resolveBreakthroughHelicopterModel(MinecraftServer server, String configured) {
        List<String> candidates = new ArrayList<>();
        if (configured != null && !configured.isBlank()) candidates.add(configured);
        for (String fallback : List.of(
                "ashvehicle:mh_60m",
                "ashvehicle:uh_60",
                "superbwarfare:ah_6",
                "superbwarfare:mi_28")) {
            if (!candidates.contains(fallback)) candidates.add(fallback);
        }
        for (String candidate : candidates) {
            ResourceLocation id = ResourceLocation.tryParse(candidate);
            if (id == null) continue;
            if ((id.getNamespace().equals("ashvehicle") && !ModList.get().isLoaded("ashvehicle"))
                    || (id.getNamespace().equals("superbwarfare") && !ModList.get().isLoaded("superbwarfare"))) {
                continue;
            }
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            if (type == null) continue;
            Entity probe = null;
            try {
                probe = type.create(server.overworld());
                if (probe == null) continue;
                if (!isVehicleEntity(probe)) continue;
                Object count = invoke(probe, "getMaxPassengers");
                if (count instanceof Number seats && seats.intValue() > 1) return candidate;
                Object seatData = invoke(invoke(probe, "computed"), "seats");
                if (seatData instanceof List<?> seats && seats.size() > 1) return candidate;
            } catch (ReflectiveOperationException | RuntimeException exception) {
                LOGGER.error("Unable to read seats for Breakthrough helicopter '{}'.", candidate, exception);
            } finally {
                if (probe != null) probe.discard();
            }
        }
        LOGGER.error("No registered SuperbWarfare transport with at least two usable seats was found. "
                + "Tried configured model '{}' and AshVehicle/SuperbWarfare fallbacks.", configured);
        return null;
    }

    static int breakthroughSeatCount(Entity vehicle) {
        try {
            Object result = invoke(invoke(vehicle, "computed"), "seats");
            if (result instanceof List<?> seats) return seats.size();
            throw new IllegalStateException("SuperbWarfare vehicle returned no seat list.");
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.error("Unable to read seat count for Breakthrough vehicle '{}'.",
                    BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()), exception);
            return 0;
        }
    }

    static boolean seatBreakthroughPassenger(Entity vehicle, Entity passenger, int oneBasedSeat) {
        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        int seatIndex = oneBasedSeat - 1;
        try {
            Object boarded = invoke(vehicle, "boardSeat",
                    new Class<?>[]{Entity.class, int.class}, new Object[]{passenger, seatIndex});
            Object actualSeat = invoke(vehicle, "getSeatIndex", Entity.class, passenger);
            if (Boolean.TRUE.equals(boarded) && actualSeat instanceof Integer actual
                    && actual == seatIndex) return true;
            throw new IllegalStateException("Passenger did not enter the requested vehicle seat.");
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.error("Unable to seat {} in seat {} of Breakthrough vehicle '{}'.",
                    passenger.getName().getString(), oneBasedSeat, entityId, exception);
            return false;
        }
    }

    static boolean isBreakthroughVehicleCrew(Entity entity) {
        Entity vehicle = entity.getVehicle();
        return vehicle != null && isBreakthroughSupportVehicle(vehicle);
    }

    @Nullable
    private static BlockPos safeVehiclePositionWithinArea(ServerLevel level, Entity vehicle,
                                                           MatchSetupData.SpawnArea area, float yaw) {
        double radius = area.radius();
        for (int attempt = 0; attempt < 48; attempt++) {
            double fraction = (attempt + 0.5D) / 48.0D;
            double sampleRadius = radius * Math.sqrt(fraction);
            double angle = attempt * 2.399963229728653D;
            BlockPos origin = BlockPos.containing(area.x() + Math.cos(angle) * sampleRadius,
                    area.y(), area.z() + Math.sin(angle) * sampleRadius);
            BlockPos candidate = safeVehiclePosition(level, vehicle, origin, yaw, attempt, false);
            if (candidate == null) continue;
            double dx = candidate.getX() + 0.5D - area.x();
            double dz = candidate.getZ() + 0.5D - area.z();
            if (dx * dx + dz * dz <= radius * radius && level.hasChunkAt(candidate)) return candidate;
        }
        return null;
    }

    private static void removeTrackedVehicle(Entity vehicle) {
        UUID id = vehicle.getUUID();
        VEHICLES.remove(id);
        VEHICLE_TRACKS.remove(id);
        VEHICLE_TARGETS.remove(id);
        DRIVER_RETRY_AT.remove(id);
        DRIVER_SPAWN_COUNT.remove(id);
    }

    @Nullable
    private static BlockPos safeVehiclePosition(ServerLevel level, Entity vehicle, BlockPos origin, float yaw,
                                                int ordinal, boolean aircraft) {
        int[][] offsets = {
                {0, 0}, {0, 16}, {0, -16}, {16, 0}, {-16, 0},
                {16, 16}, {-16, 16}, {16, -16}, {-16, -16},
                {0, 32}, {0, -32}, {32, 0}, {-32, 0},
                {32, 16}, {-32, 16}, {32, -16}, {-32, -16}
        };
        double yawRadians = Math.toRadians(yaw);
        double forwardX = -Math.sin(yawRadians);
        double forwardZ = Math.cos(yawRadians);
        double rightX = forwardZ;
        double rightZ = -forwardX;
        for (int i = 0; i < offsets.length; i++) {
            int offsetIndex = Math.floorMod(ordinal + i, offsets.length);
            double x = origin.getX() + 0.5D + forwardX * offsets[offsetIndex][0]
                    + rightX * offsets[offsetIndex][1];
            double z = origin.getZ() + 0.5D + forwardZ * offsets[offsetIndex][0]
                    + rightZ * offsets[offsetIndex][1];
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    net.minecraft.core.BlockPos.containing(x, origin.getY(), z).getX(),
                    net.minecraft.core.BlockPos.containing(x, origin.getY(), z).getZ());
            BlockPos candidate = net.minecraft.core.BlockPos.containing(x,
                    aircraft ? origin.getY() + 24 : groundY, z);
            vehicle.setPos(candidate.getX() + 0.5D, candidate.getY(), candidate.getZ() + 0.5D);
            AABB box = vehicle.getBoundingBox();
            if (level.isInWorldBounds(candidate) && level.noCollision(vehicle, box)
                    && level.getEntities(vehicle, box.inflate(1.0D, 0.5D, 1.0D),
                    entity -> entity instanceof LivingEntity && entity.isAlive() && !entity.isSpectator())
                    .isEmpty()
                    && level.getEntities(vehicle, box.inflate(8.0D, 4.0D, 8.0D),
                    MatchVehicleSupport::isVehicleEntity)
                    .isEmpty()) return candidate;
        }
        return null;
    }

    static void tick(MinecraftServer server, List<UUID> matchAi) {
        long now = server.overworld().getGameTime();
        tickVehicleRespawns(server, now);
        if (ModList.get().isLoaded("superbwarfare")) {
            tickAntiAirSupport(server, matchAi, now);
        }
        if (VEHICLES.isEmpty() || !ModList.get().isLoaded("superbwarfare")) return;
        boolean roundFreeze = MatchManager.mode() == MatchManager.Mode.SEARCH_AND_DESTROY
                && SearchAndDestroyManager.isPreRoundFreeze();
        for (UUID id : List.copyOf(VEHICLES)) {
            VehicleTrack trackedVehicle = VEHICLE_TRACKS.get(id);
            Entity vehicle = trackedVehicle == null || trackedVehicle.entity().isRemoved()
                    ? findEntity(server, id) : trackedVehicle.entity();
            if (vehicle == null || vehicle.isRemoved()) {
                VehicleTrack track = VEHICLE_TRACKS.get(id);
                if (track != null) {
                    Entity.RemovalReason reason = track.entity().getRemovalReason();
                    if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK
                            || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER || reason == null) continue;
                    VEHICLE_TRACKS.remove(id);
                    VEHICLE_TARGETS.remove(id);
                    DRIVER_RETRY_AT.remove(id);
                    // LAGFIX-2: Clean up driver spawn count when vehicle is removed from tracking.
                    DRIVER_SPAWN_COUNT.remove(id);
                    AIRCRAFT_NEXT_FIRE.remove(id);
                    AIRCRAFT_REARM_AT.remove(id);
                    AIRCRAFT_THREATS.remove(id);
                    MatchSetupData setup = MatchSetupData.get(server);
                    boolean shouldRespawn = track.aircraft()
                            || (setup.objectiveGroundVehicles(track.team()) > 0
                            && !MatchSetupData.NO_VEHICLE.equalsIgnoreCase(
                                    setup.vehicleId(track.team())));
                    if (MatchManager.mode() == MatchManager.Mode.OBJECTIVE && shouldRespawn) {
                        long delay = VEHICLE_RESPAWN_TICKS;
                        VEHICLE_RESPAWNS.add(
                                new PendingVehicleRespawn(track, now + delay));
                        notifyTeam(server, track.team(), "A match vehicle was destroyed; it will respawn in "
                                + (delay / 20L) + " seconds.");
                    }
                }
                VEHICLES.remove(id);
                MatchVehicleDriver.forgetById(id);
                continue;
            }
            if (trackedVehicle != null && trackedVehicle.entity() != vehicle) {
                trackedVehicle = new VehicleTrack(vehicle, trackedVehicle.team(), trackedVehicle.spawn(),
                        trackedVehicle.vehicleId(), trackedVehicle.aircraft());
                VEHICLE_TRACKS.put(id, trackedVehicle);
            }
            MatchManager.Team team = storedTeam(vehicle);
            if (team == null) {
                VEHICLE_TARGETS.remove(id);
                MatchVehicleDriver.forget(vehicle);
                continue;
            }
            if (isBreakthroughSupportVehicle(vehicle)) {
                VEHICLE_TARGETS.remove(id);
                MatchVehicleDriver.hold(vehicle);
                continue;
            }
            if (vehicle.getFirstPassenger() == null && vehicle.level() instanceof ServerLevel level) {
                assignVehicleDriver(level, vehicle, team, now);
            }
            // LAGFIX-11: Periodically reprovision ammo & energy (every 200t, staggered) so ground vehicles don't run dry.
            if (!roundFreeze && ((now + vehicle.getId()) % 200L) == 0L) {
                provisionVehicleAmmo(vehicle);
                provisionVehicleEnergy(vehicle);
            }
            Entity target = roundFreeze ? null : targetForVehicle(vehicle, team, server, now);
            if (isMatchAircraft(vehicle)) {
                rearmAircraftIfDue(vehicle, now);
                Entity incomingMissile = findIncomingGuidedMissile(vehicle, team);
                if (roundFreeze) MatchVehicleDriver.hold(vehicle);
                else MatchVehicleDriver.tickAircraft(vehicle, target, incomingMissile);
            } else if (roundFreeze) {
                MatchVehicleDriver.hold(vehicle);
            } else {
                if (MilitaryConfig.ENABLE_SMART_TANK_DRIVER.get() && isTankVehicle(vehicle)) {
                    tickSmartTankDriver(vehicle, target,
                            MatchSetupData.get(server).vehiclePaths(team), now);
                } else {
                    MatchVehicleDriver.tick(vehicle, target,
                            MatchSetupData.get(server).vehiclePaths(team));
                }
            }
            if (!roundFreeze && vehicle.getFirstPassenger() instanceof LivingEntity crew
                    && target != null && now % 4L == 0L && hasLineOfSight(vehicle, target)) {
                if (isMatchAircraft(vehicle)) {
                    tryFireAircraft(vehicle, crew, target);
                } else {
                    tryFire(vehicle, crew, target);
                }
            }
        }
    }

    private static void tickAntiAirSupport(MinecraftServer server, List<UUID> matchAi, long now) {
        if (now % ANTI_AIR_SCAN_TICKS != 0L || VEHICLE_TRACKS.isEmpty()) return;
        List<VehicleTrack> aircraft = VEHICLE_TRACKS.values().stream()
                .filter(VehicleTrack::aircraft)
                .filter(track -> !track.entity().isRemoved() && track.entity().isAlive())
                .toList();
        if (aircraft.isEmpty()) return;

        for (UUID unitId : List.copyOf(matchAi)) {
            if (now < ANTI_AIR_NEXT_FIRE.getOrDefault(unitId, 0L)) continue;
            Entity entity = findEntity(server, unitId);
            if (!(entity instanceof AbstractUnit unit) || !unit.isAlive()
                    || !MatchManager.isAntiAirUnit(unit) || unit.isPassenger()) continue;
            MatchManager.Team team = MatchManager.teamOf(unit);
            if (team == null) continue;

            int range = MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH
                    ? MatchConfig.BREAKTHROUGH_AA_MISSILE_RANGE.get() : 256;
            long cooldown = MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH
                    ? MatchConfig.BREAKTHROUGH_AA_FIRE_INTERVAL_TICKS.get() : ANTI_AIR_FIRE_COOLDOWN;
            Entity target = null;
            double nearestDistance = (double) range * range;
            for (VehicleTrack track : aircraft) {
                if (track.team() == team || track.entity().level() != unit.level()) continue;
                double distance = unit.distanceToSqr(track.entity());
                if (distance < nearestDistance && hasLineOfSight(unit, track.entity())) {
                    nearestDistance = distance;
                    target = track.entity();
                }
            }
            if (target != null) {
                if (MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH
                        && BreakthroughManager.isTrackedHelicopter(target)) {
                    BreakthroughManager.onHelicopterSpotted(server, target, unit);
                }
                boolean launched = launchAntiAirMissile(unit, target);
                if (launched && MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH
                        && BreakthroughManager.isTrackedHelicopter(target)) {
                    BreakthroughManager.onHelicopterMissileLaunched(server, target, unit);
                }
                ANTI_AIR_NEXT_FIRE.put(unit.getUUID(), now + (launched ? cooldown : 20L));
            }
        }
    }

    static void evadeBreakthroughMissile(Entity helicopter) {
        long now = helicopter.level().getGameTime();
        if (now % 4L != 0L || now < BREAKTHROUGH_DECOY_AT.getOrDefault(helicopter.getUUID(), 0L)) return;
        if (!(helicopter.level() instanceof ServerLevel)) return;
        if (ADAPTER_ERRORS.contains("breakthrough-decoy")) return;
        Entity incoming = findIncomingGuidedMissile(helicopter, MatchManager.Team.ATTACKERS);
        if (incoming == null || helicopter.distanceToSqr(incoming) > 96.0D * 96.0D) return;
        try {
            if (!Boolean.TRUE.equals(invoke(helicopter, "hasDecoy"))) return;
            Object count = invoke(helicopter, "getDecoyCount");
            if (!(count instanceof Number decoys) || decoys.intValue() <= 0) return;
            invoke(helicopter, "setDecoyInputDown", boolean.class, true);
            invoke(helicopter, "releaseDecoy");
            invoke(helicopter, "setDecoyInputDown", boolean.class, false);
            BREAKTHROUGH_DECOY_AT.put(helicopter.getUUID(), now + 60L);
            LOGGER.info("Released SuperbWarfare flares from incoming Breakthrough helicopter {}.",
                    helicopter.getUUID());
        } catch (ReflectiveOperationException | RuntimeException exception) {
            if (ADAPTER_ERRORS.add("breakthrough-decoy")) {
                LOGGER.error("Unable to release flares from Breakthrough helicopter '{}'.",
                        BuiltInRegistries.ENTITY_TYPE.getKey(helicopter.getType()), exception);
            }
        }
    }

    static boolean launchAntiAirMissile(AbstractUnit shooter, Entity target) {
        if (ADAPTER_ERRORS.contains("javelin-launch")) return false;
        try {
            Class<?> missileClass = Class.forName(JAVELIN_MISSILE_CLASS, true,
                    shooter.getClass().getClassLoader());
            Object created = missileClass.getConstructor(Entity.class, net.minecraft.world.level.Level.class,
                            float.class, float.class, float.class, int.class, Vec3.class)
                    .newInstance(shooter, shooter.level(), 650.0F, 120.0F, 9.0F, 0, target.position());
            invoke(created, "setTargetUUID", String.class, target.getStringUUID());
            invoke(created, "setGuideType", int.class, 0);
            if (!(created instanceof Projectile missile)) {
                throw new IllegalStateException("SuperbWarfare Javelin missile is not a Minecraft projectile.");
            }
            missile.setOwner(shooter);
            Vec3 aimAt = target.getBoundingBox().getCenter();
            Vec3 direction = aimAt.subtract(shooter.getEyePosition());
            double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
            float yaw = (float) Math.toDegrees(Math.atan2(direction.z, direction.x)) - 90.0F;
            float pitch = (float) -Math.toDegrees(Math.atan2(direction.y, horizontal));
            shooter.setYRot(yaw);
            shooter.setYHeadRot(yaw);
            shooter.setXRot(pitch);
            missile.shootFromRotation(shooter, shooter.getXRot(), shooter.getYRot(),
                    0.0F, 3.0F, 0.0F);
            if (shooter.level().addFreshEntity(missile)) {
                shooter.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
                if (MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH) BreakthroughManager.trackMissile(missile);
                return true;
            }
            missile.discard();
            return false;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            ADAPTER_ERRORS.add("javelin-launch");
            LOGGER.error("Unable to launch a guided SuperbWarfare Javelin for match anti-air support.", exception);
            return false;
        }
    }

    static boolean fireBreakthroughAaWeapon(Entity vehicle, LivingEntity crew, Entity target) {
        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        try {
            Object seatResult = invoke(invoke(vehicle, "computed"), "seats");
            if (!(seatResult instanceof List<?> seats) || seats.isEmpty()) return false;
            Object weaponResult = invoke(seats.get(0), "weapons");
            if (!(weaponResult instanceof List<?> weapons) || !weapons.contains("FimMissile")) return false;
            Object turrets = invoke(vehicle, "controlledTurretIds", int.class, 0);
            if (turrets instanceof List<?> turretIds) {
                for (Object turret : turretIds) {
                    String turretId = String.valueOf(turret);
                    invoke(vehicle, "setAiTurretTarget",
                            new Class<?>[]{String.class, String.class},
                            new Object[]{turretId, target.getStringUUID()});
                }
            }
            Object gunData = invoke(vehicle, "getGunData", String.class, "FimMissile");
            if (gunData == null || !Boolean.TRUE.equals(invoke(gunData, "canShoot", Entity.class, vehicle))) {
                return false;
            }
            invoke(vehicle, "vehicleShoot",
                    new Class<?>[]{LivingEntity.class, String.class, UUID.class, Vec3.class},
                    new Object[]{crew, "FimMissile", target.getUUID(), target.position()});
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.error("Unable to fire the Breakthrough AA missile from vehicle '{}'.", entityId, exception);
            return false;
        }
    }

    static void disableBreakthroughAaVehicle(Entity vehicle, @Nullable AbstractUnit crew) {
        if (crew != null) {
            crew.setNoAi(true);
            crew.getNavigation().stop();
        }
        vehicle.setSecondsOnFire(30);
        vehicle.setDeltaMovement(Vec3.ZERO);
        try {
            if (Boolean.TRUE.equals(invoke(vehicle, "hasEnergyStorage"))) {
                invoke(vehicle, "setEnergy", int.class, 0);
                invoke(vehicle, "setChanged");
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            String id = "breakthrough-disable:" + BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType());
            if (ADAPTER_ERRORS.add(id)) {
                LOGGER.error("Could not cut power to Breakthrough AA vehicle '{}'.",
                        BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()), exception);
            }
        }
    }

    @Nullable
    private static Entity findIncomingGuidedMissile(Entity aircraft, MatchManager.Team aircraftTeam) {
        long now = aircraft.level().getGameTime();
        CachedThreat cached = AIRCRAFT_THREATS.get(aircraft.getUUID());
        if (cached != null && now < cached.refreshAt()) {
            return cached.entity() != null && cached.entity().isAlive() ? cached.entity() : null;
        }

        Entity nearest = null;
        double nearestDistance = 128.0D * 128.0D;
        for (Entity candidate : aircraft.level().getEntities(aircraft,
                aircraft.getBoundingBox().inflate(128.0D), entity -> entity instanceof Projectile)) {
            if (!candidate.isAlive()
                    || !"superbwarfare".equals(BuiltInRegistries.ENTITY_TYPE.getKey(candidate.getType()).getNamespace())) {
                continue;
            }
            try {
                Object targetId = invoke(candidate, "getTargetUUID");
                if (!aircraft.getStringUUID().equals(targetId)) continue;
                if (!(candidate instanceof Projectile projectile)) continue;
                MatchManager.Team missileTeam = storedOrAssignedTeam(projectile.getOwner());
                if (missileTeam == null || missileTeam == aircraftTeam) continue;
                double distance = aircraft.distanceToSqr(candidate);
                if (distance < nearestDistance) {
                    nearest = candidate;
                    nearestDistance = distance;
                }
            } catch (NoSuchMethodException ignored) {
                // Other SuperbWarfare projectiles are not guided missiles.
            } catch (ReflectiveOperationException | RuntimeException exception) {
                if (ADAPTER_ERRORS.add("guided-missile-inspection")) {
                    LOGGER.error("Unable to inspect SuperbWarfare guided missiles for aircraft evasion.", exception);
                }
            }
        }
        AIRCRAFT_THREATS.put(aircraft.getUUID(), new CachedThreat(nearest, now + 4L));
        return nearest;
    }

    @Nullable
    private static Entity targetForVehicle(Entity vehicle, MatchManager.Team team,
                                           MinecraftServer server, long now) {
        CachedVehicleTarget cached = VEHICLE_TARGETS.get(vehicle.getUUID());
        if (cached == null || now >= cached.refreshAt()
                || cached.target() != null && (!cached.target().isAlive()
                || MatchManager.teamOf(cached.target()) == team)) {
            Entity target = nearestEnemy(vehicle, team, server);
            cached = new CachedVehicleTarget(target, now + VEHICLE_TARGET_REFRESH_TICKS);
            VEHICLE_TARGETS.put(vehicle.getUUID(), cached);
        }
        return cached.target();
    }

    @Nullable
    private static Entity nearestEnemy(Entity vehicle, MatchManager.Team team, MinecraftServer server) {
        AABB searchBox = vehicle.getBoundingBox().inflate(VEHICLE_TARGET_RANGE);
        boolean aircraft = isMatchAircraft(vehicle);
        ObjectiveZone contestedSector = aircraft && MatchManager.mode() == MatchManager.Mode.OBJECTIVE
                ? MatchManager.mostContestedSector(server) : null;
        String vehicleId = ENTITY_ID_CACHE.computeIfAbsent(vehicle.getType(),
                t -> BuiltInRegistries.ENTITY_TYPE.getKey(t).toString().toLowerCase());
        boolean isTank = vehicleId.contains("tank") || vehicleId.contains("mbt") || vehicleId.contains("ztz") || vehicleId.contains("t_90") || vehicleId.contains("m_1a");
        boolean isAH6 = vehicleId.contains("ah_6");

        return vehicle.level().getEntities(vehicle, searchBox, target -> target.isAlive()
                        && target != vehicle
                        && (target instanceof LivingEntity || isVehicleEntity(target))
                        && isHostileVehicleTarget(target, team))
                .stream()
                .min(java.util.Comparator.comparingDouble(target -> {
                    double distance = vehicle.distanceToSqr(target);
                    if (MatchManager.isAntiArmorUnit(target)) return distance * 0.1D;

                    // LAGFIX-4: Use cached lowercased entity ID instead of per-candidate registry/string allocation.
                    String targetId = ENTITY_ID_CACHE.computeIfAbsent(target.getType(),
                            t -> BuiltInRegistries.ENTITY_TYPE.getKey(t).toString().toLowerCase());
                    int priority = AbstractUnit.getTargetPriority(targetId);

                    if (isAH6 && (targetId.contains("ah_6") || targetId.contains("helicopter"))) {
                        priority += 100;
                    }
                    if (isAH6 && target instanceof AbstractUnit unit && unit.isSniper()) {
                        priority += 150;
                    }
                    if (isTank && (targetId.contains("tank") || targetId.contains("mbt"))) {
                        priority += 80;
                    }

                    if (aircraft && isVehicleEntity(target) && !isAerialTarget(target)) return distance * 0.15D;
                    if (aircraft && contestedSector != null && contestedSector.contains(target)) {
                        return distance * 0.45D;
                    }
                    return distance * (isVehicleEntity(target) ? 0.35D : 1.0D) * (1000.0 / Math.max(1, priority));
                }))
                .orElse(null);
    }

    private static void tickVehicleRespawns(MinecraftServer server, long now) {
        ListIterator<PendingVehicleRespawn> iterator = VEHICLE_RESPAWNS.listIterator();
        while (iterator.hasNext()) {
            PendingVehicleRespawn pending = iterator.next();
            if (now < pending.deadline()) continue;
            VehicleTrack track = pending.track();
            if (MatchManager.mode() != MatchManager.Mode.OBJECTIVE
                    || (!track.aircraft()
                    && MatchSetupData.get(server).objectiveGroundVehicles(track.team()) <= 0)) {
                iterator.remove();
                continue;
            }
            ServerLevel level = server.getLevel(track.spawn().dimension());
            if (level == null) {
                iterator.set(new PendingVehicleRespawn(track, now + 100L));
                continue;
            }
            if (spawnVehicle(level, track.team(), track.spawn(), track.vehicleId(), 0, track.aircraft())) {
                iterator.remove();
                notifyTeam(server, track.team(), "Your team's match vehicle has respawned.");
            } else {
                iterator.set(new PendingVehicleRespawn(track, now + 100L));
            }
        }
    }

    private static void notifyTeam(MinecraftServer server, MatchManager.Team team, String message) {
        server.getPlayerList().getPlayers().stream()
                .filter(player -> MatchManager.assignedTeamOf(player) == team)
                .forEach(player -> player.sendSystemMessage(
                        net.minecraft.network.chat.Component.literal(message)));
    }

    public static boolean isMatchAircraft(Entity entity) {
        return entity.getPersistentData().getBoolean(AIRCRAFT_TAG);
    }

    public static boolean isMatchVehicleDriving(@Nullable Entity entity) {
        return entity != null
                && isVehicleEntity(entity)
                && storedTeam(entity) != null
                && !isMatchAircraft(entity)
                && MatchVehicleDriver.isDriving(entity);
    }

    @Nullable
    public static Entity findEnemyGroundVehicle(AbstractUnit unit) {
        MatchManager.Team ownTeam = MatchManager.teamOf(unit);
        if (ownTeam == null) return null;
        AABB searchBox = unit.getBoundingBox().inflate(160.0D);
        return unit.level().getEntities(unit, searchBox, candidate -> isVehicleEntity(candidate)
                        && !isMatchAircraft(candidate) && candidate.isAlive()
                        && storedOrAssignedTeam(candidate) != ownTeam)
                .stream()
                .min(java.util.Comparator.comparingDouble(unit::distanceToSqr))
                .orElse(null);
    }

    private static boolean isHostileVehicleTarget(Entity target, MatchManager.Team team) {
        MatchManager.Team targetTeam = storedOrAssignedTeam(target);
        return targetTeam == null ? isVehicleEntity(target) : targetTeam != team;
    }

    private static void tryFire(Entity vehicle, LivingEntity crew, Entity target) {
        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        if (ADAPTER_ERRORS.contains(entityId)) return;
        try {
            Object data = invoke(vehicle, "computed");
            Object seatResult = invoke(data, "seats");
            if (!(seatResult instanceof List<?> seats) || seats.isEmpty()) return;
            Object weaponResult = invoke(seats.get(0), "weapons");
            if (!(weaponResult instanceof List<?> weapons) || weapons.isEmpty()) return;
            String preferredWeapon = entityId.equals("superbwarfare:lav_ad")
                    ? (isAerialTarget(target) ? "FimMissile" : "Cannon")
                    : null;

            Object turretResult = invoke(vehicle, "controlledTurretIds", int.class, 0);
            if (turretResult instanceof List<?> turrets) {
                for (Object turret : turrets) {
                    String turretId = String.valueOf(turret);
                    invoke(vehicle, "setAiTurretTarget",
                            new Class<?>[]{String.class, String.class},
                            new Object[]{turretId, target.getStringUUID()});
                    invoke(vehicle, "turretAutoAimFromUuid",
                            new Class<?>[]{String.class, LivingEntity.class, String.class},
                            new Object[]{target.getStringUUID(), crew, turretId});
                }
                if (turrets.isEmpty()) aimVehicleHull(vehicle, target);
            } else {
                aimVehicleHull(vehicle, target);
            }

            for (Object weapon : weapons) {
                if (!(weapon instanceof String weaponName) || weaponName.isBlank()) continue;
                if (preferredWeapon != null && !preferredWeapon.equals(weaponName)) continue;
                Object gunData = invoke(vehicle, "getGunData", String.class, weaponName);
                if (gunData == null) continue;
                Object canShoot = invoke(gunData, "canShoot", Entity.class, vehicle);
                if (!Boolean.TRUE.equals(canShoot)) continue;
                invoke(vehicle, "vehicleShoot",
                        new Class<?>[]{LivingEntity.class, String.class, UUID.class, Vec3.class},
                        new Object[]{crew, weaponName, target.getUUID(), target.position()});
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            ADAPTER_ERRORS.add(entityId);
            LOGGER.error("Unable to control SuperbWarfare vehicle '{}' for match support.", entityId, exception);
        }
    }

    private static void tryFireAircraft(Entity vehicle, LivingEntity crew, Entity target) {
        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        if (ADAPTER_ERRORS.contains(entityId)) return;
        boolean rocket = isVehicleEntity(target);
        long now = vehicle.level().getGameTime();
        long cooldown = rocket ? AIRCRAFT_ROCKET_COOLDOWN : AIRCRAFT_CANNON_COOLDOWN;
        if (now < AIRCRAFT_NEXT_FIRE.getOrDefault(vehicle.getUUID(), 0L)) return;
        try {
            Object data = invoke(vehicle, "computed");
            Object seatResult = invoke(data, "seats");
            if (!(seatResult instanceof List<?> seats) || seats.isEmpty()) return;
            Object weaponResult = invoke(seats.get(0), "weapons");
            if (!(weaponResult instanceof List<?> weapons)) return;

            String preferredWeapon = rocket ? "Rocket" : "Cannon";
            int weaponIndex = weapons.indexOf(preferredWeapon);
            if (weaponIndex < 0) return;

            aimVehicleHull(vehicle, target);
            if (target instanceof LivingEntity livingTarget && crew instanceof net.minecraft.world.entity.Mob mob) {
                mob.setTarget(livingTarget);
            }

            Object currentIndex = invoke(vehicle, "getWeaponIndex", int.class, 0);
            if (!(currentIndex instanceof Integer selectedIndex) || selectedIndex != weaponIndex) {
                invoke(vehicle, "setWeaponIndex",
                        new Class<?>[]{int.class, int.class}, new Object[]{0, weaponIndex});
            }
            if (!Boolean.TRUE.equals(invoke(vehicle, "canShoot", LivingEntity.class, crew))) return;
            invoke(vehicle, "vehicleShoot",
                    new Class<?>[]{LivingEntity.class, UUID.class, Vec3.class},
                    new Object[]{crew, target.getUUID(), target.position()});
            AIRCRAFT_NEXT_FIRE.put(vehicle.getUUID(), now + cooldown);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            ADAPTER_ERRORS.add(entityId);
            LOGGER.error("Unable to fire match aircraft '{}' at its selected target.", entityId, exception);
        }
    }

    static boolean fireBreakthroughJetMissile(Entity vehicle, LivingEntity crew, Entity target,
                                               boolean hit, Vec3 missTarget) {
        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        try {
            Object data = invoke(vehicle, "computed");
            Object seatResult = invoke(data, "seats");
            if (!(seatResult instanceof List<?> seats) || seats.isEmpty()) return false;
            Object weaponResult = invoke(seats.get(0), "weapons");
            if (!(weaponResult instanceof List<?> weapons)) return false;
            int weaponIndex = weapons.indexOf("Missile");
            if (weaponIndex < 0) return false;
            Object currentIndex = invoke(vehicle, "getWeaponIndex", int.class, 0);
            if (!(currentIndex instanceof Integer selectedIndex)) return false;
            if (selectedIndex != weaponIndex) {
                invoke(vehicle, "setWeaponIndex",
                        new Class<?>[]{int.class, int.class}, new Object[]{0, weaponIndex});
            }
            if (!Boolean.TRUE.equals(invoke(vehicle, "canShoot", LivingEntity.class, crew))) return false;
            invoke(vehicle, "vehicleShoot",
                    new Class<?>[]{LivingEntity.class, String.class, UUID.class, Vec3.class},
                    new Object[]{crew, "Missile", hit ? target.getUUID() : null,
                            hit ? target.position() : missTarget});
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.error("Unable to fire a SuperbWarfare AGM-65 from Breakthrough aircraft '{}'.", entityId, exception);
            return false;
        }
    }

    private static void rearmAircraftIfDue(Entity vehicle, long now) {
        long rearmAt = AIRCRAFT_REARM_AT.getOrDefault(vehicle.getUUID(), now + AIRCRAFT_REARM_TICKS);
        if (now < rearmAt) return;
        provisionVehicleAmmo(vehicle);
        AIRCRAFT_REARM_AT.put(vehicle.getUUID(), now + AIRCRAFT_REARM_TICKS);
    }

    private static void assignVehicleDriver(ServerLevel level, Entity vehicle,
                                            MatchManager.Team team, long now) {
        // LAGFIX-2: Never assign or spawn drivers for dead, removed, or destroyed vehicles (prevents AI teleporting into wrecks).
        if (isVehicleDestroyed(vehicle)) return;
        UUID vehicleId = vehicle.getUUID();
        if (vehicle.getFirstPassenger() != null
                || now < DRIVER_RETRY_AT.getOrDefault(vehicleId, 0L)) return;

        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        try {
            Object passengerCount = invoke(vehicle, "getMaxPassengers");
            if (!(passengerCount instanceof Integer count)) {
                throw new IllegalStateException("SuperbWarfare vehicle did not report its passenger capacity.");
            }
            if (count <= 0) {
                DRIVER_RETRY_AT.put(vehicleId, Long.MAX_VALUE);
                if (DRIVER_ERRORS.add(entityId)) {
                    LOGGER.warn("Match vehicle '{}' has no passenger seat and cannot be driven by an NPC.", entityId);
                }
                return;
            }

            List<AbstractUnit> candidates = level.getEntitiesOfClass(AbstractUnit.class,
                            vehicle.getBoundingBox().inflate(64.0D, 16.0D, 64.0D),
                            unit -> MatchManager.isMatchAiUnit(unit)
                                    && unit.isAlive() && !unit.isPassenger()
                                    && MatchManager.teamOf(unit) == team
                                    && !MatchManager.isAntiAirUnit(unit)
                                    && !MatchManager.isAntiArmorUnit(unit))
                    .stream()
                    .sorted(Comparator.comparingDouble(unit -> vehicle.distanceToSqr(unit)))
                    .toList();

            AbstractUnit driver = null;
            for (AbstractUnit candidate : candidates) {
                if (candidate.startRiding(vehicle)) {
                    driver = candidate;
                    break;
                }
            }

            boolean newlySpawned = false;
            if (driver == null) {
                // LAGFIX-2: Cap newly spawned drivers per vehicle to prevent NPC flood on destroyed/bugged vehicles.
                if (DRIVER_SPAWN_COUNT.getOrDefault(vehicleId, 0) >= MAX_DRIVERS_PER_VEHICLE) {
                    DRIVER_RETRY_AT.put(vehicleId, Long.MAX_VALUE);
                    return;
                }
                driver = createVehicleDriver(level, vehicle, team);
                newlySpawned = driver != null;
            }
            if (driver == null || (!driver.isPassenger() && !driver.startRiding(vehicle))) {
                if (newlySpawned && driver != null) driver.discard();
                DRIVER_RETRY_AT.put(vehicleId, now + DRIVER_RETRY_TICKS);
                if (DRIVER_ERRORS.add(entityId)) {
                    LOGGER.warn("Could not assign an NPC driver to match vehicle '{}'.", entityId);
                }
                return;
            }

            driver.getNavigation().stop();
            if (newlySpawned) {
                MatchManager.registerVehicleDriver(level, driver);
                DRIVER_SPAWN_COUNT.merge(vehicleId, 1, Integer::sum);
            }
            // LAGFIX-2: Rate-limit driver reassignment even after success in case the driver is ejected.
            DRIVER_RETRY_AT.put(vehicleId, now + DRIVER_RETRY_TICKS);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            DRIVER_RETRY_AT.put(vehicleId, now + DRIVER_RETRY_TICKS);
            if (DRIVER_ERRORS.add(entityId)) {
                LOGGER.error("Unable to assign an NPC driver to match vehicle '{}'.", entityId, exception);
            }
        }
    }

    @Nullable
    private static AbstractUnit createVehicleDriver(ServerLevel level, Entity vehicle,
                                                     MatchManager.Team team) {
        Entity created = MatchManager.entityTypeFor(team).create(level);
        if (!(created instanceof AbstractUnit driver)) {
            if (created != null) created.discard();
            return null;
        }

        BlockPos position = vehicle.blockPosition();
        driver.moveTo(vehicle.getX(), vehicle.getY(), vehicle.getZ(), vehicle.getYRot(), 0.0F);
        driver.finalizeSpawn(level, level.getCurrentDifficultyAt(position),
                MobSpawnType.COMMAND, null, null);
        driver.getPersistentData().putString(TEAM_TAG, team.name());
        driver.setInvulnerable(true);
        driver.equipRandomGun();
        if (!level.addFreshEntity(driver)) {
            driver.discard();
            return null;
        }
        return driver;
    }

    // LAGFIX-9: Check both Minecraft alive/removed state and SuperbWarfare destroyed/health state.
    static boolean isVehicleDestroyed(Entity vehicle) {
        if (!vehicle.isAlive() || vehicle.isRemoved()) return true;
        try {
            Object destroyed = invoke(vehicle, "isDestroyed");
            if (destroyed instanceof Boolean b && b) return true;
        } catch (NoSuchMethodException ignored) {
            // Health remains the fallback for vehicle implementations without this method.
        } catch (ReflectiveOperationException | RuntimeException exception) {
            logVehicleAdapterFailure("destroyed-state", vehicle, exception);
        }
        try {
            Object health = invoke(vehicle, "getHealth");
            if (health instanceof Number n && n.floatValue() <= 0.0F) return true;
        } catch (NoSuchMethodException exception) {
            logVehicleAdapterFailure("health-state", vehicle, exception);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            logVehicleAdapterFailure("health-state", vehicle, exception);
        }
        return false;
    }

    private static void logVehicleAdapterFailure(String adapter, Entity vehicle, Exception exception) {
        String id = adapter + ":" + BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType());
        if (ADAPTER_ERRORS.add(id)) {
            LOGGER.error("Unable to read {} for vehicle '{}'.", adapter,
                    BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()), exception);
        }
    }

    static boolean isBreakthroughVehicleDamaged(Entity vehicle, double threshold) {
        try {
            Object health = invoke(vehicle, "getHealth");
            Object maximum = invoke(vehicle, "getMaxHealth");
            return health instanceof Number current && maximum instanceof Number max
                    && max.doubleValue() > 0.0D
                    && current.doubleValue() <= max.doubleValue() * threshold;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            String id = "breakthrough-health:" + BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType());
            if (ADAPTER_ERRORS.add(id)) {
                LOGGER.error("Unable to read health state for Breakthrough vehicle '{}'.",
                        BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()), exception);
            }
            return false;
        }
    }

    private static void provisionVehicleEnergy(Entity vehicle) {
        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        try {
            if (!Boolean.TRUE.equals(invoke(vehicle, "hasEnergyStorage"))) return;
            Object maxEnergy = invoke(vehicle, "getMaxEnergy");
            if (!(maxEnergy instanceof Integer energy) || energy <= 0) return;
            invoke(vehicle, "setEnergy", int.class, energy);
            invoke(vehicle, "setChanged");
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.error("Could not charge match vehicle '{}' for movement.", entityId, exception);
        }
    }

    private static void provisionVehicleAmmo(Entity vehicle) {
        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        try {
            Object vehicleData = invoke(vehicle, "computed");
            Object seatResult = invoke(vehicleData, "seats");
            if (!(seatResult instanceof List<?> seats)) return;
            Map<String, ItemStack> ammoByItem = new LinkedHashMap<>();
            List<Object> gunData = new ArrayList<>();
            for (Object seat : seats) {
                Object weaponsResult = invoke(seat, "weapons");
                if (!(weaponsResult instanceof List<?> weapons)) continue;
                for (Object weapon : weapons) {
                    if (!(weapon instanceof String weaponName) || weaponName.isBlank()) continue;
                    Object data = invoke(vehicle, "getGunData", String.class, weaponName);
                    if (data == null) continue;
                    gunData.add(data);
                    Object consumer = invoke(data, "selectedAmmoConsumer");
                    Object stackResult = invoke(consumer, "stack");
                    if (!(stackResult instanceof ItemStack stack) || stack.isEmpty()) continue;
                    String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                    ammoByItem.putIfAbsent(itemId, stack.copy());
                }
            }

            Object sizeResult = invoke(vehicle, "getContainerSize");
            int slots = sizeResult instanceof Integer size ? size : 0;
            int slot = 0;
            for (ItemStack ammo : ammoByItem.values()) {
                if (slot >= slots) {
                    LOGGER.warn("No vehicle inventory slot for all match ammunition in '{}'.", entityId);
                    break;
                }
                ammo.setCount(ammo.getMaxStackSize());
                invoke(vehicle, "setItem",
                        new Class<?>[]{int.class, ItemStack.class},
                        new Object[]{slot++, ammo});
            }
            invoke(vehicle, "setChanged");
            for (Object data : gunData) {
                invoke(data, "reloadAmmo", Entity.class, vehicle);
                if (Boolean.TRUE.equals(invoke(data, "useBackpackAmmo"))) {
                    Object count = invoke(data, "countBackupAmmo", Entity.class, vehicle);
                    Object backupAmmo = data.getClass().getField("backupAmmoCount").get(data);
                    invoke(backupAmmo, "set", int.class, count);
                }
            }
            LOGGER.info("Loaded match ammunition into SuperbWarfare vehicle '{}' ({} ammo types).",
                    entityId, ammoByItem.size());
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.error("Could not provision match ammunition for SuperbWarfare vehicle '{}'.", entityId, exception);
        }
    }

    public static boolean isVehicleDamage(
            @Nullable net.minecraft.world.damagesource.DamageSource source) {
        if (source == null) return false;
        Entity attacker = source.getEntity();
        if (attacker == null) return false;
        Entity direct = source.getDirectEntity();
        return isVehicleEntity(direct)
                || isVehicleEntity(attacker)
                || (attacker != null && isVehicleEntity(attacker.getVehicle()))
                || (direct instanceof Projectile projectile && isVehicleEntity(projectile.getOwner()));
    }

    private static boolean isAerialTarget(Entity target) {
        try {
            Method method = target.getClass().getMethod("isAerialVehicle");
            return Boolean.TRUE.equals(method.invoke(target));
        } catch (NoSuchMethodException exception) {
            return false;
        } catch (ReflectiveOperationException exception) {
            LOGGER.error("Unable to determine whether target '{}' is an aerial vehicle.",
                    BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()), exception);
            return false;
        }
    }

    private static void aimVehicleHull(Entity vehicle, Entity target) {
        double dx = target.getX() - vehicle.getX();
        double dz = target.getZ() - vehicle.getZ();
        double dy = target.getEyePosition().y - vehicle.getEyePosition().y;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        vehicle.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        vehicle.setXRot((float) -Math.toDegrees(Math.atan2(dy, horizontal)));
    }

    static boolean hasLineOfSight(Entity source, Entity target) {
        return source.level().clip(new ClipContext(source.getEyePosition(), target.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, source)).getType() == HitResult.Type.MISS;
    }

    static boolean isBreakthroughSupportVehicle(@Nullable Entity entity) {
        return entity != null && entity.getPersistentData().getBoolean(BREAKTHROUGH_VEHICLE_TAG);
    }

    static void despawn(MinecraftServer server) {
        for (UUID id : VEHICLES) {
            Entity entity = findEntity(server, id);
            if (entity != null) entity.discard();
        }
        MatchVehicleDriver.clear();
        VEHICLES.clear();
        VEHICLE_TRACKS.clear();
        VEHICLE_TARGETS.clear();
        DRIVER_RETRY_AT.clear();
        // LAGFIX-2: Clear driver spawn counts on match reset.
        DRIVER_SPAWN_COUNT.clear();
        DRIVER_ERRORS.clear();
        ANTI_AIR_NEXT_FIRE.clear();
        AIRCRAFT_NEXT_FIRE.clear();
        AIRCRAFT_REARM_AT.clear();
        AIRCRAFT_THREATS.clear();
        BREAKTHROUGH_DECOY_AT.clear();
        VEHICLE_RESPAWNS.clear();
        ADAPTER_ERRORS.clear();
    }

    @Nullable
    private static Entity findEntity(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(id);
            if (entity != null) return entity;
        }
        return null;
    }

    private static boolean isTankVehicle(Entity vehicle) {
        String vehicleId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString().toLowerCase();
        return vehicleId.contains("tank") || vehicleId.contains("mbt")
                || vehicleId.contains("ztz") || vehicleId.contains("t_90")
                || vehicleId.contains("m_1a") || vehicleId.contains("abrams")
                || vehicleId.contains("leopard") || vehicleId.contains("challenger");
    }

    private static void tickSmartTankDriver(Entity vehicle, @Nullable Entity target,
                                             Map<String, MatchSetupData.VehiclePath> customRoutes, long now) {
        String vehicleId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString().toLowerCase();
        boolean isTracked = vehicleId.contains("track") || vehicleId.contains("tank") || vehicleId.contains("mbt");

        if (target != null && target.isAlive()) {
            double distance = vehicle.distanceTo(target);
            double optimalRange = isTracked ? 80.0 : 60.0;
            double minRange = isTracked ? 30.0 : 20.0;

            if (distance < minRange) {
                MatchVehicleDriver.tick(vehicle, null, customRoutes);
                return;
            }

            if (distance > optimalRange * 1.5) {
                MatchVehicleDriver.tick(vehicle, target, customRoutes);
                return;
            }

            boolean hasLOS = hasLineOfSight(vehicle, target);
            if (hasLOS && distance <= optimalRange) {
                MatchVehicleDriver.tick(vehicle, target, customRoutes);
                return;
            }
        }

        MatchVehicleDriver.tick(vehicle, target, customRoutes);
    }

    @Nullable
    private static MatchManager.Team storedOrAssignedTeam(Entity entity) {
        MatchManager.Team team = MatchManager.teamOf(entity);
        return team != null ? team : storedTeam(entity);
    }

    @Nullable
    public static MatchManager.Team storedTeam(@Nullable Entity entity) {
        if (entity == null) return null;
        String value = entity.getPersistentData().getString(TEAM_TAG);
        if (value.isEmpty()) return null;
        try {
            return MatchManager.Team.valueOf(value);
        } catch (IllegalArgumentException exception) {
            LOGGER.warn("Ignoring invalid match-vehicle team tag '{}' on entity {}.", value, entity.getUUID());
            return null;
        }
    }

    public static boolean isVehicleEntity(@Nullable Entity entity) {
        if (entity == null) return false;
        try {
            return Class.forName(VEHICLE_CLASS, false, entity.getClass().getClassLoader()).isInstance(entity);
        } catch (ClassNotFoundException exception) {
            return false;
        }
    }

    private static Object invoke(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }

    private static Object invoke(Object target, String method, Class<?> parameter, Object argument)
            throws ReflectiveOperationException {
        return target.getClass().getMethod(method, parameter).invoke(target, argument);
    }

    private static Object invoke(Object target, String method, Class<?> parameter, int argument)
            throws ReflectiveOperationException {
        return target.getClass().getMethod(method, parameter).invoke(target, argument);
    }

    private static Object invoke(Object target, String method, Class<?>[] parameters, Object[] arguments)
            throws ReflectiveOperationException {
        return target.getClass().getMethod(method, parameters).invoke(target, arguments);
    }

    private record VehicleTrack(Entity entity, MatchManager.Team team, MatchSetupData.Spawn spawn,
                                String vehicleId, boolean aircraft) { }

    private record CachedVehicleTarget(@Nullable Entity target, long refreshAt) { }

    private record CachedThreat(@Nullable Entity entity, long refreshAt) { }

    private record PendingVehicleRespawn(VehicleTrack track, long deadline) { }
}
