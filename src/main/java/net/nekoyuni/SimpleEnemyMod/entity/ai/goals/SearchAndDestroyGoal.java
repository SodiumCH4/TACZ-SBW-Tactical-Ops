package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import net.nekoyuni.SimpleEnemyMod.entity.ai.PathBudget;
import net.nekoyuni.SimpleEnemyMod.entity.ai.awareness.TacticalCalloutManager;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.entity.unit.util.SoldierState;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.SearchAndDestroyManager;

import java.util.EnumSet;

public class SearchAndDestroyGoal extends Goal {
    // LAGFIX-7: Increase arrival radius to 3 blocks (9.0 sq) so crowded units don't re-path forever.
    private static final double ARRIVAL_DISTANCE_SQUARED = 9.0D;
    private static final double WALK_NAVIGATION_SPEED = 0.90D;
    private static final double SPRINT_NAVIGATION_SPEED = 1.15D;
    private static final float MAX_STAMINA = 100.0F;
    private static final float STAMINA_DRAIN_PER_TICK = 1.0F;
    private static final float STAMINA_RECOVERY_PER_TICK = 0.45F;
    private static final long STUCK_REPATH_TICKS = 80L;
    private static final int[] APPROACH_RADII = {2, 4, 6, 8, 12};
    private static final int[][] APPROACH_DIRECTIONS = {
            {0, -1}, {1, 0}, {0, 1}, {-1, 0},
            {1, -1}, {1, 1}, {-1, 1}, {-1, -1}
    };
    private final AbstractUnit unit;
    private long nextPathTick;
    private long lastStaminaTick;
    private long lastProgressTick;
    private float stamina = MAX_STAMINA;
    private BlockPos lastObjective;
    private BlockPos navigationTarget;
    private BlockPos failedApproach;
    private BlockPos lastProgressPosition;

    public SearchAndDestroyGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        MatchManager.Team team = MatchManager.teamOf(unit);
        boolean breakthroughObjective = MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH
                && SearchAndDestroyManager.isBreakthroughRound()
                && (team == MatchManager.Team.ATTACKERS
                || team == MatchManager.Team.DEFENDERS && SearchAndDestroyManager.isPlanted());
        boolean activeObjectiveRound = MatchManager.mode() == MatchManager.Mode.SEARCH_AND_DESTROY
                || breakthroughObjective;
        if (!activeObjectiveRound
                || SearchAndDestroyManager.isPreRoundFreeze()
                || team == null
                || unit.isPassenger()
                || unit.getSoldierState() == SoldierState.SEEK_COVER
                || unit.getSoldierState() == SoldierState.HOLD_COVER) return false;
        BlockPos target = SearchAndDestroyManager.objectivePosition(unit);
        return target != null && unit.blockPosition().distSqr(target) > ARRIVAL_DISTANCE_SQUARED
                && !isAtNavigationTarget(target);
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        TacticalCalloutManager.announce(unit, "Moving to a bomb site.",
                TacticalCalloutManager.Callout.OBJECTIVE);
    }

    @Override
    public void tick() {
        long now = unit.level().getGameTime();
        if (lastStaminaTick == 0L) lastStaminaTick = now;
        long elapsed = Math.max(0L, now - lastStaminaTick);
        lastStaminaTick = now;
        stamina = unit.isSprinting()
                ? Math.max(0.0F, stamina - elapsed * STAMINA_DRAIN_PER_TICK)
                : Math.min(MAX_STAMINA, stamina + elapsed * STAMINA_RECOVERY_PER_TICK);
        if (now < nextPathTick) return;
        BlockPos target = SearchAndDestroyManager.objectivePosition(unit);
        if (target == null) {
            unit.setSprinting(false);
            unit.getNavigation().stop();
            return;
        }
        if (!target.equals(lastObjective)) {
            lastObjective = target;
            navigationTarget = null;
            failedApproach = null;
            lastProgressPosition = unit.blockPosition();
            lastProgressTick = now;
            // LAGFIX-7: Stagger initial objective pathing instead of 0L (which caused all 60 units to path on tick 0).
            nextPathTick = now + unit.getRandom().nextInt(40);
            if (now < nextPathTick) return;
        }
        updateProgress(now, target);
        if (now < nextPathTick && !unit.getNavigation().isDone()) return;
        // LAGFIX-7: Don't re-path if we already have an active path to the same objective.
        if (target.equals(lastObjective) && !unit.getNavigation().isDone()) {
            nextPathTick = now + 20L + unit.getRandom().nextInt(10);
            return;
        }
        if (unit.blockPosition().distSqr(target) <= ARRIVAL_DISTANCE_SQUARED) {
            unit.setSprinting(false);
            unit.getNavigation().stop();
            nextPathTick = now + 20L + unit.getRandom().nextInt(10);
        } else {
            // LAGFIX-7: Acquire global per-tick pathfinding budget before running A*.
            if (!PathBudget.tryAcquire(now)) {
                nextPathTick = now + 2L + unit.getRandom().nextInt(4);
                return;
            }
            nextPathTick = now + 20L + unit.getRandom().nextInt(10);
            boolean breakthroughStealth = MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH
                    && MatchManager.teamOf(unit) == MatchManager.Team.ATTACKERS;
            boolean sprinting = !breakthroughStealth && stamina >= 55.0F && unit.getTarget() == null
                    && unit.blockPosition().distSqr(target) > 400.0D;
            unit.setSprinting(sprinting);
            PathNavigation navigation = unit.getNavigation();
            Path path = findReachablePath(target);
            if (path != null && path.canReach()) {
                navigationTarget = path.getEndNode() == null
                        ? target : path.getEndNode().asBlockPos();
                navigation.moveTo(path, sprinting ? SPRINT_NAVIGATION_SPEED : WALK_NAVIGATION_SPEED);
            } else {
                // LAGFIX-7: Back off 60-100 ticks when all capped path attempts fail.
                failedApproach = target;
                nextPathTick = now + 60L + unit.getRandom().nextInt(41);
                navigationTarget = target;
                navigation.moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D,
                        sprinting ? SPRINT_NAVIGATION_SPEED : WALK_NAVIGATION_SPEED);
            }
        }
    }

    private Path findReachablePath(BlockPos target) {
        PathNavigation navigation = unit.getNavigation();
        if (!target.equals(failedApproach)) {
            Path direct = navigation.createPath(target, 0);
            if (direct != null && direct.canReach()) return direct;
        }

        // LAGFIX-7: Cap fallback createPath attempts to 4 total instead of 5*8=40.
        int attempts = 0;
        for (int radius : APPROACH_RADII) {
            for (int[] direction : APPROACH_DIRECTIONS) {
                if (attempts >= 4) return null;
                int x = target.getX() + direction[0] * radius;
                int z = target.getZ() + direction[1] * radius;
                int y = unit.level().getHeight(
                        net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos candidate = new BlockPos(x, y, z);
                if (candidate.equals(failedApproach)) continue;
                attempts++;
                Path path = navigation.createPath(candidate, 0);
                if (path != null && path.canReach()) {
                    failedApproach = null;
                    return path;
                }
            }
        }
        return null;
    }

    private void updateProgress(long now, BlockPos target) {
        BlockPos current = unit.blockPosition();
        if (lastProgressPosition == null || current.distSqr(lastProgressPosition) >= 1.0D) {
            lastProgressPosition = current;
            lastProgressTick = now;
        } else if (now - lastProgressTick >= STUCK_REPATH_TICKS
                && current.distSqr(target) > ARRIVAL_DISTANCE_SQUARED) {
            failedApproach = navigationTarget;
            navigationTarget = null;
            unit.getNavigation().stop();
            lastProgressTick = now;
            nextPathTick = now;
        }
    }

    private boolean isAtNavigationTarget(BlockPos target) {
        return target.equals(lastObjective) && navigationTarget != null
                && unit.blockPosition().distSqr(navigationTarget) <= ARRIVAL_DISTANCE_SQUARED;
    }

    @Override
    public void stop() {
        unit.setSprinting(false);
        unit.getNavigation().stop();
        lastStaminaTick = unit.level().getGameTime();
    }
}
