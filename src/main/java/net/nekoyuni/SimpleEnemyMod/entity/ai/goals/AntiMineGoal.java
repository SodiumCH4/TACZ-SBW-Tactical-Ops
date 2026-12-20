package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.nekoyuni.SimpleEnemyMod.config.common.MilitaryConfig;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchVehicleSupport;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

public class AntiMineGoal extends Goal {
    private final AbstractUnit unit;
    private long lastScanTick;
    @Nullable private BlockPos detectedMinePos;

    public AntiMineGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!MilitaryConfig.ENABLE_ANTI_MINE.get() || !MatchManager.isActive()) {
            return false;
        }
        Entity vehicle = unit.getVehicle();
        if (!(vehicle instanceof Entity)) {
            return false;
        }
        if (!MatchVehicleSupport.isVehicleEntity(vehicle)) {
            return false;
        }
        long now = unit.level().getGameTime();
        if (now - lastScanTick < 40L) {
            return detectedMinePos != null;
        }
        lastScanTick = now;
        return scanForMines(vehicle);
    }

    @Override
    public boolean canContinueToUse() {
        return detectedMinePos != null && unit.getVehicle() != null;
    }

    @Override
    public void start() {
        if (detectedMinePos != null && unit.getVehicle() != null) {
            avoidMine(unit.getVehicle(), detectedMinePos);
        }
    }

    @Override
    public void stop() {
        detectedMinePos = null;
    }

    private boolean scanForMines(Entity vehicle) {
        AABB scanArea = vehicle.getBoundingBox().inflate(8.0, 2.0, 8.0);
        List<Entity> entities = vehicle.level().getEntities(vehicle, scanArea, entity -> {
            if (!entity.isAlive()) return false;
            String entityId = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().toLowerCase();
            return entityId.contains("mine") || entityId.contains("ied") || entityId.contains("explosive");
        });

        if (!entities.isEmpty()) {
            detectedMinePos = entities.get(0).blockPosition().immutable();
            return true;
        }

        BlockPos vehiclePos = vehicle.blockPosition();
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                BlockPos checkPos = vehiclePos.offset(x, 0, z);
                BlockState state = vehicle.level().getBlockState(checkPos);
                String blockId = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().toLowerCase();
                if (blockId.contains("mine") || blockId.contains("ied") || blockId.contains("explosive")) {
                    detectedMinePos = checkPos.immutable();
                    return true;
                }
            }
        }
        return false;
    }

    private void avoidMine(Entity vehicle, BlockPos minePos) {
        double dx = vehicle.getX() - (minePos.getX() + 0.5);
        double dz = vehicle.getZ() - (minePos.getZ() + 0.5);
        double distance = Math.sqrt(dx * dx + dz * dz);

        if (distance < 3.0 && vehicle instanceof net.minecraft.world.entity.Mob mob) {
            double awayX = vehicle.getX() + (dx / distance) * 5.0;
            double awayZ = vehicle.getZ() + (dz / distance) * 5.0;
            BlockPos safePos = new BlockPos((int) awayX, vehicle.getBlockY(), (int) awayZ);
            if (vehicle.level().noCollision(vehicle, vehicle.getBoundingBox().move(safePos.getX() + 0.5 - vehicle.getX(), 0, safePos.getZ() + 0.5 - vehicle.getZ()))) {
                mob.getNavigation().moveTo(awayX, vehicle.getY(), awayZ, 1.5);
            }
        }
    }
}