package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;


public class SmartSquadDoorGoal extends OpenDoorGoal {

    private int cooldown = 0;
    private static final int COOLDOWN_TIME = 5;

    public SmartSquadDoorGoal(PathfinderMob mob) {
        super(mob, false);
    }

    @Override
    public boolean canUse() {
        if (this.cooldown > 0) {
            this.cooldown--;
            return false;
        }

        return super.canUse();
    }

    @Override
    public void stop() {
        super.stop();
        this.cooldown = COOLDOWN_TIME;
    }
}
