package net.nekoyuni.SimpleEnemyMod.client.map;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.nekoyuni.SimpleEnemyMod.client.input.KeyBindings;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientMatchState;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientObjectiveState;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketObjectiveState;
import org.joml.Vector3f;

/**
 * LAGFIX-10: Renders large, through-wall MW4-style objective and bomb-site HUD markers,
 * toggled with the Objective Markers key (default J).
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT)
public final class ObjectiveWaypointRenderer {
    private static boolean showWaypoints = true;

    private ObjectiveWaypointRenderer() {}

    public static void toggleWaypoints() {
        showWaypoints = !showWaypoints;
    }

    public static boolean isShowingWaypoints() {
        return showWaypoints;
    }

    @SubscribeEvent
    public static void onRenderGuiOverlay(RenderGuiOverlayEvent.Post event) {
        if (!showWaypoints || event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui) return;
        if (ClientMatchState.mode() == 0 && ClientObjectiveState.setupMarkers().isEmpty()) return;

        String playerDim = mc.level.dimension().location().toString();
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 camPos = camera.getPosition();
        Vector3f look = camera.getLookVector();
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();

        int screenW = event.getWindow().getGuiScaledWidth();
        int screenH = event.getWindow().getGuiScaledHeight();
        double fovRad = Math.toRadians(mc.options.fov().get());
        double tanHalfFovY = Math.tan(fovRad * 0.5D);
        double aspect = (double) screenW / Math.max(1, screenH);
        double tanHalfFovX = tanHalfFovY * aspect;

        GuiGraphics gui = event.getGuiGraphics();
        Font font = mc.font;

        // Render S&D bomb sites
        boolean nearBombSite = false;
        for (PacketObjectiveState.Site site : ClientObjectiveState.sites()) {
            if (ClientMatchState.mode() == 0 || ClientMatchState.mode() == 4) continue;
            if (!playerDim.equals(site.dimension())) continue;
            int sx = site.centerX();
            int sz = site.centerZ();
            double sy = site.centerY() != 0
                    ? site.centerY() + 2.0D
                    : (mc.level.hasChunk(sx >> 4, sz >> 4)
                    ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sx, sz) + 2.0D
                    : mc.player.getY() + 2.0D);
            Vec3 worldPos = new Vec3(sx + 0.5D, sy, sz + 0.5D);
            if (mc.player.position().distanceToSqr(sx + 0.5D, mc.player.getY(), sz + 0.5D) <= 36.0D) {
                nearBombSite = true;
            }
            int color = 0xFFFFAA00;
            String tag = site.label();
            String header = "BOMB " + tag;
            renderWaypoint(gui, font, worldPos, camPos, look, left, up,
                    screenW, screenH, tanHalfFovX, tanHalfFovY, header, tag, color);
        }

        for (PacketObjectiveState.SetupMarker marker : ClientObjectiveState.setupMarkers()) {
            if (!playerDim.equals(marker.dimension())) continue;
            Vec3 worldPos = new Vec3(marker.x(), marker.y() + 2.0D, marker.z());
            int color = marker.label().contains("AA") ? 0xFFFF5555
                    : marker.label().contains("DEF") ? 0xFFFFD54F
                    : marker.label().contains("JET") ? 0xFFCC88FF : 0xFF55DDFF;
            String header = marker.radius() > 0.0D
                    ? marker.label() + " R " + Math.round(marker.radius()) : marker.label();
            renderWaypoint(gui, font, worldPos, camPos, look, left, up,
                    screenW, screenH, tanHalfFovX, tanHalfFovY, header, marker.label(), color);
        }

        if (nearBombSite && ClientMatchState.mode() == 3) {
            String keyName = KeyBindings.BOMB_ACTION_KEY.getTranslatedKeyMessage().getString().toUpperCase();
            String prompt = "[" + keyName + "] PLANT / DEFUSE BOMB";
            int pw = font.width(prompt);
            gui.drawString(font, prompt, (screenW - pw) / 2, screenH - 68, 0xFFFFDD44, true);
        }

        // Render Objective sectors
        int activeIdx = ClientObjectiveState.activeIndex();
        var zones = ClientObjectiveState.zones();
        for (int i = 0; i < zones.size(); i++) {
            if (ClientMatchState.mode() == 0) continue;
            PacketObjectiveState.Zone zone = zones.get(i);
            if (!playerDim.equals(zone.dimension())) continue;
            double zx = (zone.minX() + zone.maxX()) * 0.5D;
            double zz = (zone.minZ() + zone.maxZ()) * 0.5D;
            int ix = (int) Math.floor(zx);
            int iz = (int) Math.floor(zz);
            double zy = zone.y() != 0.0D
                    ? zone.y() + 3.0D
                    : (mc.level.hasChunk(ix >> 4, iz >> 4)
                    ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ix, iz) + 3.0D
                    : mc.player.getY() + 2.5D);
            Vec3 worldPos = new Vec3(zx, zy, zz);
            boolean isActive = (i == activeIdx);
            int color = isActive ? 0xFF33AAFF : 0xFF8899AA;
            String tag = zone.label();
            String header = isActive ? "OBJECTIVE" : "SECTOR";
            renderWaypoint(gui, font, worldPos, camPos, look, left, up,
                    screenW, screenH, tanHalfFovX, tanHalfFovY, header, tag, color);
        }
    }

    private static void renderWaypoint(
            GuiGraphics gui, Font font, Vec3 worldPos, Vec3 camPos,
            Vector3f look, Vector3f left, Vector3f up,
            int screenW, int screenH, double tanHalfFovX, double tanHalfFovY,
            String header, String badge, int color) {

        Vec3 delta = worldPos.subtract(camPos);
        double dist = delta.length();
        double forward = delta.x * look.x + delta.y * look.y + delta.z * look.z;
        if (forward <= 0.2D) return; // Behind camera

        double rightCoord = -(delta.x * left.x + delta.y * left.y + delta.z * left.z);
        double upCoord = delta.x * up.x + delta.y * up.y + delta.z * up.z;

        double ndcX = rightCoord / (forward * tanHalfFovX);
        double ndcY = upCoord / (forward * tanHalfFovY);

        int sx = (int) ((ndcX * 0.5D + 0.5D) * screenW);
        int sy = (int) ((0.5D - ndcY * 0.5D) * screenH);

        // Clamp to screen edges so off-screen objectives stay visible
        int margin = 24;
        sx = Math.max(margin, Math.min(screenW - margin, sx));
        sy = Math.max(margin, Math.min(screenH - margin, sy));

        PoseStack pose = gui.pose();
        pose.pushPose();
        pose.translate(sx, sy, 0);

        // Header text above badge
        int headerW = font.width(header);
        gui.drawString(font, header, -headerW / 2, -20, 0xFFFFFFFF, true);

        // Badge box
        int boxSize = 16;
        gui.fill(-boxSize / 2, -boxSize / 2, boxSize / 2, boxSize / 2, 0xAA000000);
        gui.fill(-boxSize / 2, -boxSize / 2, boxSize / 2, -boxSize / 2 + 2, color);
        gui.fill(-boxSize / 2, boxSize / 2 - 2, boxSize / 2, boxSize / 2, color);
        gui.fill(-boxSize / 2, -boxSize / 2, -boxSize / 2 + 2, boxSize / 2, color);
        gui.fill(boxSize / 2 - 2, -boxSize / 2, boxSize / 2, boxSize / 2, color);

        String shortBadge = badge.length() > 2 ? badge.substring(0, 2) : badge;
        int badgeW = font.width(shortBadge);
        gui.drawString(font, shortBadge, -badgeW / 2, -4, color, true);

        // Distance below badge
        String distText = Math.round(dist) + "m";
        int distW = font.width(distText);
        gui.drawString(font, distText, -distW / 2, 11, 0xFFDDDDDD, true);

        pose.popPose();
    }
}
