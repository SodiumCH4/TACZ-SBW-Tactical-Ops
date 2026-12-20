package net.nekoyuni.SimpleEnemyMod.client.map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientMatchState;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientObjectiveState;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientVehiclePaths;
import net.nekoyuni.SimpleEnemyMod.compat.tacmap.PacketFriendlyUnits;
import net.nekoyuni.SimpleEnemyMod.compat.tacmap.TacMapClientState;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketObjectiveState;

import java.util.List;
import java.util.Map;

/**
 * Built-in military map renderer shared by the HUD minimap and the full-screen map.
 * North-up, world coordinates -> view pixels, everything clipped to the view rect.
 */
public final class MilitaryMapRenderer {
    private static final int BG = 0xFF0B100C;
    private static final int BLUE = 0xFF4A9DDB;
    private static final int RED = 0xFFE05A50;
    private static final int GREY = 0xFF9A9A9A;
    private static final int YELLOW = 0xFFFFD34D;
    private static final int VITAL = 0xFFFF4444;
    private static final int PATH_GREEN = 0xFF37E08B;
    private static final int GOLD = 0xFFFFD34D;

    private MilitaryMapRenderer() {}

    public static final class View {
        public final int x, y, w, h;
        public final double centerX, centerZ;
        public final double scale; // pixels per block
        public final boolean fullMap;

        public View(int x, int y, int w, int h, double centerX, double centerZ, double scale, boolean fullMap) {
            this.x = x; this.y = y; this.w = w; this.h = h;
            this.centerX = centerX; this.centerZ = centerZ;
            this.scale = Math.max(0.05, scale);
            this.fullMap = fullMap;
        }

        public int sx(double wx) { return x + w / 2 + (int) Math.round((wx - centerX) * scale); }
        public int sz(double wz) { return y + h / 2 + (int) Math.round((wz - centerZ) * scale); }
        public double worldX(int px) { return centerX + (px - (x + w / 2.0)) / scale; }
        public double worldZ(int py) { return centerZ + (py - (y + h / 2.0)) / scale; }
        public boolean contains(double wx, double wz) {
            return wx >= worldX(x) && wx <= worldX(x + w) && wz >= worldZ(y) && wz <= worldZ(y + h);
        }
        public int left() { return (int) Math.floor(worldX(x)); }
        public int right() { return (int) Math.ceil(worldX(x + w)); }
        public int top() { return (int) Math.floor(worldZ(y)); }
        public int bottom() { return (int) Math.ceil(worldZ(y + h)); }
    }

    public static void render(GuiGraphics graphics, View view, String dimension, boolean showCompass) {
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        Player player = minecraft.player;
        graphics.fill(view.x, view.y, view.x + view.w, view.y + view.h, BG);
        if (player == null) return;

        renderTiles(graphics, view, dimension);
        if (view.fullMap) renderGrid(graphics, view);

        graphics.enableScissor(view.x, view.y, view.x + view.w, view.y + view.h);
        try {
            renderSectorNpcPaths(graphics, view, dimension);
            renderVehiclePaths(graphics, view, dimension, font);
            renderSectors(graphics, view, dimension, font);
            renderSites(graphics, view, dimension, font);
            renderPending(graphics, view, dimension, font);
            renderFriendlies(graphics, view, dimension, font);
            renderPlayerArrow(graphics, view, player);
        } finally {
            graphics.disableScissor();
        }
        // border
        int border = view.fullMap ? 0xFF4A5D43 : 0xFF2E3B2A;
        graphics.fill(view.x, view.y, view.x + view.w, view.y + 1, border);
        graphics.fill(view.x, view.y + view.h - 1, view.x + view.w, view.y + view.h, border);
        graphics.fill(view.x, view.y, view.x + 1, view.y + view.h, border);
        graphics.fill(view.x + view.w - 1, view.y, view.x + view.w, view.y + view.h, border);
        if (showCompass) renderCompass(graphics, view, player, font);
    }

    private static void renderTiles(GuiGraphics graphics, View view, String dimension) {
        int minCX = Math.floorDiv(view.left(), 16);
        int maxCX = Math.floorDiv(view.right(), 16);
        int minCZ = Math.floorDiv(view.top(), 16);
        int maxCZ = Math.floorDiv(view.bottom(), 16);
        int scanned = 0;
        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                ResourceLocation tex = MapTileCache.texture(dimension, cx, cz);
                if (tex == null) {
                    if (scanned < 400) scanned = requestScan(dimension, cx, cz, scanned);
                    continue;
                }
                double wx0 = cx * 16.0, wz0 = cz * 16.0;
                int dx0 = view.sx(wx0), dz0 = view.sz(wz0);
                int dx1 = view.sx(wx0 + 16), dz1 = view.sz(wz0 + 16);
                int destX = Math.max(dx0, view.x), destY = Math.max(dz0, view.y);
                int destX1 = Math.min(dx1, view.x + view.w), destY1 = Math.min(dz1, view.y + view.h);
                if (destX1 <= destX || destY1 <= destY) continue;
                float u = (float) ((destX - dx0) * 16.0 / Math.max(1, dx1 - dx0));
                float v = (float) ((destY - dz0) * 16.0 / Math.max(1, dz1 - dz0));
                float uW = (float) ((destX1 - destX) * 16.0 / Math.max(1, dx1 - dx0));
                float vH = (float) ((destY1 - destY) * 16.0 / Math.max(1, dz1 - dz0));
                graphics.blit(tex, destX, destY, destX1 - destX, destY1 - destY, u, v, Math.max(1, (int) uW), Math.max(1, (int) vH), 16, 16);
            }
        }
    }

    private static int requestScan(String dimension, int cx, int cz, int scanned) {
        // Tiles are scanned centrally by MapTileCache.ensureAround once per client tick.
        return scanned;
    }

    private static void renderGrid(GuiGraphics graphics, View view) {
        int grid = 0x1AFFFFFF;
        int startX = Math.floorDiv(view.left(), 16) * 16;
        for (int wx = startX; wx <= view.right(); wx += 16) {
            int sx = view.sx(wx);
            if (sx >= view.x && sx < view.x + view.w) graphics.fill(sx, view.y, sx + 1, view.y + view.h, grid);
        }
        int startZ = Math.floorDiv(view.top(), 16) * 16;
        for (int wz = startZ; wz <= view.bottom(); wz += 16) {
            int sz = view.sz(wz);
            if (sz >= view.y && sz < view.y + view.h) graphics.fill(view.x, sz, view.x + view.w, sz + 1, grid);
        }
    }

    private static void renderSectorNpcPaths(GuiGraphics graphics, View view, String dimension) {
        for (PacketObjectiveState.Zone zone : ClientObjectiveState.zones()) {
            if (!dimension.equals(zone.dimension())) continue;
            List<BlockPos> path = zone.sectorPaths();
            if (path == null || path.size() < 2) continue;
            for (int i = 0; i < path.size() - 1; i++) {
                BlockPos a = path.get(i), b = path.get(i + 1);
                drawLine(graphics, view, a.getX() + 0.5, a.getZ() + 0.5, b.getX() + 0.5, b.getZ() + 0.5, PATH_GREEN, view.fullMap ? 2 : 1);
            }
            for (BlockPos p : path) {
                if (view.contains(p.getX() + 0.5, p.getZ() + 0.5)) {
                    int sx = view.sx(p.getX() + 0.5), sz = view.sz(p.getZ() + 0.5);
                    graphics.fill(sx - 2, sz - 2, sx + 2, sz + 2, PATH_GREEN);
                }
            }
        }
    }

    private static void renderVehiclePaths(GuiGraphics graphics, View view, String dimension, Font font) {
        for (Map.Entry<String, ClientVehiclePaths.VehiclePathData> entry : ClientVehiclePaths.getPaths().entrySet()) {
            var path = entry.getValue();
            if (path.dimension() == null || !dimension.equals(path.dimension().location().toString())) continue;
            if (path.points() == null || path.points().size() < 2) continue;
            int color = path.team() == MatchManager.Team.ATTACKERS ? RED : BLUE;
            for (int i = 0; i < path.points().size() - 1; i++) {
                BlockPos a = path.points().get(i), b = path.points().get(i + 1);
                drawLine(graphics, view, a.getX() + 0.5, a.getZ() + 0.5, b.getX() + 0.5, b.getZ() + 0.5, color, view.fullMap ? 3 : 2);
            }
            BlockPos first = path.points().get(0);
            if (view.contains(first.getX() + 0.5, first.getZ() + 0.5)) {
                int sx = view.sx(first.getX() + 0.5), sz = view.sz(first.getZ() + 0.5);
                String label = entry.getKey();
                graphics.drawString(font, label, sx + 3, sz + 1, color, true);
            }
        }
    }

    private static void renderSectors(GuiGraphics graphics, View view, String dimension, Font font) {
        int localTeam = ClientMatchState.playerTeam() >= 0 ? ClientMatchState.playerTeam() : TacMapClientState.teamId();
        List<PacketObjectiveState.Zone> zones = ClientObjectiveState.zones();
        for (int i = 0; i < zones.size(); i++) {
            PacketObjectiveState.Zone zone = zones.get(i);
            if (!dimension.equals(zone.dimension())) continue;
            int progress = zone.progress();
            int color;
            if (zone.vital()) {
                color = VITAL;
            } else if (progress == 0) {
                color = GREY;
            } else if (Math.abs(progress) < 100) {
                color = YELLOW;
            } else if (localTeam < 0) {
                color = GREY;
            } else {
                boolean friendly = (progress > 0 && localTeam == MatchManager.Team.ATTACKERS.ordinal())
                        || (progress < 0 && localTeam == MatchManager.Team.DEFENDERS.ordinal());
                color = friendly ? BLUE : RED;
            }
            int x0 = view.sx(zone.minX()), x1 = view.sx(zone.maxX());
            int z0 = view.sz(zone.minZ()), z1 = view.sz(zone.maxZ());
            if (x1 < view.x || x0 > view.x + view.w || z1 < view.y || z0 > view.y + view.h) continue;
            int fx0 = Math.max(x0, view.x), fx1 = Math.min(x1, view.x + view.w);
            int fz0 = Math.max(z0, view.y), fz1 = Math.min(z1, view.y + view.h);
            if (fx1 > fx0 && fz1 > fz0) graphics.fill(fx0, fz0, fx1, fz1, alpha(color, view.fullMap ? 46 : 34));
            boolean active = i == ClientObjectiveState.activeIndex();
            int outline = active ? GOLD : alpha(color, 200);
            int t = active ? 2 : 1;
            if (fx1 > fx0) {
                graphics.fill(fx0, Math.max(fz0, z0), fx1, Math.max(fz0, z0) + t, outline);
                graphics.fill(fx0, Math.min(fz1, z1) - t, fx1, Math.min(fz1, z1), outline);
            }
            if (fz1 > fz0) {
                graphics.fill(Math.max(fx0, x0), fz0, Math.max(fx0, x0) + t, fz1, outline);
                graphics.fill(Math.min(fx1, x1) - t, fz0, Math.min(fx1, x1), fz1, outline);
            }
            String label = zone.label();
            if (zone.vital()) label += " \u26A0 VITAL";
            if (zone.priority() > 0) label += " [" + zone.priority() + "]";
            if (active) label += " " + progress + "%";
            double cx = (zone.minX() + zone.maxX()) / 2.0;
            double cz = (zone.minZ() + zone.maxZ()) / 2.0;
            if (view.contains(cx, cz) && (view.fullMap || active || font.width(label) < Math.abs(x1 - x0))) {
                int sx = view.sx(cx), sz = view.sz(cz);
                graphics.drawCenteredString(font, label, sx, sz - 4, 0xFFFFFFFF);
            }
            if (active && view.fullMap) {
                int barW = Math.max(20, Math.min(120, Math.abs(x1 - x0) - 8));
                int bx = view.sx(cx) - barW / 2;
                int bz = view.sz(zone.minZ()) + 3;
                graphics.fill(bx, bz, bx + barW, bz + 4, 0xD0111111);
                int fill = (int) (barW * Math.abs(progress) / 100.0);
                if (fill > 0) graphics.fill(bx, bz, bx + fill, bz + 4, color);
            }
        }
    }

    private static void renderSites(GuiGraphics graphics, View view, String dimension, Font font) {
        for (PacketObjectiveState.Site site : ClientObjectiveState.sites()) {
            if (!dimension.equals(site.dimension())) continue;
            if (!view.contains(site.centerX() + 0.5, site.centerZ() + 0.5)) continue;
            int sx = view.sx(site.centerX() + 0.5), sz = view.sz(site.centerZ() + 0.5);
            int r = 4;
            graphics.fill(sx - r, sz - 1, sx + r, sz + 1, GOLD);
            graphics.fill(sx - 1, sz - r, sx + 1, sz + r, GOLD);
            graphics.drawString(font, site.label(), sx + r + 3, sz - 4, 0xFFFFE7A8, true);
        }
    }

    private static void renderPending(GuiGraphics graphics, View view, String dimension, Font font) {
        drawPending(graphics, view, ClientObjectiveState.pos1(), "P1", dimension, font);
        drawPending(graphics, view, ClientObjectiveState.pos2(), "P2", dimension, font);
    }

    private static void drawPending(GuiGraphics graphics, View view, PacketObjectiveState.Pending pending,
                                    String label, String dimension, Font font) {
        if (pending == null || !dimension.equals(pending.dimension())) return;
        if (!view.contains(pending.x(), pending.z())) return;
        int sx = view.sx(pending.x()), sz = view.sz(pending.z());
        graphics.fill(sx - 3, sz - 3, sx + 4, sz + 4, 0xFFFFFFFF);
        graphics.fill(sx - 2, sz - 2, sx + 3, sz + 3, 0xFF111111);
        graphics.drawString(font, label, sx + 5, sz - 4, 0xFFFFFFFF, true);
    }

    private static void renderFriendlies(GuiGraphics graphics, View view, String dimension, Font font) {
        for (PacketFriendlyUnits.Entry entry : TacMapClientState.entries()) {
            if (!dimension.equals(entry.dimension())) continue;
            if (!view.contains(entry.x() + 0.5, entry.z() + 0.5)) continue;
            int sx = view.sx(entry.x() + 0.5), sz = view.sz(entry.z() + 0.5);
            String kind = switch (entry.kind()) {
                case "npc" -> "N";
                case "player" -> "P";
                case "tank" -> "T";
                case "apc" -> "APC";
                case "helicopter" -> "H";
                case "jeep" -> "J";
                case "aircraft" -> "A";
                case "boat" -> "B";
                case "sniper" -> "SN";
                case "anti_tank" -> "AT";
                case "anti_air" -> "AA";
                default -> "V";
            };
            boolean player = entry.kind().equals("player");
            int color = player ? 0xFF83C7FF : 0xFF37E08B;
            int w = Math.max(6, font.width(kind) + (view.fullMap ? 4 : 2));
            int h = view.fullMap ? 9 : 7;
            graphics.fill(sx - w / 2, sz - h / 2, sx - w / 2 + w, sz - h / 2 + h, 0xCC0B100C);
            graphics.fill(sx - w / 2, sz - h / 2, sx - w / 2 + w, sz - h / 2 + 1, color);
            graphics.drawCenteredString(font, kind, sx, sz - 3, 0xFFFFFFFF);
            if (view.fullMap && player) {
                graphics.drawString(font, entry.healthPercent() + "%", sx + w / 2 + 2, sz - 3, 0xFFDDF1FF, true);
            }
        }
    }

    private static void renderPlayerArrow(GuiGraphics graphics, View view, Player player) {
        if (!view.contains(player.getX(), player.getZ())) return;
        int sx = view.sx(player.getX()), sy = view.sz(player.getZ());
        double yawRad = Math.toRadians(player.getYRot());
        double fx = -Math.sin(yawRad), fz = Math.cos(yawRad);
        double angle = Math.atan2(fx, -fz);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(sx, sy, 0);
        pose.mulPose(Axis.ZP.rotation((float) angle));
        int c = 0xFFFFFFFF;
        graphics.fill(-1, -7, 2, 0, c);      // tip/shaft
        graphics.fill(-1, -2, 2, 4, c);      // shaft
        graphics.fill(-5, 2, -1, 4, c);      // left wing
        graphics.fill(2, 2, 6, 4, c);        // right wing
        pose.popPose();
    }

    private static void renderCompass(GuiGraphics graphics, View view, Player player, Font font) {
        double yawRad = Math.toRadians(player.getYRot());
        String[] dirs = {"N", "E", "S", "W"};
        // world directions: N=-Z, E=+X, S=+Z, W=-X. Screen (north-up): N up, E right.
        double[][] vec = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        int cx = view.x + view.w / 2, cy = view.y + view.h / 2;
        int r = Math.max(10, Math.min(view.w, view.h) / 2 - 9);
        for (int i = 0; i < 4; i++) {
            // rotate compass points by player yaw so N stays up is inherent in north-up map;
            // labels are placed at fixed world directions.
            int px = cx + (int) Math.round(vec[i][0] * r);
            int py = cy + (int) Math.round(vec[i][1] * r);
            graphics.drawCenteredString(font, dirs[i], px, py - 4, i == 0 ? 0xFFFF5555 : 0xFFFFFFFF);
        }
        // facing tick
        double fx = -Math.sin(yawRad), fz = Math.cos(yawRad);
        int tx = cx + (int) Math.round(fx * (r - 4));
        int ty = cy + (int) Math.round(fz * (r - 4));
        graphics.fill(tx - 1, ty - 1, tx + 2, ty + 2, GOLD);
    }

    static void drawLine(GuiGraphics graphics, View view, double wx0, double wz0, double wx1, double wz1, int color, int thickness) {
        int x0 = view.sx(wx0), y0 = view.sz(wz0), x1 = view.sx(wx1), y1 = view.sz(wz1);
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(x1 - x0, y1 - y0)));
        int t = Math.max(1, thickness);
        for (int i = 0; i <= steps; i++) {
            int px = x0 + (x1 - x0) * i / steps;
            int py = y0 + (y1 - y0) * i / steps;
            if (px < view.x - t || px > view.x + view.w + t || py < view.y - t || py > view.y + view.h + t) continue;
            graphics.fill(px - t / 2, py - t / 2, px - t / 2 + t, py - t / 2 + t, color);
        }
    }

    private static int alpha(int color, int a) {
        return (a << 24) | (color & 0xFFFFFF);
    }
}
