package net.nekoyuni.SimpleEnemyMod.event.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientMatchState;

@Mod.EventBusSubscriber(modid = SimpleEnemyMod.MODID, value = Dist.CLIENT)
public final class KiaOverlayRenderer {
    private KiaOverlayRenderer() {
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        if (!ClientMatchState.kiaActive()) return;
        Minecraft minecraft = Minecraft.getInstance();
        int width = event.getWindow().getGuiScaledWidth();
        int height = event.getWindow().getGuiScaledHeight();
        if (ClientMatchState.kiaSecondsRemaining() > 0) {
            event.getGuiGraphics().fill(0, 0, width, height, 0xFF000000);
            String text = "KILLED IN ACTION - AUTO SPECTATE IN "
                    + ClientMatchState.kiaSecondsRemaining() + "S";
            event.getGuiGraphics().drawCenteredString(minecraft.font, Component.literal(text),
                    width / 2, height / 2, 0xFFFFFFFF);
            return;
        }

        if (minecraft.level == null) return;
        Entity target = minecraft.level.getEntity(ClientMatchState.spectateTargetId());
        if (target == null) return;
        String identity = target.getName().getString();
        if (target instanceof LivingEntity living) {
            identity += "  " + Math.ceil(living.getHealth()) + "/" + Math.ceil(living.getMaxHealth());
        }
        event.getGuiGraphics().drawCenteredString(minecraft.font,
                Component.literal("SPECTATING " + identity + "  [LMB/RMB: CYCLE]"),
                width / 2, height - 34, 0xFFFFFFFF);
    }
}
