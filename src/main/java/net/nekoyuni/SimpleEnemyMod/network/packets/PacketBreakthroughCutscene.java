package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.network.ClientPacketHandler;

import java.util.function.Supplier;

public record PacketBreakthroughCutscene(byte stage, int durationTicks, int titleHoldTicks) {
    public static final byte CLEAR = 0;
    public static final byte FADE_TO_BLACK = 1;
    public static final byte FADE_IN = 2;
    public static final byte CUTSCENE = 3;

    public static PacketBreakthroughCutscene clear() {
        return new PacketBreakthroughCutscene(CLEAR, 0, 0);
    }

    public static PacketBreakthroughCutscene fadeToBlack(int durationTicks) {
        return new PacketBreakthroughCutscene(FADE_TO_BLACK, durationTicks, 0);
    }

    public static PacketBreakthroughCutscene fadeIn(int durationTicks, boolean showTitle) {
        return new PacketBreakthroughCutscene(FADE_IN, durationTicks, showTitle ? 40 : 0);
    }

    public static PacketBreakthroughCutscene cutscene(int fadeInTicks) {
        return new PacketBreakthroughCutscene(CUTSCENE, fadeInTicks, 0);
    }

    public static void encode(PacketBreakthroughCutscene packet, FriendlyByteBuf buffer) {
        buffer.writeByte(packet.stage());
        buffer.writeVarInt(packet.durationTicks());
        buffer.writeVarInt(packet.titleHoldTicks());
    }

    public static PacketBreakthroughCutscene decode(FriendlyByteBuf buffer) {
        return new PacketBreakthroughCutscene(buffer.readByte(),
                buffer.readVarInt(), buffer.readVarInt());
    }

    public static void handle(PacketBreakthroughCutscene packet,
                              Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandler.handleBreakthroughCutscene(packet)));
        context.setPacketHandled(true);
    }
}
