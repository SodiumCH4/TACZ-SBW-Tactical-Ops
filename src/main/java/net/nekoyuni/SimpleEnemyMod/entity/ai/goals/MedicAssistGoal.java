package net.nekoyuni.SimpleEnemyMod.entity.ai.goals;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.compat.visceral.VisceralCompat;

import javax.annotation.Nullable;
import java.util.EnumSet;

public final class MedicAssistGoal extends Goal {
    private static final double SEEK_RANGE_SQUARED = 24.0D * 24.0D;
    private static final double HELP_RANGE_SQUARED = 2.5D * 2.5D;
    private static final float WOUNDED_HEALTH_RATIO = 0.45F;
    private static final long ASSIST_COOLDOWN_TICKS = 600L;
    private final AbstractUnit unit;
    @Nullable private LivingEntity patient;
    private long nextAssistTick;
    private long nextPathTick;

    public MedicAssistGoal(AbstractUnit unit) {
        this.unit = unit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!MatchManager.isActive()
                || MatchManager.teamOf(unit) == null
                || unit.level().isClientSide
                || unit.level().getGameTime() < nextAssistTick) return false;
        patient = findPatient();
        return patient != null;
    }

    @Override
    public boolean canContinueToUse() {
        return patient != null && patient.isAlive() && !patient.isSpectator()
                && MatchManager.areAllies(unit, patient)
                && patient.getHealth() / Math.max(1.0F, patient.getMaxHealth()) <= WOUNDED_HEALTH_RATIO
                && unit.distanceToSqr(patient) <= SEEK_RANGE_SQUARED;
    }

    @Override
    public void tick() {
        if (patient == null) return;
        if (unit.distanceToSqr(patient) <= HELP_RANGE_SQUARED) {
            unit.getNavigation().stop();
            patient.heal(Math.min(6.0F, patient.getMaxHealth() - patient.getHealth()));
            if (patient instanceof ServerPlayer serverPlayer) {
                VisceralCompat.assistWoundedPlayer(serverPlayer);
            }
            nextAssistTick = unit.level().getGameTime() + ASSIST_COOLDOWN_TICKS;
            patient = null;
            return;
        }
        long now = unit.level().getGameTime();
        if (now >= nextPathTick) {
            nextPathTick = now + 10L;
            unit.getNavigation().moveTo(patient, 0.72D);
        }
    }

    @Override
    public void stop() {
        unit.getNavigation().stop();
        patient = null;
        nextPathTick = 0L;
    }

    @Nullable
    private LivingEntity findPatient() {
        MatchManager.Team team = MatchManager.teamOf(unit);
        if (team == null) return null;
        return unit.level().getEntitiesOfClass(LivingEntity.class,
                        unit.getBoundingBox().inflate(24.0D),
                        ally -> ally != unit && ally.isAlive()
                                && (!(ally instanceof ServerPlayer player) || !player.isSpectator())
                                && MatchManager.teamOf(ally) == team
                                && ally.getHealth() / Math.max(1.0F, ally.getMaxHealth())
                                <= WOUNDED_HEALTH_RATIO)
                .stream()
                .min(java.util.Comparator.comparingDouble(unit::distanceToSqr))
                .orElse(null);
    }
}
