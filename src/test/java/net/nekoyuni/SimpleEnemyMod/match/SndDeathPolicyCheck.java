package net.nekoyuni.SimpleEnemyMod.match;

import net.nekoyuni.SimpleEnemyMod.match.SndDeathPolicy.Outcome;

/** Dependency-free regression check. Run: see README "Regression check". */
public final class SndDeathPolicyCheck {
    private static void expect(Outcome want, Outcome got, String name) {
        if (want != got) throw new AssertionError(name + ": expected " + want + " got " + got);
        System.out.println("ok  " + name);
    }

    public static void main(String[] args) {
        expect(Outcome.IGNORE, SndDeathPolicy.decide(false, true, false, false), "snd inactive");
        expect(Outcome.IGNORE, SndDeathPolicy.decide(true, false, false, false), "not a participant");
        // The regression: a death during the freeze of round 2+ must never eliminate the player.
        expect(Outcome.HEAL_ONLY, SndDeathPolicy.decide(true, true, true, false), "death in freeze");
        expect(Outcome.ELIMINATE, SndDeathPolicy.decide(true, true, false, false), "death in live round");
        expect(Outcome.ALREADY_ELIMINATED, SndDeathPolicy.decide(true, true, false, true), "repeat kill");
        // A new round clears the eliminated set, so the same player is eliminable again, not stuck.
        expect(Outcome.HEAL_ONLY, SndDeathPolicy.decide(true, true, true, false), "next round freeze");
        System.out.println("ALL PASSED");
    }
}
