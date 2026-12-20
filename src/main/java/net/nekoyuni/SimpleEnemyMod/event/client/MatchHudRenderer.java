package net.nekoyuni.SimpleEnemyMod.event.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientMatchState;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientObjectiveState;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketObjectiveState;

import java.util.Comparator;

@Mod.EventBusSubscriber(modid = SimpleEnemyMod.MODID, value = Dist.CLIENT)
public final class MatchHudRenderer {
    private MatchHudRenderer() {
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) return;
        if (minecraft.options.hideGui) return;
        int mode = ClientMatchState.mode();
        if (mode == 0 && ClientMatchState.winner() < 0) return;

        String text = mode == 1
                ? "TDM  " + ClientMatchState.attackers() + " - " + ClientMatchState.defenders()
                : mode == 2 ? "Tickets " + ClientMatchState.tickets() + "  |  Sector " + ClientMatchState.sector()
                : mode == 3 ? ClientMatchState.sector()
                : mode == 4 ? breakthroughText() : "";
        if (mode == 2 && ClientMatchState.captureGoal() > 0) {
            text += "  |  Capture " + ClientMatchState.captureProgress() + "/" + ClientMatchState.captureGoal();
        }

        if (mode == 3) {
            String round = "ROUND " + ClientMatchState.round() + "/5";
            event.getGuiGraphics().drawString(minecraft.font, Component.literal(round),
                    event.getWindow().getGuiScaledWidth() / 2 - minecraft.font.width(round) / 2,
                    8, 0xFFFFD54F, true);
        }
        if (!text.isEmpty()) {
            boolean bombCountdown = mode == 3 && text.startsWith("S&D BOMB ");
            event.getGuiGraphics().drawString(minecraft.font, Component.literal(text),
                    event.getWindow().getGuiScaledWidth() / 2 - minecraft.font.width(text) / 2,
                    mode == 3 ? 20 : 8, bombCountdown ? 0xFFFF5555 : 0xFFFFFFFF, true);
        }
        if (mode == 3) {
            String rounds = "Rounds  |  Attackers: " + ClientMatchState.attackers()
                    + "  -  Defenders: " + ClientMatchState.defenders();
            event.getGuiGraphics().drawString(minecraft.font, Component.literal(rounds),
                    event.getWindow().getGuiScaledWidth() / 2 - minecraft.font.width(rounds) / 2,
                    32, 0xFFFFD54F, true);
            String alive = ClientMatchState.aliveAttackers() + " attackers alive  |  "
                    + ClientMatchState.aliveDefenders() + " defenders alive";
            event.getGuiGraphics().drawString(minecraft.font, Component.literal(alive),
                    event.getWindow().getGuiScaledWidth() / 2 - minecraft.font.width(alive) / 2,
                    44, 0xFFFFFFFF, true);
        }
        if (mode == 2 && ClientMatchState.playerTeam() >= 0) {
            drawLocalSectorBar(event, minecraft);
        }

        if (ClientMatchState.winner() >= 0) {
            String result = "Winner: " + (ClientMatchState.winner() == 0 ? "Attackers" : "Defenders");
            event.getGuiGraphics().drawString(minecraft.font, Component.literal(result),
                    event.getWindow().getGuiScaledWidth() / 2 - minecraft.font.width(result) / 2, 24,
                    0xFFFFD54F, true);
        }
    }

    private static String breakthroughText() {
        int seconds = ClientMatchState.breakthroughSeconds();
        String time = seconds > 0
                ? String.format("%02d:%02d", seconds / 60, seconds % 60) : "WAITING FOR LANDING";
        return "BREAKTHROUGH  |  " + ClientMatchState.sector() + "  |  " + time;
    }

    public static int objectiveColor(int progress, int playerTeam) {
        if (progress == 0) return 0xFF808080;
        boolean friendly = (progress > 0 && playerTeam == 0) || (progress < 0 && playerTeam == 1);
        int target = friendly ? 0xFF1769D2 : 0xFFD52B2B;
        float weight = Math.min(1.0F, Math.abs(progress) / 100.0F);
        int red = (int) (0x80 * (1.0F - weight) + ((target >> 16) & 0xFF) * weight);
        int green = (int) (0x80 * (1.0F - weight) + ((target >> 8) & 0xFF) * weight);
        int blue = (int) (0x80 * (1.0F - weight) + (target & 0xFF) * weight);
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    private static void drawLocalSectorBar(RenderGuiEvent.Post event, Minecraft minecraft) {
        double x = minecraft.player.getX();
        double z = minecraft.player.getZ();
        String dimension = minecraft.level.dimension().location().toString();
        PacketObjectiveState.Zone zone = ClientObjectiveState.zones().stream()
                .filter(candidate -> dimension.equals(candidate.dimension())
                        && x >= candidate.minX() && x <= candidate.maxX()
                        && z >= candidate.minZ() && z <= candidate.maxZ())
                .min(Comparator.comparingDouble(candidate -> {
                    double dx = x - (candidate.minX() + candidate.maxX()) * 0.5D;
                    double dz = z - (candidate.minZ() + candidate.maxZ()) * 0.5D;
                    return dx * dx + dz * dz;
                }))
                .orElse(null);
        if (zone == null) return;

        int screenWidth = event.getWindow().getGuiScaledWidth();
        int barWidth = Math.min(220, screenWidth - 24);
        if (barWidth < 80) return;
        int centerX = screenWidth / 2;
        int left = centerX - barWidth / 2;
        int barTop = 38;
        int progressForPlayer = zone.progress() * (ClientMatchState.playerTeam() == 0 ? 1 : -1);
        int fillWidth = Math.round((barWidth / 2.0F - 2.0F) * Math.abs(progressForPlayer) / 100.0F);
        String label = zone.label().isBlank() ? "SECTOR" : zone.label();
        int color = progressForPlayer == 0 ? 0xFF8A8A8A
                : objectiveColor(zone.progress(), ClientMatchState.playerTeam());

        event.getGuiGraphics().drawCenteredString(minecraft.font, Component.literal(label),
                centerX, 24, 0xFFFFFFFF);
        event.getGuiGraphics().fill(left - 2, barTop - 2, left + barWidth + 2, barTop + 10, 0xD0000000);
        event.getGuiGraphics().fill(left, barTop, left + barWidth, barTop + 6, 0xFF353535);
        if (fillWidth > 0) {
            int fillLeft = progressForPlayer > 0 ? centerX : centerX - fillWidth;
            int fillRight = progressForPlayer > 0 ? centerX + fillWidth : centerX;
            event.getGuiGraphics().fill(fillLeft, barTop, fillRight, barTop + 6, color);
        }
        event.getGuiGraphics().fill(centerX - 1, barTop - 1, centerX + 1, barTop + 7, 0xFFFFFFFF);
    }
}
