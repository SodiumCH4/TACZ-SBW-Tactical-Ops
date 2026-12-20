package net.nekoyuni.SimpleEnemyMod.client.map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;
import net.nekoyuni.SimpleEnemyMod.config.common.MilitaryConfig;

/** Compact, resizable tactical HUD minimap. */
@Mod.EventBusSubscriber(modid = SimpleEnemyMod.MODID, value = Dist.CLIENT)
public final class MinimapHudRenderer {
    private static boolean enabled = true;
    private static int rangeBlocks = 96;
    private static int size = 120;

    private MinimapHudRenderer() {}

    public static boolean isEnabled() { return enabled; }
    public static void toggle() { enabled = !enabled; }
    public static void zoomIn() { rangeBlocks = Math.max(32, rangeBlocks - 32); }
    public static void zoomOut() { rangeBlocks = Math.min(512, rangeBlocks + 32); }
    public static void smaller() { size = Math.max(80, size - 20); }
    public static void larger() { size = Math.min(240, size + 20); }
    public static int range() { return rangeBlocks; }
    public static int size() { return size; }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (!enabled) return;
        if (MilitaryConfig.ENABLE_MINIMAP_INTEGRATION != null && !MilitaryConfig.ENABLE_MINIMAP_INTEGRATION.get()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.options.hideGui) return;
        if (minecraft.player.isSpectator() || minecraft.screen != null) return;

        int mapSize = size;
        int x = event.getWindow().getGuiScaledWidth() - mapSize - 10;
        int y = 10;
        double scale = mapSize / (double) rangeBlocks;
        int pcx = minecraft.player.blockPosition().getX() >> 4;
        int pcz = minecraft.player.blockPosition().getZ() >> 4;
        int radiusChunks = (int) Math.ceil(rangeBlocks / 32.0D) + 1;
        MapTileCache.ensureAround(minecraft.level, pcx, pcz, radiusChunks);

        GuiGraphics graphics = event.getGuiGraphics();
        graphics.fill(x - 1, y - 1, x + mapSize + 1, y + 13, 0xD00B100C);
        String header = "TACTICAL  " + rangeBlocks + "m  " + mapSize + "px";
        graphics.drawString(minecraft.font, header, x + 4, y + 2, 0xFF9BE28A, true);
        MilitaryMapRenderer.View view = new MilitaryMapRenderer.View(
                x, y + 13, mapSize, mapSize, minecraft.player.getX(), minecraft.player.getZ(), scale, false);
        MilitaryMapRenderer.render(graphics, view, minecraft.level.dimension().location().toString(), true);
    }
}
