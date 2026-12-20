package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;

public final class MatchFormation {
    private static final String SLOT_TAG = "sem_match_formation_slot";
    private static final String SIZE_TAG = "sem_match_formation_size";

    private MatchFormation() {
    }

    public static void assign(AbstractUnit unit, int slot, int size) {
        unit.getPersistentData().putInt(SLOT_TAG, Math.max(0, slot));
        unit.getPersistentData().putInt(SIZE_TAG, Math.max(1, size));
    }

    public static int slot(AbstractUnit unit) {
        return Math.max(0, unit.getPersistentData().getInt(SLOT_TAG));
    }

    public static int size(AbstractUnit unit) {
        return Math.max(1, unit.getPersistentData().getInt(SIZE_TAG));
    }

    public static Vec3 positionInRectangle(AbstractUnit unit,
                                           double minX, double maxX,
                                           double minZ, double maxZ) {
        int size = size(unit);
        int slot = Math.floorMod(slot(unit), size);
        double width = Math.max(0.01D, maxX - minX);
        double depth = Math.max(0.01D, maxZ - minZ);
        int columns = Math.min(size, Math.max(1, (int) Math.ceil(Math.sqrt(size * width / depth))));
        int rows = (size + columns - 1) / columns;
        int column = slot % columns;
        int row = slot / columns;
        double x = minX + (column + 0.5D) * width / columns;
        double z = minZ + (row + 0.5D) * depth / rows;
        return new Vec3(x, 0.0D, z);
    }
}
