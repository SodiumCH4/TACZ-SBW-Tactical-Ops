package net.nekoyuni.SimpleEnemyMod.entity.ai.roles;

import net.minecraft.world.entity.ai.goal.Goal;
import net.nekoyuni.SimpleEnemyMod.entity.ai.goals.*;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.config.common.AiShootingConfig;
import net.nekoyuni.SimpleEnemyMod.entity.ai.roles.IRoleGoals;

public final class MilitaryRoleGoals {
    private MilitaryRoleGoals() {}

    public static void addSniperGoals(AbstractUnit unit) {
        unit.goalSelector.addGoal(0, new YieldToMatchVehicleGoal(unit));
        unit.goalSelector.addGoal(1, new SniperHighGroundGoal(unit));
        unit.goalSelector.addGoal(2, new TacticalManagerGoal(unit));
        unit.goalSelector.addGoal(3, new RangedGunAttackGoal(
                unit,
                AiShootingConfig.MAX_SHOOT_DISTANCE.get().floatValue(),
                AiShootingConfig.BASE_SPREAD.get().floatValue(),
                AiShootingConfig.SPREAD_INCREASE.get().floatValue(),
                AiShootingConfig.MIN_BURST.get(),
                AiShootingConfig.MAX_BURST.get(),
                AiShootingConfig.MIN_BURST_COOLDOWN.get(),
                AiShootingConfig.MAX_BURST_COOLDOWN.get()
        ));
        unit.goalSelector.addGoal(4, new PeekFromCoverGoal(unit, 1.1D));
        unit.goalSelector.addGoal(0, new SeekCoverGoal(unit, 1.1D, 13));
        unit.goalSelector.addGoal(6, new MoveToAttackRangeGoal(unit, 96.0, 90.0, 1.2));
        unit.goalSelector.addGoal(7, new FollowSectorPathGoal(unit));
    }

    public static void addAntiTankGoals(AbstractUnit unit) {
        unit.goalSelector.addGoal(0, new YieldToMatchVehicleGoal(unit));
        unit.goalSelector.addGoal(1, new AntiTankJavelinGoal(unit));
        unit.goalSelector.addGoal(2, new TacticalManagerGoal(unit));
        unit.goalSelector.addGoal(3, new RangedGunAttackGoal(
                unit,
                AiShootingConfig.MAX_SHOOT_DISTANCE.get().floatValue(),
                AiShootingConfig.BASE_SPREAD.get().floatValue(),
                AiShootingConfig.SPREAD_INCREASE.get().floatValue(),
                AiShootingConfig.MIN_BURST.get(),
                AiShootingConfig.MAX_BURST.get(),
                AiShootingConfig.MIN_BURST_COOLDOWN.get(),
                AiShootingConfig.MAX_BURST_COOLDOWN.get()
        ));
        unit.goalSelector.addGoal(0, new SeekCoverGoal(unit, 1.1D, 13));
        unit.goalSelector.addGoal(5, new MoveToAttackRangeGoal(unit, 96.0, 90.0, 1.2));
        unit.goalSelector.addGoal(6, new FollowSectorPathGoal(unit));
    }

    public static void addAntiAirGoals(AbstractUnit unit) {
        unit.goalSelector.addGoal(0, new YieldToMatchVehicleGoal(unit));
        unit.goalSelector.addGoal(1, new AntiAirJavelinGoal(unit));
        unit.goalSelector.addGoal(2, new TacticalManagerGoal(unit));
        unit.goalSelector.addGoal(3, new RangedGunAttackGoal(
                unit,
                AiShootingConfig.MAX_SHOOT_DISTANCE.get().floatValue(),
                AiShootingConfig.BASE_SPREAD.get().floatValue(),
                AiShootingConfig.SPREAD_INCREASE.get().floatValue(),
                AiShootingConfig.MIN_BURST.get(),
                AiShootingConfig.MAX_BURST.get(),
                AiShootingConfig.MIN_BURST_COOLDOWN.get(),
                AiShootingConfig.MAX_BURST_COOLDOWN.get()
        ));
        unit.goalSelector.addGoal(0, new SeekCoverGoal(unit, 1.1D, 13));
        unit.goalSelector.addGoal(5, new MoveToAttackRangeGoal(unit, 96.0, 90.0, 1.2));
        unit.goalSelector.addGoal(6, new FollowSectorPathGoal(unit));
    }

    public static void addAH6GunnerGoals(AbstractUnit unit) {
        unit.goalSelector.addGoal(0, new YieldToMatchVehicleGoal(unit));
        unit.goalSelector.addGoal(1, new ChopperSniperHuntGoal(unit));
        unit.goalSelector.addGoal(2, new AntiAirJavelinGoal(unit));
        unit.goalSelector.addGoal(3, new TacticalManagerGoal(unit));
        unit.goalSelector.addGoal(4, new RangedGunAttackGoal(
                unit,
                AiShootingConfig.MAX_SHOOT_DISTANCE.get().floatValue(),
                AiShootingConfig.BASE_SPREAD.get().floatValue(),
                AiShootingConfig.SPREAD_INCREASE.get().floatValue(),
                AiShootingConfig.MIN_BURST.get(),
                AiShootingConfig.MAX_BURST.get(),
                AiShootingConfig.MIN_BURST_COOLDOWN.get(),
                AiShootingConfig.MAX_BURST_COOLDOWN.get()
        ));
        unit.goalSelector.addGoal(0, new SeekCoverGoal(unit, 1.1D, 13));
    }

    public static void addVehicleCrewGoals(AbstractUnit unit) {
        unit.goalSelector.addGoal(0, new YieldToMatchVehicleGoal(unit));
        unit.goalSelector.addGoal(1, new TacticalManagerGoal(unit));
        unit.goalSelector.addGoal(2, new RangedGunAttackGoal(
                unit,
                AiShootingConfig.MAX_SHOOT_DISTANCE.get().floatValue(),
                AiShootingConfig.BASE_SPREAD.get().floatValue(),
                AiShootingConfig.SPREAD_INCREASE.get().floatValue(),
                AiShootingConfig.MIN_BURST.get(),
                AiShootingConfig.MAX_BURST.get(),
                AiShootingConfig.MIN_BURST_COOLDOWN.get(),
                AiShootingConfig.MAX_BURST_COOLDOWN.get()
        ));
        unit.goalSelector.addGoal(0, new SeekCoverGoal(unit, 1.1D, 13));
    }

    public static void addAdminPathGuideGoals(AbstractUnit unit) {
        unit.goalSelector.addGoal(0, new YieldToMatchVehicleGoal(unit));
        unit.goalSelector.addGoal(1, new AdminPathFollowGoal(unit));
        unit.goalSelector.addGoal(2, new TacticalManagerGoal(unit));
        unit.goalSelector.addGoal(3, new RangedGunAttackGoal(
                unit,
                AiShootingConfig.MAX_SHOOT_DISTANCE.get().floatValue(),
                AiShootingConfig.BASE_SPREAD.get().floatValue(),
                AiShootingConfig.SPREAD_INCREASE.get().floatValue(),
                AiShootingConfig.MIN_BURST.get(),
                AiShootingConfig.MAX_BURST.get(),
                AiShootingConfig.MIN_BURST_COOLDOWN.get(),
                AiShootingConfig.MAX_BURST_COOLDOWN.get()
        ));
    }
}