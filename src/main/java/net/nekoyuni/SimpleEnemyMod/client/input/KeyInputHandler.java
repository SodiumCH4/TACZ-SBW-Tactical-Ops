package net.nekoyuni.SimpleEnemyMod.client.input;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.nekoyuni.SimpleEnemyMod.client.gui.screens.CommanderMenuScreen;
import net.nekoyuni.SimpleEnemyMod.client.gui.screens.MilitaryMapScreen;
import net.nekoyuni.SimpleEnemyMod.client.map.MinimapHudRenderer;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientMatchState;
import net.nekoyuni.SimpleEnemyMod.event.client.ObjectiveSquareRenderer;
import net.nekoyuni.SimpleEnemyMod.network.ModNetworking;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketStartBombInteraction;

@Mod.EventBusSubscriber(modid = "simpleenemymod", value = Dist.CLIENT)
public class KeyInputHandler {

    @SubscribeEvent
    public static void onKeyInput(InputEvent.Key event) {

        if (KeyBindings.MAP_KEY.consumeClick() && Minecraft.getInstance().player != null) {
            if (Minecraft.getInstance().screen instanceof MilitaryMapScreen) {
                Minecraft.getInstance().setScreen(null);
            } else {
                Minecraft.getInstance().setScreen(new MilitaryMapScreen());
            }
        }
        if (KeyBindings.MINIMAP_TOGGLE_KEY.consumeClick() && Minecraft.getInstance().player != null) {
            MinimapHudRenderer.toggle();
        }
        if (KeyBindings.MINIMAP_ZOOM_IN_KEY.consumeClick()) {
            MinimapHudRenderer.zoomIn();
        }
        if (KeyBindings.MINIMAP_ZOOM_OUT_KEY.consumeClick()) {
            MinimapHudRenderer.zoomOut();
        }
        if (KeyBindings.MINIMAP_SIZE_DOWN_KEY.consumeClick()) {
            MinimapHudRenderer.smaller();
        }
        if (KeyBindings.MINIMAP_SIZE_UP_KEY.consumeClick()) {
            MinimapHudRenderer.larger();
        }
        if (KeyBindings.OBJECTIVE_MARKERS_KEY.consumeClick() && Minecraft.getInstance().player != null) {
            ObjectiveSquareRenderer.toggleMarkers();
            // LAGFIX-10: Also toggle through-wall HUD objective/bomb waypoints.
            net.nekoyuni.SimpleEnemyMod.client.map.ObjectiveWaypointRenderer.toggleWaypoints();
        }

        if (KeyBindings.COMMANDER_MENU_KEY.consumeClick()) {

             if (net.minecraft.client.gui.screens.Screen.hasControlDown()) {
                 Minecraft.getInstance().setScreen(new CommanderMenuScreen());
             }

             if (KeyBindings.BOMB_ACTION_KEY.consumeClick()
                     && (ClientMatchState.mode() == 3 || ClientMatchState.mode() == 4)
                     && Minecraft.getInstance().player != null) {
                 ModNetworking.sendToServer(new PacketStartBombInteraction());
             }
        }
    }
}
