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
import net.nekoyuni.SimpleEnemyMod.config.common.MatchConfig;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.BreakthroughManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchVehicleSupport;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

public class AntiAirJavelinGoal extends Goal {
    private final AbstractUnit unit;
    @Nullable private Entity target;
    private long nextShotTick;
    private long lastTargetScanTick;

    public AntiAirJavelinGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!unit.isAntiAir() || !MatchManager.isActive()
                || !unit.hasJavelin()) {
            return false;
        }
        target = findPriorityAirTarget();
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        return target != null && target.isAlive() && !target.isRemoved()
                && MatchManager.isActive() && unit.isAntiAir();
    }

    @Override
    public void start() {
        IGunOperator operator = IGunOperator.fromLivingEntity(unit);
        operator.aim(true);
        operator.draw(() -> unit.getMainHandItem());
        long lockDelay = MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH
                && BreakthroughManager.isTrackedHelicopter(target) ? 60L : 0L;
        nextShotTick = unit.level().getGameTime() + lockDelay;
    }

    @Override
    public void stop() {
        target = null;
        IGunOperator.fromLivingEntity(unit).aim(false);
    }

    @Override
    public void tick() {
        if (target == null || !target.isAlive()) {
            target = findPriorityAirTarget();
            return;
        }
        long now = unit.level().getGameTime();
        if (now % 10L == 0L) {
            Entity refreshed = findPriorityAirTarget();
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
            nextShotTick = now + 60L;
        } else {
            nextShotTick = now + 10L;
        }
    }

    @Nullable
    private Entity findPriorityAirTarget() {
        double range = MilitaryConfig.ANTI_AIR_ENGAGE_RANGE.get();
        var entities = unit.level().getEntities(unit, unit.getBoundingBox().inflate(range), entity -> entity.isAlive()
                && (MatchVehicleSupport.isVehicleEntity(entity) || entity instanceof LivingEntity)
                && MatchManager.teamOf(entity) != null
                && MatchManager.teamOf(entity) != MatchManager.teamOf(unit));

        Entity bestTarget = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (Entity entity : entities) {
            if (entity == unit || !entity.isAlive()) continue;

            double distanceSqr = unit.distanceToSqr(entity);
            if (distanceSqr > range * range) continue;

            String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().toLowerCase();
            boolean configuredHelicopter = entityId.equalsIgnoreCase(
                    MatchConfig.BREAKTHROUGH_HELICOPTER_MODEL_ID.get());
            boolean matchHelicopter = BreakthroughManager.isTrackedHelicopter(entity);
            boolean openingJet = BreakthroughManager.isTrackedJet(entity);
            if (MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH
                    && !configuredHelicopter && !matchHelicopter && !openingJet) {
                continue;
            }
            int priority = AbstractUnit.getTargetPriority(entityId);

            if (entityId.contains("ah_6") || entityId.contains("helicopter")) {
                priority += 50;
            }
            if (entityId.contains("aircraft") || entityId.contains("jet") || openingJet) {
                priority += 40;
            }
            if (matchHelicopter) priority += 100;

            double score = priority * 1000.0 - distanceSqr;
            if (score > bestScore) {
                bestScore = score;
                bestTarget = entity;
            }
        }

        if (bestTarget != null && BreakthroughManager.isTrackedHelicopter(bestTarget)) {
            BreakthroughManager.onHelicopterSpotted(unit.level().getServer(), bestTarget, unit);
        }
        return bestTarget;
    }
}