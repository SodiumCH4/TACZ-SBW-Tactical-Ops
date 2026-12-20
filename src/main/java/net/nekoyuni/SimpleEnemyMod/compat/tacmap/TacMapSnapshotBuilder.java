package net.nekoyuni.SimpleEnemyMod.compat.tacmap;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchVehicleSupport;
import org.slf4j.Logger;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

final class TacMapSnapshotBuilder {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String SBW_VEHICLE_BASE = "com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity";
    private static final String SEWV_CREW_FACTS = "com.neoalive.tacz_sewv.crew.CrewFacts";

    private TacMapSnapshotBuilder() {
    }

    static List<PacketFriendlyUnits.Entry> forTeam(MinecraftServer server, MatchManager.Team recipientTeam) {
        List<SnapshotEntry> candidates = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!entity.isAlive() || entity.isSpectator()) {
                    continue;
                }

                String kind;
                MatchManager.Team entityTeam;
                if (entity instanceof AbstractUnit unit) {
                    entityTeam = MatchManager.teamOf(unit);
                    String militaryRole = getMilitaryRoleKind(unit);
                    kind = militaryRole != null ? militaryRole : "npc";
                } else if (entity instanceof ServerPlayer player) {
                    if (player.gameMode.getGameModeForPlayer() == net.minecraft.world.level.GameType.SPECTATOR
                            || player.getCamera() != player) {
                        continue;
                    }
                    entityTeam = MatchManager.teamOf(player);
                    kind = "player";
                } else if (isSuperbWarfareVehicle(entity)) {
                    entityTeam = vehicleTeam(entity);
                    if (entityTeam == null) {
                        continue;
                    }
                    kind = vehicleKind(entity);
                } else {
                    continue;
                }

                if (entityTeam != recipientTeam) {
                    continue;
                }
                assert entityTeam == recipientTeam : "Friendly TacMap snapshots must contain only the recipient team.";
                candidates.add(new SnapshotEntry(entityTeam, new PacketFriendlyUnits.Entry(entity.getId(), kind,
                        Mth.floor(entity.getX()), Mth.floor(entity.getZ()), entity.getYRot(),
                        level.dimension().location().toString(), healthPercent(entity))));
                if (candidates.size() == 2048) {
                    return entriesForTeam(candidates, recipientTeam);
                }
            }
        }
        return entriesForTeam(candidates, recipientTeam);
    }

    private static List<PacketFriendlyUnits.Entry> entriesForTeam(List<SnapshotEntry> candidates,
                                                                  MatchManager.Team recipientTeam) {
        assert candidates.stream().allMatch(candidate -> candidate.team == recipientTeam)
                : "A TacMap snapshot contained an entity from the opposing team.";
        return candidates.stream().map(SnapshotEntry::entry).toList();
    }

    private static MatchManager.Team vehicleTeam(Entity vehicle) {
        List<Entity> passengers = vehicle.getPassengers();
        if (passengers.isEmpty() || !hasUnambiguousAddonCrew(vehicle)) {
            return null;
        }

        MatchManager.Team occupantTeam = null;
        for (Entity passenger : passengers) {
            MatchManager.Team team = MatchManager.teamOf(passenger);
            if (team == null || occupantTeam != null && occupantTeam != team) {
                return null;
            }
            occupantTeam = team;
        }
        if (occupantTeam == null) {
            return null;
        }

        MatchManager.Team assignedTeam = MatchVehicleSupport.storedTeam(vehicle);
        return assignedTeam == null || assignedTeam == occupantTeam ? occupantTeam : null;
    }

    private static boolean hasUnambiguousAddonCrew(Entity vehicle) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz_sewv")) {
            return true;
        }
        try {
            Class<?> crewFacts = Class.forName(SEWV_CREW_FACTS, false, vehicle.getClass().getClassLoader());
            for (Method method : crewFacts.getMethods()) {
                if (method.getName().equals("factionOf") && method.getParameterCount() == 1
                        && method.getParameterTypes()[0].isInstance(vehicle)) {
                    return method.invoke(null, vehicle) != null;
                }
            }
            LOGGER.warn("SEWV CrewFacts.factionOf was not found; hiding vehicle from TacMap.");
        } catch (ClassNotFoundException | IllegalAccessException | InvocationTargetException exception) {
            LOGGER.warn("Could not resolve SEWV crew facts; hiding vehicle from TacMap.", exception);
        }
        return false;
    }

    private static boolean isSuperbWarfareVehicle(Entity entity) {
        try {
            return Class.forName(SBW_VEHICLE_BASE, false, entity.getClass().getClassLoader()).isInstance(entity);
        } catch (ClassNotFoundException exception) {
            return false;
        }
    }

    private static String vehicleKind(Entity entity) {
        String path = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath().toLowerCase();
        String className = entity.getClass().getSimpleName().toLowerCase();
        String vehicleType = vehicleType(entity);
        if ("HELICOPTER".equals(vehicleType) || isOneOf(path, "mi_28", "ah_6")) return "helicopter";
        if ("APC".equals(vehicleType)
                || isOneOf(path, "bmp_2", "lav_150", "lav_25", "bradley", "lav_ad")) return "apc";
        if ("BOAT".equals(vehicleType) || isOneOf(path, "speedboat", "tiny_speedboat")) return "boat";
        if (path.contains("pickup") || path.contains("pick_up")
                || "CAR".equals(vehicleType) || isOneOf(path, "truck", "wheel_chair")) return "jeep";
        if ("AIRPLANE".equals(vehicleType) || "AIRSHIP".equals(vehicleType)) return "aircraft";
        if (isOneOf(vehicleType, "AA", "ARTILLERY", "TANK")) return "tank";
        if (isOneOf(path, "a_10a", "bl_132", "fh_77bw", "ju_87", "kirov",
                "air_sheep", "annihilator", "happiest_ghast")
                || className.contains("aircraft") || className.contains("plane")) return "aircraft";
        if (isOneOf(path, "ztz_99a", "t_90a", "m_1a_2", "plz_05", "type_63", "prism_tank")
                || className.contains("tank")) return "tank";
        return "vehicle";
    }

    private static String vehicleType(Entity entity) {
        try {
            Object value = entity.getClass().getMethod("getVehicleType").invoke(entity);
            return value instanceof Enum<?> type ? type.name() : "";
        } catch (NoSuchMethodException exception) {
            return "";
        } catch (IllegalAccessException | InvocationTargetException exception) {
            LOGGER.warn("Could not read the SuperbWarfare vehicle type for {}.",
                    entity.getType(), exception);
            return "";
        }
    }

    private static boolean isOneOf(String value, String... options) {
        for (String option : options) {
            if (value.equals(option)) {
                return true;
            }
        }
        return false;
    }

    private static String getMilitaryRoleKind(AbstractUnit unit) {
        if (unit.isSniper()) return "sniper";
        if (unit.isAntiTank()) return "anti_tank";
        if (unit.isAntiAir()) return "anti_air";
        if (unit.getMilitaryRole() == AbstractUnit.MilitaryRole.VEHICLE_CREW) return "vehicle_crew";
        if (unit.getMilitaryRole() == AbstractUnit.MilitaryRole.ADMIN_PATH_GUIDE) return "admin_guide";
        return null;
    }

    private static int healthPercent(Entity entity) {
        if (entity instanceof LivingEntity living) {
            return percent(living.getHealth(), living.getMaxHealth());
        }
        try {
            Object health = entity.getClass().getMethod("getHealth").invoke(entity);
            Object maxHealth = entity.getClass().getMethod("getMaxHealth").invoke(entity);
            if (health instanceof Number current && maxHealth instanceof Number maximum) {
                return percent(current.floatValue(), maximum.floatValue());
            }
        } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException exception) {
            LOGGER.warn("Could not read health for TacMap entity {}.", entity.getType(), exception);
        }
        return 0;
    }

    private static int percent(float health, float maxHealth) {
        return maxHealth <= 0 ? 0 : Mth.clamp(Math.round(health * 100.0F / maxHealth), 0, 100);
    }

    private record SnapshotEntry(MatchManager.Team team, PacketFriendlyUnits.Entry entry) {
    }
}
