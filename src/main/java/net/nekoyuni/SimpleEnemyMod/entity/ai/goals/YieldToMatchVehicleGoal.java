package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchVehicleSupport;

import javax.annotation.Nullable;
import java.util.EnumSet;

public final class YieldToMatchVehicleGoal extends Goal {
    private static final double SEARCH_RADIUS = 14.0D;

    private final AbstractUnit unit;
    @Nullable private Entity vehicle;
    @Nullable private BlockPos yieldPosition;
    private long nextRepathTick;

    public YieldToMatchVehicleGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!MatchManager.isActive() || !unit.isAlive() || unit.isPassenger()) return false;
        // LAGFIX-5: Throttle per-unit vehicle yield scan to every 10 ticks, staggered by entity ID.
        if (((unit.level().getGameTime() + unit.getId()) % 10L) != 0L) return false;

        AABB searchBounds = unit.getBoundingBox().inflate(SEARCH_RADIUS, 4.0D, SEARCH_RADIUS);
        Entity nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (Entity candidate : unit.level().getEntities(unit, searchBounds,
                MatchVehicleSupport::isMatchVehicleDriving)) {
            if (MatchVehicleSupport.isMatchAircraft(candidate)
                    || !MatchManager.areAllies(unit, candidate)
                    || !isInDriveCorridor(unit, candidate)) continue;
            double distance = unit.distanceToSqr(candidate);
            if (distance < nearestDistance) {
                nearest = candidate;
                nearestDistance = distance;
            }
        }

        if (nearest == null) return false;
        BlockPos safePosition = findYieldPosition(nearest);
        if (safePosition == null) return false;
        vehicle = nearest;
        yieldPosition = safePosition;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return MatchManager.isActive()
                && unit.isAlive()
                && !unit.isPassenger()
                && vehicle != null
                && !vehicle.isRemoved()
                && MatchManager.areAllies(unit, vehicle)
                && isInDriveCorridor(unit, vehicle)
                && yieldPosition != null;
    }

    @Override
    public void start() {
        nextRepathTick = 0L;
        moveToYieldPosition();
    }

    @Override
    public void tick() {
        if (vehicle == null || yieldPosition == null) return;
        long gameTime = unit.level().getGameTime();
        if (unit.getNavigation().isDone() || gameTime >= nextRepathTick) {
            moveToYieldPosition();
        }
    }

    @Override
    public void stop() {
        unit.getNavigation().stop();
        vehicle = null;
        yieldPosition = null;
    }

    private void moveToYieldPosition() {
        if (vehicle == null) return;
        BlockPos newPosition = findYieldPosition(vehicle);
        if (newPosition == null) {
            yieldPosition = null;
            return;
        }
        yieldPosition = newPosition;
        unit.getNavigation().moveTo(newPosition.getX() + 0.5D, newPosition.getY(),
                newPosition.getZ() + 0.5D, 1.3D);
        nextRepathTick = unit.level().getGameTime() + 10L;
    }

    @Nullable
    private BlockPos findYieldPosition(Entity vehicle) {
        if (!(unit.level() instanceof ServerLevel level)) return null;

        Vec3 forward = horizontalForward(vehicle);
        Vec3 right = new Vec3(forward.z, 0.0D, -forward.x);
        Vec3 offset = unit.position().subtract(vehicle.position());
        double lateral = offset.dot(right);
        double halfWidth = (vehicle.getBbWidth() + unit.getBbWidth()) * 0.5D + 0.75D;
        double preferredSide = lateral > 0.15D ? -1.0D
                : lateral < -0.15D ? 1.0D
                : (unit.getUUID().getLeastSignificantBits() % 2L == 0L ? 1.0D : -1.0D);
        double[] forwardOffsets = {0.0D, -1.5D, 1.5D, -3.0D, 3.0D};
        int[] verticalOffsets = {0, 1, -1};
        int unitY = unit.blockPosition().getY();

        for (double side : new double[]{preferredSide, -preferredSide}) {
            for (int step = 0; step < 4; step++) {
                double targetLateral = side * (halfWidth + 1.5D + step * 2.0D);
                double lateralDelta = targetLateral - lateral;
                for (double forwardOffset : forwardOffsets) {
                    double x = unit.getX() + right.x * lateralDelta + forward.x * forwardOffset;
                    double z = unit.getZ() + right.z * lateralDelta + forward.z * forwardOffset;
                    int blockX = (int) Math.floor(x);
                    int blockZ = (int) Math.floor(z);
                    for (int verticalOffset : verticalOffsets) {
                        BlockPos destination = new BlockPos(blockX, unitY + verticalOffset, blockZ);
                        if (isSafeDestination(level, vehicle, destination)) return destination;
                    }
                }
            }
        }
        return null;
    }

    private boolean isSafeDestination(ServerLevel level, Entity vehicle, BlockPos destination) {
        if (!level.isInWorldBounds(destination)) return false;
        BlockState floor = level.getBlockState(destination.below());
        if (!floor.blocksMotion()) return false;

        AABB destinationBounds = unit.getBoundingBox().move(
                destination.getX() + 0.5D - unit.getX(),
                destination.getY() - unit.getY(),
                destination.getZ() + 0.5D - unit.getZ());
        if (!level.noCollision(unit, destinationBounds)
                || vehicle.getBoundingBox().intersects(destinationBounds)) return false;
        return level.getEntities(unit, destinationBounds.inflate(0.1D),
                entity -> entity.isAlive() && !entity.isSpectator()).isEmpty();
    }

    private static boolean isInDriveCorridor(Entity unit, Entity vehicle) {
        Vec3 forward = horizontalForward(vehicle);
        Vec3 offset = unit.position().subtract(vehicle.position());
        double forwardDistance = offset.dot(forward);
        double lateralDistance = Math.abs(offset.x * forward.z - offset.z * forward.x);
        double halfWidth = (vehicle.getBbWidth() + unit.getBbWidth()) * 0.5D + 0.75D;
        double rearExtent = Math.max(2.0D, vehicle.getBbWidth() * 1.25D);
        double frontExtent = Math.max(6.0D, vehicle.getBbWidth() * 2.5D);
        return forwardDistance >= -rearExtent
                && forwardDistance <= frontExtent
                && lateralDistance <= halfWidth;
    }

    private static Vec3 horizontalForward(Entity vehicle) {
        double yaw = Math.toRadians(vehicle.getYRot());
        return new Vec3(-Math.sin(yaw), 0.0D, Math.cos(yaw));
    }
}
