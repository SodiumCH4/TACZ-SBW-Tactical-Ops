package net.nekoyuni.SimpleEnemyMod.compat.tacmap;

import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;
import net.nekoyuni.SimpleEnemyMod.client.map.MapTileCache;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientMatchState;

import java.util.Objects;

@Mod.EventBusSubscriber(modid = SimpleEnemyMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE,
        value = Dist.CLIENT)
public final class TacMapClientEvents {
    private static String lastDimension;

    private TacMapClientEvents() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        String dimension = minecraft.level == null ? null
                : minecraft.level.dimension().location().toString();
        if (lastDimension != null && dimension != null && !Objects.equals(lastDimension, dimension)) {
            TacMapClientState.clearForDimensionChange();
        }
        lastDimension = dimension;

        if (minecraft.player != null && (minecraft.player.isSpectator()
                || minecraft.getCameraEntity() != minecraft.player || ClientMatchState.spectating()
                || ClientMatchState.mode() != 0 && !ClientMatchState.matchTeamAssigned())) {
            TacMapClientState.clearForSpectator();
        }
    }

    @SubscribeEvent
    public static void onDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        TacMapClientState.clear();
        MapTileCache.clear();
        lastDimension = null;
    }
}
