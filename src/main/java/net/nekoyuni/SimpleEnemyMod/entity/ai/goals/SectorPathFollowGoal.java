package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.ObjectiveZone;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

public class SectorPathFollowGoal extends Goal {
    private final AbstractUnit unit;
    @Nullable private List<BlockPos> pathPoints;
    private int currentIndex;
    private long lastProgressTick;
    private boolean pathCompleted;
    private int staleCount;

    public SectorPathFollowGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (unit.getTarget() != null && unit.getTarget().isAlive()) {
            return false;
        }
        ObjectiveZone sector = MatchManager.activeSector();
        if (sector == null || sector.sectorPaths().isEmpty()) {
            return false;
        }
        if (pathPoints == null || pathCompleted) {
            loadSectorPath(sector);
        }
        return pathPoints != null && !pathPoints.isEmpty() && currentIndex < pathPoints.size();
    }

    @Override
    public boolean canContinueToUse() {
        if (unit.getTarget() != null && unit.getTarget().isAlive()) {
            return false;
        }
        return pathPoints != null && currentIndex < pathPoints.size() && !pathCompleted;
    }

    @Override
    public void start() {
        currentIndex = 0;
        pathCompleted = false;
        lastProgressTick = unit.level().getGameTime();
        moveToNextWaypoint();
    }

    @Override
    public void tick() {
        if (pathPoints == null || currentIndex >= pathPoints.size()) {
            pathCompleted = true;
            return;
        }

        BlockPos target = pathPoints.get(currentIndex);
        double distance = unit.distanceToSqr(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);

        if (distance < 4.0) {
            currentIndex++;
            staleCount = 0;
            if (currentIndex >= pathPoints.size()) {
                pathCompleted = true;
                return;
            }
            moveToNextWaypoint();
        } else if (unit.getNavigation().isDone()) {
            staleCount++;
            if (staleCount > 40) {
                moveToNextWaypoint();
                staleCount = 0;
            }
        }

        long now = unit.level().getGameTime();
        if (now - lastProgressTick > 200L && unit.getNavigation().isDone()) {
            staleCount++;
            if (staleCount > 60) {
                currentIndex++;
                staleCount = 0;
                lastProgressTick = now;
                if (currentIndex < pathPoints.size()) {
                    moveToNextWaypoint();
                } else {
                    pathCompleted = true;
                }
            }
        }
    }

    private void loadSectorPath(ObjectiveZone sector) {
        pathPoints = sector.sectorPaths();
        currentIndex = 0;
        pathCompleted = false;
    }

    private void moveToNextWaypoint() {
        if (pathPoints == null || currentIndex >= pathPoints.size()) return;
        BlockPos target = pathPoints.get(currentIndex);
        unit.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.1);
    }
}