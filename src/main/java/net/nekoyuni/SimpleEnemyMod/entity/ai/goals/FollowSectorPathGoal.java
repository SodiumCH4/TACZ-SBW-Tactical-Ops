package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.ObjectiveZone;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

public class FollowSectorPathGoal extends Goal {
    private final AbstractUnit unit;
    @Nullable private ObjectiveZone currentZone;
    private int currentPathIndex;
    private long lastPathUpdateTick;
    private boolean pathCompleted;

    public FollowSectorPathGoal(AbstractUnit unit) {
        this.unit = unit;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (unit.level().isClientSide) return false;
        if (unit.getTarget() != null && unit.getTarget().isAlive()) return false;
        if (!MatchManager.isActive() || MatchManager.mode() != MatchManager.Mode.OBJECTIVE) return false;
        
        currentZone = getSectorForUnit();
        if (currentZone == null) return false;
        
        List<BlockPos> sectorPaths = currentZone.sectorPaths();
        if (sectorPaths == null || sectorPaths.isEmpty()) return false;
        
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (currentZone == null) return false;
        List<BlockPos> sectorPaths = currentZone.sectorPaths();
        if (sectorPaths == null || sectorPaths.isEmpty()) return false;
        if (pathCompleted) return false;
        if (unit.getTarget() != null && unit.getTarget().isAlive()) return false;
        return currentPathIndex < sectorPaths.size();
    }

    @Override
    public void start() {
        currentPathIndex = 0;
        pathCompleted = false;
        lastPathUpdateTick = unit.level().getGameTime();
        moveToNextPathPoint();
    }

    @Override
    public void stop() {
        currentZone = null;
        currentPathIndex = 0;
        pathCompleted = false;
        unit.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (currentZone == null) return;
        
        List<BlockPos> sectorPaths = currentZone.sectorPaths();
        if (sectorPaths == null || sectorPaths.isEmpty() || currentPathIndex >= sectorPaths.size()) {
            pathCompleted = true;
            return;
        }

        PathNavigation nav = unit.getNavigation();
        if (nav.isDone()) {
            long now = unit.level().getGameTime();
            if (now - lastPathUpdateTick > 100L) {
                currentPathIndex++;
                if (currentPathIndex < sectorPaths.size()) {
                    moveToNextPathPoint();
                    lastPathUpdateTick = now;
                } else {
                    pathCompleted = true;
                }
            }
        }
    }

    private void moveToNextPathPoint() {
        if (currentZone == null) return;
        List<BlockPos> sectorPaths = currentZone.sectorPaths();
        if (sectorPaths == null || currentPathIndex >= sectorPaths.size()) return;
        
        BlockPos target = sectorPaths.get(currentPathIndex);
        Level level = unit.level();
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target.getX(), target.getZ()) + 1;
        BlockPos finalTarget = new BlockPos(target.getX(), y, target.getZ());
        
        unit.getNavigation().moveTo(finalTarget.getX() + 0.5, finalTarget.getY(), finalTarget.getZ() + 0.5, 1.2);
    }

    @Nullable
    private ObjectiveZone getSectorForUnit() {
        if (!MatchManager.isActive()) return null;
        ObjectiveZone activeSector = MatchManager.activeSector();
        if (activeSector != null && activeSector.contains(unit)) {
            return activeSector;
        }
        // Find closest sector with paths
        ObjectiveZone closest = null;
        double closestDist = Double.POSITIVE_INFINITY;
        for (ObjectiveZone zone : MatchManager.objectives()) {
            if (zone.sectorPaths() == null || zone.sectorPaths().isEmpty()) continue;
            BlockPos center = zone.center();
            double dist = unit.distanceToSqr(center.getX() + 0.5, unit.getY(), center.getZ() + 0.5);
            if (dist < closestDist) {
                closestDist = dist;
                closest = zone;
            }
        }
        return closest;
    }
}