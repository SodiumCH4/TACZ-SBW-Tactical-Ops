package net.nekoyuni.SimpleEnemyMod.entity.equipment;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.nekoyuni.SimpleEnemyMod.entity.unit.AbstractUnit;
import net.nekoyuni.SimpleEnemyMod.entity.unit.util.UnitFactionTags;
import net.nekoyuni.SimpleEnemyMod.match.MatchManager;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ArmorPresetRegistry {
    private static final Logger LOGGER = LoggerFactory.getLogger(ArmorPresetRegistry.class);
    private static final List<String> CATEGORIES = List.of("Civilian", "Military", "Police");
    private static final List<String> UNSUPPORTED_PLATE_ITEMS = List.of(
            "brimm:iron_plate", "brimm:diamond_plate", "brimm:nether_plate");
    private static final Map<String, Map<String, ArmorKit>> KITS = new LinkedHashMap<>();
    private static final Map<MatchManager.Team, ArmorKit> SELECTED = new EnumMap<>(MatchManager.Team.class);
    private static final Path JSON_PATH = FMLPaths.CONFIGDIR.get()
            .resolve("simpleenemymod").resolve("armor_presets.json");

    static {
        for (String category : CATEGORIES) KITS.put(category, new LinkedHashMap<>());
    }

    private ArmorPresetRegistry() {
    }

    public static boolean reload() {
        Map<String, Map<String, ArmorKit>> parsed = emptyCategories();
        InputStream input = null;
        try {
            input = Files.isRegularFile(JSON_PATH)
                    ? Files.newInputStream(JSON_PATH)
                    : ArmorPresetRegistry.class.getResourceAsStream(
                            "/data/simpleenemymod/armor_presets.json");
            if (input == null) {
                LOGGER.error("Bundled armor preset JSON is missing; expected /data/simpleenemymod/armor_presets.json");
                clear();
                return false;
            }
            try (InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                JsonElement root = JsonParser.parseReader(reader);
                if (!root.isJsonObject()) throw new JsonParseException("Preset root must be a JSON object.");
                JsonObject rootObject = root.getAsJsonObject();
                for (String category : CATEGORIES) {
                    JsonElement categoryElement = rootObject.get(category);
                    if (categoryElement == null || !categoryElement.isJsonObject()) {
                        LOGGER.warn("Armor preset JSON has no object for category '{}'.", category);
                        continue;
                    }
                    for (var kitEntry : categoryElement.getAsJsonObject().entrySet()) {
                        if (!kitEntry.getValue().isJsonObject()) {
                            LOGGER.warn("Ignoring malformed armor kit '{} / {}'.", category, kitEntry.getKey());
                            continue;
                        }
                        ArmorKit kit = new ArmorKit(kitEntry.getKey());
                        for (var itemEntry : kitEntry.getValue().getAsJsonObject().entrySet()) {
                            EquipmentSlot slot = parseSlot(itemEntry.getKey());
                            if (slot == null || !itemEntry.getValue().isJsonPrimitive()) {
                                LOGGER.warn("Ignoring invalid slot in armor kit '{} / {}'.",
                                        category, kitEntry.getKey());
                                continue;
                            }
                            String itemId = itemEntry.getValue().getAsString().trim();
                            if (!itemId.isBlank() && !UNSUPPORTED_PLATE_ITEMS.contains(itemId)) {
                                kit.items.put(slot, itemId);
                            }
                        }
                        if (!kit.items.isEmpty()) parsed.get(category).put(kit.name, kit);
                    }
                }
                for (String category : rootObject.keySet()) {
                    if (!CATEGORIES.contains(category)) {
                        LOGGER.warn("Ignoring unsupported top-level armor category '{}'.", category);
                    }
                }
            }
        } catch (IOException exception) {
            LOGGER.error("Failed to load armor preset JSON from {}", JSON_PATH, exception);
            clear();
            return false;
        } catch (JsonParseException | IllegalStateException exception) {
            LOGGER.error("Invalid armor preset JSON at {}", JSON_PATH, exception);
            clear();
            return false;
        }

        KITS.clear();
        KITS.putAll(parsed);
        SELECTED.clear();
        findKit("Military", "Ratnik").ifPresent(kit -> SELECTED.put(MatchManager.Team.ATTACKERS, kit));
        findKit("Military", "Us").ifPresent(kit -> SELECTED.put(MatchManager.Team.DEFENDERS, kit));
        LOGGER.info("Loaded armor presets ({} categories) from {}",
                KITS.size(), Files.isRegularFile(JSON_PATH) ? JSON_PATH : "bundled JSON");
        return KITS.values().stream().anyMatch(category -> !category.isEmpty());
    }

    public static boolean select(MatchManager.Team team, String category, String subcategory) {
        String normalizedCategory = normalizeCategory(category);
        if (normalizedCategory == null) return false;
        ArmorKit kit = KITS.getOrDefault(normalizedCategory, Map.of()).entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(subcategory))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
        if (kit == null) return false;
        SELECTED.put(team, kit);
        return true;
    }

    public static boolean select(MatchManager.Team team, String category, String subcategory,
                                 MinecraftServer server) {
        if (!select(team, category, subcategory)) return false;
        for (ServerLevel level : server.getAllLevels()) {
            for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
                if (entity instanceof AbstractUnit unit && armorTeam(unit) == team) apply(unit);
            }
        }
        return true;
    }

    public static List<String> categories() {
        return CATEGORIES;
    }

    public static List<String> kits(String category) {
        String normalized = normalizeCategory(category);
        return normalized == null ? List.of() : List.copyOf(KITS.get(normalized).keySet());
    }

    private static java.util.Optional<ArmorKit> findKit(String category, String name) {
        String normalizedCategory = normalizeCategory(category);
        if (normalizedCategory == null) return java.util.Optional.empty();
        return KITS.getOrDefault(normalizedCategory, Map.of()).entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                .map(Map.Entry::getValue)
                .findFirst();
    }

    public static void apply(AbstractUnit unit) {
        if (!(unit.level() instanceof ServerLevel)) return;
        MatchManager.Team team = armorTeam(unit);
        ArmorKit kit = team == null ? null : SELECTED.get(team);
        if (kit == null) return;
        unit.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        unit.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        unit.setItemSlot(EquipmentSlot.LEGS, ItemStack.EMPTY);
        unit.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        kit.items.forEach((slot, id) -> {
            ResourceLocation itemId = ResourceLocation.tryParse(id);
            if (itemId == null) {
                LOGGER.warn("Skipping invalid armor item id '{}' in kit '{}'", id, kit.name);
                return;
            }
            ItemStack stack = BuiltInRegistries.ITEM.getOptional(itemId)
                    .map(ItemStack::new)
                    .orElseGet(() -> {
                        LOGGER.warn("Skipping unregistered armor item '{}' in kit '{}'", id, kit.name);
                        return ItemStack.EMPTY;
                    });
            if (!stack.isEmpty() && stack.getItem() != Items.AIR) unit.setItemSlot(slot, stack);
        });
    }

    @Nullable
    private static MatchManager.Team armorTeam(AbstractUnit unit) {
        MatchManager.Team team = MatchManager.teamOf(unit);
        if (team != null || MatchManager.isActive()) return team;
        if (UnitFactionTags.isRuUnit(unit)) return MatchManager.Team.ATTACKERS;
        if (UnitFactionTags.isUsUnit(unit)) return MatchManager.Team.DEFENDERS;
        return null;
    }

    private static Map<String, Map<String, ArmorKit>> emptyCategories() {
        Map<String, Map<String, ArmorKit>> result = new LinkedHashMap<>();
        for (String category : CATEGORIES) result.put(category, new LinkedHashMap<>());
        return result;
    }

    private static void clear() {
        KITS.clear();
        KITS.putAll(emptyCategories());
        SELECTED.clear();
    }

    @Nullable
    private static String normalizeCategory(String value) {
        for (String category : CATEGORIES) {
            if (category.equalsIgnoreCase(value.trim())) return category;
        }
        return null;
    }

    private static String normalize(String value) {
        return value.trim().replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    }

    @Nullable
    private static EquipmentSlot parseSlot(String value) {
        return switch (normalize(value)) {
            case "head", "helmet" -> EquipmentSlot.HEAD;
            case "chest", "vest" -> EquipmentSlot.CHEST;
            case "legs", "kneepads" -> EquipmentSlot.LEGS;
            case "feet", "boots" -> EquipmentSlot.FEET;
            default -> null;
        };
    }

    private static final class ArmorKit {
        private final String name;
        private final Map<EquipmentSlot, String> items = new EnumMap<>(EquipmentSlot.class);

        private ArmorKit(String name) {
            this.name = name;
        }
    }
}
