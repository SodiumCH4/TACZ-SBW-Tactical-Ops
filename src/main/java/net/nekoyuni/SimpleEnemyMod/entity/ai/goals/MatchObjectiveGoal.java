package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.ai.awareness.TacticalCalloutManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchFormation;
import net.nekoyuni.SimpleEnemyMod.match.ObjectiveZone;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.entity.unit.util.SoldierState;

import java.util.EnumSet;

public class MatchObjectiveGoal extends Goal {
    private final AbstractUnit unit;
    private long nextPathTick;

    public MatchObjectiveGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        ObjectiveZone sector = MatchManager.activeSector();
        return shouldMoveToSector(sector);
    }

    @Override
    public boolean canContinueToUse() {
        ObjectiveZone sector = MatchManager.activeSector();
        return shouldMoveToSector(sector);
    }

    @Override
    public void start() {
        TacticalCalloutManager.announce(unit, "Moving to the active sector.",
                TacticalCalloutManager.Callout.OBJECTIVE);
    }

    @Override
    public void stop() {
        unit.getNavigation().stop();
    }

    private boolean objectiveAvailable() {
        return !unit.level().isClientSide() && MatchManager.isActive()
                && MatchManager.activeSector() != null && MatchManager.teamOf(unit) != null;
    }

    private boolean shouldMoveToSector(ObjectiveZone sector) {
        if (!objectiveAvailable() || sector == null
                || !sector.dimension().equals(unit.level().dimension())
                || unit.getSoldierState() == SoldierState.SEEK_COVER
                || unit.getSoldierState() == SoldierState.HOLD_COVER) {
            return false;
        }
        BlockPos target = formationPosition(sector);
        return unit.distanceToSqr(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D) > 6.25D;
    }

    private BlockPos formationPosition(ObjectiveZone sector) {
        Vec3 point = MatchFormation.positionInRectangle(unit,
                sector.minX(), sector.maxX(), sector.minZ(), sector.maxZ());
        int x = BlockPos.containing(point).getX();
        int z = BlockPos.containing(point).getZ();
        int y = unit.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new BlockPos(x, y, z);
    }

    @Override
    public void tick() {
        ObjectiveZone sector = MatchManager.activeSector();
        long now = unit.level().getGameTime();
        if (now >= nextPathTick && sector != null) {
            BlockPos target = formationPosition(sector);
            unit.getNavigation().moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, 1.08D);
            nextPathTick = now + 20L;
        }
    }
}
