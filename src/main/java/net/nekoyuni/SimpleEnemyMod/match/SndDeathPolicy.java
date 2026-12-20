package net.nekoyuni.SimpleEnemyMod.match;

/**
 * Pure decision rule for what a lethal hit on a human player means in Search &amp; Destroy.
 * Kept free of Minecraft types so it can be unit-tested without a game instance.
 */
public final class SndDeathPolicy {
    public enum Outcome {
        /** Not a match participant (or S&D is not running): let vanilla handle the death. */
        IGNORE,
        /** Pre-round freeze: nobody can be eliminated. Cancel the death, heal, reset mod health state. */
        HEAL_ONLY,
        /** Live round: cancel the death, put the player into KIA/spectator and mark eliminated. */
        ELIMINATE,
        /** Already eliminated this round (repeat kill on a spectator): cancel and keep spectating. */
        ALREADY_ELIMINATED
    }

    private SndDeathPolicy() {
    }

    public static Outcome decide(boolean sndActive, boolean assignedParticipant,
                                 boolean preRoundFreeze, boolean alreadyEliminated) {
        if (!sndActive || !assignedParticipant) return Outcome.IGNORE;
        if (alreadyEliminated) return Outcome.ALREADY_ELIMINATED;
        if (preRoundFreeze) return Outcome.HEAL_ONLY;
        return Outcome.ELIMINATE;
    }
}
