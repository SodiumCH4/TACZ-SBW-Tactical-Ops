package net.nekoyuni.SimpleEnemyMod.network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.client.gui.screens.MatchSetupScreen;
import net.nekoyuni.SimpleEnemyMod.client.gui.screens.MatchLoadingScreen;
import net.nekoyuni.SimpleEnemyMod.client.system.SuppressionManager;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientMatchState;
import net.nekoyuni.SimpleEnemyMod.client.system.BreakthroughCutsceneOverlay;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketPlayImpactSound;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketSndBombSiren;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketMatchState;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketKiaState;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketObjectiveState;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientObjectiveState;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketSuppression;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketBreakthroughCutscene;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketMatchLoading;
import net.nekoyuni.SimpleEnemyMod.registry.ModSounds;
import net.nekoyuni.SimpleEnemyMod.sound.BulletImpactSoundInstance;
import net.nekoyuni.SimpleEnemyMod.sound.SndBombSirenSoundInstance;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ClientPacketHandler {

    private static final Map<String, Long> soundHistory = new ConcurrentHashMap<>();
    private static final long DUPLICATE_THRESHOLD_MS = 1000;
    private static long lastCleanupTime = 0;
    private static SndBombSirenSoundInstance sndBombSiren;

    public static void handleImpactSound(PacketPlayImpactSound msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            System.out.println("\u001B[33m[SoundDebug] Client not ready to reproduce\u001B[0m");
            return;
        }

        long clientTime = System.currentTimeMillis();
        long latency = clientTime - msg.getTimestamp();
        String soundKey = generateSoundKey(msg.getX(), msg.getY(), msg.getZ(), msg.getVolume(), msg.getPitch());

        if (clientTime - lastCleanupTime > 2000) {
            cleanupSoundHistory(clientTime);
            lastCleanupTime = clientTime;
        }

        Long lastPlayTime = soundHistory.get(soundKey);
        if (lastPlayTime != null) {
            if ((clientTime - lastPlayTime) < 1000) return;
        }

        if (latency > 300) return;

        Vec3 impactPos = new Vec3(msg.getX(), msg.getY(), msg.getZ());
        if (mc.player.position().distanceTo(impactPos) > 60) return;

        soundHistory.put(soundKey, clientTime);
        try {
            BulletImpactSoundInstance soundInstance = new BulletImpactSoundInstance(
                    ModSounds.SOUND_BULLET_IMPACT.get(),
                    msg.getSource(),
                    msg.getVolume(),
                    msg.getPitch(),
                    impactPos
            );
            mc.getSoundManager().play(soundInstance);

        } catch (Exception e) {
            System.out.printf("\u001B[31m[SoundDebug] Error triying to rerproduce the sound: %s\u001B[0m%n", e.getMessage());
            soundHistory.remove(soundKey);
        }
    }

    public static void handleSndBombSiren(PacketSndBombSiren packet) {
        Minecraft mc = Minecraft.getInstance();
        if (!packet.start()) {
            stopSndBombSiren();
            return;
        }
        if (mc.level == null || mc.player == null
                || !mc.level.dimension().location().equals(packet.dimension())) {
            stopSndBombSiren();
            return;
        }
        stopSndBombSiren();
        sndBombSiren = new SndBombSirenSoundInstance(ModSounds.SND_BOMB_SIREN.get(),
                packet.dimension(), new Vec3(packet.x(), packet.y(), packet.z()));
        mc.getSoundManager().play(sndBombSiren);
    }

    private static void stopSndBombSiren() {
        if (sndBombSiren == null) return;
        sndBombSiren.stopSiren();
        sndBombSiren = null;
    }

    public static void handleSuppression(PacketSuppression msg) {
        SuppressionManager.addSuppression(msg.getAmount());
    }

    public static void handleMatchState(PacketMatchState msg) {
        ClientMatchState.update(msg.mode(), msg.configuredMode(), msg.round(), msg.attackers(), msg.defenders(),
                msg.tickets(), msg.aliveAttackers(), msg.aliveDefenders(),
                msg.sector(), msg.captureProgress(), msg.captureGoal(), msg.winner(),
                msg.friendlyRespawnMarkers(), msg.friendlyEntityIds(), msg.matchTeamAssigned(),
                msg.playerTeam(), msg.breakthroughSeconds());
    }

    public static void handleKiaState(PacketKiaState msg) {
        ClientMatchState.updateKia(msg.active(), msg.secondsRemaining(), msg.targetEntityId(), msg.spectating());
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!msg.active()) {
            if (mc.player != null) mc.setCameraEntity(mc.player);
            return;
        }
        if (msg.spectating()) {
            var target = mc.level.getEntity(msg.targetEntityId());
            if (target != null) {
                mc.setCameraEntity(target);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
            }
        }
    }

    public static void openMatchSetup() {
        Minecraft.getInstance().setScreen(new MatchSetupScreen());
    }

    public static void handleObjectiveState(PacketObjectiveState packet) {
        ClientObjectiveState.update(packet);
    }

    public static void handleBreakthroughCutscene(PacketBreakthroughCutscene packet) {
        BreakthroughCutsceneOverlay.update(packet);
    }

    public static void handleMatchLoading(PacketMatchLoading packet) {
        if (packet.stage() == PacketMatchLoading.PREPARE) {
            MatchLoadingScreen.open(packet.token(), packet.dimension(), packet.chunkX(), packet.chunkZ(),
                    packet.radius(), false);
        } else if (packet.stage() == PacketMatchLoading.DEPLOYED) {
            MatchLoadingScreen.open(packet.token(), packet.dimension(), packet.chunkX(), packet.chunkZ(),
                    packet.radius(), true);
        } else {
            MatchLoadingScreen.finish(packet.token());
        }
    }

    private static String generateSoundKey(double x, double y, double z, float volume, float pitch) {
        return String.format("%d:%d:%d:%d:%d",
                (int)Math.round(x*10), (int)Math.round(y*10), (int)Math.round(z*10),
                (int)Math.round(volume*100), (int)Math.round(pitch*100));
    }

    private static void cleanupSoundHistory(long currentTime) {
        soundHistory.entrySet().removeIf(entry -> currentTime - entry.getValue() > DUPLICATE_THRESHOLD_MS);
    }
}
