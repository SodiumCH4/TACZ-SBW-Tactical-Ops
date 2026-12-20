package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.BlockSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ArenaRestorationManager {
    private static final Logger LOGGER = LoggerFactory.getLogger(ArenaRestorationManager.class);
    private static final int MAX_RESTORE_RETRIES = 3;
    private static final long RESTORE_RETRY_DELAY_TICKS = 100L;

    @Nullable private static Snapshot snapshot;
    private static long nextRetryTick;

    private ArenaRestorationManager() {
    }

    static boolean capture(MinecraftServer server, @Nullable MatchSetupData.RestoreArea area) {
        if (snapshot != null && !restore(server, false)) {
            LOGGER.error("Cannot start match: a previous arena restoration is still incomplete.");
            return false;
        }
        if (area == null) {
            LOGGER.error("Cannot start match: no valid arena restoration area is configured.");
            return false;
        }

        MatchSetupData.Spawn lobby = MatchSetupData.get(server).spawn("lobby");
        if (lobby == null || area.contains(lobby.dimension(), lobby.blockPosition())) {
            LOGGER.error("Cannot start match: configure a lobby outside the selected restoration area.");
            return false;
        }
        ServerLevel level = server.getLevel(area.dimension());
        if (level == null) {
            LOGGER.error("Cannot start match: restoration area dimension is unavailable.");
            return false;
        }
        BlockPos minBoundsCheck = new BlockPos(area.min().getX(), level.getMinBuildHeight(), area.min().getZ());
        BlockPos maxBoundsCheck = new BlockPos(area.max().getX(), level.getMaxBuildHeight() - 1, area.max().getZ());
        if (!level.isInWorldBounds(minBoundsCheck) || !level.isInWorldBounds(maxBoundsCheck)) {
            LOGGER.error("Cannot start match: restoration area is outside world bounds.");
            return false;
        }

        snapshot = new Snapshot(area, lobby);
        nextRetryTick = 0L;
        LOGGER.info("Started tracking block changes in {} arena columns in {}.",
                area.blockCount(), area.dimension().location());
        return true;
    }

    public static void recordBlockChange(ServerLevel level, BlockPos position) {
        Snapshot active = snapshot;
        if (active == null || !active.area.contains(level.dimension(), position)
                || active.blocks.containsKey(position)) return;
        if (active.blocks.size() >= MatchSetupData.MAX_RESTORE_TRACKED_BLOCKS) {
            markBlockLimitReached(active);
            return;
        }

        BlockState state = level.getBlockState(position);
        BlockEntity blockEntity = level.getBlockEntity(position);
        CompoundTag tag = blockEntity == null ? null : blockEntity.saveWithFullMetadata().copy();
        active.blocks.put(position.immutable(), new OriginalBlock(state, tag));
    }

    public static void recordBlockChange(ServerLevel level, BlockPos position, BlockState replacement) {
        if (!level.getBlockState(position).equals(replacement)) {
            recordBlockChange(level, position);
        }
    }

    public static void recordBlockPlacement(ServerLevel level, BlockSnapshot previousState) {
        Snapshot active = snapshot;
        BlockPos position = previousState.getPos();
        if (active == null || !active.area.contains(level.dimension(), position)
                || active.blocks.containsKey(position)) return;
        if (active.blocks.size() >= MatchSetupData.MAX_RESTORE_TRACKED_BLOCKS) {
            markBlockLimitReached(active);
            return;
        }
        CompoundTag tag = previousState.getTag();
        active.blocks.put(position.immutable(), new OriginalBlock(previousState.getReplacedBlock(),
                tag == null ? null : tag.copy()));
    }

    public static boolean allowBlockChange(ServerLevel level, BlockPos position) {
        Snapshot active = snapshot;
        if (active == null || !active.area.contains(level.dimension(), position)
                || active.blocks.containsKey(position)
                || active.blocks.size() < MatchSetupData.MAX_RESTORE_TRACKED_BLOCKS) return true;
        markBlockLimitReached(active);
        return false;
    }

    private static void markBlockLimitReached(Snapshot active) {
        if (active.blockLimitReached) return;
        active.blockLimitReached = true;
        LOGGER.error("Arena restoration reached its {} changed-block limit; further block changes in the "
                        + "restoration area are being prevented so the tracked terrain can be restored.",
                MatchSetupData.MAX_RESTORE_TRACKED_BLOCKS);
    }

    static boolean restore(MinecraftServer server, boolean keepSnapshot) {
        Snapshot saved = snapshot;
        if (saved == null) return true;
        boolean completed = false;
        try {
            ServerLevel level = server.getLevel(saved.area.dimension());
            ServerLevel lobbyLevel = server.getLevel(saved.lobby.dimension());
            if (level == null || lobbyLevel == null) {
                LOGGER.error("Cannot restore match arena: its dimension or safe lobby destination is unavailable.");
                return false;
            }

            movePlayersOutsideArena(server, saved.area, lobbyLevel, saved.lobby);
            boolean restored = true;
            for (Map.Entry<BlockPos, OriginalBlock> entry : saved.blocks.entrySet()) {
                BlockPos position = entry.getKey();
                BlockState state = entry.getValue().state();
                if (!level.getBlockState(position).equals(state)) {
                    level.setBlock(position, state, Block.UPDATE_ALL);
                }
                if (entry.getValue().blockEntityTag() == null && level.getBlockEntity(position) != null) {
                    level.removeBlockEntity(position);
                }
            }

            for (Map.Entry<BlockPos, OriginalBlock> entry : saved.blocks.entrySet()) {
                CompoundTag blockEntityTag = entry.getValue().blockEntityTag();
                if (blockEntityTag == null) continue;
                BlockPos position = entry.getKey();
                BlockEntity blockEntity = level.getBlockEntity(position);
                if (blockEntity == null) {
                    LOGGER.error("Could not restore block-entity data at {}.", position);
                    restored = false;
                    continue;
                }
                BlockState state = level.getBlockState(position);
                blockEntity.load(blockEntityTag.copy());
                blockEntity.setChanged();
                level.sendBlockUpdated(position, state, state, Block.UPDATE_ALL);
            }

            if (restored) {
                LOGGER.info("Restored {} changed blocks in the match arena{}.", saved.blocks.size(),
                        saved.blockLimitReached ? "; further block changes were prevented" : "");
            } else {
                LOGGER.error("Arena restoration was incomplete; changed blocks tracked: {}, block limit reached: {}.",
                        saved.blocks.size(), saved.blockLimitReached);
            }
            completed = restored;
            if (!keepSnapshot && !completed) scheduleRetry(server, saved);
            return restored;
        } catch (RuntimeException exception) {
            LOGGER.error("Could not restore the configured match arena.", exception);
            if (!keepSnapshot) scheduleRetry(server, saved);
            return false;
        } finally {
            if (!keepSnapshot && completed) {
                snapshot = null;
                nextRetryTick = 0L;
            }
        }
    }

    static void retryFailedRestore(MinecraftServer server, long gameTime) {
        if (snapshot != null && nextRetryTick > 0L && gameTime >= nextRetryTick) {
            restore(server, false);
        }
    }

    private static void scheduleRetry(MinecraftServer server, Snapshot saved) {
        if (saved.restoreRetries >= MAX_RESTORE_RETRIES) return;
        saved.restoreRetries++;
        nextRetryTick = server.overworld().getGameTime() + RESTORE_RETRY_DELAY_TICKS;
        LOGGER.warn("Will retry the incomplete arena restoration in {} ticks (attempt {}/{}).",
                RESTORE_RETRY_DELAY_TICKS, saved.restoreRetries, MAX_RESTORE_RETRIES);
    }

    static void discardSnapshot() {
        snapshot = null;
        nextRetryTick = 0L;
    }

    private static void movePlayersOutsideArena(MinecraftServer server, MatchSetupData.RestoreArea area,
                                                ServerLevel lobbyLevel, MatchSetupData.Spawn lobby) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!area.contains(player.serverLevel().dimension(), player.blockPosition())) continue;
            player.teleportTo(lobbyLevel, lobby.x(), lobby.y(), lobby.z(), lobby.yaw(), lobby.pitch());
        }
    }

    private record OriginalBlock(BlockState state, @Nullable CompoundTag blockEntityTag) {
    }

    private static final class Snapshot {
        private final MatchSetupData.RestoreArea area;
        private final MatchSetupData.Spawn lobby;
        private final Map<BlockPos, OriginalBlock> blocks = new LinkedHashMap<>();
        private boolean blockLimitReached;
        private int restoreRetries;

        private Snapshot(MatchSetupData.RestoreArea area, MatchSetupData.Spawn lobby) {
            this.area = area;
            this.lobby = lobby;
        }
    }
}
