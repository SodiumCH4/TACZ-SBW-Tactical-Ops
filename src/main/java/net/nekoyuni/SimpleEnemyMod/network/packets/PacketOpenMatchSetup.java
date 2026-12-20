package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.network.ClientPacketHandler;

import java.util.function.Supplier;

public record PacketOpenMatchSetup() {
    public static void encode(PacketOpenMatchSetup packet, FriendlyByteBuf buffer) { }
    public static PacketOpenMatchSetup decode(FriendlyByteBuf buffer) { return new PacketOpenMatchSetup(); }
    public static void handle(PacketOpenMatchSetup packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> ClientPacketHandler::openMatchSetup));
        context.setPacketHandled(true);
    }
}
