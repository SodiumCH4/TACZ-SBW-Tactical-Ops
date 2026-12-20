package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.ai.navigation.TacticalHazardHelper;
import net.nekoyuni.SimpleEnemyMod.entity.ai.awareness.TacticalCalloutManager;
import net.nekoyuni.SimpleEnemyMod.entity.equipment.LoadoutRegistry;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;

import javax.annotation.Nullable;
import java.util.EnumSet;

public class TacticalHighGroundGoal extends Goal {
    private final AbstractUnit unit;
    @Nullable private BlockPos vantage;
    private long nextSearchTick;

    public TacticalHighGroundGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = unit.getTarget();
        long now = unit.level().getGameTime();
        boolean marksman = LoadoutRegistry.archetype(unit) == LoadoutRegistry.Archetype.PRECISION;
        if (target == null || !target.isAlive()
                || LoadoutRegistry.archetype(unit) == LoadoutRegistry.Archetype.ASSAULT
                || LoadoutRegistry.archetype(unit) == LoadoutRegistry.Archetype.CLOSE_QUARTERS
                || unit.distanceToSqr(target) < 400.0D
                || unit.distanceToSqr(target) > 3600.0D
                || (!marksman && unit.hasLineOfSight(target))
                || now < nextSearchTick) {
            return false;
        }
        nextSearchTick = now + 40L;
        vantage = findVantage(target);
        return vantage != null;
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = unit.getTarget();
        return vantage != null && target != null && target.isAlive()
                && unit.distanceToSqr(target) >= 225.0D
                && unit.blockPosition().distSqr(vantage) > 4.0D
                && !unit.getNavigation().isDone();
    }

    @Override
    public void start() {
        if (vantage != null) {
            double speed = LoadoutRegistry.archetype(unit) == LoadoutRegistry.Archetype.SUPPORT ? 0.85D : 0.95D;
            unit.getNavigation().moveTo(vantage.getX() + 0.5D, vantage.getY(),
                    vantage.getZ() + 0.5D, speed);
            if (LoadoutRegistry.archetype(unit) == LoadoutRegistry.Archetype.PRECISION) {
                TacticalCalloutManager.announce(unit, "Taking high ground to cover the approach.",
                        TacticalCalloutManager.Callout.SNIPER);
            }
        }
    }

    @Override
    public void stop() {
        vantage = null;
        nextSearchTick = unit.level().getGameTime() + 60L;
    }

    @Nullable
    private BlockPos findVantage(LivingEntity target) {
        Level level = unit.level();
        Vec3 targetEyes = target.getEyePosition();
        int baseY = unit.blockPosition().getY();
        int minY = Math.max(baseY + 2, BlockPos.containing(target.position()).getY() + 1);
        BlockPos best = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int dx = -12; dx <= 12; dx += 2) {
            for (int dz = -12; dz <= 12; dz += 2) {
                int x = unit.blockPosition().getX() + dx;
                int z = unit.blockPosition().getZ() + dz;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos candidate = new BlockPos(x, y, z);
                if (y < minY || y > baseY + 16 || !TacticalHazardHelper.isSafeStandable(level, candidate)) continue;

                Vec3 eyes = new Vec3(x + 0.5D, y + unit.getEyeHeight(), z + 0.5D);
                boolean hasSightline = level.clip(new ClipContext(eyes, targetEyes,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, unit)).getType() != HitResult.Type.BLOCK;
                double score = (y - baseY) * 2.0D - Math.sqrt(dx * dx + dz * dz) * 0.15D
                        + (hasSightline ? 8.0D : 0.0D);
                if (score > bestScore) {
                    bestScore = score;
                    best = candidate;
                }
            }
        }
        return best != null && unit.getNavigation().createPath(best, 1) != null ? best : null;
    }
}
