package net.nekoyuni.SimpleEnemyMod.event.server;

import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.match.ArenaRestorationManager;
import net.nekoyuni.SimpleEnemyMod.match.MatchVehicleSupport;
import net.nekoyuni.SimpleEnemyMod.match.BreakthroughManager;
import net.nekoyuni.SimpleEnemyMod.match.SearchAndDestroyManager;
import net.nekoyuni.SimpleEnemyMod.match.SndDeathPolicy;
import net.nekoyuni.SimpleEnemyMod.entity.equipment.ArmorPresetRegistry;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;

@Mod.EventBusSubscriber(modid = SimpleEnemyMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MatchEventHandler {
    private MatchEventHandler() {
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) MatchManager.tick(event.getServer());
    }

    // HIGHEST: S&D must decide first. Visceral's death handler skips events that are already cancelled,
    // so S&D players are never put into Visceral's downed/bleed-out state.
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() == null || event.getSource() == null) return;
        if (event.getEntity().level().isClientSide()) return;
        net.minecraft.server.MinecraftServer server = event.getEntity().level().getServer();
        if (server != null) {
            if (event.getEntity() instanceof ServerPlayer player
                    && MatchManager.mode() == MatchManager.Mode.OBJECTIVE
                    && MatchManager.assignedTeamOf(player) != null) {
                event.setCanceled(true);
                player.setHealth(player.getMaxHealth());
                MatchManager.onDeath(player, event.getSource().getEntity(), server);
                return;
            }
            if (event.getEntity() instanceof ServerPlayer player
                    && (MatchManager.mode() == MatchManager.Mode.SEARCH_AND_DESTROY
                    || MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH
                    && SearchAndDestroyManager.isBreakthroughRound())) {
                SndDeathPolicy.Outcome outcome = SearchAndDestroyManager.handlePlayerDeath(player);
                if (outcome != SndDeathPolicy.Outcome.IGNORE) {
                    event.setCanceled(true);
                    // Only a real elimination counts for scoring / win checks; freeze-time and repeat
                    // lethal hits are absorbed without touching round state.
                    if (outcome == SndDeathPolicy.Outcome.ELIMINATE) {
                        MatchManager.onDeath(event.getEntity(), event.getSource().getEntity(), server);
                    }
                    return;
                }
            }
            MatchManager.onDeath(event.getEntity(), event.getSource().getEntity(), server);
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event == null || event.getEntity() == null || event.getSource() == null) return;
        net.minecraft.world.entity.LivingEntity victim = event.getEntity();
        net.minecraft.world.damagesource.DamageSource source = event.getSource();
        net.minecraft.world.entity.Entity attacker = source.getEntity();
        if (attacker != null && MatchManager.areAllies(victim, attacker)) {
            event.setCanceled(true);
            return;
        }
        if (victim instanceof AbstractUnit unit && MatchManager.isActive()
                && MatchManager.teamOf(unit) != null
                && MatchVehicleSupport.isVehicleDamage(source)) {
            float damageLimit = source.is(DamageTypeTags.IS_EXPLOSION) ? 0.25F : 0.35F;
            event.setAmount(Math.min(event.getAmount(), unit.getMaxHealth() * damageLimit));
        }
        net.minecraft.server.MinecraftServer server = victim.level().getServer();
        if (server != null) MatchManager.recordHit(victim, attacker, server);
    }

    @SubscribeEvent
    public static void onMatchBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getPlayer().level() instanceof net.minecraft.server.level.ServerLevel level) {
            ArenaRestorationManager.recordBlockChange(level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onMatchBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level) {
            ArenaRestorationManager.recordBlockPlacement(level, event.getBlockSnapshot());
        }
    }

    @SubscribeEvent
    public static void onMatchExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return;
        for (net.minecraft.core.BlockPos position : event.getAffectedBlocks()) {
            ArenaRestorationManager.recordBlockChange(level, position);
        }
    }

    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewTarget() != null
                && (MatchManager.areAllies(event.getEntity(), event.getNewTarget())
                || MatchManager.isExcludedFromCombat(event.getNewTarget()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onGunDamage(EntityHurtByGunEvent.Pre event) {
        if (event.getAttacker() == null) return;
        if (MatchManager.isExcludedFromCombat(event.getHurtEntity())
                || MatchManager.areAllies(event.getHurtEntity(), event.getAttacker())) {
            event.setCanceled(true);
            return;
        }
        String itemId = BuiltInRegistries.ITEM.getKey(event.getAttacker().getMainHandItem().getItem()).toString();
        if (!MatchManager.isWeaponAllowed(itemId, event.getAttacker())) {
            event.setCanceled(true);
            return;
        }
        net.minecraft.server.MinecraftServer server = event.getHurtEntity().level().getServer();
        if (server != null) MatchManager.recordHit(event.getHurtEntity(), event.getAttacker(), server);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            net.minecraft.server.MinecraftServer server = player.getServer();
            if (server != null) MatchManager.onPlayerRespawn(player, server);
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof AbstractUnit unit) {
            ArmorPresetRegistry.apply(unit);
        } else if (event.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile projectile
                && MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH) {
            String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                    .getKey(projectile.getType()).getPath().toLowerCase(java.util.Locale.ROOT);
            Entity owner = projectile.getOwner();
            if ((id.contains("missile") && owner != null && MatchManager.teamOf(owner) != null)
                    || MatchManager.mode() == MatchManager.Mode.BREAKTHROUGH && id.startsWith("agm_")) {
                BreakthroughManager.trackMissile(projectile);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) MatchManager.syncPlayer(player);
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BreakthroughManager.onPlayerLoggedOut(player);
            MatchManager.playerLoggedOut(player.getUUID());
            SearchAndDestroyManager.onLogout(player);
        }
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        ArmorPresetRegistry.reload();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        net.nekoyuni.SimpleEnemyMod.match.MatchVehiclePathRecorder.clear();
        MatchManager.reset(event.getServer());
    }
}
