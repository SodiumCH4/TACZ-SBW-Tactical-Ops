package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

public record BombSiteZone(String label, ResourceKey<Level> dimension, int centerX, int centerY, int centerZ) {
    public BombSiteZone(String label, ResourceKey<Level> dimension, int centerX, int centerZ) {
        this(label, dimension, centerX, 0, centerZ);
    }
    public boolean contains(Entity entity) {
        // LAGFIX-13: Use 4.5-block radius so AI units arriving at the site reliably trigger planting/defusing.
        return entity.level().dimension().equals(dimension)
                && entity.getX() >= centerX - 4.5D && entity.getX() <= centerX + 4.5D
                && entity.getZ() >= centerZ - 4.5D && entity.getZ() <= centerZ + 4.5D;
    }
}
