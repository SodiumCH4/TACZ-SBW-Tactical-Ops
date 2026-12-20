package net.nekoyuni.SimpleEnemyMod.network;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketIssueOrder;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketMatchState;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketKiaState;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketOpenMatchSetup;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketCycleSpectate;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketObjectiveState;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketPlayImpactSound;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketSuppression;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketClearVisceralClient;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketMatchLoading;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketMatchChunksReady;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketStartBombInteraction;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketSndBombSiren;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketBreakthroughCutscene;
import net.nekoyuni.SimpleEnemyMod.network.packets.PacketVehiclePaths;
import net.nekoyuni.SimpleEnemyMod.compat.tacmap.PacketFriendlyUnits;
import org.slf4j.Logger;

public class ModNetworking {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String PROTOCOL_VERSION = "1.0.7";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("simpleenemymod", "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    public static void register() {
        int id = 0;

        LOGGER.info("Registrando paquetes de red para SimpleEnemyMod...");

        CHANNEL.registerMessage(id++,
                PacketPlayImpactSound.class,
                PacketPlayImpactSound::encode,
                PacketPlayImpactSound::decode,
                PacketPlayImpactSound::handle
        );

        CHANNEL.registerMessage(id++,
                PacketIssueOrder.class,
                PacketIssueOrder::encode,
                PacketIssueOrder::decode,
                PacketIssueOrder::handle
        );

        CHANNEL.registerMessage(id++,
                PacketSuppression.class,
                PacketSuppression::encode,
                PacketSuppression::decode,
                PacketSuppression::handle
        );

        CHANNEL.registerMessage(id++,
                PacketMatchState.class,
                PacketMatchState::encode,
                PacketMatchState::decode,
                PacketMatchState::handle
        );
        CHANNEL.registerMessage(id++,
                PacketKiaState.class,
                PacketKiaState::encode,
                PacketKiaState::decode,
                PacketKiaState::handle
        );
        CHANNEL.registerMessage(id++,
                PacketOpenMatchSetup.class,
                PacketOpenMatchSetup::encode,
                PacketOpenMatchSetup::decode,
                PacketOpenMatchSetup::handle
        );
        CHANNEL.registerMessage(id++,
                PacketCycleSpectate.class,
                PacketCycleSpectate::encode,
                PacketCycleSpectate::decode,
                PacketCycleSpectate::handle
        );
        CHANNEL.registerMessage(id++,
                PacketObjectiveState.class,
                PacketObjectiveState::encode,
                PacketObjectiveState::decode,
                PacketObjectiveState::handle
        );
        CHANNEL.registerMessage(id++,
                PacketFriendlyUnits.class,
                PacketFriendlyUnits::encode,
                PacketFriendlyUnits::decode,
                PacketFriendlyUnits::handle
        );
        CHANNEL.messageBuilder(PacketStartBombInteraction.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(PacketStartBombInteraction::encode)
                .decoder(PacketStartBombInteraction::decode)
                .consumerMainThread(PacketStartBombInteraction::handle)
                .add();
        CHANNEL.messageBuilder(PacketSndBombSiren.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PacketSndBombSiren::encode)
                .decoder(PacketSndBombSiren::decode)
                .consumerMainThread(PacketSndBombSiren::handle)
                .add();
        CHANNEL.messageBuilder(PacketClearVisceralClient.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PacketClearVisceralClient::encode)
                .decoder(PacketClearVisceralClient::decode)
                .consumerMainThread(PacketClearVisceralClient::handle)
                .add();
        CHANNEL.messageBuilder(PacketMatchLoading.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PacketMatchLoading::encode)
                .decoder(PacketMatchLoading::decode)
                .consumerMainThread(PacketMatchLoading::handle)
                .add();
        CHANNEL.messageBuilder(PacketMatchChunksReady.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(PacketMatchChunksReady::encode)
                .decoder(PacketMatchChunksReady::decode)
                .consumerMainThread(PacketMatchChunksReady::handle)
                .add();
        CHANNEL.registerMessage(id++,
                PacketVehiclePaths.class,
                PacketVehiclePaths::encode,
                PacketVehiclePaths::decode,
                PacketVehiclePaths::handle
        );
        CHANNEL.messageBuilder(PacketBreakthroughCutscene.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PacketBreakthroughCutscene::encode)
                .decoder(PacketBreakthroughCutscene::decode)
                .consumerMainThread(PacketBreakthroughCutscene::handle)
                .add();

        LOGGER.info("[SEM] Network packets successfully logged. Protocol version: {}", PROTOCOL_VERSION);
    }

    public static void sendToPlayer(Object packet, ServerPlayer player) {
        try {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        } catch (Exception e) {
            LOGGER.error("Error sending package to player {}: {}",
                    player.getName().getString(), e.getMessage());
        }
    }

    public static void sendToServer(Object packet) {
        CHANNEL.send(PacketDistributor.SERVER.noArg(), packet);
    }

    public static void sendToAll(Object packet) {
        CHANNEL.send(PacketDistributor.ALL.noArg(), packet);
    }
}


