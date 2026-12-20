package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.network.ClientPacketHandler;

import java.util.function.Supplier;

public record PacketSndBombSiren(boolean start, ResourceLocation dimension, double x, double y, double z) {
    public static PacketSndBombSiren start(ResourceLocation dimension, Vec3 position) {
        return new PacketSndBombSiren(true, dimension, position.x, position.y, position.z);
    }

    public static PacketSndBombSiren stop() {
        return new PacketSndBombSiren(false, new ResourceLocation("minecraft", "overworld"), 0.0D, 0.0D, 0.0D);
    }

    public static void encode(PacketSndBombSiren packet, FriendlyByteBuf buffer) {
        buffer.writeBoolean(packet.start);
        buffer.writeResourceLocation(packet.dimension);
        buffer.writeDouble(packet.x);
        buffer.writeDouble(packet.y);
        buffer.writeDouble(packet.z);
    }

    public static PacketSndBombSiren decode(FriendlyByteBuf buffer) {
        return new PacketSndBombSiren(buffer.readBoolean(), buffer.readResourceLocation(),
                buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    public static void handle(PacketSndBombSiren packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandler.handleSndBombSiren(packet)));
        context.setPacketHandled(true);
    }
}
