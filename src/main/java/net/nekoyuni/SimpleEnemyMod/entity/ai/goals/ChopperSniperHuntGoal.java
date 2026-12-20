package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchVehicleSupport;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

public class ChopperSniperHuntGoal extends Goal {
    private final AbstractUnit gunner;
    @Nullable private Entity targetSniper;
    private long lastScanTick;
    private long nextAttackTick;

    public ChopperSniperHuntGoal(AbstractUnit gunner) {
        this.gunner = gunner;
        setFlags(EnumSet.of(Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!MatchManager.isActive()) return false;
        Entity vehicle = gunner.getVehicle();
        if (vehicle == null || !MatchVehicleSupport.isMatchAircraft(vehicle)) return false;
        if (!BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString().contains("ah_6")) return false;

        long now = gunner.level().getGameTime();
        if (now - lastScanTick < 100L) {
            return targetSniper != null;
        }
        lastScanTick = now;
        return findSniperTarget();
    }

    @Override
    public boolean canContinueToUse() {
        return targetSniper != null && targetSniper.isAlive() && !targetSniper.isRemoved()
                && gunner.getVehicle() != null;
    }

    @Override
    public void start() {
        nextAttackTick = gunner.level().getGameTime();
    }

    @Override
    public void stop() {
        targetSniper = null;
    }

    @Override
    public void tick() {
        if (targetSniper == null || !targetSniper.isAlive()) {
            findSniperTarget();
            return;
        }

        Entity vehicle = gunner.getVehicle();
        if (vehicle == null) return;

        Vec3 aimAt = targetSniper.getBoundingBox().getCenter();
        gunner.getLookControl().setLookAt(aimAt.x, aimAt.y, aimAt.z);

        long now = gunner.level().getGameTime();
        if (now < nextAttackTick || !gunner.hasLineOfSight(targetSniper)) return;

        attackSniper(vehicle, aimAt);
        nextAttackTick = now + 30L;
    }

    private boolean findSniperTarget() {
        Entity vehicle = gunner.getVehicle();
        if (vehicle == null) return false;

        double range = 200.0;
        var entities = vehicle.level().getEntities(vehicle, vehicle.getBoundingBox().inflate(range), entity -> entity.isAlive()
                && entity instanceof AbstractUnit unit
                && unit.isSniper()
                && MatchManager.teamOf(entity) != null
                && MatchManager.teamOf(entity) != MatchManager.teamOf(vehicle));

        Entity bestTarget = null;
        double bestHeight = Double.NEGATIVE_INFINITY;

        for (Entity entity : entities) {
            if (!entity.isAlive()) continue;
            double height = entity.getY();
            if (height > bestHeight) {
                bestHeight = height;
                bestTarget = entity;
            }
        }

        if (bestTarget != null) {
            targetSniper = bestTarget;
            return true;
        }
        return false;
    }

    private void attackSniper(Entity vehicle, Vec3 targetPos) {
        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        try {
            Object data = vehicle.getClass().getMethod("computed").invoke(vehicle);
            Object seatResult = data.getClass().getMethod("seats").invoke(data);
            if (!(seatResult instanceof List<?> seats) || seats.isEmpty()) return;
            Object weaponResult = seats.get(0).getClass().getMethod("weapons").invoke(seats.get(0));
            if (!(weaponResult instanceof List<?> weapons)) return;

            for (Object weapon : weapons) {
                if (!(weapon instanceof String weaponName)) continue;
                if (weaponName.equals("Cannon") || weaponName.equals("Minigun") || weaponName.equals("Rocket")) {
                    Object gunData = vehicle.getClass().getMethod("getGunData", String.class).invoke(vehicle, weaponName);
                    if (gunData == null) continue;
                    Object canShoot = gunData.getClass().getMethod("canShoot", Entity.class).invoke(gunData, vehicle);
                    if (!Boolean.TRUE.equals(canShoot)) continue;
                    vehicle.getClass().getMethod("vehicleShoot", LivingEntity.class, String.class, net.minecraft.world.phys.Vec3.class)
                            .invoke(vehicle, gunner, weaponName, targetPos);
                    return;
                }
            }
        } catch (ReflectiveOperationException e) {
            // Ignore
        }
    }
}