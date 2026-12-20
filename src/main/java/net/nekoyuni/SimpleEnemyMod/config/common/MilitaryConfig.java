package net.nekoyuni.SimpleEnemyMod.config.common;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;
import net.nekoyuni.SimpleEnemyMod.config.CommonConfig;

@Mod.EventBusSubscriber(modid = SimpleEnemyMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MilitaryConfig {
    public static ForgeConfigSpec.BooleanValue ENABLE_DESTRUCTIVE_WEAPONS;
    public static ForgeConfigSpec.BooleanValue ENABLE_ANTI_MINE;
    public static ForgeConfigSpec.BooleanValue ENABLE_MINIMAP_INTEGRATION;
    public static ForgeConfigSpec.IntValue DEFENDER_SNIPER_COUNT;
    public static ForgeConfigSpec.IntValue DEFENDER_JAVELIN_COUNT;
    public static ForgeConfigSpec.IntValue ATTACKER_HELI_PRIORITY_RANGE;
    public static ForgeConfigSpec.BooleanValue ENABLE_SMART_TANK_DRIVER;
    public static ForgeConfigSpec.BooleanValue ENABLE_ADMIN_VEHICLE_PATHS;
    public static ForgeConfigSpec.DoubleValue SNIPER_HIGH_GROUND_RANGE;
    public static ForgeConfigSpec.DoubleValue JAVELIN_ENGAGE_RANGE;
    public static ForgeConfigSpec.DoubleValue ANTI_AIR_ENGAGE_RANGE;

    public static void init(ForgeConfigSpec.Builder builder) {
        builder.push("military");

        ENABLE_DESTRUCTIVE_WEAPONS = builder
                .comment("Enable block destruction from missiles and heavy weapons")
                .define("enableDestructiveWeapons", false);

        ENABLE_ANTI_MINE = builder
                .comment("Enable anti-mine system for vehicles (requires command permission)")
                .define("enableAntiMine", true);

        ENABLE_MINIMAP_INTEGRATION = builder
                .comment("Enable tactical minimap integration for vehicle paths and objectives")
                .define("enableMinimapIntegration", true);

        DEFENDER_SNIPER_COUNT = builder
                .comment("Number of defender sniper units (AWP) that spawn per match")
                .defineInRange("defenderSniperCount", 2, 0, 8);

        DEFENDER_JAVELIN_COUNT = builder
                .comment("Number of defender anti-armor units with Javelin missiles")
                .defineInRange("defenderJavelinCount", 4, 0, 8);

        ATTACKER_HELI_PRIORITY_RANGE = builder
                .comment("Priority engagement range for AH-6 attack helicopter targeting")
                .defineInRange("attackerHeliPriorityRange", 200, 50, 500);

        ENABLE_SMART_TANK_DRIVER = builder
                .comment("Enable improved tank driver AI with tactical positioning")
                .define("enableSmartTankDriver", true);

        ENABLE_ADMIN_VEHICLE_PATHS = builder
                .comment("Enable admin vehicle path recording via minimap")
                .define("enableAdminVehiclePaths", true);

        SNIPER_HIGH_GROUND_RANGE = builder
                .comment("Maximum range for snipers to seek high ground near objectives")
                .defineInRange("sniperHighGroundRange", 64.0, 16.0, 256.0);

        JAVELIN_ENGAGE_RANGE = builder
                .comment("Maximum engagement range for Javelin anti-tank missiles")
                .defineInRange("javelinEngageRange", 192.0, 32.0, 512.0);

        ANTI_AIR_ENGAGE_RANGE = builder
                .comment("Maximum engagement range for anti-air missiles")
                .defineInRange("antiAirEngageRange", 256.0, 64.0, 512.0);

        builder.pop();
    }

    @SubscribeEvent
    public static void onLoad(final ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == CommonConfig.SPEC) {
            // Config loaded
        }
    }

    @SubscribeEvent
    public static void onReload(final ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == CommonConfig.SPEC) {
            // Config reloaded
        }
    }

    private MilitaryConfig() {}
}