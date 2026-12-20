package net.nekoyuni.SimpleEnemyMod.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

public class KeyBindings {

    public static final String KEY_CATEGORY_SEM = "key.category.simpleenemymod.general";
    public static final String KEY_COMMANDER_MENU = "key.simpleenemymod.commander_menu";
    public static final String KEY_BOMB_ACTION = "key.simpleenemymod.bomb_action";
    public static final String KEY_MAP = "key.simpleenemymod.map";
    public static final String KEY_MINIMAP_TOGGLE = "key.simpleenemymod.minimap_toggle";
    public static final String KEY_MINIMAP_ZOOM_IN = "key.simpleenemymod.minimap_zoom_in";
    public static final String KEY_MINIMAP_ZOOM_OUT = "key.simpleenemymod.minimap_zoom_out";
    public static final String KEY_MINIMAP_SIZE_DOWN = "key.simpleenemymod.minimap_size_down";
    public static final String KEY_MINIMAP_SIZE_UP = "key.simpleenemymod.minimap_size_up";
    public static final String KEY_OBJECTIVE_MARKERS = "key.simpleenemymod.objective_markers";

    public static final KeyMapping COMMANDER_MENU_KEY = new KeyMapping(
            KEY_COMMANDER_MENU,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            KEY_CATEGORY_SEM
    );

    public static final KeyMapping BOMB_ACTION_KEY = new KeyMapping(
            KEY_BOMB_ACTION,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            KEY_CATEGORY_SEM
    );

    public static final KeyMapping MAP_KEY = new KeyMapping(
            KEY_MAP,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_M,
            KEY_CATEGORY_SEM
    );

    public static final KeyMapping MINIMAP_TOGGLE_KEY = new KeyMapping(
            KEY_MINIMAP_TOGGLE,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_N,
            KEY_CATEGORY_SEM
    );

    public static final KeyMapping MINIMAP_ZOOM_IN_KEY = new KeyMapping(
            KEY_MINIMAP_ZOOM_IN,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_RIGHT_BRACKET,
            KEY_CATEGORY_SEM
    );

    public static final KeyMapping MINIMAP_ZOOM_OUT_KEY = new KeyMapping(
            KEY_MINIMAP_ZOOM_OUT,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_BRACKET,
            KEY_CATEGORY_SEM
    );
    public static final KeyMapping MINIMAP_SIZE_DOWN_KEY = new KeyMapping(
            KEY_MINIMAP_SIZE_DOWN, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_MINUS, KEY_CATEGORY_SEM);

    public static final KeyMapping MINIMAP_SIZE_UP_KEY = new KeyMapping(
            KEY_MINIMAP_SIZE_UP, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_EQUAL, KEY_CATEGORY_SEM);

    public static final KeyMapping OBJECTIVE_MARKERS_KEY = new KeyMapping(
            KEY_OBJECTIVE_MARKERS, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J, KEY_CATEGORY_SEM);
}
