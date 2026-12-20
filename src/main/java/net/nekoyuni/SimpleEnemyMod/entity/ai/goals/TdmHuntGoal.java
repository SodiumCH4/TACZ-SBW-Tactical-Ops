package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;

import java.util.EnumSet;

public class TdmHuntGoal extends Goal {
    private static final double SCAN_RADIUS = 72.0D;
    private final AbstractUnit unit;
    private long nextDecisionTick;
    private Vec3 patrolPosition;

    public TdmHuntGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return MatchManager.isTdmActive() && MatchManager.teamOf(unit) != null && unit.getTarget() == null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void tick() {
        long now = unit.level().getGameTime();
        if (now < nextDecisionTick) return;
        nextDecisionTick = now + 30L;

        LivingEntity enemy = findNearestEnemy();
        if (enemy != null && unit.canAttack(enemy)) {
            unit.setTarget(enemy);
            unit.getNavigation().stop();
            return;
        }

        Vec3 sharedPosition = unit.getSharedEnemyPosition();
        if (sharedPosition != null
                && unit.getSquadContext().hasFreshSharedEnemyMemory(200L)) {
            patrolPosition = sharedPosition;
        } else if (patrolPosition == null || unit.position().distanceToSqr(patrolPosition) < 16.0D) {
            double angle = unit.getRandom().nextDouble() * Math.PI * 2.0D;
            double distance = 16.0D + unit.getRandom().nextDouble() * 24.0D;
            patrolPosition = unit.position().add(Math.cos(angle) * distance, 0.0D,
                    Math.sin(angle) * distance);
        }
        if (patrolPosition != null) {
            unit.getNavigation().moveTo(patrolPosition.x, patrolPosition.y, patrolPosition.z, 1.08D);
        }
    }

    private LivingEntity findNearestEnemy() {
        MatchManager.Team ownTeam = MatchManager.teamOf(unit);
        if (ownTeam == null) return null;
        return unit.level().getEntitiesOfClass(LivingEntity.class,
                        unit.getBoundingBox().inflate(SCAN_RADIUS),
                        candidate -> candidate != unit && candidate.isAlive()
                                && MatchManager.teamOf(candidate) != null
                                && MatchManager.teamOf(candidate) != ownTeam)
                .stream()
                .filter(unit::canAttack)
                .min(java.util.Comparator.comparingDouble(unit::distanceToSqr))
                .orElse(null);
    }
}
