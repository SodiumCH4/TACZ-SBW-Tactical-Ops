package net.nekoyuni.SimpleEnemyMod.compat.curios;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

public final class BreakthroughParachuteSupport {
    private static final Logger LOGGER = LoggerFactory.getLogger(BreakthroughParachuteSupport.class);
    private static final String CURIOS_API = "top.theillusivec4.curios.api.CuriosApi";
    private static final String GRANTED_TAG = "simpleenemymod_breakthrough_granted";
    private static final String OPEN_TAG = "Open";
    private static final ResourceLocation PARACHUTE_ID = ResourceLocation.tryParse("superbwarfare:parachute");
    private static final Set<String> LOGGED_FAILURES = new HashSet<>();

    private BreakthroughParachuteSupport() {
    }

    public static boolean equipIfMissing(LivingEntity entity) {
        if (!ModList.get().isLoaded("curios") || !ModList.get().isLoaded("superbwarfare")) return false;
        if (PARACHUTE_ID == null) return false;
        Item parachute = BuiltInRegistries.ITEM.get(PARACHUTE_ID);
        if (parachute == null || parachute == net.minecraft.world.item.Items.AIR) return false;
        try {
            Object inventory = getInventory(entity);
            if (inventory == null) return false;
            ItemStack current = getBackStack(inventory);
            if (!current.isEmpty()) return current.is(parachute);
            ItemStack granted = new ItemStack(parachute);
            granted.getOrCreateTag().putBoolean(GRANTED_TAG, true);
            setBackStack(inventory, granted);
            return getBackStack(inventory).is(parachute);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            logFailure("equip", exception);
            return false;
        }
    }

    public static boolean openIfEquipped(LivingEntity entity) {
        if (!ModList.get().isLoaded("curios") || !ModList.get().isLoaded("superbwarfare")) return false;
        if (PARACHUTE_ID == null) return false;
        Item parachute = BuiltInRegistries.ITEM.get(PARACHUTE_ID);
        if (parachute == null || parachute == net.minecraft.world.item.Items.AIR) return false;
        try {
            Object inventory = getInventory(entity);
            if (inventory == null) return false;
            ItemStack stack = getBackStack(inventory);
            if (!stack.is(parachute)) return false;
            stack.getOrCreateTag().putBoolean(OPEN_TAG, true);
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            logFailure("open", exception);
            return false;
        }
    }

    public static void removeGranted(LivingEntity entity) {
        if (!ModList.get().isLoaded("curios")) return;
        try {
            Object inventory = getInventory(entity);
            if (inventory == null) return;
            ItemStack stack = getBackStack(inventory);
            if (stack.isEmpty() || !stack.hasTag() || !stack.getTag().getBoolean(GRANTED_TAG)) return;
            setBackStack(inventory, ItemStack.EMPTY);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            logFailure("remove", exception);
        }
    }

    private static Object getInventory(LivingEntity entity) throws ReflectiveOperationException {
        Class<?> api = Class.forName(CURIOS_API);
        Object result = api.getMethod("getCuriosInventory", LivingEntity.class).invoke(null, entity);
        return result instanceof Optional<?> optional ? optional.orElse(null) : null;
    }

    private static ItemStack getBackStack(Object inventory) throws ReflectiveOperationException {
        Object result = findMethod(inventory.getClass(), "getStacksHandler", String.class)
                .invoke(inventory, "back");
        if (!(result instanceof Optional<?> optional) || optional.isEmpty()) return ItemStack.EMPTY;
        Object handler = optional.get();
        Object itemHandler = findMethod(handler.getClass(), "getStacks").invoke(handler);
        Object stack = findMethod(itemHandler.getClass(), "getStackInSlot", int.class).invoke(itemHandler, 0);
        return stack instanceof ItemStack itemStack ? itemStack : ItemStack.EMPTY;
    }

    private static void setBackStack(Object inventory, ItemStack stack) throws ReflectiveOperationException {
        Method method = findMethod(inventory.getClass(), "setEquippedCurio",
                String.class, int.class, ItemStack.class);
        method.invoke(inventory, "back", 0, stack);
    }

    private static Method findMethod(Class<?> type, String name, Class<?>... parameters)
            throws NoSuchMethodException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                return current.getMethod(name, parameters);
            } catch (NoSuchMethodException ignored) {
                for (Class<?> implemented : current.getInterfaces()) {
                    try {
                        return implemented.getMethod(name, parameters);
                    } catch (NoSuchMethodException ignoredInterface) {
                        // Continue through the implemented interfaces.
                    }
                }
            }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    private static void logFailure(String action, Exception exception) {
        Throwable cause = exception instanceof InvocationTargetException invocation
                && invocation.getCause() != null ? invocation.getCause() : exception;
        if (LOGGED_FAILURES.add(action)) {
            LOGGER.error("Unable to {} the SuperbWarfare parachute through Curios.", action, cause);
        }
    }
}
