package net.nekoyuni.SimpleEnemyMod.client.map;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Standalone terrain tile cache for the built-in military map.
 * Scans loaded client chunks (top visible block per column, same idea as the
 * SEM TacMap chunk scanner) and uploads one 16x16 texture per chunk.
 * No external mod/API dependency.
 */
public final class MapTileCache {
    private static final int MAX_TILES = 2048;
    private static final int SCAN_PER_TICK = 1;
    private static final int MAX_COLUMN_SCAN_DEPTH = 64;
    private static final int RESCAN_INTERVAL_TICKS = 20 * 60;

    private record TileKey(String dimension, int chunkX, int chunkZ) {}
    private record Tile(net.minecraft.resources.ResourceLocation texture, long scannedAt) {}

    private static final Map<TileKey, Tile> TILES = new HashMap<>();
    private static final Map<BlockState, Integer> COLOR_CACHE = new HashMap<>();
    // Persistent queue prevents unloaded chunks near the player from starving all later scans.
    private static final Deque<TileKey> PENDING = new ArrayDeque<>();
    private static final Set<TileKey> PENDING_SET = new HashSet<>();
    private static String currentDimension = "";
    private static long lastScanTick = Long.MIN_VALUE;

    private MapTileCache() {}

    public static void clear() {
        Minecraft minecraft = Minecraft.getInstance();
        for (Tile tile : TILES.values()) {
            if (minecraft != null && minecraft.getTextureManager() != null) {
                minecraft.getTextureManager().release(tile.texture());
            }
        }
        TILES.clear();
        COLOR_CACHE.clear();
        PENDING.clear();
        PENDING_SET.clear();
        currentDimension = "";
        lastScanTick = Long.MIN_VALUE;
    }

    /** Queue nearby chunks once per client tick, then incrementally scan loaded chunks. */
    public static void ensureAround(ClientLevel level, int centerChunkX, int centerChunkZ, int radiusChunks) {
        String dimension = level.dimension().location().toString();
        if (!dimension.equals(currentDimension)) {
            clear();
            currentDimension = dimension;
        }
        long now = level.getGameTime();
        if (now == lastScanTick) return;
        lastScanTick = now;
        // Add nearest chunks first. Existing pending entries are retained between frames.
        for (int r = 0; r <= radiusChunks; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    TileKey key = new TileKey(dimension, centerChunkX + dx, centerChunkZ + dz);
                    Tile existing = TILES.get(key);
                    if ((existing == null || now - existing.scannedAt() > RESCAN_INTERVAL_TICKS)
                            && PENDING_SET.add(key)) PENDING.addLast(key);
                }
            }
        }

        int scanned = 0;
        int attempts = 0;
        int maxAttempts = Math.max(SCAN_PER_TICK * 12, 24);
        while (scanned < SCAN_PER_TICK && !PENDING.isEmpty() && attempts++ < maxAttempts) {
            TileKey key = PENDING.removeFirst();
            PENDING_SET.remove(key);
            LevelChunk chunk = level.getChunkSource().getChunk(key.chunkX(), key.chunkZ(), false);
            if (chunk == null) {
                // Keep it pending, but let other already-loaded chunks make progress.
                if (PENDING_SET.add(key)) PENDING.addLast(key);
                continue;
            }
            scanChunk(level, chunk, key, now);
            scanned++;
        }
        evictFar(centerChunkX, centerChunkZ, dimension);
    }

    private static void scanChunk(ClientLevel level, LevelChunk chunk, TileKey key, long now) {
        NativeImage image = new NativeImage(16, 16, false);
        int baseX = SectionPos.sectionToBlockCoord(key.chunkX(), 0);
        int baseZ = SectionPos.sectionToBlockCoord(key.chunkZ(), 0);
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = baseX + lx;
                int wz = baseZ + lz;
                int color = 0xFF000000;
                // WORLD_SURFACE is chunk-local and includes leaves/foliage; start at the
                // actual surface column instead of asking the level for a possibly absent chunk.
                int topY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
                int minScanY = Math.max(level.getMinBuildHeight(), topY - MAX_COLUMN_SCAN_DEPTH);
                for (int y = Math.min(topY - 1, level.getMaxBuildHeight() - 1);
                     y >= minScanY; y--) {
                    BlockPos pos = new BlockPos(wx, y, wz);
                    BlockState state = chunk.getBlockState(pos);
                    if (state.is(BlockTags.LEAVES)) {
                        color = classify(state, level, pos, y);
                        break;
                    }
                    if (isSeeThrough(state, level, pos)) continue;
                    color = classify(state, level, pos, y);
                    break;
                }
                image.setPixelRGBA(lx, lz, argbToAbgr(color));
            }
        }
        DynamicTexture texture = new DynamicTexture(image);
        String texId = "map_" + sanitize(key.dimension()) + "_" + key.chunkX() + "_" + key.chunkZ();
        texture.upload();
        net.minecraft.resources.ResourceLocation registered = Minecraft.getInstance()
                .getTextureManager().register(texId, texture);
        Tile old = TILES.put(key, new Tile(registered, now));
        if (old != null) {
            Minecraft.getInstance().getTextureManager().release(old.texture());
        }
    }

    private static String sanitize(String dimension) {
        return dimension.replace(':', '_').replace('/', '_').replace('\\', '_');
    }

    @Nullable
    public static net.minecraft.resources.ResourceLocation texture(String dimension, int chunkX, int chunkZ) {
        Tile tile = TILES.get(new TileKey(dimension, chunkX, chunkZ));
        return tile == null ? null : tile.texture();
    }

    private static void evictFar(int centerChunkX, int centerChunkZ, String dimension) {
        if (TILES.size() <= MAX_TILES) return;
        PENDING.removeIf(key -> Math.abs((long) key.chunkX() - centerChunkX)
                + Math.abs((long) key.chunkZ() - centerChunkZ) > 64);
        PENDING_SET.removeIf(key -> Math.abs((long) key.chunkX() - centerChunkX)
                + Math.abs((long) key.chunkZ() - centerChunkZ) > 64);
        Iterator<Map.Entry<TileKey, Tile>> it = TILES.entrySet().iterator();
        while (it.hasNext() && TILES.size() > MAX_TILES) {
            Map.Entry<TileKey, Tile> entry = it.next();
            TileKey key = entry.getKey();
            long dist = Math.abs((long) key.chunkX() - centerChunkX) + Math.abs((long) key.chunkZ() - centerChunkZ);
            if (dist > 64) {
                Minecraft.getInstance().getTextureManager().release(entry.getValue().texture());
                it.remove();
            }
        }
        if (TILES.size() <= MAX_TILES) return;
        List<Map.Entry<TileKey, Tile>> farthestFirst = new ArrayList<>(TILES.entrySet());
        farthestFirst.sort(Comparator.comparingLong((Map.Entry<TileKey, Tile> entry) -> {
            long dx = (long) entry.getKey().chunkX() - centerChunkX;
            long dz = (long) entry.getKey().chunkZ() - centerChunkZ;
            return dx * dx + dz * dz;
        }).reversed());
        for (Map.Entry<TileKey, Tile> entry : farthestFirst) {
            if (TILES.size() <= MAX_TILES) break;
            Minecraft.getInstance().getTextureManager().release(entry.getValue().texture());
            TILES.remove(entry.getKey());
        }
    }

    private static int argbToAbgr(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return (a << 24) | (b << 16) | (g << 8) | r;
    }

    private static boolean isSeeThrough(BlockState state, ClientLevel level, BlockPos pos) {
        if (state.isAir()) return true;
        if (!state.getFluidState().isEmpty()) return false;
        if (state.is(Blocks.SNOW) || state.is(BlockTags.CROPS) || state.is(BlockTags.SNOW)) return false;
        MapColor color = state.getMapColor(level, pos);
        if (color == MapColor.NONE) return true;
        return (color == MapColor.PLANT || state.canBeReplaced() || state.is(BlockTags.FLOWERS));
    }

    private static int classify(BlockState state, ClientLevel level, BlockPos pos, int surfaceY) {
        Integer cached = COLOR_CACHE.get(state);
        if (cached != null) return shade(cached, level, surfaceY);
        int color;
        var fluid = state.getFluidState();
        if (!fluid.isEmpty() && fluid.is(FluidTags.WATER)) {
            color = 0xFF2E5E8C;
        } else if (!fluid.isEmpty() && fluid.is(FluidTags.LAVA)) {
            color = 0xFFE25822;
        } else if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.MOSS_BLOCK) || state.is(Blocks.MOSS_CARPET)) {
            color = 0xFF5F7346;
        } else if (state.is(BlockTags.LEAVES)) {
            color = 0xFF46603A;
        } else if (state.is(BlockTags.SNOW) || state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.ICE)) {
            color = 0xFFE8ECEF;
        } else if (state.is(BlockTags.SAND) || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE)) {
            color = 0xFFC2B280;
        } else if (state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.LOGS)) {
            color = 0xFF8A6B48;
        } else if (state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.COBBLESTONE)
                || state.is(Blocks.STONE_BRICKS) || state.is(Blocks.DEEPSLATE)) {
            color = 0xFF7A7A7A;
        } else if (state.is(Blocks.BEDROCK) || state.is(Blocks.END_STONE)) {
            color = 0xFF3A3A3A;
        } else if (state.is(Blocks.DIRT_PATH) || state.is(BlockTags.DIRT)) {
            color = 0xFF7A5F45;
        } else {
            MapColor mc = state.getMapColor(level, pos);
            int c = mc != null ? mc.col : 0xFF8C8C8C;
            color = 0xFF000000 | (c & 0xFFFFFF);
        }
        if (COLOR_CACHE.size() < 8192) COLOR_CACHE.put(state, color);
        return shade(color, level, surfaceY);
    }

    private static int shade(int argb, Level level, int y) {
        // very light height shading relative to sea level, keeps terrain readable
        int rel = y - level.getSeaLevel();
        float f = 1.0F + Math.max(-0.25F, Math.min(0.25F, rel * 0.004F));
        int a = (argb >>> 24) & 0xFF;
        int r = clamp((int) (((argb >>> 16) & 0xFF) * f));
        int g = clamp((int) (((argb >>> 8) & 0xFF) * f));
        int b = clamp((int) ((argb & 0xFF) * f));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }
}
