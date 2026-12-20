package net.nekoyuni.SimpleEnemyMod.client.system;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketBreakthroughCutscene;

public final class BreakthroughCutsceneOverlay {
    private static byte stage = PacketBreakthroughCutscene.CLEAR;
    private static long startedAtNanos;
    private static int durationTicks;
    private static int titleHoldTicks;

    private BreakthroughCutsceneOverlay() {
    }

    public static void update(PacketBreakthroughCutscene packet) {
        stage = packet.stage();
        durationTicks = Math.max(1, packet.durationTicks());
        titleHoldTicks = Math.max(0, packet.titleHoldTicks());
        startedAtNanos = System.nanoTime();
    }

    public static boolean isActive() {
        return stage != PacketBreakthroughCutscene.CLEAR;
    }

    public static void render(GuiGraphics graphics, int screenWidth, int screenHeight) {
        if (stage == PacketBreakthroughCutscene.CLEAR) return;
        long elapsedMillis = Math.max(0L, (System.nanoTime() - startedAtNanos) / 1_000_000L);
        long fadeMillis = durationTicks * 50L;
        long holdMillis = titleHoldTicks * 50L;
        float progress = Mth.clamp(elapsedMillis / (float) fadeMillis, 0.0F, 1.0F);
        float blackAlpha;
        float titleAlpha = 0.0F;
        if (stage == PacketBreakthroughCutscene.FADE_TO_BLACK) {
            blackAlpha = progress;
        } else if (stage == PacketBreakthroughCutscene.CUTSCENE) {
            blackAlpha = 1.0F - progress;
            titleAlpha = progress;
        } else if (stage == PacketBreakthroughCutscene.FADE_IN) {
            blackAlpha = 1.0F - progress;
            if (titleHoldTicks > 0) {
                titleAlpha = elapsedMillis <= fadeMillis
                        ? progress
                        : elapsedMillis <= fadeMillis + holdMillis ? 1.0F : 0.0F;
                if (elapsedMillis > fadeMillis) blackAlpha = 0.0F;
            }
            if (elapsedMillis > fadeMillis + holdMillis) {
                stage = PacketBreakthroughCutscene.CLEAR;
                return;
            }
        } else {
            stage = PacketBreakthroughCutscene.CLEAR;
            return;
        }

        int black = Mth.clamp(Math.round(blackAlpha * 255.0F), 0, 255) << 24;
        if (blackAlpha > 0.0F) graphics.fill(0, 0, screenWidth, screenHeight, black);
        if (titleAlpha > 0.0F) {
            int alpha = Mth.clamp(Math.round(titleAlpha * 255.0F), 0, 255) << 24;
            int panelAlpha = Mth.clamp(Math.round(titleAlpha * 160.0F), 0, 160) << 24;
            boolean liveCutscene = stage == PacketBreakthroughCutscene.CUTSCENE;
            String title = liveCutscene ? "AIR RAID  |  A-10 STRIKE INBOUND" : "OPERATION BREAKTHROUGH";
            int textWidth = Minecraft.getInstance().font.width(title);
            int textY = liveCutscene ? 18 : screenHeight / 2 - 12;
            int panelTop = liveCutscene ? 8 : screenHeight / 2 - 18;
            graphics.fill(screenWidth / 2 - textWidth / 2 - 12, panelTop,
                    screenWidth / 2 + textWidth / 2 + 12, panelTop + 22,
                    panelAlpha | 0x00101018);
            graphics.drawCenteredString(Minecraft.getInstance().font,
                    Component.literal(title),
                    screenWidth / 2, textY, alpha | 0x00FFFFFF);
        }
    }
}
