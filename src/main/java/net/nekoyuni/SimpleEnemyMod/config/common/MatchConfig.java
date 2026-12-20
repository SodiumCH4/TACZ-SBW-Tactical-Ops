package net.nekoyuni.SimpleEnemyMod.config.common;

import net.minecraftforge.common.ForgeConfigSpec;

public final class MatchConfig {
    public static ForgeConfigSpec.IntValue OBJECTIVE_BASE_CAPTURE_RATE;
    public static ForgeConfigSpec.IntValue OBJECTIVE_MAX_CAPTURE_MULTIPLIER;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_ATTACK_SECONDS;
    public static ForgeConfigSpec.ConfigValue<String> BREAKTHROUGH_HELICOPTER_MODEL_ID;
    public static ForgeConfigSpec.ConfigValue<String> BREAKTHROUGH_JET_MODEL_ID;
    public static ForgeConfigSpec.ConfigValue<String> BREAKTHROUGH_AA_TRUCK_MODEL_ID;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_JET_MISSILE_COUNT;
    public static ForgeConfigSpec.DoubleValue BREAKTHROUGH_JET_MISSILE_HIT_CHANCE;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_JAVELIN_NPC_COUNT;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_DEFENDER_NPC_COUNT;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_PARADROP_DISTANCE;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_CUTSCENE_TIMEOUT_SECONDS;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_FADE_IN_TICKS;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_AA_FIRE_INTERVAL_TICKS;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_AA_MISSILE_RANGE;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_DEFENDER_MIN_RING_DISTANCE;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_DEFENDER_MAX_RING_DISTANCE;
    public static ForgeConfigSpec.IntValue BREAKTHROUGH_DEFENDER_MIN_SPACING;

    private MatchConfig() {
    }

    public static void init(ForgeConfigSpec.Builder builder) {
        builder.push("match");
        OBJECTIVE_BASE_CAPTURE_RATE = builder
                .comment("Objective progress points per tick for each unit of team advantage.")
                .defineInRange("objectiveBaseCaptureRate", 1, 1, 10);
        OBJECTIVE_MAX_CAPTURE_MULTIPLIER = builder
                .comment("Maximum headcount advantage multiplier applied to objective capture speed.")
                .defineInRange("objectiveMaxCaptureMultiplier", 4, 1, 20);
        builder.push("breakthrough");
        BREAKTHROUGH_ATTACK_SECONDS = builder
                .comment("Breakthrough attack timer duration in seconds.")
                .defineInRange("breakthroughAttackSeconds", 700, 60, 3600);
        BREAKTHROUGH_HELICOPTER_MODEL_ID = builder
                .comment("Entity registry ID used for Breakthrough troop transport.")
                .define("helicopterModelId", "ashvehicle:mh_60m");
        BREAKTHROUGH_JET_MODEL_ID = builder
                .comment("Entity registry ID used for the Breakthrough opening jet.")
                .define("jetModelId", "superbwarfare:a_10a");
        BREAKTHROUGH_AA_TRUCK_MODEL_ID = builder
                .comment("Entity registry ID used for the Breakthrough anti-air vehicle.")
                .define("aaTruckModelId", "superbwarfare:lav_ad");
        BREAKTHROUGH_JET_MISSILE_COUNT = builder
                .comment("Maximum number of missiles for the Breakthrough opening jet.")
                .defineInRange("jetMissileCount", 4, 0, 32);
        BREAKTHROUGH_JET_MISSILE_HIT_CHANCE = builder
                .comment("Configured hit chance for opening-jet missiles.")
                .defineInRange("jetMissileHitChance", 0.65D, 0.0D, 1.0D);
        BREAKTHROUGH_JAVELIN_NPC_COUNT = builder
                .comment("Number of Breakthrough defenders assigned Javelins.")
                .defineInRange("javelinNpcCount", 2, 0, 16);
        BREAKTHROUGH_DEFENDER_NPC_COUNT = builder
                .comment("Total Breakthrough defender NPC count.")
                .defineInRange("defenderNpcCount", 8, 2, 32);
        BREAKTHROUGH_PARADROP_DISTANCE = builder
                .comment("Distance from the bomb site at which transport helicopters release attackers.")
                .defineInRange("paradropDistance", 60, 10, 256);
        BREAKTHROUGH_CUTSCENE_TIMEOUT_SECONDS = builder
                .comment("Maximum duration of the Breakthrough opening cutscene.")
                .defineInRange("cutsceneTimeoutSeconds", 60, 10, 600);
        BREAKTHROUGH_FADE_IN_TICKS = builder
                .comment("Fade-in duration for Breakthrough transitions.")
                .defineInRange("fadeInTicks", 36, 1, 200);
        BREAKTHROUGH_AA_FIRE_INTERVAL_TICKS = builder
                .comment("Cooldown between anti-air vehicle missile launches.")
                .defineInRange("aaFireIntervalTicks", 100, 20, 1200);
        BREAKTHROUGH_AA_MISSILE_RANGE = builder
                .comment("Maximum anti-air missile acquisition range in blocks.")
                .defineInRange("aaMissileRange", 256, 32, 1024);
        BREAKTHROUGH_DEFENDER_MIN_RING_DISTANCE = builder
                .comment("Minimum defender distance from the Breakthrough bomb site.")
                .defineInRange("defenderMinRingDistance", 25, 10, 128);
        BREAKTHROUGH_DEFENDER_MAX_RING_DISTANCE = builder
                .comment("Maximum defender distance from the Breakthrough bomb site.")
                .defineInRange("defenderMaxRingDistance", 70, 20, 256);
        BREAKTHROUGH_DEFENDER_MIN_SPACING = builder
                .comment("Minimum spacing between Breakthrough defender positions.")
                .defineInRange("defenderMinSpacing", 20, 8, 64);
        builder.pop();
        builder.pop();
    }
}
