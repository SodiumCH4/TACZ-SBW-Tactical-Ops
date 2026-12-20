package net.nekoyuni.SimpleEnemyMod.compat.visceral;

import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.nekoyuni.SimpleEnemyMod.network.ModNetworking;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketClearVisceralClient;
import org.slf4j.Logger;

import java.lang.reflect.Method;

public final class VisceralCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String VISCERAL = "visceral";
    private static final String OVERHAUL = "taczoverhaul";
    private static Method limbReset;
    private static boolean limbResolved;

    private VisceralCompat() {
    }

    public static void resetMatchState(MinecraftServer server) {
        if (!server.isSameThread()) {
            server.execute(() -> resetMatchState(server));
            return;
        }
        resetVisceralHealth(server);
        clearVisceralGore(server);
    }

    /**
     * Clears every external health/limb/downed state for one player. Unlike the match-wide reset this does
     * not skip spectators: an S&D player eliminated last round is still in spectator when the next round is
     * being prepared, and must be reset BEFORE being switched back to Survival, otherwise the external mod
     * kills them again on their first survival tick and they are eliminated again.
     */
    public static void resetPlayerState(ServerPlayer player) {
        if (player.isRemoved()) return;
        if (ModList.get().isLoaded(VISCERAL)) {
            if (isDying(player)) {
                invoke("dev.tomer.visceral.hit.Dying", "revive",
                        new Class<?>[] { ServerPlayer.class, Entity.class }, player, null);
            }
            invoke("dev.tomer.visceral.combat.Combat", "patchUp",
                    new Class<?>[] { LivingEntity.class }, player);
            invoke("dev.tomer.visceral.chem.Chemistry", "patchUp",
                    new Class<?>[] { LivingEntity.class }, player);
            invoke("dev.tomer.visceral.hit.Wounded", "reset",
                    new Class<?>[] { LivingEntity.class }, player);
            invoke("dev.tomer.visceral.hit.Knockdowns", "releasePlayer",
                    new Class<?>[] { Player.class }, player);
        }
        if (ModList.get().isLoaded(OVERHAUL)) {
            Method reset = limbResetMethod();
            if (reset != null) {
                try {
                    reset.invoke(null, player);
                } catch (Throwable throwable) {
                    LOGGER.warn("TaCZ Overhaul limb reset failed for {}",
                            player.getGameProfile().getName(), throwable);
                }
            }
        }
        player.setHealth(player.getMaxHealth());
        player.clearFire();
        player.fallDistance = 0.0F;
    }

    private static boolean isDying(ServerPlayer player) {
        try {
            return (Boolean) Class.forName("dev.tomer.visceral.hit.Dying")
                    .getMethod("isDying", Entity.class).invoke(null, player);
        } catch (Throwable throwable) {
            return true; // unknown: revive anyway, it is harmless for a player who is not downed
        }
    }

    public static void resetVisceralHealth(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) resetPlayerState(player);
    }

    public static void assistWoundedPlayer(ServerPlayer player) {
        if (ModList.get().isLoaded(VISCERAL)) {
            invoke("dev.tomer.visceral.combat.Combat", "patchUp",
                    new Class<?>[] { LivingEntity.class }, player);
        }
    }

    public static void clearVisceralGore(MinecraftServer server) {
        clearGore(server);
    }

    public static void clearGore(MinecraftServer server) {
        if (!ModList.get().isLoaded(VISCERAL)) return;
        if (!server.isSameThread()) {
            server.execute(() -> clearGore(server));
            return;
        }

        invokeServerClear("dev.tomer.visceral.sync.SharedBodies", "clearEverywhere", server);
        invokeServerClear("dev.tomer.visceral.remains.Remains", "clearAll", server);
        invokeServerClear("dev.tomer.visceral.blood.BloodClear", "all", server);
        ModNetworking.sendToAll(new PacketClearVisceralClient());
    }

    public static void clearGoreClient() {
        if (FMLEnvironment.dist != Dist.CLIENT || !ModList.get().isLoaded(VISCERAL)) return;
        try {
            Class.forName("dev.tomer.visceral.client.RagdollCommands")
                    .getMethod("clearCorpsesAndBlood")
                    .invoke(null);
        } catch (Throwable throwable) {
            LOGGER.warn("Visceral client clear failed", throwable);
        }
    }

    private static void invokeServerClear(String className, String methodName, MinecraftServer server) {
        invoke(className, methodName, new Class<?>[] { MinecraftServer.class }, server);
    }

    private static void invoke(String className, String methodName, Class<?>[] parameterTypes, Object... args) {
        try {
            Class.forName(className).getMethod(methodName, parameterTypes).invoke(null, args);
        } catch (Throwable throwable) {
            LOGGER.warn("Reflective call {}.{} failed", className, methodName, throwable);
        }
    }

    private static synchronized Method limbResetMethod() {
        if (!limbResolved) {
            limbResolved = true;
            try {
                Method method = Class.forName("vn.taczdof.limb.LimbSystem")
                        .getDeclaredMethod("resetRespawn", Player.class);
                method.setAccessible(true);
                limbReset = method;
            } catch (Throwable throwable) {
                LOGGER.warn("TaCZ Overhaul LimbSystem.resetRespawn not found; limb reset disabled", throwable);
            }
        }
        return limbReset;
    }
}
