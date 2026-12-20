package net.nekoyuni.SimpleEnemyMod.client.gui.screens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.nekoyuni.SimpleEnemyMod.network.ModNetworking;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketMatchChunksReady;

public final class MatchLoadingScreen extends Screen {
    private static long activeToken;

    private final long token;
    private final ResourceLocation dimension;
    private final int chunkX;
    private final int chunkZ;
    private final int radius;
    private boolean deployed;
    private boolean sentReady;

    private MatchLoadingScreen(long token, ResourceLocation dimension, int chunkX, int chunkZ, int radius) {
        super(Component.literal("Preparing match"));
        this.token = token;
        this.dimension = dimension;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.radius = radius;
    }

    public static void open(long token, String dimension, int chunkX, int chunkZ, int radius,
                            boolean deployed) {
        ResourceLocation dimensionId = ResourceLocation.tryParse(dimension);
        if (dimensionId == null) return;
        activeToken = token;
        MatchLoadingScreen screen = Minecraft.getInstance().screen instanceof MatchLoadingScreen current
                && current.token == token && current.dimension.equals(dimensionId)
                && current.chunkX == chunkX && current.chunkZ == chunkZ && current.radius == radius
                ? current : new MatchLoadingScreen(token, dimensionId, chunkX, chunkZ, radius);
        screen.deployed = deployed;
        Minecraft.getInstance().setScreen(screen);
    }

    public static void finish(long token) {
        if (activeToken != token) return;
        activeToken = 0L;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof MatchLoadingScreen screen && screen.token == token) {
            minecraft.setScreen(null);
        }
    }

    @Override
    public void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!deployed || sentReady || minecraft.level == null
                || !minecraft.level.dimension().location().equals(dimension)) return;
        int checkRadius = Math.min(radius, 1);
        for (int x = -checkRadius; x <= checkRadius; x++) {
            for (int z = -checkRadius; z <= checkRadius; z++) {
                if (!minecraft.level.hasChunk(chunkX + x, chunkZ + z)) return;
            }
        }
        sentReady = true;
        ModNetworking.sendToServer(new PacketMatchChunksReady(token));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xD0000000);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 30, 0xFFFFFF);
        Component status = sentReady
                ? Component.literal("Chunks loaded. Waiting for match setup...")
                : deployed ? Component.literal("Loading match area...")
                : Component.literal("Preparing deployment...");
        graphics.drawCenteredString(font, status, width / 2, height / 2 - 8, 0xD0D0D0);

        int checkRadius = Math.min(radius, 1);
        int total = (checkRadius * 2 + 1) * (checkRadius * 2 + 1);
        int loaded = 0;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && minecraft.level.dimension().location().equals(dimension)) {
            for (int x = -checkRadius; x <= checkRadius; x++) {
                for (int z = -checkRadius; z <= checkRadius; z++) {
                    if (minecraft.level.hasChunk(chunkX + x, chunkZ + z)) loaded++;
                }
            }
        }
        int barWidth = Math.min(240, width - 40);
        int left = (width - barWidth) / 2;
        int top = height / 2 + 14;
        graphics.fill(left, top, left + barWidth, top + 8, 0xFF404040);
        graphics.fill(left, top, left + barWidth * loaded / total, top + 8, 0xFF55AAFF);
        graphics.drawCenteredString(font, loaded + " / " + total, width / 2, top + 14, 0xFFFFFF);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}