package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchSetupData;
import net.nekoyuni.SimpleEnemyMod.match.MatchVehiclePathRecorder;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

public class VehiclePathFollowGoal extends Goal {
    private final AbstractUnit unit;
    @Nullable private List<BlockPos> pathPoints;
    private int currentIndex;
    private long lastProgressTick;
    private boolean pathCompleted;

    public VehiclePathFollowGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!unit.isFollowingVehiclePath() || unit.getAssignedVehiclePath() == null) {
            return false;
        }
        if (pathPoints == null || pathCompleted) {
            loadVehiclePath();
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
        unit.setVehiclePathIndex(0);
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
            unit.setFollowingVehiclePath(false);
            unit.getNavigation().stop();
            return;
        }

        BlockPos target = pathPoints.get(currentIndex);
        double distanceSqr = unit.distanceToSqr(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);

        if (distanceSqr < 9.0) {
            currentIndex++;
            unit.setVehiclePathIndex(currentIndex);
            if (currentIndex >= pathPoints.size()) {
                pathCompleted = true;
                unit.setFollowingVehiclePath(false);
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

    private void loadVehiclePath() {
        String pathName = unit.getAssignedVehiclePath();
        MatchManager.Team team = MatchManager.teamOf(unit);
        if (team == null) return;

        MatchSetupData setup = MatchSetupData.get(unit.getServer());
        MatchSetupData.VehiclePath path = setup.vehiclePaths(team).get(pathName);
        if (path != null) {
            pathPoints = path.points();
            currentIndex = 0;
            pathCompleted = false;
        }
    }

    private void moveToNextWaypoint() {
        if (pathPoints == null || currentIndex >= pathPoints.size()) return;
        BlockPos target = pathPoints.get(currentIndex);
        unit.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.2);
    }
}