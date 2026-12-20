package net.nekoyuni.SimpleEnemyMod.client.gui.screens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.nekoyuni.SimpleEnemyMod.client.map.MapTileCache;
import net.nekoyuni.SimpleEnemyMod.client.map.MilitaryMapRenderer;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientObjectiveState;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketObjectiveState;

import java.util.List;

/**
 * Built-in full-screen military map (key M). Drag to pan, wheel to zoom, click to place cursor.
 * Admin buttons send the existing /df commands; path-point buttons act at the map cursor.
 */
public final class MilitaryMapScreen extends Screen {
    private static final int PANEL_W = 178;

    private double centerX, centerZ;
    private double scale = 1.0; // px per block
    private boolean followPlayer = true;
    private boolean dragging;
    private double lastMouseX, lastMouseY;
    private int cursorX, cursorZ;
    private int selectedSector = 0;
    private MatchManager.Team vehicleTeam = MatchManager.Team.ATTACKERS;
    private EditBox pathNameBox;
    private Button sectorButton;
    private Button vitalButton;
    private Button priorityMinusButton;
    private Button priorityPlusButton;
    private Button vehicleTeamButton;

    public MilitaryMapScreen() {
        super(Component.literal("SEM Tactical Map"));
    }

    private int mapX() { return PANEL_W + 6; }
    private int mapY() { return 24; }
    private int mapW() { return Math.max(50, width - PANEL_W - 12); }
    private int mapH() { return Math.max(50, height - mapY() - 26); }

    @Override
    protected void init() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            centerX = minecraft.player.getX();
            centerZ = minecraft.player.getZ();
            cursorX = minecraft.player.blockPosition().getX();
            cursorZ = minecraft.player.blockPosition().getZ();
        }
        scale = Math.max(0.15, Math.min(mapW(), mapH()) / 320.0);

        int x = 6;
        int w = PANEL_W - 12;
        int y = 30;

        sectorButton = addRenderableWidget(Button.builder(Component.literal("Sector: -"), b -> cycleSector())
                .bounds(x, y, w, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("+ NPC Path Point @Cursor"), b -> {
                    String label = selectedLabel();
                    if (label != null) send("df setobjective npcpath add " + label + " " + cursorX + " " + cursorZ);
                }).bounds(x, y, w, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Clear NPC Path"), b -> {
                    String label = selectedLabel();
                    if (label != null) send("df setobjective npcpath clear " + label);
                }).bounds(x, y, w, 20).build());
        y += 22;
        vitalButton = addRenderableWidget(Button.builder(Component.literal("Vital: -"), b -> {
                    PacketObjectiveState.Zone zone = selectedZone();
                    if (zone != null) send("df setobjective vital " + zone.label() + " " + !zone.vital());
                }).bounds(x, y, w, 20).build());
        y += 22;
        priorityMinusButton = addRenderableWidget(Button.builder(Component.literal("Priority -"), b -> changePriority(-1))
                .bounds(x, y, w / 2 - 2, 20).build());
        priorityPlusButton = addRenderableWidget(Button.builder(Component.literal("Priority +"), b -> changePriority(1))
                .bounds(x + w / 2 + 2, y, w / 2 - 2, 20).build());
        y += 24;
        addRenderableWidget(Button.builder(Component.literal("Set Sector Pos1 @Cursor"), b ->
                send("df sector pos1 " + cursorX + " " + cursorZ)).bounds(x, y, w, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Set Sector Pos2 @Cursor"), b ->
                send("df sector pos2 " + cursorX + " " + cursorZ)).bounds(x, y, w, 20).build());
        y += 26;

        vehicleTeamButton = addRenderableWidget(Button.builder(Component.literal("Vehicle Team: Attackers"), b -> {
                    vehicleTeam = vehicleTeam == MatchManager.Team.ATTACKERS
                            ? MatchManager.Team.DEFENDERS : MatchManager.Team.ATTACKERS;
                    refreshButtons();
                }).bounds(x, y, w, 20).build());
        y += 22;
        pathNameBox = new EditBox(font, x, y, w, 20, Component.literal("Vehicle path name"));
        pathNameBox.setValue("route1");
        pathNameBox.setMaxLength(32);
        addRenderableWidget(pathNameBox);
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Start Vehicle Recording"), b ->
                send("df vehiclepath start " + vehicleTeam.name().toLowerCase(java.util.Locale.ROOT) + " " + pathName())).bounds(x, y, w, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("+ Vehicle Point @Cursor"), b ->
                send("df vehiclepath addpoint " + cursorX + " " + cursorZ)).bounds(x, y, w, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Stop & Save Vehicle Path"), b ->
                send("df vehiclepath stop")).bounds(x, y, w, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Remove Vehicle Path"), b ->
                send("df vehiclepath remove " + vehicleTeam.name().toLowerCase(java.util.Locale.ROOT) + " " + pathName())).bounds(x, y, w, 20).build());
        y += 26;
        addRenderableWidget(Button.builder(Component.literal("Zoom +"), b -> zoom(1.25)).bounds(x, y, w / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Zoom -"), b -> zoom(0.8)).bounds(x + w / 2 + 2, y, w / 2 - 2, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Center on Player"), b -> {
                    followPlayer = true;
                    centerOnPlayer();
                }).bounds(x, y, w, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Close (M)"), b -> onClose()).bounds(x, y, w, 20).build());
        refreshButtons();
    }

    private void centerOnPlayer() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            centerX = minecraft.player.getX();
            centerZ = minecraft.player.getZ();
        }
    }

    private void zoom(double factor) {
        scale = Math.max(0.05, Math.min(8.0, scale * factor));
    }

    private void cycleSector() {
        List<PacketObjectiveState.Zone> zones = ClientObjectiveState.zones();
        if (zones.isEmpty()) return;
        selectedSector = (selectedSector + 1) % zones.size();
        PacketObjectiveState.Zone zone = zones.get(selectedSector);
        centerX = (zone.minX() + zone.maxX()) / 2.0;
        centerZ = (zone.minZ() + zone.maxZ()) / 2.0;
        followPlayer = false;
        refreshButtons();
    }

    private PacketObjectiveState.Zone selectedZone() {
        List<PacketObjectiveState.Zone> zones = ClientObjectiveState.zones();
        if (zones.isEmpty()) return null;
        if (selectedSector < 0 || selectedSector >= zones.size()) selectedSector = 0;
        return zones.get(selectedSector);
    }

    private String selectedLabel() {
        PacketObjectiveState.Zone zone = selectedZone();
        return zone == null ? null : zone.label();
    }

    private void changePriority(int delta) {
        PacketObjectiveState.Zone zone = selectedZone();
        if (zone == null) return;
        int next = Math.max(0, Math.min(10, zone.priority() + delta));
        send("df setobjective priority " + zone.label() + " " + next);
    }

    private String pathName() {
        String value = pathNameBox == null ? "route1" : pathNameBox.getValue().trim();
        if (!value.matches("[A-Za-z0-9_-]{1,32}")) return "route1";
        return value;
    }

    private void refreshButtons() {
        PacketObjectiveState.Zone zone = selectedZone();
        if (sectorButton != null) {
            sectorButton.setMessage(Component.literal("Sector: " + (zone == null ? "-" : zone.label())));
        }
        if (vitalButton != null) {
            vitalButton.setMessage(Component.literal("Vital: " + (zone == null ? "-" : String.valueOf(zone.vital()))));
        }
        if (vehicleTeamButton != null) {
            vehicleTeamButton.setMessage(Component.literal("Vehicle Team: "
                    + (vehicleTeam == MatchManager.Team.ATTACKERS ? "Attackers" : "Defenders")));
        }
    }

    private void send(String command) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null && minecraft.player != null && minecraft.player.connection != null) {
            minecraft.player.connection.sendCommand(command);
        }
    }

    private MilitaryMapRenderer.View view() {
        return new MilitaryMapRenderer.View(mapX(), mapY(), mapW(), mapH(), centerX, centerZ, scale, true);
    }

    @Override
    public void tick() {
        super.tick();
        Minecraft minecraft = Minecraft.getInstance();
        if (followPlayer && minecraft != null && minecraft.player != null && !dragging) {
            centerOnPlayer();
        }
        if (minecraft != null && minecraft.level != null && minecraft.player != null) {
            MilitaryMapRenderer.View v = view();
            int pcx = ((int) centerX) >> 4;
            int pcz = ((int) centerZ) >> 4;
            int radius = (int) Math.ceil(Math.max(mapW(), mapH()) / scale / 32.0) + 1;
            radius = Math.min(radius, 48);
            MapTileCache.ensureAround(minecraft.level, pcx, pcz, radius);
        }
        refreshButtons();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && mouseX >= mapX() && mouseX < mapX() + mapW() && mouseY >= mapY() && mouseY < mapY() + mapH()) {
            dragging = true;
            followPlayer = false;
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            MilitaryMapRenderer.View v = view();
            cursorX = (int) Math.floor(v.worldX((int) mouseX));
            cursorZ = (int) Math.floor(v.worldZ((int) mouseY));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging && button == 0) {
            centerX -= dragX / scale;
            centerZ -= dragY / scale;
            MilitaryMapRenderer.View v = view();
            cursorX = (int) Math.floor(v.worldX((int) mouseX));
            cursorZ = (int) Math.floor(v.worldZ((int) mouseY));
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        MilitaryMapRenderer.View before = view();
        double wx = before.worldX((int) mouseX);
        double wz = before.worldZ((int) mouseY);
        zoom(delta > 0 ? 1.18 : 0.85);
        MilitaryMapRenderer.View after = view();
        // keep the world point under the cursor fixed
        centerX += wx - after.worldX((int) mouseX);
        centerZ += wz - after.worldZ((int) mouseY);
        if (mouseX >= mapX() && mouseX < mapX() + mapW()) followPlayer = false;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (net.minecraft.client.Minecraft.getInstance().options.keyInventory.matches(keyCode, scanCode)) {
            // do not close on inventory key; only Esc / M handled by caller toggling
        }
        if (keyCode == 256) { // Esc
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.fill(0, 0, width, height, 0xE6080D09);
        // panel background
        graphics.fill(0, 0, PANEL_W, height, 0xD00B100C);
        graphics.fill(PANEL_W - 1, 0, PANEL_W, height, 0xFF2E3B2A);
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFD8F3B0);

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && minecraft.player != null) {
            MilitaryMapRenderer.View v = view();
            MilitaryMapRenderer.render(graphics, v, minecraft.level.dimension().location().toString(), true);
            // cursor marker
            if (v.contains(cursorX + 0.5, cursorZ + 0.5)) {
                int sx = v.sx(cursorX + 0.5), sz = v.sz(cursorZ + 0.5);
                graphics.fill(sx - 1, sz - 6, sx + 2, sz + 6, 0xFFFF4444);
                graphics.fill(sx - 6, sz - 1, sx + 6, sz + 2, 0xFFFF4444);
            }
            String coords = "Cursor " + cursorX + ", " + cursorZ
                    + "  |  Center " + (int) centerX + ", " + (int) centerZ
                    + "  |  Zoom " + String.format(java.util.Locale.ROOT, "%.2f", scale) + " px/blk"
                    + "  |  Player " + minecraft.player.blockPosition().getX() + ", " + minecraft.player.blockPosition().getZ();
            graphics.drawString(font, coords, mapX(), mapY() + mapH() + 6, 0xFFB9C9A8, true);
            graphics.drawString(font, "Drag: pan  Wheel: zoom  Click: cursor  Esc: close", mapX(), mapY() + mapH() + 16, 0xFF7E8F74, true);
        }

        graphics.drawString(font, Component.literal("SECTOR / NPC PATH"), 8, 20, 0xFF9BE28A, true);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
