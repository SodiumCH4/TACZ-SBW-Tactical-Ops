package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchVehicleSupport;

import javax.annotation.Nullable;
import java.util.EnumSet;

public final class AntiArmorVehicleAttackGoal extends Goal {
    private final AbstractUnit unit;
    @Nullable private Entity target;
    private long nextShotTick;

    public AntiArmorVehicleAttackGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!MatchManager.isAntiArmorUnit(unit) || !MatchManager.isActive()
                || !BuiltInRegistries.ITEM.getKey(unit.getMainHandItem().getItem())
                .toString().equals("tacz:rpg7")) {
            return false;
        }
        target = MatchVehicleSupport.findEnemyGroundVehicle(unit);
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        return target != null && target.isAlive() && !target.isRemoved()
                && MatchManager.isActive() && MatchManager.isAntiArmorUnit(unit);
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
            target = MatchVehicleSupport.findEnemyGroundVehicle(unit);
            return;
        }
        long now = unit.level().getGameTime();
        if (now % 10L == 0L) {
            Entity refreshed = MatchVehicleSupport.findEnemyGroundVehicle(unit);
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
            nextShotTick = now + 40L;
        } else {
            nextShotTick = now + 10L;
        }
    }
}
