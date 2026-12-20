package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

public final class ObjectiveZone {
    private final String label;
    private final ResourceKey<Level> dimension;
    private final double minX;
    private final double maxX;
    private final double minZ;
    private final double maxZ;
    private int progress;
    private boolean vital;
    private int priority;
    private java.util.List<BlockPos> sectorPaths;

    public ObjectiveZone(String label, ResourceKey<Level> dimension, double minX, double maxX,
                         double minZ, double maxZ, int progress) {
        this(label, dimension, minX, maxX, minZ, maxZ, progress, false, 0, java.util.List.of());
    }

    public ObjectiveZone(String label, ResourceKey<Level> dimension, double minX, double maxX,
                         double minZ, double maxZ, int progress, boolean vital, int priority,
                         java.util.List<BlockPos> sectorPaths) {
        this.label = label;
        this.dimension = dimension;
        this.minX = Math.min(minX, maxX);
        this.maxX = Math.max(minX, maxX);
        this.minZ = Math.min(minZ, maxZ);
        this.maxZ = Math.max(minZ, maxZ);
        this.progress = Math.max(-100, Math.min(100, progress));
        this.vital = vital;
        this.priority = Math.max(0, Math.min(10, priority));
        this.sectorPaths = sectorPaths != null ? java.util.List.copyOf(sectorPaths) : java.util.List.of();
    }

    public static ObjectiveZone between(String label, ResourceKey<Level> dimension,
                                        BlockPos first, BlockPos second) {
        return new ObjectiveZone(label, dimension, Math.min(first.getX(), second.getX()),
                Math.max(first.getX(), second.getX()) + 1.0D,
                Math.min(first.getZ(), second.getZ()),
                Math.max(first.getZ(), second.getZ()) + 1.0D, 0);
    }

    public boolean contains(Entity entity) {
        return entity.level().dimension().equals(dimension)
                && entity.getX() >= minX && entity.getX() <= maxX
                && entity.getZ() >= minZ && entity.getZ() <= maxZ;
    }

    public BlockPos center() {
        return BlockPos.containing((minX + maxX) * 0.5D, 0.0D, (minZ + maxZ) * 0.5D);
    }

    public String label() { return label; }
    public ResourceKey<Level> dimension() { return dimension; }
    public double minX() { return minX; }
    public double maxX() { return maxX; }
    public double minZ() { return minZ; }
    public double maxZ() { return maxZ; }
    public int progress() { return progress; }
    public void setProgress(int value) { progress = Math.max(-100, Math.min(100, value)); }

    public boolean isVital() { return vital; }
    public void setVital(boolean vital) { this.vital = vital; setDirty(); }

    public int priority() { return priority; }
    public void setPriority(int priority) { this.priority = Math.max(0, Math.min(10, priority)); setDirty(); }

    public java.util.List<BlockPos> sectorPaths() { return sectorPaths; }
    public void setSectorPaths(java.util.List<BlockPos> paths) { this.sectorPaths = paths != null ? java.util.List.copyOf(paths) : java.util.List.of(); setDirty(); }

    public void addSectorPathPoint(BlockPos point) {
        if (this.sectorPaths.isEmpty()) {
            this.sectorPaths = new java.util.ArrayList<>();
        }
        ((java.util.ArrayList<BlockPos>) this.sectorPaths).add(point.immutable());
        setDirty();
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putString("label", label);
        tag.putString("dimension", dimension.location().toString());
        tag.putDouble("minX", minX);
        tag.putDouble("maxX", maxX);
        tag.putDouble("minZ", minZ);
        tag.putDouble("maxZ", maxZ);
        tag.putInt("progress", progress);
        tag.putBoolean("vital", vital);
        tag.putInt("priority", priority);
        if (!sectorPaths.isEmpty()) {
            net.minecraft.nbt.ListTag pathList = new net.minecraft.nbt.ListTag();
            for (BlockPos pos : sectorPaths) {
                net.minecraft.nbt.CompoundTag posTag = new net.minecraft.nbt.CompoundTag();
                posTag.putInt("x", pos.getX());
                posTag.putInt("y", pos.getY());
                posTag.putInt("z", pos.getZ());
                pathList.add(posTag);
            }
            tag.put("sectorPaths", pathList);
        }
        return tag;
    }

    public static ObjectiveZone load(CompoundTag tag) {
        String label = tag.getString("label");
        net.minecraft.resources.ResourceLocation location = net.minecraft.resources.ResourceLocation.tryParse(tag.getString("dimension"));
        ResourceKey<Level> dimension = location == null ? null : ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, location);
        double minX = tag.getDouble("minX");
        double maxX = tag.getDouble("maxX");
        double minZ = tag.getDouble("minZ");
        double maxZ = tag.getDouble("maxZ");
        int progress = tag.getInt("progress");
        boolean vital = tag.getBoolean("vital");
        int priority = tag.getInt("priority");
        java.util.List<BlockPos> paths = java.util.List.of();
        if (tag.contains("sectorPaths", net.minecraft.nbt.Tag.TAG_LIST)) {
            net.minecraft.nbt.ListTag pathList = tag.getList("sectorPaths", net.minecraft.nbt.Tag.TAG_COMPOUND);
            java.util.ArrayList<BlockPos> posList = new java.util.ArrayList<>(pathList.size());
            for (int i = 0; i < pathList.size(); i++) {
                net.minecraft.nbt.CompoundTag posTag = pathList.getCompound(i);
                posList.add(new BlockPos(posTag.getInt("x"), posTag.getInt("y"), posTag.getInt("z")));
            }
            paths = posList;
        }
        return new ObjectiveZone(label, dimension, minX, maxX, minZ, maxZ, progress, vital, priority, paths);
    }

    private void setDirty() {
    }
}