package net.nekoyuni.SimpleEnemyMod.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.nekoyuni.SimpleEnemyMod.match.ArenaRestorationManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class LevelBlockChangeMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"), cancellable = true)
    private void simpleenemymod$recordArenaBlockChange(BlockPos position, BlockState replacement,
                                                        int flags, int recursionLeft,
                                                        CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof ServerLevel level) {
            ArenaRestorationManager.recordBlockChange(level, position, replacement);
            if (!ArenaRestorationManager.allowBlockChange(level, position)) {
                callback.setReturnValue(false);
            }
        }
    }
}
