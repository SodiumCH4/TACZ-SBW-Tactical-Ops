package net.nekoyuni.SimpleEnemyMod.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.SearchAndDestroyManager;

import java.util.function.Supplier;

public record PacketStartBombInteraction() {
    public static void encode(PacketStartBombInteraction packet, FriendlyByteBuf buffer) {
    }

    public static PacketStartBombInteraction decode(FriendlyByteBuf buffer) {
        return new PacketStartBombInteraction();
    }

    public static void handle(PacketStartBombInteraction packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null && (MatchManager.mode() == MatchManager.Mode.SEARCH_AND_DESTROY
                    || MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH)) {
                SearchAndDestroyManager.beginPlayerInteraction(player);
            }
        });
        context.setPacketHandled(true);
    }
}
