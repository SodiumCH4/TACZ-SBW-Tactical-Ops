package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.config.common.MilitaryConfig;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.ObjectiveZone;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

public class SniperHighGroundGoal extends Goal {
    private final AbstractUnit sniper;
    @Nullable private BlockPos targetPosition;
    private long lastSearchTick;
    private int searchCooldown;

    public SniperHighGroundGoal(AbstractUnit sniper) {
        this.sniper = sniper;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!sniper.isSniper() || MilitaryConfig.DEFENDER_SNIPER_COUNT.get() <= 0) {
            return false;
        }
        if (sniper.getTarget() == null || !sniper.getTarget().isAlive()) {
            return false;
        }
        if (sniper.hasSniperPosition() && sniper.getSniperPosition() != null) {
            double distance = sniper.distanceToSqr(sniper.getSniperPosition().getX() + 0.5, sniper.getSniperPosition().getY(), sniper.getSniperPosition().getZ() + 0.5);
            if (distance < 4.0) {
                return false;
            }
        }
        long now = sniper.level().getGameTime();
        if (now - lastSearchTick < 200L) {
            return false;
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return targetPosition != null && !sniper.getNavigation().isDone()
                && sniper.distanceToSqr(targetPosition.getX() + 0.5, targetPosition.getY(), targetPosition.getZ() + 0.5) > 4.0;
    }

    @Override
    public void start() {
        lastSearchTick = sniper.level().getGameTime();
        searchCooldown = 0;
        findHighGroundPosition();
        if (targetPosition != null) {
            sniper.getNavigation().moveTo(targetPosition.getX() + 0.5, targetPosition.getY(), targetPosition.getZ() + 0.5, 1.0);
            sniper.setSniperPosition(targetPosition);
        }
    }

    @Override
    public void stop() {
        targetPosition = null;
        sniper.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (targetPosition == null) {
            findHighGroundPosition();
            if (targetPosition != null) {
                sniper.getNavigation().moveTo(targetPosition.getX() + 0.5, targetPosition.getY(), targetPosition.getZ() + 0.5, 1.0);
                sniper.setSniperPosition(targetPosition);
            }
            return;
        }

        double distance = sniper.distanceToSqr(targetPosition.getX() + 0.5, targetPosition.getY(), targetPosition.getZ() + 0.5);
        if (distance <= 4.0) {
            sniper.getNavigation().stop();
            sniper.setSoldierState(net.nekoyuni.SimpleEnemyMod.entity.unit.util.SoldierState.HOLD_COVER);
            return;
        }

        if (sniper.getNavigation().isDone()) {
            searchCooldown++;
            if (searchCooldown > 20) {
                findHighGroundPosition();
                if (targetPosition != null) {
                    sniper.getNavigation().moveTo(targetPosition.getX() + 0.5, targetPosition.getY(), targetPosition.getZ() + 0.5, 1.0);
                    sniper.setSniperPosition(targetPosition);
                }
                searchCooldown = 0;
            }
        }

        LivingEntity target = sniper.getTarget();
        if (target != null && target.isAlive()) {
            sniper.getLookControl().setLookAt(target.getX(), target.getEyeY(), target.getZ());
        }
    }

    private void findHighGroundPosition() {
        ObjectiveZone activeSector = MatchManager.activeSector();
        if (activeSector == null || !activeSector.dimension().equals(sniper.level().dimension())) {
            return;
        }

        BlockPos sectorCenter = activeSector.center();
        double searchRange = MilitaryConfig.SNIPER_HIGH_GROUND_RANGE.get();
        int searchRadius = (int) Math.ceil(searchRange);

        BlockPos bestPos = null;
        int bestHeight = Integer.MIN_VALUE;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int x = -searchRadius; x <= searchRadius; x += 2) {
            for (int z = -searchRadius; z <= searchRadius; z += 2) {
                BlockPos checkPos = sectorCenter.offset(x, 0, z);
                double horizontalDist = checkPos.distSqr(sectorCenter);
                if (horizontalDist > searchRange * searchRange) continue;

                int surfaceY = sniper.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, checkPos.getX(), checkPos.getZ());
                BlockPos candidate = new BlockPos(checkPos.getX(), surfaceY + 1, checkPos.getZ());

                if (!sniper.level().noCollision(sniper, sniper.getBoundingBox().move(candidate.getX() + 0.5 - sniper.getX(), candidate.getY() - sniper.getY(), candidate.getZ() + 0.5 - sniper.getZ()))) {
                    continue;
                }

                boolean hasLOS = true;
                LivingEntity target = sniper.getTarget();
                if (target != null && target.isAlive()) {
                    Vec3 start = new Vec3(candidate.getX() + 0.5, candidate.getY() + sniper.getBbHeight() * 0.8, candidate.getZ() + 0.5);
                    hasLOS = sniper.level().clip(new ClipContext(start, target.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sniper)).getType() == HitResult.Type.MISS;
                }

                if (!hasLOS) continue;

                int height = candidate.getY();
                double score = height * 0.5 - horizontalDist * 0.01;
                if (score > bestScore) {
                    bestScore = score;
                    bestHeight = height;
                    bestPos = candidate.immutable();
                }
            }
        }

        if (bestPos != null) {
            targetPosition = bestPos;
        }
    }
}