package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MatchSetupData extends SavedData {
    private static final String DATA_NAME = "simpleenemymod_match_setup";
    private static final int OBJECTIVE_TICKET_DATA_VERSION = 1;
    public static final long MAX_RESTORE_AREA_COLUMNS = 64_000_000L;
    public static final long MAX_RESTORE_TRACKED_BLOCKS = 524_288L;
    public static final String NO_VEHICLE = "none";
    public static final int DEFAULT_ATTACKER_TICKETS = 250;
    public static final int MAX_ATTACKER_TICKETS = 10_000;
    private final Map<String, Spawn> spawns = new LinkedHashMap<>();
    private final Map<MatchManager.Team, Spawn> vehicleSpawns = new java.util.EnumMap<>(MatchManager.Team.class);
    private final List<ObjectiveZone> objectives = new ArrayList<>();
    private final Map<String, BombSiteZone> bombSites = new LinkedHashMap<>();
    @Nullable private BombSiteZone breakthroughBombSite;
    private final List<JetWaypoint> breakthroughJetPath = new ArrayList<>();
    @Nullable private ResourceKey<Level> breakthroughJetPathDimension;
    private final Map<String, VehiclePath> vehiclePaths = new LinkedHashMap<>();
    private final Map<String, AdminPath> adminPaths = new LinkedHashMap<>();
    private final Map<String, GlobalVitalFunction> globalVitalFunctions = new LinkedHashMap<>();
    @Nullable private Spawn breakthroughHeliSpawn;
    @Nullable private Spawn breakthroughJetSpawn;
    @Nullable private SpawnArea breakthroughAaArea;
    @Nullable private SpawnArea breakthroughDefenderArea;
    @Nullable private PendingPosition pos1;
    @Nullable private PendingPosition pos2;
    @Nullable private RestoreCorner restorePos1;
    @Nullable private RestoreCorner restorePos2;
    private int configuredMode = 1;
    private int killLimit = 50;
    private int attackerTickets = DEFAULT_ATTACKER_TICKETS;
    private int objectiveBotsPerTeam = 4;
    private int attackerObjectiveGroundVehicles = 4;
    private int defenderObjectiveGroundVehicles = 4;
    private int searchAndDestroyTeamSize = 5;
    private int attackerSearchAndDestroyGroundVehicles = 1;
    private int defenderSearchAndDestroyGroundVehicles = 1;
    private boolean attackerSearchAndDestroyAircraft;
    private boolean defenderSearchAndDestroyAircraft;
    private String attackerVehicle = "superbwarfare:bmp_2";
    private String defenderVehicle = "superbwarfare:lav_150";
    private boolean allowDestructiveWeapons;

    public static MatchSetupData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                MatchSetupData::load, MatchSetupData::new, DATA_NAME);
    }

    public void setSpawn(String name, ResourceKey<Level> dimension, double x, double y, double z,
                         float yaw, float pitch) {
        spawns.put(name, new Spawn(dimension, x, y, z, yaw, pitch));
        setDirty();
    }

    @Nullable
    public Spawn spawn(String name) {
        return spawns.get(name);
    }

    public Map<String, Spawn> spawns() {
        return Map.copyOf(spawns);
    }

    @Nullable
    public Spawn vehicleSpawn(MatchManager.Team team) {
        return vehicleSpawns.get(team);
    }

    public void setVehicleSpawn(MatchManager.Team team, ResourceKey<Level> dimension, double x, double y, double z,
                                float yaw, float pitch) {
        vehicleSpawns.put(team, new Spawn(dimension, x, y, z, yaw, pitch));
        setDirty();
    }

    public boolean clearVehicleSpawn(MatchManager.Team team) {
        boolean removed = vehicleSpawns.remove(team) != null;
        if (removed) setDirty();
        return removed;
    }

    public void setPendingPosition(int index, ResourceKey<Level> dimension, double x, double z) {
        PendingPosition position = new PendingPosition(dimension, x, z);
        if (index == 1) pos1 = position;
        else pos2 = position;
        setDirty();
    }

    @Nullable public PendingPosition pos1() { return pos1; }
    @Nullable public PendingPosition pos2() { return pos2; }

    public void setRestorePosition(int index, ResourceKey<Level> dimension, BlockPos position) {
        RestoreCorner corner = new RestoreCorner(dimension, position.immutable());
        if (index == 1) restorePos1 = corner;
        else if (index == 2) restorePos2 = corner;
        else throw new IllegalArgumentException("Restore area corner must be 1 or 2.");
        setDirty();
    }

    @Nullable
    public RestoreArea restoreArea() {
        if (restorePos1 == null || restorePos2 == null
                || !restorePos1.dimension().equals(restorePos2.dimension())) return null;
        BlockPos first = restorePos1.position();
        BlockPos second = restorePos2.position();
        BlockPos min = new BlockPos(Math.min(first.getX(), second.getX()),
                Math.min(first.getY(), second.getY()), Math.min(first.getZ(), second.getZ()));
        BlockPos max = new BlockPos(Math.max(first.getX(), second.getX()),
                Math.max(first.getY(), second.getY()), Math.max(first.getZ(), second.getZ()));
        long width = (long) max.getX() - min.getX() + 1L;
        long depth = (long) max.getZ() - min.getZ() + 1L;
        if (width > MAX_RESTORE_AREA_COLUMNS || depth > MAX_RESTORE_AREA_COLUMNS
                || width * depth > MAX_RESTORE_AREA_COLUMNS) return null;
        return new RestoreArea(restorePos1.dimension(), min, max);
    }

    public void clearRestoreArea() {
        restorePos1 = null;
        restorePos2 = null;
        setDirty();
    }

    public boolean addObjective(String label) {
        if (pos1 == null || pos2 == null || !pos1.dimension.equals(pos2.dimension)) return false;
        objectives.removeIf(zone -> zone.label().equalsIgnoreCase(label));
        objectives.add(new ObjectiveZone(label, pos1.dimension,
                Math.min(pos1.x, pos2.x), Math.max(pos1.x, pos2.x) + 1.0D,
                Math.min(pos1.z, pos2.z), Math.max(pos1.z, pos2.z) + 1.0D, 0));
        pos1 = null;
        pos2 = null;
        setDirty();
        return true;
    }

    public boolean removeObjective(String label) {
        boolean removed = objectives.removeIf(zone -> zone.label().equalsIgnoreCase(label));
        if (removed) setDirty();
        return removed;
    }

    public List<ObjectiveZone> objectives() {
        return objectives;
    }

    public boolean setBombSite(String label, ResourceKey<Level> dimension, BlockPos position) {
        if (!label.equals("A") && !label.equals("B")) return false;
        bombSites.put(label, new BombSiteZone(label, dimension, position.getX(), position.getY(), position.getZ()));
        setDirty();
        return true;
    }

    @Nullable public BombSiteZone bombSite(String label) { return bombSites.get(label); }
    public List<BombSiteZone> bombSites() { return List.copyOf(bombSites.values()); }
    @Nullable public BombSiteZone breakthroughBombSite() { return breakthroughBombSite; }

    public void setBreakthroughHeliSpawn(ResourceKey<Level> dimension, double x, double y, double z,
                                         float yaw, float pitch) {
        breakthroughHeliSpawn = new Spawn(dimension, x, y, z, yaw, pitch);
        setDirty();
    }

    @Nullable public Spawn breakthroughHeliSpawn() { return breakthroughHeliSpawn; }

    public void setBreakthroughHeliHeight(double y) {
        if (breakthroughHeliSpawn == null) return;
        breakthroughHeliSpawn = new Spawn(breakthroughHeliSpawn.dimension(), breakthroughHeliSpawn.x(), y,
                breakthroughHeliSpawn.z(), breakthroughHeliSpawn.yaw(), breakthroughHeliSpawn.pitch());
        setDirty();
    }

    public void setBreakthroughJetSpawn(ResourceKey<Level> dimension, double x, double y, double z,
                                        float yaw, float pitch) {
        breakthroughJetSpawn = new Spawn(dimension, x, y, z, yaw, pitch);
        setDirty();
    }

    @Nullable public Spawn breakthroughJetSpawn() { return breakthroughJetSpawn; }

    public List<JetWaypoint> breakthroughJetPath() { return List.copyOf(breakthroughJetPath); }
    @Nullable public ResourceKey<Level> breakthroughJetPathDimension() { return breakthroughJetPathDimension; }

    public boolean setBreakthroughJetPath(ResourceKey<Level> dimension, List<JetWaypoint> points) {
        if (points.size() < 2 || points.size() > 512) return false;
        breakthroughJetPath.clear();
        breakthroughJetPath.addAll(points);
        breakthroughJetPathDimension = dimension;
        setDirty();
        return true;
    }

    public void clearBreakthroughJetPath() {
        breakthroughJetPath.clear();
        breakthroughJetPathDimension = null;
        setDirty();
    }

    public void setBreakthroughAaArea(ResourceKey<Level> dimension, double x, double y, double z,
                                      double radius) {
        breakthroughAaArea = new SpawnArea(dimension, x, y, z, radius);
        setDirty();
    }

    @Nullable public SpawnArea breakthroughAaArea() { return breakthroughAaArea; }

    public void setBreakthroughDefenderArea(ResourceKey<Level> dimension, double x, double y, double z,
                                            double radius) {
        breakthroughDefenderArea = new SpawnArea(dimension, x, y, z, radius);
        setDirty();
    }

    @Nullable public SpawnArea breakthroughDefenderArea() { return breakthroughDefenderArea; }

    public boolean setBreakthroughBombSite(ResourceKey<Level> dimension, BlockPos position) {
        breakthroughBombSite = new BombSiteZone("A", dimension,
                position.getX(), position.getY(), position.getZ());
        setDirty();
        return true;
    }

    public boolean setVehiclePath(String name, MatchManager.Team team, ResourceKey<Level> dimension,
                                  List<BlockPos> points) {
        if (!isValidVehiclePathName(name) || points.size() < 2 || points.size() > 512) return false;
        String key = name.toLowerCase(java.util.Locale.ROOT);
        vehiclePaths.put(vehiclePathKey(team, key), new VehiclePath(key, team, dimension, points));
        setDirty();
        return true;
    }

    @Nullable
    public VehiclePath vehiclePath(MatchManager.Team team, String name) {
        return vehiclePaths.get(vehiclePathKey(team, name.toLowerCase(java.util.Locale.ROOT)));
    }

    public Map<String, VehiclePath> vehiclePaths(MatchManager.Team team) {
        Map<String, VehiclePath> paths = new LinkedHashMap<>();
        for (VehiclePath path : vehiclePaths.values()) {
            if (path.team() == team) paths.put(path.name(), path);
        }
        return Map.copyOf(paths);
    }

    public boolean removeVehiclePath(MatchManager.Team team, String name) {
        boolean removed = vehiclePaths.remove(vehiclePathKey(team,
                name.toLowerCase(java.util.Locale.ROOT))) != null;
        if (removed) setDirty();
        return removed;
    }

    private static String vehiclePathKey(MatchManager.Team team, String name) {
        return team.name() + ":" + name;
    }

    public static boolean isValidVehiclePathName(String name) {
        return name != null && name.matches("[A-Za-z0-9_-]{1,32}");
    }

    public AdminPath adminPath(MatchManager.Team team, String name) {
        return adminPaths.get(vehiclePathKey(team, name.toLowerCase(java.util.Locale.ROOT)));
    }

    public Map<String, AdminPath> adminPaths(MatchManager.Team team) {
        Map<String, AdminPath> paths = new LinkedHashMap<>();
        for (AdminPath path : adminPaths.values()) {
            if (path.team() == team) paths.put(path.name(), path);
        }
        return Map.copyOf(paths);
    }

    public void addAdminPath(MatchManager.Team team, String name, ResourceKey<Level> dimension, List<BlockPos> points) {
        adminPaths.put(vehiclePathKey(team, name.toLowerCase(java.util.Locale.ROOT)), new AdminPath(name, team, dimension, points));
        setDirty();
    }

    public boolean removeAdminPath(MatchManager.Team team, String name) {
        boolean removed = adminPaths.remove(vehiclePathKey(team, name.toLowerCase(java.util.Locale.ROOT))) != null;
        if (removed) setDirty();
        return removed;
    }

    public void setAdminPathPoints(String key, List<BlockPos> points) {
        AdminPath path = adminPaths.get(key);
        if (path != null) {
            adminPaths.put(key, new AdminPath(path.name(), path.team(), path.dimension(), points));
            setDirty();
        }
    }

    // Global Vital Functions
    public Map<String, GlobalVitalFunction> globalVitalFunctions() {
        return Map.copyOf(globalVitalFunctions);
    }

    public void addGlobalVitalFunction(String name, ResourceKey<Level> dimension, BlockPos position) {
        globalVitalFunctions.put(name.toLowerCase(java.util.Locale.ROOT), new GlobalVitalFunction(name, dimension, position));
        setDirty();
    }

    public boolean removeGlobalVitalFunction(String name) {
        boolean removed = globalVitalFunctions.remove(name.toLowerCase(java.util.Locale.ROOT)) != null;
        if (removed) setDirty();
        return removed;
    }

    public int configuredMode() { return configuredMode; }
    public void setConfiguredMode(int value) { configuredMode = Math.max(1, Math.min(4, value)); setDirty(); }
    public int killLimit() { return killLimit; }
    public void setKillLimit(int value) { killLimit = Math.max(1, value); setDirty(); }
    public int attackerTickets() { return attackerTickets; }
    public void setAttackerTickets(int value) {
        attackerTickets = Math.max(1, Math.min(MAX_ATTACKER_TICKETS, value));
        setDirty();
    }
    public int objectiveBotsPerTeam() { return objectiveBotsPerTeam; }
    public boolean setObjectiveBotsPerTeam(int value) {
        if (value != 4 && value != 8 && value != 16 && value != 24 && value != 32) return false;
        objectiveBotsPerTeam = value;
        setDirty();
        return true;
    }
    public int objectiveGroundVehicles(MatchManager.Team team) {
        return team == MatchManager.Team.ATTACKERS
                ? attackerObjectiveGroundVehicles : defenderObjectiveGroundVehicles;
    }
    public boolean setObjectiveGroundVehicles(MatchManager.Team team, int value) {
        if (value < 0 || value > 4) return false;
        if (team == MatchManager.Team.ATTACKERS) attackerObjectiveGroundVehicles = value;
        else defenderObjectiveGroundVehicles = value;
        setDirty();
        return true;
    }
    public int searchAndDestroyTeamSize() { return searchAndDestroyTeamSize; }
    public boolean setSearchAndDestroyTeamSize(int value) {
        if (value != 5 && value != 8 && value != 16) return false;
        searchAndDestroyTeamSize = value;
        setDirty();
        return true;
    }
    public int searchAndDestroyGroundVehicles(MatchManager.Team team) {
        return team == MatchManager.Team.ATTACKERS
                ? attackerSearchAndDestroyGroundVehicles : defenderSearchAndDestroyGroundVehicles;
    }
    public boolean setSearchAndDestroyGroundVehicles(MatchManager.Team team, int value) {
        if (value < 0 || value > 8) return false;
        if (team == MatchManager.Team.ATTACKERS) attackerSearchAndDestroyGroundVehicles = value;
        else defenderSearchAndDestroyGroundVehicles = value;
        setDirty();
        return true;
    }
    public boolean searchAndDestroyAircraft(MatchManager.Team team) {
        return team == MatchManager.Team.ATTACKERS
                ? attackerSearchAndDestroyAircraft : defenderSearchAndDestroyAircraft;
    }
    public void setSearchAndDestroyAircraft(MatchManager.Team team, boolean enabled) {
        if (team == MatchManager.Team.ATTACKERS) attackerSearchAndDestroyAircraft = enabled;
        else defenderSearchAndDestroyAircraft = enabled;
        setDirty();
    }
    public String vehicleId(MatchManager.Team team) {
        return team == MatchManager.Team.ATTACKERS ? attackerVehicle : defenderVehicle;
    }
    public void setVehicleId(MatchManager.Team team, String vehicleId) {
        if (team == MatchManager.Team.ATTACKERS) attackerVehicle = vehicleId;
        else defenderVehicle = vehicleId;
        setDirty();
    }
    public boolean allowDestructiveWeapons() { return allowDestructiveWeapons; }
    public void setAllowDestructiveWeapons(boolean value) { allowDestructiveWeapons = value; setDirty(); }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag spawnList = new ListTag();
        spawns.forEach((name, spawn) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("name", name);
            entry.putString("dimension", spawn.dimension.location().toString());
            entry.putDouble("x", spawn.x);
            entry.putDouble("y", spawn.y);
            entry.putDouble("z", spawn.z);
            entry.putFloat("yaw", spawn.yaw);
            entry.putFloat("pitch", spawn.pitch);
            spawnList.add(entry);
        });
        tag.put("spawns", spawnList);

        ListTag vehicleSpawnList = new ListTag();
        vehicleSpawns.forEach((team, spawn) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("team", team.name());
            entry.putString("dimension", spawn.dimension().location().toString());
            entry.putDouble("x", spawn.x());
            entry.putDouble("y", spawn.y());
            entry.putDouble("z", spawn.z());
            entry.putFloat("yaw", spawn.yaw());
            entry.putFloat("pitch", spawn.pitch());
            vehicleSpawnList.add(entry);
        });
        tag.put("vehicleSpawns", vehicleSpawnList);

        ListTag objectiveList = new ListTag();
        for (ObjectiveZone zone : objectives) {
            CompoundTag entry = zone.save(new CompoundTag());
            objectiveList.add(entry);
        }
        tag.put("objectives", objectiveList);

        ListTag siteList = new ListTag();
        bombSites.values().forEach(site -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("label", site.label());
            entry.putString("dimension", site.dimension().location().toString());
            entry.putInt("x", site.centerX());
            entry.putInt("y", site.centerY());
            entry.putInt("z", site.centerZ());
            siteList.add(entry);
        });
        tag.put("bombSites", siteList);
        if (breakthroughBombSite != null) {
            CompoundTag site = new CompoundTag();
            site.putString("dimension", breakthroughBombSite.dimension().location().toString());
            site.putInt("x", breakthroughBombSite.centerX());
            site.putInt("y", breakthroughBombSite.centerY());
            site.putInt("z", breakthroughBombSite.centerZ());
            tag.put("breakthroughBombSite", site);
        }
        ListTag vehiclePathList = new ListTag();
        vehiclePaths.values().forEach(path -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("name", path.name());
            entry.putString("team", path.team().name());
            entry.putString("dimension", path.dimension().location().toString());
            ListTag points = new ListTag();
            for (BlockPos point : path.points()) {
                CompoundTag position = new CompoundTag();
                position.putInt("x", point.getX());
                position.putInt("y", point.getY());
                position.putInt("z", point.getZ());
                points.add(position);
            }
            entry.put("points", points);
            vehiclePathList.add(entry);
        });
        tag.put("vehiclePaths", vehiclePathList);

        ListTag adminPathList = new ListTag();
        adminPaths.values().forEach(path -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("name", path.name());
            entry.putString("team", path.team().name());
            entry.putString("dimension", path.dimension().location().toString());
            ListTag points = new ListTag();
            for (BlockPos point : path.points()) {
                CompoundTag position = new CompoundTag();
                position.putInt("x", point.getX());
                position.putInt("y", point.getY());
                position.putInt("z", point.getZ());
                points.add(position);
            }
            entry.put("points", points);
            adminPathList.add(entry);
        });
        tag.put("adminPaths", adminPathList);

        ListTag globalVitalFunctionList = new ListTag();
        globalVitalFunctions.values().forEach(func -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("name", func.name());
            entry.putString("dimension", func.dimension().location().toString());
            entry.putInt("x", func.position().getX());
            entry.putInt("y", func.position().getY());
            entry.putInt("z", func.position().getZ());
            globalVitalFunctionList.add(entry);
        });
        tag.put("globalVitalFunctions", globalVitalFunctionList);

        if (breakthroughHeliSpawn != null) {
            tag.put("breakthroughHeliSpawn", saveSpawnRecord(breakthroughHeliSpawn));
        }
        if (breakthroughJetSpawn != null) {
            tag.put("breakthroughJetSpawn", saveSpawnRecord(breakthroughJetSpawn));
        }
        if (breakthroughJetPathDimension != null && !breakthroughJetPath.isEmpty()) {
            tag.putString("breakthroughJetPathDimension",
                    breakthroughJetPathDimension.location().toString());
            ListTag path = new ListTag();
            for (JetWaypoint waypoint : breakthroughJetPath) {
                CompoundTag point = new CompoundTag();
                point.putDouble("x", waypoint.x());
                point.putDouble("y", waypoint.y());
                point.putDouble("z", waypoint.z());
                point.putFloat("yaw", waypoint.yaw());
                point.putFloat("pitch", waypoint.pitch());
                path.add(point);
            }
            tag.put("breakthroughJetPath", path);
        }
        if (breakthroughAaArea != null) {
            tag.put("breakthroughAaArea", saveSpawnArea(breakthroughAaArea));
        }
        if (breakthroughDefenderArea != null) {
            tag.put("breakthroughDefenderArea", saveSpawnArea(breakthroughDefenderArea));
        }
        if (pos1 != null) tag.put("pos1", savePosition(pos1));
        if (pos2 != null) tag.put("pos2", savePosition(pos2));
        if (restorePos1 != null) tag.put("restorePos1", saveRestorePosition(restorePos1));
        if (restorePos2 != null) tag.put("restorePos2", saveRestorePosition(restorePos2));
        tag.putInt("configuredMode", configuredMode);
        tag.putInt("killLimit", killLimit);
        tag.putInt("attackerTickets", attackerTickets);
        tag.putInt("objectiveTicketDataVersion", OBJECTIVE_TICKET_DATA_VERSION);
        tag.putInt("objectiveBotsPerTeam", objectiveBotsPerTeam);
        tag.putInt("attackerObjectiveGroundVehicles", attackerObjectiveGroundVehicles);
        tag.putInt("defenderObjectiveGroundVehicles", defenderObjectiveGroundVehicles);
        tag.putInt("searchAndDestroyTeamSize", searchAndDestroyTeamSize);
        tag.putInt("attackerSearchAndDestroyGroundVehicles", attackerSearchAndDestroyGroundVehicles);
        tag.putInt("defenderSearchAndDestroyGroundVehicles", defenderSearchAndDestroyGroundVehicles);
        tag.putBoolean("attackerSearchAndDestroyAircraft", attackerSearchAndDestroyAircraft);
        tag.putBoolean("defenderSearchAndDestroyAircraft", defenderSearchAndDestroyAircraft);
        tag.putString("attackerVehicle", attackerVehicle);
        tag.putString("defenderVehicle", defenderVehicle);
        tag.putBoolean("allowDestructiveWeapons", allowDestructiveWeapons);
        return tag;
    }

    private static CompoundTag savePosition(PendingPosition position) {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", position.dimension.location().toString());
        tag.putDouble("x", position.x);
        tag.putDouble("z", position.z);
        return tag;
    }

    private static CompoundTag saveRestorePosition(RestoreCorner corner) {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", corner.dimension().location().toString());
        tag.putInt("x", corner.position().getX());
        tag.putInt("y", corner.position().getY());
        tag.putInt("z", corner.position().getZ());
        return tag;
    }

    private static MatchSetupData load(CompoundTag tag) {
        MatchSetupData data = new MatchSetupData();
        ListTag spawnList = tag.getList("spawns", Tag.TAG_COMPOUND);
        for (int i = 0; i < spawnList.size(); i++) {
            CompoundTag entry = spawnList.getCompound(i);
            ResourceKey<Level> dimension = dimension(entry.getString("dimension"));
            if (dimension != null) {
                data.spawns.put(entry.getString("name"), new Spawn(dimension, entry.getDouble("x"),
                        entry.getDouble("y"), entry.getDouble("z"), entry.getFloat("yaw"), entry.getFloat("pitch")));
            }
        }
        ListTag vehicleSpawnList = tag.getList("vehicleSpawns", Tag.TAG_COMPOUND);
        for (int i = 0; i < vehicleSpawnList.size(); i++) {
            CompoundTag entry = vehicleSpawnList.getCompound(i);
            ResourceKey<Level> dimension = dimension(entry.getString("dimension"));
            if (dimension == null) continue;
            try {
                MatchManager.Team team = MatchManager.Team.valueOf(entry.getString("team"));
                data.vehicleSpawns.put(team, new Spawn(dimension, entry.getDouble("x"), entry.getDouble("y"),
                        entry.getDouble("z"), entry.getFloat("yaw"), entry.getFloat("pitch")));
            } catch (IllegalArgumentException ignored) {
                continue;
            }
        }
        ListTag objectiveList = tag.getList("objectives", Tag.TAG_COMPOUND);
        for (int i = 0; i < objectiveList.size(); i++) {
            CompoundTag entry = objectiveList.getCompound(i);
            data.objectives.add(ObjectiveZone.load(entry));
        }
        ListTag siteList = tag.getList("bombSites", Tag.TAG_COMPOUND);
        for (int i = 0; i < siteList.size(); i++) {
            CompoundTag entry = siteList.getCompound(i);
            ResourceKey<Level> dimension = dimension(entry.getString("dimension"));
            if (dimension != null) {
                String label = entry.getString("label");
                int y = entry.contains("y") ? entry.getInt("y") : 0;
                data.bombSites.put(label, new BombSiteZone(label, dimension, entry.getInt("x"), y, entry.getInt("z")));
            }
        }
        if (tag.contains("breakthroughBombSite", Tag.TAG_COMPOUND)) {
            CompoundTag site = tag.getCompound("breakthroughBombSite");
            ResourceKey<Level> dimension = dimension(site.getString("dimension"));
            if (dimension != null) {
                data.breakthroughBombSite = new BombSiteZone("A", dimension, site.getInt("x"),
                        site.getInt("y"), site.getInt("z"));
            }
        }
        ListTag vehiclePathList = tag.getList("vehiclePaths", Tag.TAG_COMPOUND);
        for (int i = 0; i < vehiclePathList.size(); i++) {
            CompoundTag entry = vehiclePathList.getCompound(i);
            String name = entry.getString("name");
            String teamName = entry.getString("team");
            ResourceKey<Level> dimension = dimension(entry.getString("dimension"));
            ListTag pointList = entry.getList("points", Tag.TAG_COMPOUND);
            if (dimension == null || !isValidVehiclePathName(name)
                    || pointList.size() < 2 || pointList.size() > 512) continue;
            List<BlockPos> points = new ArrayList<>(pointList.size());
            for (int j = 0; j < pointList.size(); j++) {
                CompoundTag point = pointList.getCompound(j);
                points.add(new BlockPos(point.getInt("x"), point.getInt("y"), point.getInt("z")));
            }
            String key = name.toLowerCase(java.util.Locale.ROOT);
            if (!entry.contains("team", Tag.TAG_STRING)) {
                for (MatchManager.Team team : MatchManager.Team.values()) {
                    data.vehiclePaths.put(vehiclePathKey(team, key),
                            new VehiclePath(key, team, dimension, points));
                }
            } else {
                try {
                    MatchManager.Team team = MatchManager.Team.valueOf(teamName);
                    data.vehiclePaths.put(vehiclePathKey(team, key),
                            new VehiclePath(key, team, dimension, points));
                } catch (IllegalArgumentException ignored) {
                    continue;
                }
            }
        }

        ListTag adminPathList = tag.getList("adminPaths", Tag.TAG_COMPOUND);
        for (int i = 0; i < adminPathList.size(); i++) {
            CompoundTag entry = adminPathList.getCompound(i);
            String name = entry.getString("name");
            String teamName = entry.getString("team");
            ResourceKey<Level> dimension = dimension(entry.getString("dimension"));
            ListTag pointList = entry.getList("points", Tag.TAG_COMPOUND);
            if (dimension == null || !isValidVehiclePathName(name)
                    || pointList.size() < 2 || pointList.size() > 512) continue;
            List<BlockPos> points = new ArrayList<>(pointList.size());
            for (int j = 0; j < pointList.size(); j++) {
                CompoundTag point = pointList.getCompound(j);
                points.add(new BlockPos(point.getInt("x"), point.getInt("y"), point.getInt("z")));
            }
            String key = name.toLowerCase(java.util.Locale.ROOT);
            try {
                MatchManager.Team team = MatchManager.Team.valueOf(teamName);
                data.adminPaths.put(vehiclePathKey(team, key),
                        new AdminPath(key, team, dimension, points));
            } catch (IllegalArgumentException ignored) {
                continue;
            }
        }

        ListTag globalVitalFunctionList = tag.getList("globalVitalFunctions", Tag.TAG_COMPOUND);
        for (int i = 0; i < globalVitalFunctionList.size(); i++) {
            CompoundTag entry = globalVitalFunctionList.getCompound(i);
            String name = entry.getString("name");
            ResourceKey<Level> dimension = dimension(entry.getString("dimension"));
            if (dimension == null) continue;
            int x = entry.getInt("x");
            int y = entry.getInt("y");
            int z = entry.getInt("z");
            data.globalVitalFunctions.put(name.toLowerCase(java.util.Locale.ROOT),
                    new GlobalVitalFunction(name, dimension, new BlockPos(x, y, z)));
        }

        if (tag.contains("breakthroughHeliSpawn", Tag.TAG_COMPOUND)) {
            data.breakthroughHeliSpawn = loadSpawnRecord(tag.getCompound("breakthroughHeliSpawn"));
        }
        if (tag.contains("breakthroughJetSpawn", Tag.TAG_COMPOUND)) {
            data.breakthroughJetSpawn = loadSpawnRecord(tag.getCompound("breakthroughJetSpawn"));
        }
        if (tag.contains("breakthroughJetPathDimension", Tag.TAG_STRING)) {
            ResourceKey<Level> dimension = dimension(tag.getString("breakthroughJetPathDimension"));
            ListTag path = tag.getList("breakthroughJetPath", Tag.TAG_COMPOUND);
            if (dimension != null && path.size() >= 2 && path.size() <= 512) {
                data.breakthroughJetPathDimension = dimension;
                for (int i = 0; i < path.size(); i++) {
                    CompoundTag point = path.getCompound(i);
                    data.breakthroughJetPath.add(new JetWaypoint(point.getDouble("x"),
                            point.getDouble("y"), point.getDouble("z"),
                            point.getFloat("yaw"), point.getFloat("pitch")));
                }
            }
        }
        if (tag.contains("breakthroughAaArea", Tag.TAG_COMPOUND)) {
            data.breakthroughAaArea = loadSpawnArea(tag.getCompound("breakthroughAaArea"));
        }
        if (tag.contains("breakthroughDefenderArea", Tag.TAG_COMPOUND)) {
            data.breakthroughDefenderArea = loadSpawnArea(tag.getCompound("breakthroughDefenderArea"));
        }
        if (tag.contains("pos1", Tag.TAG_COMPOUND)) data.pos1 = loadPosition(tag.getCompound("pos1"));
        if (tag.contains("pos2", Tag.TAG_COMPOUND)) data.pos2 = loadPosition(tag.getCompound("pos2"));
        if (tag.contains("restorePos1", Tag.TAG_COMPOUND)) {
            data.restorePos1 = loadRestorePosition(tag.getCompound("restorePos1"));
        }
        if (tag.contains("restorePos2", Tag.TAG_COMPOUND)) {
            data.restorePos2 = loadRestorePosition(tag.getCompound("restorePos2"));
        }
        data.configuredMode = tag.contains("configuredMode")
                ? Math.max(1, Math.min(4, tag.getInt("configuredMode"))) : 1;
        data.killLimit = Math.max(1, tag.getInt("killLimit"));
        int savedTickets = tag.contains("attackerTickets")
                ? tag.getInt("attackerTickets") : DEFAULT_ATTACKER_TICKETS;
        if (tag.getInt("objectiveTicketDataVersion") < OBJECTIVE_TICKET_DATA_VERSION
                && savedTickets == 150) {
            savedTickets = DEFAULT_ATTACKER_TICKETS;
        }
        data.attackerTickets = Math.max(1, Math.min(MAX_ATTACKER_TICKETS, savedTickets));
        int objectiveBotsPerTeam = tag.getInt("objectiveBotsPerTeam");
        if (objectiveBotsPerTeam == 4 || objectiveBotsPerTeam == 8 || objectiveBotsPerTeam == 16
                || objectiveBotsPerTeam == 24 || objectiveBotsPerTeam == 32) {
            data.objectiveBotsPerTeam = objectiveBotsPerTeam;
        }
        data.attackerObjectiveGroundVehicles = tag.contains("attackerObjectiveGroundVehicles")
                ? Math.max(0, Math.min(4, tag.getInt("attackerObjectiveGroundVehicles"))) : 4;
        data.defenderObjectiveGroundVehicles = tag.contains("defenderObjectiveGroundVehicles")
                ? Math.max(0, Math.min(4, tag.getInt("defenderObjectiveGroundVehicles"))) : 4;
        int searchAndDestroyTeamSize = tag.getInt("searchAndDestroyTeamSize");
        if (searchAndDestroyTeamSize == 5 || searchAndDestroyTeamSize == 8
                || searchAndDestroyTeamSize == 16) {
            data.searchAndDestroyTeamSize = searchAndDestroyTeamSize;
        }
        data.attackerSearchAndDestroyGroundVehicles = tag.contains("attackerSearchAndDestroyGroundVehicles")
                ? Math.max(0, Math.min(8, tag.getInt("attackerSearchAndDestroyGroundVehicles"))) : 1;
        data.defenderSearchAndDestroyGroundVehicles = tag.contains("defenderSearchAndDestroyGroundVehicles")
                ? Math.max(0, Math.min(8, tag.getInt("defenderSearchAndDestroyGroundVehicles"))) : 1;
        data.attackerSearchAndDestroyAircraft = tag.getBoolean("attackerSearchAndDestroyAircraft");
        data.defenderSearchAndDestroyAircraft = tag.getBoolean("defenderSearchAndDestroyAircraft");
        data.attackerVehicle = validVehicleId(tag.getString("attackerVehicle"), "superbwarfare:bmp_2");
        data.defenderVehicle = validVehicleId(tag.getString("defenderVehicle"), "superbwarfare:lav_150");
        data.allowDestructiveWeapons = tag.getBoolean("allowDestructiveWeapons");
        return data;
    }

    private static String validVehicleId(String value, String fallback) {
        if (NO_VEHICLE.equalsIgnoreCase(value) || "off".equalsIgnoreCase(value)) return NO_VEHICLE;
        ResourceLocation id = ResourceLocation.tryParse(value);
        return id != null && id.getNamespace().equals("superbwarfare") ? id.toString() : fallback;
    }

    private static CompoundTag saveSpawnRecord(Spawn spawn) {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", spawn.dimension().location().toString());
        tag.putDouble("x", spawn.x());
        tag.putDouble("y", spawn.y());
        tag.putDouble("z", spawn.z());
        tag.putFloat("yaw", spawn.yaw());
        tag.putFloat("pitch", spawn.pitch());
        return tag;
    }

    @Nullable
    private static Spawn loadSpawnRecord(CompoundTag tag) {
        ResourceKey<Level> dimension = dimension(tag.getString("dimension"));
        return dimension == null ? null : new Spawn(dimension, tag.getDouble("x"), tag.getDouble("y"),
                tag.getDouble("z"), tag.getFloat("yaw"), tag.getFloat("pitch"));
    }

    private static CompoundTag saveSpawnArea(SpawnArea area) {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", area.dimension().location().toString());
        tag.putDouble("x", area.x());
        tag.putDouble("y", area.y());
        tag.putDouble("z", area.z());
        tag.putDouble("radius", area.radius());
        return tag;
    }

    @Nullable
    private static SpawnArea loadSpawnArea(CompoundTag tag) {
        ResourceKey<Level> dimension = dimension(tag.getString("dimension"));
        return dimension == null ? null : new SpawnArea(dimension, tag.getDouble("x"), tag.getDouble("y"),
                tag.getDouble("z"), tag.getDouble("radius"));
    }

    @Nullable
    private static PendingPosition loadPosition(CompoundTag tag) {
        ResourceKey<Level> dimension = dimension(tag.getString("dimension"));
        return dimension == null ? null : new PendingPosition(dimension, tag.getDouble("x"), tag.getDouble("z"));
    }

    @Nullable
    private static RestoreCorner loadRestorePosition(CompoundTag tag) {
        ResourceKey<Level> dimension = dimension(tag.getString("dimension"));
        return dimension == null ? null : new RestoreCorner(dimension,
                new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z")));
    }

    @Nullable
    private static ResourceKey<Level> dimension(String value) {
        ResourceLocation location = ResourceLocation.tryParse(value);
        return location == null ? null : ResourceKey.create(Registries.DIMENSION, location);
    }

    public record Spawn(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch) {
        public BlockPos blockPosition() { return BlockPos.containing(x, y, z); }
    }

    public record SpawnArea(ResourceKey<Level> dimension, double x, double y, double z, double radius) {
        public SpawnArea {
            radius = Math.max(0.0D, Math.min(512.0D, radius));
        }

        public BlockPos blockPosition() { return BlockPos.containing(x, y, z); }
    }

    public record JetWaypoint(double x, double y, double z, float yaw, float pitch) { }

    public record VehiclePath(String name, MatchManager.Team team,
                              ResourceKey<Level> dimension, List<BlockPos> points) {
        public VehiclePath {
            points = List.copyOf(points);
        }
    }

    public record AdminPath(String name, MatchManager.Team team,
                            ResourceKey<Level> dimension, List<BlockPos> points) {
        public AdminPath {
            points = List.copyOf(points);
        }
    }

    public record GlobalVitalFunction(String name, ResourceKey<Level> dimension, BlockPos position) {
    }

    public record PendingPosition(ResourceKey<Level> dimension, double x, double z) { }
    private record RestoreCorner(ResourceKey<Level> dimension, BlockPos position) { }
    public record RestoreArea(ResourceKey<Level> dimension, BlockPos min, BlockPos max) {
        public long blockCount() {
            return ((long) max.getX() - min.getX() + 1L)
                    * ((long) max.getZ() - min.getZ() + 1L);
        }

        public boolean contains(ResourceKey<Level> currentDimension, BlockPos position) {
            return dimension.equals(currentDimension)
                    && position.getX() >= min.getX() && position.getX() <= max.getX()
                    && position.getZ() >= min.getZ() && position.getZ() <= max.getZ();
        }

        public boolean containsXZ(ResourceKey<Level> currentDimension, double x, double z) {
            return dimension.equals(currentDimension)
                    && x >= min.getX() && x < (double) max.getX() + 1.0D
                    && z >= min.getZ() && z < (double) max.getZ() + 1.0D;
        }
    }
}
