package net.nekoyuni.SimpleEnemyMod.commands;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.equipment.ArmorPresetRegistry;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.BreakthroughManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchSetupData;
import net.nekoyuni.SimpleEnemyMod.match.ObjectiveZone;
import net.nekoyuni.SimpleEnemyMod.match.MatchVehiclePathRecorder;
import net.nekoyuni.SimpleEnemyMod.network.ModNetworking;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketOpenMatchSetup;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class DfCommand {
    private DfCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> register() {
        return Commands.literal("df")
                .then(Commands.literal("ui").requires(source -> source.hasPermission(2)).executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    ModNetworking.sendToPlayer(new PacketOpenMatchSetup(), player);
                    return 1;
                }))
                .then(Commands.literal("mode").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("tdm")
                                .executes(context -> selectMode(context.getSource(), MatchManager.Mode.TDM))
                                .then(Commands.argument("killLimit", IntegerArgumentType.integer(1))
                                        .executes(context -> {
                                            MatchManager.configureTdm(
                                                    IntegerArgumentType.getInteger(context, "killLimit"),
                                                    context.getSource().getServer());
                                            context.getSource().sendSuccess(() ->
                                                    Component.literal("TDM kill limit saved. Use /df match start."),
                                                    true);
                                            return 1;
                                        })))
                        .then(Commands.literal("objective")
                                .executes(context -> selectMode(context.getSource(), MatchManager.Mode.OBJECTIVE))
                                .then(Commands.argument("tickets", IntegerArgumentType.integer(
                                        1, MatchSetupData.MAX_ATTACKER_TICKETS))
                                        .then(Commands.argument("allowDestructiveWeapons", BoolArgumentType.bool())
                                                .executes(context -> {
                                                    MatchManager.configureObjective(
                                                            IntegerArgumentType.getInteger(context, "tickets"),
                                                            BoolArgumentType.getBool(context, "allowDestructiveWeapons"),
                                                            context.getSource().getServer());
                                                    context.getSource().sendSuccess(() ->
                                                            Component.literal("Objective settings saved. Use /df match start."),
                                                            true);
                                                    return 1;
                                                }))))
                        .then(Commands.literal("snd")
                                .executes(context -> selectMode(context.getSource(),
                                        MatchManager.Mode.SEARCH_AND_DESTROY)))
                        .then(Commands.literal("search_and_destroy")
                                .executes(context -> selectMode(context.getSource(),
                                        MatchManager.Mode.SEARCH_AND_DESTROY)))
                        .then(Commands.literal("breakthrough")
                                .executes(context -> selectMode(context.getSource(),
                                        MatchManager.Mode.BREAKTHROUGH))))
                .then(breakthroughCommands())
                .then(Commands.literal("configure").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("tdm")
                                .then(Commands.argument("killLimit", IntegerArgumentType.integer(1))
                                        .executes(context -> {
                                            MatchManager.configureTdm(
                                                    IntegerArgumentType.getInteger(context, "killLimit"),
                                                    context.getSource().getServer());
                                            context.getSource().sendSuccess(() ->
                                                    Component.literal("TDM kill limit saved."), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("objective")
                                .then(Commands.argument("tickets", IntegerArgumentType.integer(
                                        1, MatchSetupData.MAX_ATTACKER_TICKETS))
                                        .then(Commands.argument("allowDestructiveWeapons", BoolArgumentType.bool())
                                                .executes(context -> {
                                                    MatchManager.configureObjective(
                                                            IntegerArgumentType.getInteger(context, "tickets"),
                                                            BoolArgumentType.getBool(context, "allowDestructiveWeapons"),
                                                            context.getSource().getServer());
                                                    context.getSource().sendSuccess(() ->
                                                            Component.literal("Objective match settings saved."), true);
                                                    return 1;
                                                })))
                                .then(Commands.literal("bots")
                                        .then(Commands.argument("count", IntegerArgumentType.integer(8, 32))
                                                .executes(context -> {
                                                    int count = IntegerArgumentType.getInteger(context, "count");
                                                    boolean configured = MatchManager.configureObjectiveBotsPerTeam(
                                                            count, context.getSource().getServer());
                                                    if (!configured) {
                                                        context.getSource().sendFailure(Component.literal(
                                                                "Set the match mode to Objective and use 8, 16, 24, or 32 bots per team while no match is active."));
                                                        return 0;
                                                    }
                                                    context.getSource().sendSuccess(() -> Component.literal(
                                                            "Objective bot count set to " + count
                                                                    + " per team for the next match."), true);
                                                    return 1;
                                                }))))
                        .then(Commands.literal("snd")
                                .then(Commands.literal("bots")
                                        .then(Commands.argument("teamSize", IntegerArgumentType.integer(5, 16))
                                                .executes(context -> {
                                                    int teamSize = IntegerArgumentType.getInteger(context, "teamSize");
                                                    boolean configured = MatchManager.configureSearchAndDestroyTeamSize(
                                                            teamSize, context.getSource().getServer());
                                                    if (!configured) {
                                                        context.getSource().sendFailure(Component.literal(
                                                                "Select Search & Destroy first and use a team size of 5, 8, or 16 before starting."));
                                                        return 0;
                                                    }
                                                    context.getSource().sendSuccess(() -> Component.literal(
                                                            "Search & Destroy team size set to " + teamSize
                                                                    + " players per side, including NPCs."), true);
                                                    return 1;
                                                })))
                                .then(Commands.literal("vehicles")
                                        .then(Commands.literal("attackers")
                                                .then(Commands.argument("count", IntegerArgumentType.integer(0, 8))
                                                        .executes(context -> configureSearchAndDestroyGroundVehicles(
                                                                context.getSource(), MatchManager.Team.ATTACKERS,
                                                                IntegerArgumentType.getInteger(context, "count")))))
                                        .then(Commands.literal("defenders")
                                                .then(Commands.argument("count", IntegerArgumentType.integer(0, 8))
                                                        .executes(context -> configureSearchAndDestroyGroundVehicles(
                                                                context.getSource(), MatchManager.Team.DEFENDERS,
                                                                IntegerArgumentType.getInteger(context, "count"))))))
                                .then(Commands.literal("aircraft")
                                        .then(Commands.literal("attackers")
                                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                                        .executes(context -> configureSearchAndDestroyAircraft(
                                                                context.getSource(), MatchManager.Team.ATTACKERS,
                                                                BoolArgumentType.getBool(context, "enabled")))))
                                        .then(Commands.literal("defenders")
                                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                                        .executes(context -> configureSearchAndDestroyAircraft(
                                                                context.getSource(), MatchManager.Team.DEFENDERS,
                                                                BoolArgumentType.getBool(context, "enabled")))))))
                        .then(Commands.literal("vehicle")
                                .then(Commands.literal("attackers")
                                        .then(Commands.argument("id", StringArgumentType.greedyString())
                                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                        java.util.stream.Stream.concat(
                                                                MatchManager.configurableVehicleSuggestions().stream(),
                                                                java.util.stream.Stream.of("default", "off")),
                                                        builder))
                                                .executes(context -> configureVehicle(context.getSource(),
                                                        MatchManager.Team.ATTACKERS,
                                                        StringArgumentType.getString(context, "id")))))
                                .then(Commands.literal("defenders")
                                        .then(Commands.argument("id", StringArgumentType.greedyString())
                                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                        java.util.stream.Stream.concat(
                                                                MatchManager.configurableVehicleSuggestions().stream(),
                                                                java.util.stream.Stream.of("default", "off")),
                                                        builder))
                                                .executes(context -> configureVehicle(context.getSource(),
                                                        MatchManager.Team.DEFENDERS,
                                                        StringArgumentType.getString(context, "id"))))))
                        .then(Commands.literal("vehicles")
                                .then(Commands.literal("attackers")
                                        .then(Commands.argument("count", IntegerArgumentType.integer(0, 4))
                                                .executes(context -> configureObjectiveGroundVehicles(
                                                        context.getSource(), MatchManager.Team.ATTACKERS,
                                                        IntegerArgumentType.getInteger(context, "count")))))
                                .then(Commands.literal("defenders")
                                        .then(Commands.argument("count", IntegerArgumentType.integer(0, 4))
                                                .executes(context -> configureObjectiveGroundVehicles(
                                                        context.getSource(), MatchManager.Team.DEFENDERS,
                                                        IntegerArgumentType.getInteger(context, "count")))))))
                        .then(Commands.literal("vehiclepath").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("start")
                                .then(Commands.literal("attackers")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(context -> startVehiclePath(context.getSource(),
                                                        MatchManager.Team.ATTACKERS,
                                                        StringArgumentType.getString(context, "name")))))
                                .then(Commands.literal("defenders")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(context -> startVehiclePath(context.getSource(),
                                                        MatchManager.Team.DEFENDERS,
                                                        StringArgumentType.getString(context, "name"))))))
                        .then(Commands.literal("addpoint")
                                .then(Commands.argument("x", IntegerArgumentType.integer(-30000000, 30000000))
                                        .then(Commands.argument("z", IntegerArgumentType.integer(-30000000, 30000000))
                                                .executes(context -> addVehiclePathPoint(context.getSource(),
                                                        IntegerArgumentType.getInteger(context, "x"),
                                                        IntegerArgumentType.getInteger(context, "z"))))))
                        .then(Commands.literal("point").executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            boolean added = MatchVehiclePathRecorder.addPoint(player, player.blockPosition().immutable());
                            context.getSource().sendSuccess(() -> Component.literal(added
                                    ? "Added vehicle path point at your position."
                                    : "No vehicle path recording is active, or the point duplicates the last one."), true);
                            return added ? 1 : 0;
                        }))
                        .then(Commands.literal("stop").executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            int points = MatchVehiclePathRecorder.stop(
                                    player, context.getSource().getServer());
                            if (points < 0) {
                                context.getSource().sendFailure(Component.literal(points == -2
                                        ? "Walk farther before stopping; a vehicle path needs at least two recorded points."
                                        : "You are not recording a vehicle path, or the recording could not be saved."));
                                return 0;
                            }
                            context.getSource().sendSuccess(() -> Component.literal(
                                    "Saved vehicle path with " + points
                                            + " points. Ground vehicles near its start can follow it toward their target."),
                                    true);
                            return 1;
                        }))
                        .then(Commands.literal("list")
                                .then(Commands.literal("attackers").executes(context ->
                                        listVehiclePaths(context.getSource(), MatchManager.Team.ATTACKERS)))
                                .then(Commands.literal("defenders").executes(context ->
                                        listVehiclePaths(context.getSource(), MatchManager.Team.DEFENDERS))))
                        .then(Commands.literal("remove")
                                .then(Commands.literal("attackers")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(context -> removeVehiclePath(context.getSource(),
                                                        MatchManager.Team.ATTACKERS,
                                                        StringArgumentType.getString(context, "name")))))
                                .then(Commands.literal("defenders")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(context -> removeVehiclePath(context.getSource(),
                                                        MatchManager.Team.DEFENDERS,
                                                        StringArgumentType.getString(context, "name")))))))
                .then(Commands.literal("weapons").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("destructive")
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(context -> {
                                            boolean enabled = BoolArgumentType.getBool(context, "enabled");
                                            boolean configured = MatchManager.configureDestructiveWeapons(
                                                    enabled, context.getSource().getServer());
                                            context.getSource().sendSuccess(() -> Component.literal(configured
                                                    ? "Destructive weapons " + (enabled ? "enabled" : "disabled")
                                                    + " for Objective mode. RPG-7 and minigun follow this setting; "
                                                    + "M320 remains disabled."
                                                    : "This setting cannot be changed during TDM or Search & Destroy."),
                                                    true);
                                            return configured ? 1 : 0;
                                        }))))
                .then(Commands.literal("military").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("anti-mine")
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(context -> {
                                            boolean enabled = BoolArgumentType.getBool(context, "enabled");
                                            net.nekoyuni.SimpleEnemyMod.config.common.MilitaryConfig.ENABLE_ANTI_MINE.get();
                                            context.getSource().sendSuccess(() -> Component.literal(
                                                    "Anti-mine system " + (enabled ? "enabled" : "disabled")
                                                            + ". Requires server restart to take full effect."), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("minimap")
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(context -> {
                                            boolean enabled = BoolArgumentType.getBool(context, "enabled");
                                            net.nekoyuni.SimpleEnemyMod.config.common.MilitaryConfig.ENABLE_MINIMAP_INTEGRATION.get();
                                            context.getSource().sendSuccess(() -> Component.literal(
                                                    "Minimap integration " + (enabled ? "enabled" : "disabled")
                                                            + ". Requires RemnantMinimaps mod."), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("smart-tank")
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(context -> {
                                            boolean enabled = BoolArgumentType.getBool(context, "enabled");
                                            net.nekoyuni.SimpleEnemyMod.config.common.MilitaryConfig.ENABLE_SMART_TANK_DRIVER.get();
                                            context.getSource().sendSuccess(() -> Component.literal(
                                                    "Smart tank driver " + (enabled ? "enabled" : "disabled")), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("admin-paths")
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(context -> {
                                            boolean enabled = BoolArgumentType.getBool(context, "enabled");
                                            net.nekoyuni.SimpleEnemyMod.config.common.MilitaryConfig.ENABLE_ADMIN_VEHICLE_PATHS.get();
                                            context.getSource().sendSuccess(() -> Component.literal(
                                                    "Admin vehicle paths " + (enabled ? "enabled" : "disabled")), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("adminpath").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("set")
                                .then(Commands.literal("attackers")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(context -> startAdminPath(context.getSource(),
                                                        MatchManager.Team.ATTACKERS,
                                                        StringArgumentType.getString(context, "name")))))
                                .then(Commands.literal("defenders")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(context -> startAdminPath(context.getSource(),
                                                        MatchManager.Team.DEFENDERS,
                                                        StringArgumentType.getString(context, "name"))))))
                        .then(Commands.literal("stop").executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            int points = stopAdminPath(player, context.getSource().getServer());
                            if (points < 0) {
                                context.getSource().sendFailure(Component.literal(points == -2
                                        ? "Walk farther before stopping; an admin path needs at least two recorded points."
                                        : "You are not recording an admin path, or the recording could not be saved."));
                                return 0;
                            }
                            context.getSource().sendSuccess(() -> Component.literal(
                                    "Saved admin vehicle path with " + points
                                            + " points. Vehicles can be assigned this path via /sem adminpath assign."),
                                    true);
                            return 1;
                        }))
                        .then(Commands.literal("assign")
                                .then(Commands.argument("vehicle", EntityArgument.entity())
                                        .then(Commands.argument("path", StringArgumentType.word())
                                                .executes(context -> assignAdminPath(context.getSource(),
                                                        EntityArgument.getEntity(context, "vehicle"),
                                                        StringArgumentType.getString(context, "path"))))))
                        .then(Commands.literal("list")
                                .then(Commands.literal("attackers").executes(context ->
                                        listAdminPaths(context.getSource(), MatchManager.Team.ATTACKERS)))
                                .then(Commands.literal("defenders").executes(context ->
                                        listAdminPaths(context.getSource(), MatchManager.Team.DEFENDERS))))
                        .then(Commands.literal("remove")
                                .then(Commands.literal("attackers")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(context -> removeAdminPath(context.getSource(),
                                                        MatchManager.Team.ATTACKERS,
                                                        StringArgumentType.getString(context, "name")))))
                                .then(Commands.literal("defenders")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(context -> removeAdminPath(context.getSource(),
                                                        MatchManager.Team.DEFENDERS,
                                                        StringArgumentType.getString(context, "name")))))))
                .then(Commands.literal("setspawn").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("lobby").executes(context -> {
                            saveLobbySpawn(context.getSource());
                            context.getSource().sendSuccess(() -> Component.literal("Lobby spawn saved."), true);
                            return 1;
                        }))
                        .then(Commands.literal("attacker").executes(context ->
                                saveSpawn(context.getSource(), MatchManager.Team.ATTACKERS)))
                        .then(Commands.literal("defender").executes(context ->
                                saveSpawn(context.getSource(), MatchManager.Team.DEFENDERS))))
                .then(Commands.literal("setvehiclespawn").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("attackers").executes(context ->
                                saveVehicleSpawn(context.getSource(), MatchManager.Team.ATTACKERS)))
                        .then(Commands.literal("defenders").executes(context ->
                                saveVehicleSpawn(context.getSource(), MatchManager.Team.DEFENDERS))))
                .then(Commands.literal("clearvehiclespawn").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("attackers").executes(context ->
                                clearVehicleSpawn(context.getSource(), MatchManager.Team.ATTACKERS)))
                        .then(Commands.literal("defenders").executes(context ->
                                clearVehicleSpawn(context.getSource(), MatchManager.Team.DEFENDERS))))
                .then(Commands.literal("setobjective").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("pos1").executes(context -> saveObjectivePosition(context.getSource(), 1)))
                        .then(Commands.literal("pos2").executes(context -> saveObjectivePosition(context.getSource(), 2)))
                        .then(Commands.literal("create")
                                .then(Commands.argument("label", StringArgumentType.word()).executes(context -> {
                                    boolean added = MatchManager.addObjective(
                                            StringArgumentType.getString(context, "label"),
                                            context.getSource().getServer());
                                    context.getSource().sendSuccess(() -> Component.literal(added
                                            ? "Objective zone created." : "Set pos1 and pos2 in the same dimension first."),
                                            true);
                                    return added ? 1 : 0;
                                })))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("label", StringArgumentType.word()).executes(context -> {
                                    return removeSector(context.getSource(),
                                            StringArgumentType.getString(context, "label"));
                                })))
                        .then(Commands.literal("vital")
                                .then(Commands.argument("label", StringArgumentType.word())
                                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                                .executes(context -> setSectorVital(context.getSource(),
                                                        StringArgumentType.getString(context, "label"),
                                                        BoolArgumentType.getBool(context, "enabled"))))))
                        .then(Commands.literal("priority")
                                .then(Commands.argument("label", StringArgumentType.word())
                                        .then(Commands.argument("level", IntegerArgumentType.integer(0, 10))
                                                .executes(context -> setSectorPriority(context.getSource(),
                                                        StringArgumentType.getString(context, "label"),
                                                        IntegerArgumentType.getInteger(context, "level"))))))
                        .then(Commands.literal("npcpath")
                                .then(Commands.literal("add")
                                        .then(Commands.argument("label", StringArgumentType.word())
                                                .executes(context -> addSectorPathPoint(context.getSource(),
                                                        StringArgumentType.getString(context, "label")))
                                                .then(Commands.argument("x", IntegerArgumentType.integer(-30000000, 30000000))
                                                        .then(Commands.argument("z", IntegerArgumentType.integer(-30000000, 30000000))
                                                                .executes(context -> addSectorPathPointAt(context.getSource(),
                                                                        StringArgumentType.getString(context, "label"),
                                                                        IntegerArgumentType.getInteger(context, "x"),
                                                                        IntegerArgumentType.getInteger(context, "z")))))))
                                .then(Commands.literal("clear")
                                        .then(Commands.argument("label", StringArgumentType.word())
                                                .executes(context -> clearSectorPath(context.getSource(),
                                                        StringArgumentType.getString(context, "label"))))))
                        .then(Commands.literal("vitalfunction")
                                .then(Commands.literal("set")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(context -> setGlobalVitalFunction(context.getSource(),
                                                        StringArgumentType.getString(context, "name")))))
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(context -> removeGlobalVitalFunction(context.getSource(),
                                                        StringArgumentType.getString(context, "name")))))
                                .then(Commands.literal("list").executes(context -> listGlobalVitalFunctions(context.getSource())))))
                .then(Commands.literal("snd").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("setsite")
                                .then(Commands.literal("A").executes(context -> saveBombSite(context.getSource(), "A")))
                                .then(Commands.literal("B").executes(context -> saveBombSite(context.getSource(), "B")))))
                .then(Commands.literal("join")
                        .then(Commands.literal("attacker")
                                .executes(context -> join(context.getSource(), MatchManager.Team.ATTACKERS))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .requires(source -> source.hasPermission(2))
                                        .executes(context -> join(context.getSource(),
                                                EntityArgument.getPlayer(context, "player"),
                                                MatchManager.Team.ATTACKERS))))
                        .then(Commands.literal("defender")
                                .executes(context -> join(context.getSource(), MatchManager.Team.DEFENDERS))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .requires(source -> source.hasPermission(2))
                                        .executes(context -> join(context.getSource(),
                                                EntityArgument.getPlayer(context, "player"),
                                                MatchManager.Team.DEFENDERS)))))
                .then(Commands.literal("deploy").executes(context -> deploy(context.getSource()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .requires(source -> source.hasPermission(2))
                                .executes(context -> deploy(context.getSource(),
                                        EntityArgument.getPlayer(context, "player")))))
                .then(Commands.literal("tp_team").executes(context -> deploy(context.getSource()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .requires(source -> source.hasPermission(2))
                                .executes(context -> deploy(context.getSource(),
                                        EntityArgument.getPlayer(context, "player")))))
                .then(Commands.literal("match").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("start").executes(context -> {
                            MatchManager.StartResult result = MatchManager.tryStartConfiguredMatch(
                                    context.getSource().getServer());
                            if (result.started()) {
                                context.getSource().sendSuccess(() -> Component.literal(result.message()), true);
                                return 1;
                            }
                            context.getSource().sendFailure(Component.literal(result.message()));
                            return 0;
                        }))
                        .then(Commands.literal("stop").executes(context -> {
                            MatchManager.end(context.getSource().getServer(), null);
                            context.getSource().sendSuccess(() -> Component.literal("Match stopped."), true);
                            return 1;
                        })))
                .then(Commands.literal("sector").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("pos1").executes(context ->
                                setSectorPosition(context.getSource(), 1))
                                .then(Commands.argument("x", IntegerArgumentType.integer(-30000000, 30000000))
                                        .then(Commands.argument("z", IntegerArgumentType.integer(-30000000, 30000000))
                                                .executes(context -> setSectorPositionAt(context.getSource(), 1,
                                                        IntegerArgumentType.getInteger(context, "x"),
                                                        IntegerArgumentType.getInteger(context, "z"))))))
                        .then(Commands.literal("pos2").executes(context ->
                                setSectorPosition(context.getSource(), 2))
                                .then(Commands.argument("x", IntegerArgumentType.integer(-30000000, 30000000))
                                        .then(Commands.argument("z", IntegerArgumentType.integer(-30000000, 30000000))
                                                .executes(context -> setSectorPositionAt(context.getSource(), 2,
                                                        IntegerArgumentType.getInteger(context, "x"),
                                                        IntegerArgumentType.getInteger(context, "z"))))))
                        .then(Commands.literal("add")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(context -> {
                                            boolean added = MatchManager.addPendingSector(
                                                    StringArgumentType.getString(context, "name"),
                                                    context.getSource().getServer());
                                            context.getSource().sendSuccess(() -> Component.literal(added
                                                    ? "Sector added." : "Set both pos1 and pos2 in the same dimension first."),
                                                    true);
                                            return added ? 1 : 0;
                                        })))
                        .then(Commands.literal("list").executes(context ->
                                listSectors(context.getSource())))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(context -> removeSector(context.getSource(),
                                                StringArgumentType.getString(context, "name"))))))
                .then(Commands.literal("restore").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("pos1")
                                .executes(context -> setRestorePosition(context.getSource(), 1,
                                        BlockPos.containing(context.getSource().getPosition())))
                                .then(Commands.argument("position", BlockPosArgument.blockPos())
                                        .executes(context -> setRestorePosition(context.getSource(), 1,
                                                BlockPosArgument.getBlockPos(context, "position")))))
                        .then(Commands.literal("pos2")
                                .executes(context -> setRestorePosition(context.getSource(), 2,
                                        BlockPos.containing(context.getSource().getPosition())))
                                .then(Commands.argument("position", BlockPosArgument.blockPos())
                                        .executes(context -> setRestorePosition(context.getSource(), 2,
                                                BlockPosArgument.getBlockPos(context, "position")))))
                        .then(Commands.literal("square")
                                .then(Commands.argument("size", IntegerArgumentType.integer(1, 8000))
                                        .executes(context -> setRestoreSquare(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "size")))
                                        .then(Commands.argument("center", BlockPosArgument.blockPos())
                                                .executes(context -> setRestoreSquare(context.getSource(),
                                                        IntegerArgumentType.getInteger(context, "size"),
                                                        BlockPosArgument.getBlockPos(context, "center"))))))
                        .then(Commands.literal("status").executes(context -> showRestoreArea(context.getSource())))
                        .then(Commands.literal("clear").executes(context -> clearRestoreArea(context.getSource()))))
                .then(Commands.literal("team").requires(source -> source.hasPermission(2))
                        .then(teamArgument("team", context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            MatchManager.assignPlayer(player.getUUID(), parseTeam(
                                    StringArgumentType.getString(context, "team")));
                            context.getSource().sendSuccess(() -> Component.literal("Match team assigned."), true);
                            return 1;
                        })))
                .then(Commands.literal("faction").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("team", StringArgumentType.word())
                                .then(Commands.argument("faction", StringArgumentType.word())
                                        .executes(context -> {
                                            MatchManager.Team team = parseTeam(
                                                    StringArgumentType.getString(context, "team"));
                                            String faction = StringArgumentType.getString(context, "faction")
                                                    .toUpperCase(java.util.Locale.ROOT);
                                            boolean assigned = MatchManager.assignFaction(faction, team);
                                            context.getSource().sendSuccess(() -> Component.literal(assigned
                                                    ? faction + " assigned to " + team + "."
                                                    : "Faction must be us, ru, or pmc."), true);
                                            return assigned ? 1 : 0;
                                        }))))
                .then(Commands.literal("spawn").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("team", StringArgumentType.word())
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    MatchManager.setSpawn(parseTeam(StringArgumentType.getString(context, "team")),
                                            player.serverLevel(), player.blockPosition());
                                    context.getSource().sendSuccess(() -> Component.literal(
                                            "Team spawn set at your position."), true);
                                    return 1;
                                })))
                // LAGFIX-13: Command to extend S&D bomb/round time.
                .then(Commands.literal("bombtime").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("seconds", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 3600))
                                .executes(context -> {
                                    int seconds = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "seconds");
                                    boolean ok = net.nekoyuni.SimpleEnemyMod.match.SearchAndDestroyManager.extendBombTime(seconds);
                                    if (ok) {
                                        context.getSource().sendSuccess(() -> Component.literal(
                                                "Extended S&D timer by " + seconds + " seconds."), true);
                                        return 1;
                                    }
                                    context.getSource().sendFailure(Component.literal("No active S&D round to extend."));
                                    return 0;
                                })))
                .then(Commands.literal("armor").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("reload").executes(context -> {
                            boolean loaded = ArmorPresetRegistry.reload();
                            context.getSource().sendSuccess(() -> Component.literal(loaded
                                    ? "Armor presets reloaded."
                                    : "No armor presets loaded. Verify armor_presets.json is valid."),
                                    true);
                            return loaded ? 1 : 0;
                        }))
                        .then(Commands.argument("team", StringArgumentType.word())
                                .then(Commands.argument("category", StringArgumentType.word())
                                        .then(Commands.argument("subcategory", StringArgumentType.greedyString())
                                                .executes(context -> {
                                                    return selectArmor(context.getSource(),
                                                            StringArgumentType.getString(context, "team"),
                                                            StringArgumentType.getString(context, "category"),
                                                            StringArgumentType.getString(context, "subcategory"));
                                                }))))
                        .then(Commands.literal("list")
                                .executes(context -> listArmor(context.getSource(), null))
                                .then(Commands.argument("category", StringArgumentType.word())
                                        .executes(context -> listArmor(context.getSource(),
                                                StringArgumentType.getString(context, "category"))))))
                .then(Commands.literal("status").executes(context -> {
                    context.getSource().sendSuccess(() ->
                            Component.literal(MatchManager.status(context.getSource().getServer())), false);
                    return 1;
                }))
                .then(Commands.literal("end").requires(source -> source.hasPermission(2)).executes(context -> {
                    MatchManager.end(context.getSource().getServer(), null);
                    context.getSource().sendSuccess(() -> Component.literal("Match ended."), true);
                    return 1;
                }))
                .then(Commands.literal("reset").requires(source -> source.hasPermission(2)).executes(context -> {
                    MatchManager.reset(context.getSource().getServer());
                    context.getSource().sendSuccess(() -> Component.literal("Match state reset."), true);
                    return 1;
                }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> breakthroughCommands() {
        return Commands.literal("breakthrough").requires(source -> source.hasPermission(2))
                .then(Commands.literal("status").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                            BreakthroughManager.status(context.getSource().getServer())), false);
                    return 1;
                }))
                .then(Commands.literal("skip").executes(context -> {
                    if (BreakthroughManager.skipOpeningSequence(context.getSource().getServer())) {
                        context.getSource().sendSuccess(() ->
                                Component.literal("Breakthrough advanced past the current phase."), true);
                        return 1;
                    }
                    context.getSource().sendFailure(Component.literal(
                            "There is no active Breakthrough phase that can be skipped."));
                    return 0;
                }))
                .then(Commands.literal("setheli")
                        .executes(context -> saveBreakthroughHeliSpawn(
                                context.getSource(), context.getSource().getPosition()))
                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                .executes(context -> saveBreakthroughHeliSpawn(
                                        context.getSource(), Vec3Argument.getVec3(context, "pos")))))
                .then(Commands.literal("heliheight")
                        .then(Commands.argument("y", DoubleArgumentType.doubleArg(-64.0D, 320.0D))
                                .executes(context -> setBreakthroughHeliHeight(context.getSource(),
                                        DoubleArgumentType.getDouble(context, "y")))))
                .then(Commands.literal("setaa")
                        .executes(context -> saveBreakthroughArea(context.getSource(),
                                context.getSource().getPosition(), 24, true))
                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                .executes(context -> saveBreakthroughArea(context.getSource(),
                                        Vec3Argument.getVec3(context, "pos"), 24, true))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(0, 512))
                                        .executes(context -> saveBreakthroughArea(context.getSource(),
                                                Vec3Argument.getVec3(context, "pos"),
                                                IntegerArgumentType.getInteger(context, "radius"), true)))))
                .then(Commands.literal("setdefenders")
                        .executes(context -> saveBreakthroughArea(context.getSource(),
                                context.getSource().getPosition(), 24, false))
                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                .executes(context -> saveBreakthroughArea(context.getSource(),
                                        Vec3Argument.getVec3(context, "pos"), 24, false))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(0, 512))
                                        .executes(context -> saveBreakthroughArea(context.getSource(),
                                                Vec3Argument.getVec3(context, "pos"),
                                                IntegerArgumentType.getInteger(context, "radius"), false)))))
                .then(Commands.literal("setobjective")
                        .executes(context -> saveBreakthroughBombSite(
                                context.getSource(), context.getSource().getPosition()))
                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                .executes(context -> saveBreakthroughBombSite(
                                        context.getSource(), Vec3Argument.getVec3(context, "pos")))))
                .then(Commands.literal("jetpath")
                        .then(Commands.literal("record").executes(context ->
                                startBreakthroughJetPath(context.getSource())))
                        .then(Commands.literal("stop").executes(context ->
                                finishBreakthroughJetPath(context.getSource())))
                        .then(Commands.literal("save").executes(context ->
                                finishBreakthroughJetPath(context.getSource())))
                        .then(Commands.literal("clear").executes(context ->
                                clearBreakthroughJetPath(context.getSource())))
                        .then(Commands.literal("show").executes(context -> {
                            MatchManager.syncSetup(context.getSource().getServer());
                            context.getSource().sendSuccess(() -> Component.literal(
                                    "Breakthrough jet path synced to the map overlay."), false);
                            return 1;
                        }))
                        .then(Commands.literal("setspawn").executes(context ->
                                saveBreakthroughJetSpawn(context.getSource())))
                        .then(Commands.literal("addpoint")
                                .executes(context -> addBreakthroughJetPathPoint(context.getSource(),
                                        BlockPos.containing(context.getSource().getPosition())))
                                .then(Commands.argument("pos", Vec3Argument.vec3())
                                        .executes(context -> addBreakthroughJetPathPoint(context.getSource(),
                                                BlockPos.containing(Vec3Argument.getVec3(context, "pos")))))));
    }

    private static int saveBreakthroughHeliSpawn(CommandSourceStack source, Vec3 position) {
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("Breakthrough setup cannot be changed during an active match."));
            return 0;
        }
        MatchSetupData setup = MatchSetupData.get(source.getServer());
        setup.setBreakthroughHeliSpawn(source.getLevel().dimension(), position.x, position.y, position.z,
                source.getRotation().y, source.getRotation().x);
        MatchManager.syncSetup(source.getServer());
        source.sendSuccess(() -> Component.literal("Breakthrough helicopter spawn saved."), true);
        return 1;
    }

    private static int setBreakthroughHeliHeight(CommandSourceStack source, double y) {
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("Breakthrough setup cannot be changed during an active match."));
            return 0;
        }
        MatchSetupData setup = MatchSetupData.get(source.getServer());
        if (setup.breakthroughHeliSpawn() == null) {
            source.sendFailure(Component.literal("Set the helicopter spawn first with /df breakthrough setheli."));
            return 0;
        }
        setup.setBreakthroughHeliHeight(y);
        MatchManager.syncSetup(source.getServer());
        source.sendSuccess(() -> Component.literal("Breakthrough helicopter altitude saved."), true);
        return 1;
    }

    private static int saveBreakthroughArea(CommandSourceStack source, Vec3 position, int radius,
                                            boolean antiAir) {
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("Breakthrough setup cannot be changed during an active match."));
            return 0;
        }
        MatchSetupData setup = MatchSetupData.get(source.getServer());
        if (antiAir) {
            setup.setBreakthroughAaArea(source.getLevel().dimension(), position.x, position.y, position.z, radius);
        } else {
            setup.setBreakthroughDefenderArea(source.getLevel().dimension(),
                    position.x, position.y, position.z, radius);
            setup.setSpawn("defender", source.getLevel().dimension(), position.x, position.y, position.z,
                    source.getRotation().y, source.getRotation().x);
        }
        MatchManager.syncSetup(source.getServer());
        String label = antiAir ? "anti-air" : "defender";
        source.sendSuccess(() -> Component.literal("Breakthrough " + label
                + " area saved with radius " + radius + " blocks."), true);
        return 1;
    }

    private static int saveBreakthroughBombSite(CommandSourceStack source, Vec3 position) {
        boolean saved = MatchManager.setBreakthroughBombSite(source.getLevel(),
                BlockPos.containing(position));
        if (!saved) {
            source.sendFailure(Component.literal("Breakthrough bomb site cannot be changed during an active match."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Breakthrough bomb site A saved."), true);
        return 1;
    }

    private static int saveBreakthroughJetSpawn(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("A player must run this command to set the jet spawn."));
            return 0;
        }
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("Breakthrough setup cannot be changed during an active match."));
            return 0;
        }
        MatchSetupData.get(source.getServer()).setBreakthroughJetSpawn(player.level().dimension(),
                player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        MatchManager.syncSetup(source.getServer());
        source.sendSuccess(() -> Component.literal("Breakthrough jet spawn saved at your position."), true);
        return 1;
    }

    private static int startBreakthroughJetPath(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("Breakthrough setup cannot be changed during an active match."));
            return 0;
        }
        boolean started = MatchVehiclePathRecorder.startBreakthroughJet(player);
        if (!started) {
            source.sendFailure(Component.literal(
                    "Could not start recording. Stop any current vehicle path recording first."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(
                "Breakthrough 3D jet path recording started. Fly or move waypoints, then run /df breakthrough jetpath save."),
                true);
        return 1;
    }

    private static int finishBreakthroughJetPath(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        int points = MatchVehiclePathRecorder.stopBreakthroughJet(player, source.getServer());
        if (points < 2) {
            source.sendFailure(Component.literal(
                    "No valid jet path was saved. Record at least two points before stopping."));
            return 0;
        }
        MatchManager.syncSetup(source.getServer());
        source.sendSuccess(() -> Component.literal(
                "Breakthrough jet path saved with " + points + " 3D points."), true);
        return 1;
    }

    private static int clearBreakthroughJetPath(CommandSourceStack source) {
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("Breakthrough setup cannot be changed during an active match."));
            return 0;
        }
        if (source.getEntity() instanceof ServerPlayer player) {
            MatchVehiclePathRecorder.discardBreakthroughJetRecording(player);
        }
        MatchSetupData setup = MatchSetupData.get(source.getServer());
        boolean removed = !setup.breakthroughJetPath().isEmpty();
        setup.clearBreakthroughJetPath();
        MatchManager.syncSetup(source.getServer());
        source.sendSuccess(() -> Component.literal(removed
                ? "Breakthrough jet path cleared."
                : "No saved Breakthrough jet path existed."), true);
        return 1;
    }

    private static int addBreakthroughJetPathPoint(CommandSourceStack source, BlockPos position)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        boolean added = MatchVehiclePathRecorder.addBreakthroughJetPoint(player, position);
        if (!added) {
            source.sendFailure(Component.literal(
                    "Start recording with /df breakthrough jetpath record before adding a waypoint."));
            return 0;
        }
        return 1;
    }

    private static int setSectorPosition(CommandSourceStack source, int index)
            {
        boolean accepted = MatchManager.setPendingSectorPosition(index, source.getLevel(),
                BlockPos.containing(source.getPosition()));
        source.sendSuccess(() -> Component.literal(accepted
                ? "Sector pos" + index + " saved."
                : "Sector positions must be selected in the same dimension."), true);
        return accepted ? 1 : 0;
    }

    private static int setRestorePosition(CommandSourceStack source, int index, BlockPos position) {
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("The restoration area cannot be changed during a match."));
            return 0;
        }
        MatchSetupData setup = MatchSetupData.get(source.getServer());
        setup.setRestorePosition(index, source.getLevel().dimension(), position);
        MatchSetupData.RestoreArea area = setup.restoreArea();
        source.sendSuccess(() -> Component.literal("Restoration area pos" + index + " saved at "
                + position.toShortString() + " in " + source.getLevel().dimension().location()
                + (area == null ? ". Set the other corner in the same dimension and keep the area within "
                        + MatchSetupData.MAX_RESTORE_AREA_COLUMNS + " horizontal columns."
                        : ". Area ready: " + area.blockCount() + " horizontal columns; vertical height is automatic.")),
                true);
        return 1;
    }

    private static int setRestoreSquare(CommandSourceStack source, int size) {
        return setRestoreSquare(source, size, BlockPos.containing(source.getPosition()));
    }

    private static int setRestoreSquare(CommandSourceStack source, int size, BlockPos center) {
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("The restoration area cannot be changed during a match."));
            return 0;
        }
        int minX = center.getX() - size / 2;
        int minZ = center.getZ() - size / 2;
        BlockPos min = new BlockPos(minX, center.getY(), minZ);
        BlockPos max = new BlockPos(minX + size - 1, center.getY(), minZ + size - 1);
        if (!source.getLevel().isInWorldBounds(min) || !source.getLevel().isInWorldBounds(max)) {
            source.sendFailure(Component.literal("That square would extend outside this world's horizontal bounds."));
            return 0;
        }
        MatchSetupData setup = MatchSetupData.get(source.getServer());
        setup.setRestorePosition(1, source.getLevel().dimension(), min);
        setup.setRestorePosition(2, source.getLevel().dimension(), max);
        source.sendSuccess(() -> Component.literal("Restoration area set to a " + size + "x" + size
                + " square centered at " + center.toShortString() + " in "
                + source.getLevel().dimension().location() + ". Use /df restore status to verify it."),
                true);
        return 1;
    }

    private static int showRestoreArea(CommandSourceStack source) {
        MatchSetupData.RestoreArea area = MatchSetupData.get(source.getServer()).restoreArea();
        if (area == null) {
            source.sendFailure(Component.literal("Restoration area is incomplete, crosses dimensions, or exceeds "
                    + MatchSetupData.MAX_RESTORE_AREA_COLUMNS
                    + " horizontal columns. Set pos1 and pos2 again."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Restoration area: " + area.dimension().location()
                + " " + area.min().toShortString() + " through " + area.max().toShortString()
                + " (" + area.blockCount() + " horizontal columns; all heights tracked)."), false);
        return 1;
    }

    private static int clearRestoreArea(CommandSourceStack source) {
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("The restoration area cannot be changed during a match."));
            return 0;
        }
        MatchSetupData.get(source.getServer()).clearRestoreArea();
        source.sendSuccess(() -> Component.literal("Restoration area cleared."), true);
        return 1;
    }

    private static int saveSpawn(CommandSourceStack source, MatchManager.Team team) {
        if (source.getEntity() instanceof ServerPlayer player) {
            MatchManager.setSpawn(team, player);
        } else {
            MatchManager.setSpawn(team, source.getLevel(), BlockPos.containing(source.getPosition()),
                    source.getRotation().y, source.getRotation().x);
        }
        source.sendSuccess(() -> Component.literal(team + " spawn saved."), true);
        return 1;
    }

    private static int saveVehicleSpawn(CommandSourceStack source, MatchManager.Team team)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!MatchManager.setVehicleSpawn(team, player)) {
            source.sendFailure(Component.literal("Vehicle spawn locations cannot be changed during an active match."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(team + " vehicle spawn saved at your position and facing."), true);
        return 1;
    }

    private static int clearVehicleSpawn(CommandSourceStack source, MatchManager.Team team) {
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("Vehicle spawn locations cannot be changed during an active match."));
            return 0;
        }
        boolean removed = MatchManager.clearVehicleSpawn(team, source.getServer());
        source.sendSuccess(() -> Component.literal(removed
                ? team + " vehicle spawn cleared; vehicles will spawn ahead of the infantry."
                : "No custom vehicle spawn is set for " + team + "."), true);
        return removed ? 1 : 0;
    }

    private static int saveObjectivePosition(CommandSourceStack source, int index) {
        ServerLevel level = source.getLevel();
        Vec3 position = source.getPosition();
        MatchManager.setObjectivePosition(index, level, position);
        source.sendSuccess(() -> Component.literal("Objective pos" + index + " saved."), true);
        return 1;
    }

    private static int listSectors(CommandSourceStack source) {
        var sectors = MatchSetupData.get(source.getServer()).objectives();
        if (sectors.isEmpty()) {
            source.sendFailure(Component.literal("No sectors are configured."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Configured sectors (" + sectors.size() + "):"), false);
        for (var sector : sectors) {
            source.sendSuccess(() -> Component.literal("- " + sector.label() + " ["
                    + sector.dimension().location() + "] (" + sector.progress() + "%)"), false);
        }
        return sectors.size();
    }

    private static int removeSector(CommandSourceStack source, String name) {
        if (MatchManager.isActive()) {
            source.sendFailure(Component.literal("Sectors cannot be removed during an active match."));
            return 0;
        }
        boolean removed = MatchManager.removeObjective(name, source.getServer());
        if (!removed) {
            source.sendFailure(Component.literal("No sector has the name '" + name + "'."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Sector '" + name + "' removed."), true);
        return 1;
    }

    private static int saveBombSite(CommandSourceStack source, String label) {
        boolean saved;
        if (source.getEntity() instanceof ServerPlayer player) {
            saved = MatchManager.setBombSite(label, player);
        } else {
            saved = MatchManager.setBombSite(label, source.getLevel(),
                    BlockPos.containing(source.getPosition()));
        }
        source.sendSuccess(() -> Component.literal(saved
                ? "Search & Destroy Site " + label + " saved."
                : MatchManager.isActive() ? "Bomb sites cannot be changed during an active match."
                : "Only Sites A and B are supported."), true);
        return saved ? 1 : 0;
    }

    private static void saveLobbySpawn(CommandSourceStack source) {
        if (source.getEntity() instanceof ServerPlayer player) {
            MatchManager.setLobbySpawn(player);
        } else {
            MatchManager.setLobbySpawn(source.getLevel(), source.getPosition(),
                    source.getRotation().y, source.getRotation().x);
        }
    }

    private static int selectArmor(CommandSourceStack source, String target, String category, String kit)
            throws CommandSyntaxException {
        MatchManager.Team team = parseArmorTeam(source, target);
        boolean selected = ArmorPresetRegistry.select(team, category, kit, source.getServer());
        source.sendSuccess(() -> Component.literal(selected
                ? "Armor kit '" + kit + "' selected for " + team + "."
                : "Unknown category or armor set. Use /df armor list to see available sets."), true);
        return selected ? 1 : 0;
    }

    private static int configureVehicle(CommandSourceStack source, MatchManager.Team team, String value) {
        String id = "default".equalsIgnoreCase(value)
                ? (team == MatchManager.Team.ATTACKERS
                        ? "superbwarfare:bmp_2" : "superbwarfare:lav_150")
                : "off".equalsIgnoreCase(value) || "none".equalsIgnoreCase(value)
                        ? MatchSetupData.NO_VEHICLE : value;
        boolean configured = MatchManager.configureTeamVehicle(team, id, source.getServer());
        if (!configured) {
            source.sendFailure(Component.literal(
                    "SuperbWarfare must be installed, use a supported vehicle ID or 'off', and no match can be active."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(
                MatchSetupData.NO_VEHICLE.equals(id) ? "Vehicles disabled for "
                        + team.name().toLowerCase(java.util.Locale.ROOT) + " matches."
                        : "Vehicle " + id + " configured for "
                                + team.name().toLowerCase(java.util.Locale.ROOT) + " matches."), true);
        return 1;
    }

    private static int configureObjectiveGroundVehicles(CommandSourceStack source,
                                                         MatchManager.Team team, int count) {
        boolean configured = MatchManager.configureObjectiveGroundVehicles(
                team, count, source.getServer());
        if (!configured) {
            source.sendFailure(Component.literal(
                    "Ground vehicle count must be set between 0 and 4 while no match is active."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(
                "Objective " + team.name().toLowerCase(java.util.Locale.ROOT)
                        + " ground vehicle count set to " + count
                        + " for the next match. Aircraft are unaffected."), true);
        return 1;
    }

    private static int configureSearchAndDestroyGroundVehicles(CommandSourceStack source,
                                                                MatchManager.Team team, int count) {
        boolean configured = MatchManager.configureSearchAndDestroyGroundVehicles(
                team, count, source.getServer());
        if (!configured) {
            source.sendFailure(Component.literal(
                    "Select Search & Destroy first and set the team vehicle count from 0 to 8 before starting."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(
                "Search & Destroy " + team.name().toLowerCase(java.util.Locale.ROOT)
                        + " ground vehicle count set to " + count + " for the next match."), true);
        return 1;
    }

    private static int configureSearchAndDestroyAircraft(CommandSourceStack source,
                                                          MatchManager.Team team, boolean enabled) {
        boolean configured = MatchManager.configureSearchAndDestroyAircraft(team, enabled, source.getServer());
        if (!configured) {
            source.sendFailure(Component.literal(
                    "Select Search & Destroy first and configure aircraft while no match is active."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(
                "Search & Destroy AH-6 spawn " + (enabled ? "enabled" : "disabled")
                        + " for " + team.name().toLowerCase(java.util.Locale.ROOT) + "."), true);
        return 1;
    }

    private static int startVehiclePath(CommandSourceStack source, MatchManager.Team team, String name)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        boolean started = MatchVehiclePathRecorder.start(player, team, name);
        if (!started) {
            source.sendFailure(Component.literal(
                    "Could not start recording. Use a name of 1-32 letters, numbers, '_' or '-', and stop any current recording first."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Recording " + team.name().toLowerCase(
                java.util.Locale.ROOT) + " vehicle path '" + name
                + "'. Walk the route, then use /df vehiclepath stop."), false);
        return 1;
    }

    private static int listVehiclePaths(CommandSourceStack source, MatchManager.Team team) {
        java.util.List<String> names = MatchSetupData.get(source.getServer())
                .vehiclePaths(team).keySet().stream().sorted().toList();
        source.sendSuccess(() -> Component.literal(names.isEmpty()
                ? "No " + team.name().toLowerCase(java.util.Locale.ROOT) + " vehicle paths have been saved."
                : "Saved " + team.name().toLowerCase(java.util.Locale.ROOT)
                        + " vehicle paths: " + String.join(", ", names)), false);
        return 1;
    }

    private static int removeVehiclePath(CommandSourceStack source, MatchManager.Team team, String name) {
        boolean removed = MatchSetupData.get(source.getServer()).removeVehiclePath(team, name);
        source.sendSuccess(() -> Component.literal(removed
                ? "Removed " + team.name().toLowerCase(java.util.Locale.ROOT)
                        + " vehicle path '" + name + "'."
                : "No " + team.name().toLowerCase(java.util.Locale.ROOT)
                        + " vehicle path named '" + name + "'."), true);
        return removed ? 1 : 0;
    }

    private static MatchManager.Team parseArmorTeam(CommandSourceStack source, String value)
            throws CommandSyntaxException {
        String target = value.toLowerCase(java.util.Locale.ROOT);
        if (!target.equals("enemy") && !target.equals("teammate")) return parseTeam(value);
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            throw new SimpleCommandExceptionType(Component.literal(
                    "Command blocks must specify attackers or defenders, not enemy or teammate."))
                    .create();
        }
        MatchManager.Team ownTeam = MatchManager.teamOf(player);
        if (ownTeam == null) {
            throw new SimpleCommandExceptionType(Component.literal(
                    "Join a match team before using enemy or teammate armor targets."))
                    .create();
        }
        if (target.equals("teammate")) return ownTeam;
        return ownTeam == MatchManager.Team.ATTACKERS
                ? MatchManager.Team.DEFENDERS : MatchManager.Team.ATTACKERS;
    }

    private static int listArmor(CommandSourceStack source, @javax.annotation.Nullable String category) {
        if (category != null) {
            source.sendSuccess(() -> Component.literal(category + " sets: "
                    + String.join(", ", ArmorPresetRegistry.kits(category))), false);
            return 1;
        }
        int count = 0;
        for (String availableCategory : ArmorPresetRegistry.categories()) {
            java.util.List<String> kits = ArmorPresetRegistry.kits(availableCategory);
            if (kits.isEmpty()) continue;
            count += kits.size();
            source.sendSuccess(() -> Component.literal(availableCategory + " sets: "
                    + String.join(", ", kits)), false);
        }
        if (count == 0) {
            source.sendFailure(Component.literal("No armor sets are available. Install Brimm and reload presets."));
            return 0;
        }
        int total = count;
        source.sendSuccess(() -> Component.literal("Total armor sets: " + total), false);
        return count;
    }

    private static int join(CommandSourceStack source, MatchManager.Team team)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return join(source, source.getPlayerOrException(), team);
    }

    private static int join(CommandSourceStack source, ServerPlayer player, MatchManager.Team team) {
        if (!MatchManager.joinPlayer(player, team)) {
            source.sendFailure(Component.literal("That team is already at its Search & Destroy team size limit."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Joined " + team + "."), true);
        return 1;
    }

    private static int deploy(CommandSourceStack source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return deploy(source, source.getPlayerOrException());
    }

    private static int deploy(CommandSourceStack source, ServerPlayer player) {
        boolean deployed = MatchManager.deployPlayer(player);
        source.sendSuccess(() -> Component.literal(deployed
                ? "Deployed " + player.getGameProfile().getName() + " to their team spawn."
                : "Cannot deploy right now; join a team and check the match phase."),
                true);
        return deployed ? 1 : 0;
    }

    private static int selectMode(CommandSourceStack source, MatchManager.Mode mode) {
        MatchManager.selectMode(mode, source.getServer());
        source.sendSuccess(() -> Component.literal("Selected match mode: " + mode + "."), true);
        return 1;
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String>
    teamArgument(String name, com.mojang.brigadier.Command<CommandSourceStack> command) {
        return Commands.argument(name, StringArgumentType.word()).executes(command);
    }

    private static MatchManager.Team parseTeam(String value) throws CommandSyntaxException {
        return switch (value.toLowerCase(java.util.Locale.ROOT)) {
            case "attacker", "attackers" -> MatchManager.Team.ATTACKERS;
            case "defender", "defenders" -> MatchManager.Team.DEFENDERS;
            default -> throw new SimpleCommandExceptionType(
                    Component.literal("Team must be attackers or defenders.")).create();
        };
    }

    private static int startAdminPath(CommandSourceStack source, MatchManager.Team team, String name)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!MatchSetupData.isValidVehiclePathName(name)) {
            source.sendFailure(Component.literal("Invalid path name. Use 1-32 letters, numbers, '_' or '-'."));
            return 0;
        }
        MatchSetupData setup = MatchSetupData.get(source.getServer());
        if (setup.adminPaths(team).containsKey(name)) {
            source.sendFailure(Component.literal("An admin path with that name already exists for this team."));
            return 0;
        }
        if (!MatchVehiclePathRecorder.start(player, team, name)) {
            source.sendFailure(Component.literal(
                    "Could not start recording. Stop any current vehicle/admin path recording first."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Recording admin path '" + name
                + "' for " + team.name().toLowerCase(java.util.Locale.ROOT)
                + ". Walk the route or use /df vehiclepath addpoint <x> <z> from the map, then use /df adminpath stop."), false);
        return 1;
    }

    private static int stopAdminPath(ServerPlayer player, MinecraftServer server) {
        MatchVehiclePathRecorder.RecordingData data = MatchVehiclePathRecorder.stopRecording(player);
        if (data == null) return -1;
        if (data.points().size() < 2) return -2;
        MatchSetupData setup = MatchSetupData.get(server);
        setup.addAdminPath(data.team(), data.name(), data.dimension(), data.points());
        // Also save as a regular vehicle path so ground vehicle AI can follow it.
        setup.setVehiclePath(data.name(), data.team(), data.dimension(), data.points());
        return data.points().size();
    }

    private static BlockPos surfacePos(ServerLevel level, int x, int z) {
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new BlockPos(x, y, z);
    }

    private static int addVehiclePathPoint(CommandSourceStack source, int x, int z) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            source.sendFailure(Component.literal("Only players can use this command."));
            return 0;
        }
        boolean added = MatchVehiclePathRecorder.addPoint(player, surfacePos(source.getLevel(), x, z));
        source.sendSuccess(() -> Component.literal(added
                ? "Added vehicle path point at " + x + ", " + z + "."
                : "No vehicle path recording is active, the point duplicates the last one, or its limit was reached."), true);
        return added ? 1 : 0;
    }

    private static int addSectorPathPointAt(CommandSourceStack source, String label, int x, int z) {
        MinecraftServer server = source.getServer();
        List<ObjectiveZone> zones = MatchSetupData.get(server).objectives();
        for (ObjectiveZone zone : zones) {
            if (zone.label().equalsIgnoreCase(label)) {
                zone.addSectorPathPoint(surfacePos(source.getLevel(), x, z));
                source.sendSuccess(() -> Component.literal("Added NPC path point to sector '" + label
                        + "' at " + x + ", " + z + "."), true);
                return 1;
            }
        }
        source.sendFailure(Component.literal("Sector '" + label + "' not found."));
        return 0;
    }

    private static int setSectorPositionAt(CommandSourceStack source, int index, int x, int z) {
        boolean accepted = MatchManager.setPendingSectorPosition(index, source.getLevel(),
                surfacePos(source.getLevel(), x, z));
        source.sendSuccess(() -> Component.literal(accepted
                ? "Sector pos" + index + " saved at " + x + ", " + z + "."
                : "Sector positions must be selected in the same dimension."), true);
        return accepted ? 1 : 0;
    }

    private static int assignAdminPath(CommandSourceStack source, Entity vehicle, String pathName) {
        if (!(vehicle instanceof AbstractUnit unit) || unit.getVehicle() == null) {
            source.sendFailure(Component.literal("Target entity must be a unit inside a vehicle."));
            return 0;
        }
        Entity actualVehicle = unit.getVehicle();
        MatchSetupData setup = MatchSetupData.get(source.getServer());
        MatchManager.Team team = MatchManager.teamOf(unit);
        String key = team.name() + ":" + pathName;
        var path = setup.adminPaths(team).get(pathName);
        if (path == null) {
            source.sendFailure(Component.literal("No admin path named '" + pathName + "' for this team."));
            return 0;
        }
        unit.setAdminPath(new ArrayList<>(path.points()));
        unit.setFollowingAdminPath(true);
        source.sendSuccess(() -> Component.literal("Assigned admin path '" + pathName + "' to vehicle."), true);
        return 1;
    }

    private static int listAdminPaths(CommandSourceStack source, MatchManager.Team team) {
        MatchSetupData setup = MatchSetupData.get(source.getServer());
        var paths = setup.adminPaths(team).entrySet().stream()
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
        source.sendSuccess(() -> Component.literal(paths.isEmpty()
                ? "No admin paths for " + team.name().toLowerCase(java.util.Locale.ROOT) + "."
                : "Admin paths for " + team.name().toLowerCase(java.util.Locale.ROOT) + ": " + String.join(", ", paths)), false);
        return 1;
    }

    private static int removeAdminPath(CommandSourceStack source, MatchManager.Team team, String name) {
        MatchSetupData setup = MatchSetupData.get(source.getServer());
        boolean removed = setup.removeAdminPath(team, name);
        source.sendSuccess(() -> Component.literal(removed
                ? "Removed admin path '" + name + "' for " + team.name().toLowerCase(java.util.Locale.ROOT) + "."
                : "No admin path named '" + name + "' for " + team.name().toLowerCase(java.util.Locale.ROOT) + "."), true);
        return removed ? 1 : 0;
    }

    private static int setSectorVital(CommandSourceStack source, String label, boolean enabled) {
        MinecraftServer server = source.getServer();
        List<ObjectiveZone> zones = MatchSetupData.get(server).objectives();
        for (ObjectiveZone zone : zones) {
            if (zone.label().equalsIgnoreCase(label)) {
                zone.setVital(enabled);
                source.sendSuccess(() -> Component.literal("Sector '" + label + "' vital status set to " + enabled), true);
                return 1;
            }
        }
        source.sendFailure(Component.literal("Sector '" + label + "' not found."));
        return 0;
    }

    private static int setSectorPriority(CommandSourceStack source, String label, int priority) {
        MinecraftServer server = source.getServer();
        List<ObjectiveZone> zones = MatchSetupData.get(server).objectives();
        for (ObjectiveZone zone : zones) {
            if (zone.label().equalsIgnoreCase(label)) {
                zone.setPriority(priority);
                source.sendSuccess(() -> Component.literal("Sector '" + label + "' priority set to " + priority), true);
                return 1;
            }
        }
        source.sendFailure(Component.literal("Sector '" + label + "' not found."));
        return 0;
    }

    private static int addSectorPathPoint(CommandSourceStack source, String label) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            source.sendFailure(Component.literal("Only players can use this command."));
            return 0;
        }
        MinecraftServer server = source.getServer();
        List<ObjectiveZone> zones = MatchSetupData.get(server).objectives();
        for (ObjectiveZone zone : zones) {
            if (zone.label().equalsIgnoreCase(label)) {
                if (!zone.dimension().equals(player.level().dimension())) {
                    source.sendFailure(Component.literal("You must be in the same dimension as the sector."));
                    return 0;
                }
                zone.addSectorPathPoint(player.blockPosition());
                source.sendSuccess(() -> Component.literal("Added path point to sector '" + label + "' at your position."), true);
                return 1;
            }
        }
        source.sendFailure(Component.literal("Sector '" + label + "' not found."));
        return 0;
    }

    private static int clearSectorPath(CommandSourceStack source, String label) {
        MinecraftServer server = source.getServer();
        List<ObjectiveZone> zones = MatchSetupData.get(server).objectives();
        for (ObjectiveZone zone : zones) {
            if (zone.label().equalsIgnoreCase(label)) {
                zone.setSectorPaths(java.util.List.of());
                source.sendSuccess(() -> Component.literal("Cleared NPC path for sector '" + label + "'."), true);
                return 1;
            }
        }
        source.sendFailure(Component.literal("Sector '" + label + "' not found."));
        return 0;
    }

    private static int setGlobalVitalFunction(CommandSourceStack source, String name) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            source.sendFailure(Component.literal("Only players can use this command."));
            return 0;
        }
        MinecraftServer server = source.getServer();
        MatchSetupData setup = MatchSetupData.get(server);
        setup.addGlobalVitalFunction(name, player.level().dimension(), player.blockPosition());
        source.sendSuccess(() -> Component.literal("Global vital function '" + name + "' set at your position."), true);
        return 1;
    }

    private static int removeGlobalVitalFunction(CommandSourceStack source, String name) {
        MinecraftServer server = source.getServer();
        MatchSetupData setup = MatchSetupData.get(server);
        boolean removed = setup.removeGlobalVitalFunction(name);
        source.sendSuccess(() -> Component.literal(removed
                ? "Removed global vital function '" + name + "'."
                : "No global vital function named '" + name + "'."), true);
        return removed ? 1 : 0;
    }

    private static int listGlobalVitalFunctions(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        MatchSetupData setup = MatchSetupData.get(server);
        var functions = setup.globalVitalFunctions();
        if (functions.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No global vital functions set."), false);
        } else {
            StringBuilder sb = new StringBuilder("Global vital functions: ");
            for (var entry : functions.entrySet()) {
                sb.append(entry.getKey()).append(" (").append(entry.getValue().dimension().location().toString()).append("), ");
            }
            source.sendSuccess(() -> Component.literal(sb.toString()), false);
        }
        return 1;
    }
}
