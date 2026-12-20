package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

public class AdminPathFollowGoal extends Goal {
    private final AbstractUnit unit;
    @Nullable private List<BlockPos> pathPoints;
    private int currentIndex;
    private long lastProgressTick;
    private boolean pathCompleted;

    public AdminPathFollowGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!unit.isFollowingAdminPath() || unit.getAdminPath() == null) {
            return false;
        }
        if (pathPoints == null || pathCompleted) {
            pathPoints = unit.getAdminPath();
            currentIndex = 0;
            pathCompleted = false;
        }
        return pathPoints != null && !pathPoints.isEmpty() && currentIndex < pathPoints.size();
    }

    @Override
    public boolean canContinueToUse() {
        return pathPoints != null && currentIndex < pathPoints.size() && !pathCompleted;
    }

    @Override
    public void start() {
        currentIndex = 0;
        pathCompleted = false;
        lastProgressTick = unit.level().getGameTime();
        unit.setAdminPathIndex(0);
        moveToNextWaypoint();
    }

    @Override
    public void stop() {
        pathPoints = null;
        currentIndex = 0;
        pathCompleted = false;
        unit.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (pathPoints == null || currentIndex >= pathPoints.size()) {
            pathCompleted = true;
            unit.setFollowingAdminPath(false);
            unit.getNavigation().stop();
            return;
        }

        BlockPos target = pathPoints.get(currentIndex);
        double distanceSqr = unit.distanceToSqr(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);

        if (distanceSqr < 9.0) {
            currentIndex++;
            unit.setAdminPathIndex(currentIndex);
            if (currentIndex >= pathPoints.size()) {
                pathCompleted = true;
                unit.setFollowingAdminPath(false);
                unit.getNavigation().stop();
                return;
            }
            moveToNextWaypoint();
            lastProgressTick = unit.level().getGameTime();
            return;
        }

        long now = unit.level().getGameTime();
        if (now - lastProgressTick > 600L) {
            unit.getNavigation().stop();
            moveToNextWaypoint();
            lastProgressTick = now;
        }
    }

    private void moveToNextWaypoint() {
        if (pathPoints == null || currentIndex >= pathPoints.size()) return;
        BlockPos target = pathPoints.get(currentIndex);
        unit.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.2);
    }
}