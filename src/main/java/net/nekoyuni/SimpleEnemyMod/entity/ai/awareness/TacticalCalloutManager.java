package net.nekoyuni.SimpleEnemyMod.entity.ai.awareness;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.entity.unit.util.UnitFactionTags;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.registry.ModSounds;

import java.util.HashMap;
import java.util.Map;

public final class TacticalCalloutManager {
    private static final long CALLOUT_COOLDOWN_TICKS = 100L;
    private static final double CALLOUT_RADIUS_SQUARED = 48.0D * 48.0D;
    private static final Map<String, Long> LAST_CALLOUTS = new HashMap<>();

    public enum Callout {
        CONTACT,
        SUPPORT,
        FLANK,
        HOLD,
        ADVANCE,
        OBJECTIVE,
        SNIPER,
        WOUNDED
    }

    private TacticalCalloutManager() {
    }

    public static void announce(AbstractUnit unit, String message) {
        announce(unit, message, Callout.CONTACT);
    }

    public static void announce(AbstractUnit unit, String message, Callout callout) {
        if (!(unit.level() instanceof ServerLevel level)) return;

        String faction = UnitFactionTags.isRuUnit(unit) ? "RU" : "US";
        MatchManager.Team team = MatchManager.teamOf(unit);
        String group = team == null ? faction : team.name();
        String key = level.dimension().location() + ":" + group + ":" + callout;
        long now = level.getGameTime();
        Long previous = LAST_CALLOUTS.get(key);
        if (previous != null && now - previous < CALLOUT_COOLDOWN_TICKS) return;

        String line = "[" + faction + "] " + message;
        boolean delivered = false;
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (MatchManager.isActive() && team != null) {
                if (MatchManager.teamOf(player) != team) continue;
            } else if (player.level() != level || player.distanceToSqr(unit) > CALLOUT_RADIUS_SQUARED) {
                continue;
            }
            player.sendSystemMessage(Component.literal(line));
            player.playNotifySound(radioSound(faction, callout), SoundSource.PLAYERS, 0.8F, 1.0F);
            delivered = true;
        }
        if (delivered) LAST_CALLOUTS.put(key, now);
    }

    private static SoundEvent radioSound(String faction, Callout callout) {
        boolean russian = "RU".equals(faction);
        return switch (callout) {
            case CONTACT -> (russian ? ModSounds.RADIO_RU_CONTACT : ModSounds.RADIO_US_CONTACT).get();
            case SUPPORT -> (russian ? ModSounds.RADIO_RU_SUPPORT : ModSounds.RADIO_US_SUPPORT).get();
            case FLANK -> (russian ? ModSounds.RADIO_RU_FLANK : ModSounds.RADIO_US_FLANK).get();
            case HOLD -> (russian ? ModSounds.RADIO_RU_HOLD : ModSounds.RADIO_US_HOLD).get();
            case ADVANCE -> (russian ? ModSounds.RADIO_RU_ADVANCE : ModSounds.RADIO_US_ADVANCE).get();
            case OBJECTIVE -> (russian ? ModSounds.RADIO_RU_OBJECTIVE : ModSounds.RADIO_US_OBJECTIVE).get();
            case SNIPER -> (russian ? ModSounds.RADIO_RU_SNIPER : ModSounds.RADIO_US_SNIPER).get();
            case WOUNDED -> (russian ? ModSounds.RADIO_RU_WOUNDED : ModSounds.RADIO_US_WOUNDED).get();
        };
    }
}
