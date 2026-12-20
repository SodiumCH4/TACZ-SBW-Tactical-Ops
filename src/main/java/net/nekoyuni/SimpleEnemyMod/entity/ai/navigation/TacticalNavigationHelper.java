package net.nekoyuni.SimpleEnemyMod.entity.ai.navigation;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.ai.PathBudget;

/**
 * Shared movement entry point for tactical AI goals.
 *
 * Phase 1 keeps this helper deliberately small: it adds ladder fallback routing while
 * preserving vanilla navigation for ordinary movement and avoiding scenario/squad dependencies.
 */
public final class TacticalNavigationHelper {

    private TacticalNavigationHelper() {
        // Utility class.
    }

    public static boolean moveTo(Mob mob, LivingEntity target, double speed) {
        if (target == null) {
            return false;
        }
        if (tryLadderRoute(mob, target.position(), speed)) {
            return true;
        }
        // LAGFIX-8: Skip re-path if active path already ends within 2 blocks of target; otherwise gate with PathBudget.
        if (isPathNearTarget(mob, target.position())) {
            return true;
        }
        if (!PathBudget.tryAcquire(mob.level().getGameTime())) {
            return false;
        }
        return mob.getNavigation().moveTo(target, speed);
    }

    public static boolean moveTo(Mob mob, Vec3 target, double speed) {
        if (target == null) {
            return false;
        }
        if (tryLadderRoute(mob, target, speed)) {
            return true;
        }
        // LAGFIX-8: Skip re-path if active path already ends within 2 blocks of target; otherwise gate with PathBudget.
        if (isPathNearTarget(mob, target)) {
            return true;
        }
        if (!PathBudget.tryAcquire(mob.level().getGameTime())) {
            return false;
        }
        return mob.getNavigation().moveTo(target.x, target.y, target.z, speed);
    }

    public static boolean moveTo(Mob mob, double x, double y, double z, double speed) {
        return moveTo(mob, new Vec3(x, y, z), speed);
    }

    private static boolean tryLadderRoute(Mob mob, Vec3 target, double speed) {
        return mob instanceof PathfinderMob pathfinderMob && LadderRouteNavigator.moveTo(pathfinderMob, target, speed);
    }

    // LAGFIX-8: Helper to avoid redundant A* searches when an active path already leads within 2 blocks of target.
    private static boolean isPathNearTarget(Mob mob, Vec3 target) {
        if (mob.getNavigation().isDone()) return false;
        Path current = mob.getNavigation().getPath();
        if (current == null || current.getEndNode() == null) return false;
        double dx = current.getEndNode().x + 0.5D - target.x;
        double dy = current.getEndNode().y - target.y;
        double dz = current.getEndNode().z + 0.5D - target.z;
        return (dx * dx + dy * dy + dz * dz) <= 4.0D;
    }
}

