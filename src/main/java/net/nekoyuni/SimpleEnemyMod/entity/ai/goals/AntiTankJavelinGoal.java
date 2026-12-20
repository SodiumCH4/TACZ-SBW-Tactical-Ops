package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.config.common.MilitaryConfig;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchVehicleSupport;

import javax.annotation.Nullable;
import java.util.EnumSet;

public class AntiTankJavelinGoal extends Goal {
    private final AbstractUnit unit;
    @Nullable private Entity target;
    private long nextShotTick;

    public AntiTankJavelinGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!unit.isAntiTank() || !MatchManager.isActive()
                || !unit.hasJavelin()) {
            return false;
        }
        target = findPriorityGroundVehicle();
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        return target != null && target.isAlive() && !target.isRemoved()
                && MatchManager.isActive() && unit.isAntiTank();
    }

    @Override
    public void start() {
        IGunOperator operator = IGunOperator.fromLivingEntity(unit);
        operator.aim(true);
        operator.draw(() -> unit.getMainHandItem());
        nextShotTick = unit.level().getGameTime();
    }

    @Override
    public void stop() {
        target = null;
        IGunOperator.fromLivingEntity(unit).aim(false);
    }

    @Override
    public void tick() {
        if (target == null || !target.isAlive()) {
            target = findPriorityGroundVehicle();
            return;
        }
        long now = unit.level().getGameTime();
        if (now % 10L == 0L) {
            Entity refreshed = findPriorityGroundVehicle();
            if (refreshed != null) target = refreshed;
        }
        Vec3 aimAt = target.getBoundingBox().getCenter();
        unit.getLookControl().setLookAt(aimAt.x, aimAt.y, aimAt.z);
        if (now < nextShotTick || !unit.hasLineOfSight(target)) return;

        IGunOperator operator = IGunOperator.fromLivingEntity(unit);
        if (operator.getSynDrawCoolDown() > 0
                || operator.getSynReloadState().getStateType().isReloading()) return;
        if (operator.getSynIsBolting()) {
            operator.bolt();
            return;
        }
        if (operator.getSynShootCoolDown() > 0) return;

        Vec3 direction = aimAt.subtract(unit.getEyePosition()).normalize();
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float pitch = Mth.wrapDegrees((float) -Math.toDegrees(Math.atan2(direction.y, horizontal)));
        float yaw = Mth.wrapDegrees((float) (Math.toDegrees(Math.atan2(direction.z, direction.x)) - 90.0D));
        if (operator.shoot(() -> pitch, () -> yaw) == ShootResult.SUCCESS) {
            nextShotTick = now + 50L;
        } else {
            nextShotTick = now + 10L;
        }
    }

    @Nullable
    private Entity findPriorityGroundVehicle() {
        double range = MilitaryConfig.JAVELIN_ENGAGE_RANGE.get();
        var entities = unit.level().getEntities(unit, unit.getBoundingBox().inflate(range), entity -> entity.isAlive()
                && MatchVehicleSupport.isVehicleEntity(entity)
                && !MatchVehicleSupport.isMatchAircraft(entity)
                && MatchManager.teamOf(entity) != null
                && MatchManager.teamOf(entity) != MatchManager.teamOf(unit));

        Entity bestTarget = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (Entity entity : entities) {
            if (entity == unit || !entity.isAlive()) continue;

            double distanceSqr = unit.distanceToSqr(entity);
            if (distanceSqr > range * range) continue;

            String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().toLowerCase();
            int priority = AbstractUnit.getTargetPriority(entityId);

            if (entityId.contains("tank") || entityId.contains("mbt")) {
                priority += 50;
            }
            if (entityId.contains("apc") || entityId.contains("ifv") || entityId.contains("bmp") || entityId.contains("bradley")) {
                priority += 30;
            }

            double score = priority * 1000.0 - distanceSqr;
            if (score > bestScore) {
                bestScore = score;
                bestTarget = entity;
            }
        }

        return bestTarget;
    }
}