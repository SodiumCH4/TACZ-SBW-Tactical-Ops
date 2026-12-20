package net.nekoyuni.SimpleEnemyMod.entity.ai;

import com.mojang.logging.LogUtils;
import net.nekoyuni.SimpleEnemyMod.config.common.TacticalAiConfig;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * LAGFIX-6: Adaptive per-tick pathfinding budget to prevent A* burst spikes on low-core servers.
 */
@Mod.EventBusSubscriber
public final class PathBudget {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static long tickStartNanos = 0L;
    private static long currentGameTime = Long.MIN_VALUE;
    private static int searchesUsedThisTick = 0;

    private static int throttleLevel = 0; // 0 = normal, 1 = >45ms (budget 1), 2 = >100ms (budget 0)
    private static int throttleTicksRemaining = 0;

    private static long grantedWindow = 0L;
    private static long deniedWindow = 0L;
    private static long lastLogTick = 0L;

    private PathBudget() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            tickStartNanos = System.nanoTime();
        } else if (event.phase == TickEvent.Phase.END) {
            if (tickStartNanos != 0L && TacticalAiConfig.pathBudgetAdaptive()) {
                double elapsedMs = (System.nanoTime() - tickStartNanos) / 1_000_000.0D;
                if (elapsedMs > 100.0D) {
                    throttleLevel = 2;
                    throttleTicksRemaining = 10;
                } else if (elapsedMs > 45.0D && throttleLevel < 2) {
                    throttleLevel = 1;
                    throttleTicksRemaining = 20;
                }
            }
            if (throttleTicksRemaining > 0) {
                throttleTicksRemaining--;
                if (throttleTicksRemaining == 0) {
                    throttleLevel = 0;
                }
            }
        }
    }

    /**
     * Attempts to acquire one pathfinding search slot for the given server gameTime.
     */
    public static boolean tryAcquire(long gameTime) {
        if (gameTime != currentGameTime) {
            currentGameTime = gameTime;
            searchesUsedThisTick = 0;

            if (gameTime - lastLogTick >= 100L) {
                if (grantedWindow > 0L || deniedWindow > 0L) {
                    LOGGER.debug("PathBudget (100t): granted={}, denied={}, throttleLevel={}",
                            grantedWindow, deniedWindow, throttleLevel);
                }
                grantedWindow = 0L;
                deniedWindow = 0L;
                lastLogTick = gameTime;
            }
        }

        int budget = TacticalAiConfig.maxPathSearchesPerTick();
        if (TacticalAiConfig.pathBudgetAdaptive()) {
            if (throttleLevel == 2) {
                budget = 0;
            } else if (throttleLevel == 1) {
                budget = Math.min(budget, 1);
            }
        }

        if (searchesUsedThisTick < budget) {
            searchesUsedThisTick++;
            grantedWindow++;
            return true;
        }
        deniedWindow++;
        return false;
    }
}
