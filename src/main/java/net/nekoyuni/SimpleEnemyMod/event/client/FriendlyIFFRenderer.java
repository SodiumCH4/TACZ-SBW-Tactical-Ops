package net.nekoyuni.SimpleEnemyMod.event.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientMatchState;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = SimpleEnemyMod.MODID, value = Dist.CLIENT)
public final class FriendlyIFFRenderer {
    private FriendlyIFFRenderer() {
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                || ClientMatchState.mode() == 0 || !ClientMatchState.matchTeamAssigned()) return;

        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        if (minecraft.level == null || player == null) return;

        int color = ClientMatchState.playerTeam() == 0 ? 0xFFFF5555 : 0xFF5599FF;
        Vec3 camera = event.getCamera().getPosition();
        AABB searchBox = player.getBoundingBox().inflate(64.0D);
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();

        for (Entity teammate : minecraft.level.getEntities(player, searchBox,
                entity -> ClientMatchState.isFriendlyEntity(entity.getId()))) {
            Component name = teammate.getDisplayName();
            pose.pushPose();
            pose.translate(teammate.getX() - camera.x,
                    teammate.getY() + teammate.getBbHeight() + 0.5D - camera.y,
                    teammate.getZ() - camera.z);
            pose.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
            pose.scale(-0.025F, -0.025F, 0.025F);

            Matrix4f matrix = pose.last().pose();
            minecraft.font.drawInBatch(name, -minecraft.font.width(name) / 2.0F, 0.0F,
                    color, false, matrix, buffers, net.minecraft.client.gui.Font.DisplayMode.NORMAL,
                    0x66000000, 15728880);
            pose.popPose();
        }
        buffers.endBatch();
    }
}
