package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;

import java.util.EnumSet;

public final class BreakthroughDefenderGoal extends Goal {
    private static final String X_TAG = "sem_breakthrough_defense_x";
    private static final String Y_TAG = "sem_breakthrough_defense_y";
    private static final String Z_TAG = "sem_breakthrough_defense_z";
    private final AbstractUnit unit;
    private long nextPathTick;

    public BreakthroughDefenderGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    public static void assign(AbstractUnit unit, BlockPos position) {
        unit.getPersistentData().putInt(X_TAG, position.getX());
        unit.getPersistentData().putInt(Y_TAG, position.getY());
        unit.getPersistentData().putInt(Z_TAG, position.getZ());
        unit.goalSelector.addGoal(2, new BreakthroughDefenderGoal(unit));
    }

    @Override
    public boolean canUse() {
        return isAssignedDefender() && unit.distanceToSqr(targetPosition().getX() + 0.5D,
                targetPosition().getY(), targetPosition().getZ() + 0.5D) > 16.0D;
    }

    @Override
    public boolean canContinueToUse() {
        return isAssignedDefender() && unit.distanceToSqr(targetPosition().getX() + 0.5D,
                targetPosition().getY(), targetPosition().getZ() + 0.5D) > 16.0D;
    }

    @Override
    public void stop() {
        unit.getNavigation().stop();
    }

    @Override
    public void tick() {
        long now = unit.level().getGameTime();
        if (now < nextPathTick) return;
        BlockPos target = targetPosition();
        unit.getNavigation().moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, 1.0D);
        nextPathTick = now + 20L;
    }

    private boolean isAssignedDefender() {
        return !unit.level().isClientSide && MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH
                && MatchManager.teamOf(unit) == MatchManager.Team.DEFENDERS
                && unit.getPersistentData().contains(X_TAG)
                && unit.getPersistentData().contains(Y_TAG)
                && unit.getPersistentData().contains(Z_TAG);
    }

    private BlockPos targetPosition() {
        return new BlockPos(unit.getPersistentData().getInt(X_TAG),
                unit.getPersistentData().getInt(Y_TAG), unit.getPersistentData().getInt(Z_TAG));
    }
}
