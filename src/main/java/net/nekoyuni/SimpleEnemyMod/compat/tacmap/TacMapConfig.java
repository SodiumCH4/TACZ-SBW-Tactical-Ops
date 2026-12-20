package net.nekoyuni.SimpleEnemyMod.compat.tacmap;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

public final class TacMapConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.BooleanValue REVEAL_ENEMY_VEHICLES;
    private static final ForgeConfigSpec SPEC;
    private static boolean registered;

    static {
        BUILDER.push("tacmap");
        REVEAL_ENEMY_VEHICLES = BUILDER
                .comment("Reserved option. Opposing-team vehicle positions are never transmitted.")
                .define("revealEnemyVehicles", false);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    private TacMapConfig() {
    }

    public static void register() {
        if (!registered) {
            ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SPEC, "simpleenemymod-tacmap.toml");
            registered = true;
        }
    }
}
