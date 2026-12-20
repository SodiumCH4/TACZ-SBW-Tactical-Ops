package net.nekoyuni.SimpleEnemyMod.event.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientObjectiveState;
import net.nekoyuni.SimpleEnemyMod.config.ClientConfig;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketObjectiveState;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Mod.EventBusSubscriber(modid = SimpleEnemyMod.MODID, value = Dist.CLIENT)
public final class ObjectiveSquareRenderer {
    private static final double MAX_MARKER_DISTANCE_SQR = 256.0D * 256.0D;
    private static final int CIRCLE_SEGMENTS = 20;
    private static boolean markersEnabled = true;

    private ObjectiveSquareRenderer() {
    }

    public static void toggleMarkers() {
        markersEnabled = !markersEnabled;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            boolean visible = markersEnabled && ClientConfig.OBJECTIVE_BOUNDARY_PREVIEW.get();
            minecraft.player.displayClientMessage(Component.translatable(visible
                    ? "message.simpleenemymod.objective_markers_enabled"
                    : "message.simpleenemymod.objective_markers_disabled"), true);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                || !markersEnabled
                || !ClientConfig.OBJECTIVE_BOUNDARY_PREVIEW.get()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) return;
        String dimension = minecraft.level.dimension().location().toString();
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        List<GroundLabel> labels = new ArrayList<>();

        List<PacketObjectiveState.Zone> zones = ClientObjectiveState.zones();
        for (int i = 0; i < zones.size(); i++) {
            PacketObjectiveState.Zone zone = zones.get(i);
            if (!dimension.equals(zone.dimension())) continue;
            double x = (zone.minX() + zone.maxX()) * 0.5D;
            double z = (zone.minZ() + zone.maxZ()) * 0.5D;
            String label = shortLabel(zone.label());
            boolean active = i == ClientObjectiveState.activeIndex();
            renderGroundMarker(event.getPoseStack(), buffers, labels, minecraft, camera, x, z,
                    label, 4.25F, sectorColor(zone.progress()), active);
        }
        for (PacketObjectiveState.Site site : ClientObjectiveState.sites()) {
            if (!dimension.equals(site.dimension())) continue;
            renderGroundMarker(event.getPoseStack(), buffers, labels, minecraft, camera,
                    site.centerX() + 0.5D, site.centerZ() + 0.5D,
                    shortLabel(site.label()), 3.5F, 0xFFFFB52E, false);
        }
        PacketObjectiveState.Pending first = ClientObjectiveState.pos1();
        PacketObjectiveState.Pending second = ClientObjectiveState.pos2();
        if (first != null && dimension.equals(first.dimension()))
            renderGroundMarker(event.getPoseStack(), buffers, labels, minecraft, camera,
                    first.x(), first.z(), "1", 2.0F, 0xFFFFFFFF, false);
        if (second != null && dimension.equals(second.dimension()))
            renderGroundMarker(event.getPoseStack(), buffers, labels, minecraft, camera,
                    second.x(), second.z(), "2", 2.0F, 0xFFFFFFFF, false);
        buffers.endBatch(RenderType.debugFilledBox());
        for (GroundLabel label : labels) drawGroundLabel(event.getPoseStack(), buffers, minecraft, camera, label);
    }

    private static void renderGroundMarker(PoseStack pose, MultiBufferSource.BufferSource buffers,
                                           List<GroundLabel> labels, Minecraft minecraft, Vec3 camera,
                                           double x, double z, String label, float radius,
                                           int color, boolean active) {
        BlockPos column = BlockPos.containing(x, 0.0D, z);
        if (camera.distanceToSqr(x, camera.y, z) > MAX_MARKER_DISTANCE_SQR
                || !minecraft.level.hasChunkAt(column)) return;
        double y = minecraft.level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ()) + 0.03D;

        pose.pushPose();
        pose.translate(x - camera.x, y - camera.y, z - camera.z);
        VertexConsumer quads = buffers.getBuffer(RenderType.debugFilledBox());
        drawDisc(quads, pose.last().pose(), radius, 0.0F, color, 0.22F);
        drawRing(quads, pose.last().pose(), radius, radius - 0.28F, 0.012F, color, 0.95F);
        drawRing(quads, pose.last().pose(), radius * 0.55F, radius * 0.55F - 0.12F,
                0.022F, 0xFF101820, 0.9F);
        if (active) {
            drawRing(quads, pose.last().pose(), radius + 0.42F, radius + 0.12F,
                    0.035F, 0xFFFFE15A, 0.95F);
        }
        pose.popPose();
        labels.add(new GroundLabel(x, y + 0.045D, z, label));
    }

    private static void drawGroundLabel(PoseStack pose, MultiBufferSource buffers, Minecraft minecraft,
                                        Vec3 camera, GroundLabel label) {
        pose.pushPose();
        pose.translate(label.x - camera.x, label.y - camera.y, label.z - camera.z);
        pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
        pose.scale(0.17F, 0.17F, 0.17F);
        Matrix4f matrix = pose.last().pose();
        minecraft.font.drawInBatch(Component.literal(label.text),
                -minecraft.font.width(label.text) / 2.0F,
                -minecraft.font.lineHeight / 2.0F, 0xFFFFFFFF, false, matrix, buffers,
                net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, 15728880);
        pose.popPose();
    }

    private static void drawDisc(VertexConsumer quads, Matrix4f matrix, float radius, float y,
                                 int color, float alpha) {
        float red = red(color);
        float green = green(color);
        float blue = blue(color);
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double firstAngle = Math.PI * 2.0D * i / CIRCLE_SEGMENTS;
            double secondAngle = Math.PI * 2.0D * (i + 1) / CIRCLE_SEGMENTS;
            float firstX = (float) Math.cos(firstAngle) * radius;
            float firstZ = (float) Math.sin(firstAngle) * radius;
            float secondX = (float) Math.cos(secondAngle) * radius;
            float secondZ = (float) Math.sin(secondAngle) * radius;
            addVertex(quads, matrix, 0.0F, y, 0.0F, red, green, blue, alpha);
            addVertex(quads, matrix, secondX, y, secondZ, red, green, blue, alpha);
            addVertex(quads, matrix, firstX, y, firstZ, red, green, blue, alpha);
            addVertex(quads, matrix, 0.0F, y, 0.0F, red, green, blue, alpha);
        }
    }

    private static void drawRing(VertexConsumer quads, Matrix4f matrix, float outerRadius,
                                 float innerRadius, float y, int color, float alpha) {
        float red = red(color);
        float green = green(color);
        float blue = blue(color);
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double firstAngle = Math.PI * 2.0D * i / CIRCLE_SEGMENTS;
            double secondAngle = Math.PI * 2.0D * (i + 1) / CIRCLE_SEGMENTS;
            float outerFirstX = (float) Math.cos(firstAngle) * outerRadius;
            float outerFirstZ = (float) Math.sin(firstAngle) * outerRadius;
            float outerSecondX = (float) Math.cos(secondAngle) * outerRadius;
            float outerSecondZ = (float) Math.sin(secondAngle) * outerRadius;
            float innerFirstX = (float) Math.cos(firstAngle) * innerRadius;
            float innerFirstZ = (float) Math.sin(firstAngle) * innerRadius;
            float innerSecondX = (float) Math.cos(secondAngle) * innerRadius;
            float innerSecondZ = (float) Math.sin(secondAngle) * innerRadius;
            addVertex(quads, matrix, outerFirstX, y, outerFirstZ, red, green, blue, alpha);
            addVertex(quads, matrix, innerFirstX, y, innerFirstZ, red, green, blue, alpha);
            addVertex(quads, matrix, innerSecondX, y, innerSecondZ, red, green, blue, alpha);
            addVertex(quads, matrix, outerSecondX, y, outerSecondZ, red, green, blue, alpha);
        }
    }

    private static void addVertex(VertexConsumer quads, Matrix4f matrix, float x, float y, float z,
                                  float red, float green, float blue, float alpha) {
        quads.vertex(matrix, x, y, z).color(red, green, blue, alpha).endVertex();
    }

    private static float red(int color) {
        return ((color >> 16) & 0xFF) / 255.0F;
    }

    private static float green(int color) {
        return ((color >> 8) & 0xFF) / 255.0F;
    }

    private static float blue(int color) {
        return (color & 0xFF) / 255.0F;
    }

    private static int sectorColor(int progress) {
        if (progress > 0) return 0xFF3585FF;
        if (progress < 0) return 0xFFFF4545;
        return 0xFFFFD54F;
    }

    private static String shortLabel(String label) {
        if (label == null || label.isBlank()) return "?";
        return label.substring(0, 1).toUpperCase(Locale.ROOT);
    }

    private record GroundLabel(double x, double y, double z, String text) { }
}
