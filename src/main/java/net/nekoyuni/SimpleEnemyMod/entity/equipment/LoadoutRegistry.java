package net.nekoyuni.SimpleEnemyMod.entity.equipment;

import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandlerModifiable;

import java.util.List;
import java.util.Set;

public final class LoadoutRegistry {
    public enum Archetype { CLOSE_QUARTERS, ASSAULT, PRECISION, SUPPORT }

    private static final Set<String> ALLOWED_GUNS = Set.of(
            "tacz:glock_17", "tacz:m9a4", "tacz:cz75", "tacz:b93r", "tacz:p320", "tacz:m1911",
            "tacz:mk23", "tacz:deagle", "tacz:deagle_golden", "tacz:timeless50",
            "tacz:uzi", "tacz:hk_mp5a5", "tacz:ump45", "tacz:vector45", "tacz:p90",
            "tacz:m4a1", "tacz:m16a1", "tacz:m16a4", "tacz:hk416d", "tacz:g36k", "tacz:aug",
            "tacz:scar_l", "tacz:ak47", "tacz:type_81", "tacz:qbz_95", "tacz:qbz_191",
            "tacz:scar_h", "tacz:fn_fal", "tacz:hk_g3", "tacz:mk14", "tacz:sks_tactical",
            "tacz:spr15hb", "tacz:ai_awp", "tacz:m700", "tacz:m95", "tacz:m107",
            "tacz:springfield1873", "tacz:kar98k", "tacz:m870", "tacz:m1014", "tacz:spas_12",
            "tacz:aa12", "tacz:db_short", "tacz:db_long", "tacz:m249", "tacz:rpk",
            "tacz:fn_evolys", "tacz:minigun", "tacz:rpg7", "tacz:type_81_1"
    );
    private static final String FORBIDDEN_GUN = "tacz:m320";
    private static final Set<String> MATCH_RESTRICTED_GUNS = Set.of("tacz:minigun", "tacz:rpg7");
    private static final List<String> PISTOLS = List.of(
            "tacz:glock_17", "tacz:deagle", "tacz:deagle_golden", "tacz:m1911",
            "tacz:cz75", "tacz:b93r", "tacz:p320"
    );

    private LoadoutRegistry() {
    }

    public static boolean isAllowedPrimary(ResourceLocation gunId) {
        if (gunId == null) return false;
        String id = gunId.toString();
        return !FORBIDDEN_GUN.equals(id) && ALLOWED_GUNS.contains(id)
                && (!MATCH_RESTRICTED_GUNS.contains(id) || MatchManager.canUseDestructiveWeapons());
    }

    public static Archetype archetype(AbstractUnit unit) {
        String id = BuiltInRegistries.ITEM.getKey(unit.getMainHandItem().getItem()).toString();
        if (id.startsWith("tacz:") && (id.equals("tacz:uzi") || id.equals("tacz:hk_mp5a5")
                || id.equals("tacz:ump45") || id.equals("tacz:vector45") || id.equals("tacz:p90")
                || id.equals("tacz:m870") || id.equals("tacz:m1014") || id.equals("tacz:spas_12")
                || id.equals("tacz:aa12") || id.equals("tacz:db_short") || id.equals("tacz:db_long"))) {
            return Archetype.CLOSE_QUARTERS;
        }
        if (id.equals("tacz:m249") || id.equals("tacz:rpk") || id.equals("tacz:fn_evolys")
                || id.equals("tacz:minigun")) {
            return Archetype.SUPPORT;
        }
        if (id.equals("tacz:scar_h") || id.equals("tacz:fn_fal") || id.equals("tacz:hk_g3")
                || id.equals("tacz:mk14") || id.equals("tacz:sks_tactical") || id.equals("tacz:spr15hb")
                || id.equals("tacz:ai_awp") || id.equals("tacz:m700") || id.equals("tacz:m95")
                || id.equals("tacz:m107") || id.equals("tacz:springfield1873") || id.equals("tacz:kar98k")) {
            return Archetype.PRECISION;
        }
        return Archetype.ASSAULT;
    }

    public static void equipPlayerLoadout(ServerPlayer player, RandomSource random) {
        List<String> options = ALLOWED_GUNS.stream()
                .filter(id -> {
                    ResourceLocation gunId = ResourceLocation.tryParse(id);
                    return isAllowedPrimary(gunId) && BuiltInRegistries.ITEM.containsKey(gunId);
                })
                .toList();
        for (int attempt = 0; attempt < options.size(); attempt++) {
            ResourceLocation id = ResourceLocation.tryParse(options.get(random.nextInt(options.size())));
            if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) continue;
            ItemStack stack = GunItemBuilder.create().setId(id).setAmmoCount(30).setCount(1).build();
            IGun gun = IGun.getIGunOrNull(stack);
            if (gun == null) continue;
            gun.setMaxDummyAmmoAmount(stack, Integer.MAX_VALUE);
            gun.setDummyAmmoAmount(stack, 9999);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            equipOptionalSecondary(player, random);
            return;
        }
    }

    public static boolean equipAntiArmor(AbstractUnit unit) {
        ResourceLocation id = ResourceLocation.tryParse("tacz:rpg7");
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return false;
        ItemStack stack = GunItemBuilder.create().setId(id).setAmmoCount(3).setCount(1).build();
        if (IGun.getIGunOrNull(stack) == null) return false;
        unit.setItemInHand(InteractionHand.MAIN_HAND, stack);
        unit.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        return true;
    }

    public static boolean equipAntiAir(AbstractUnit unit) {
        if (!ModList.get().isLoaded("superbwarfare")) return false;
        ResourceLocation id = ResourceLocation.tryParse("superbwarfare:javelin");
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return false;
        unit.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM.get(id)));
        unit.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        return true;
    }

    public static boolean equipSniper(AbstractUnit unit) {
        ResourceLocation id = ResourceLocation.tryParse("tacz:ai_awp");
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return false;
        ItemStack stack = GunItemBuilder.create().setId(id).setAmmoCount(5).setCount(1).build();
        if (IGun.getIGunOrNull(stack) == null) return false;
        unit.setItemInHand(InteractionHand.MAIN_HAND, stack);
        unit.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        return true;
    }

    public static void equipOptionalSecondary(LivingEntity entity, RandomSource random) {
        entity.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        if (random.nextFloat() >= 0.5F) return;

        java.util.ArrayList<String> candidates = new java.util.ArrayList<>(PISTOLS);
        while (!candidates.isEmpty()) {
            ResourceLocation id = ResourceLocation.tryParse(
                    candidates.remove(random.nextInt(candidates.size())));
            if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) continue;
            ItemStack stack = GunItemBuilder.create().setId(id).setAmmoCount(18).setCount(1).build();
            IGun gun = IGun.getIGunOrNull(stack);
            if (gun == null) continue;
            gun.setMaxDummyAmmoAmount(stack, Integer.MAX_VALUE);
            gun.setDummyAmmoAmount(stack, 9999);
            entity.setItemInHand(InteractionHand.OFF_HAND, stack);
            return;
        }
    }

    public static void enforceMatchRestrictions(MinecraftServer server) {
        if (!MatchManager.isActive()) return;
        boolean allowRestrictedWeapons = MatchManager.canUseDestructiveWeapons();
        server.getPlayerList().getPlayers().forEach(player -> {
            player.getInventory().items.forEach(stack -> removeIfRestricted(stack, allowRestrictedWeapons));
            player.getInventory().armor.forEach(stack -> removeIfRestricted(stack, allowRestrictedWeapons));
            player.getInventory().offhand.forEach(stack -> removeIfRestricted(stack, allowRestrictedWeapons));
        });
        for (ServerLevel level : server.getAllLevels()) {
            for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
                if (!(entity instanceof AbstractUnit unit)) continue;
                boolean designatedAntiArmor = MatchManager.isAntiArmorUnit(unit);
                boolean restrictedHand = shouldRemove(unit.getMainHandItem(), allowRestrictedWeapons,
                                designatedAntiArmor)
                        || shouldRemove(unit.getOffhandItem(), allowRestrictedWeapons,
                                designatedAntiArmor);
                if (restrictedHand) {
                    unit.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    unit.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    unit.equipRandomGun();
                }
                unit.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(handler -> {
                    if (!(handler instanceof IItemHandlerModifiable modifiable)) return;
                    for (int slot = 0; slot < modifiable.getSlots(); slot++) {
                        if (shouldRemove(modifiable.getStackInSlot(slot), allowRestrictedWeapons,
                                designatedAntiArmor)) {
                            modifiable.setStackInSlot(slot, ItemStack.EMPTY);
                        }
                    }
                });
            }
        }
    }

    private static void removeIfRestricted(ItemStack stack, boolean allowRestrictedWeapons) {
        if (shouldRemove(stack, allowRestrictedWeapons)) stack.setCount(0);
    }

    private static boolean shouldRemove(ItemStack stack, boolean allowRestrictedWeapons) {
        return shouldRemove(stack, allowRestrictedWeapons, false);
    }

    private static boolean shouldRemove(ItemStack stack, boolean allowRestrictedWeapons,
                                        boolean designatedAntiArmor) {
        if (stack.isEmpty()) return false;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return FORBIDDEN_GUN.equals(id)
                || !allowRestrictedWeapons && MATCH_RESTRICTED_GUNS.contains(id)
                && !(designatedAntiArmor && id.equals("tacz:rpg7"));
    }
}
