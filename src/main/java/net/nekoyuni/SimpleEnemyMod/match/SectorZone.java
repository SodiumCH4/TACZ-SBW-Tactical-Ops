package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

public record SectorZone(String name, ResourceKey<Level> dimension, AABB bounds) {
    public static SectorZone between(String name, ResourceKey<Level> dimension, BlockPos first, BlockPos second) {
        return new SectorZone(name, dimension, new AABB(first, second).inflate(1.0D));
    }

    public boolean contains(net.minecraft.world.entity.Entity entity) {
        return entity.level().dimension().equals(dimension) && bounds.intersects(entity.getBoundingBox());
    }

    public BlockPos center() {
        return BlockPos.containing((bounds.minX + bounds.maxX) * 0.5D,
                (bounds.minY + bounds.maxY) * 0.5D,
                (bounds.minZ + bounds.maxZ) * 0.5D);
    }
}
