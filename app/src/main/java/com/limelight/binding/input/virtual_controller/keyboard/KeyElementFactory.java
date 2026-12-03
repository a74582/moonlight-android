package com.limelight.binding.input.virtual_controller.keyboard;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.widget.Toast;

import com.limelight.GameMenu;
import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.nvstream.NvConnection;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.utils.KeyConfigHelper;
import com.limelight.utils.KeyMapper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds special-key elements from a definition (a small JSON object), so that the built-in
 * catalog, the "Add Keys" dialog and user-created elements all go through the same code.
 *
 * Definition types:
 *   key       {"type":"key","name":"A","code":29,"toggle":false}         Android keycode
 *   mouse     {"type":"mouse","name":"ML","code":1,"toggle":false}       1=left 2=middle 3=right
 *   touchpad  {"type":"touchpad","name":"TP","code":10}                  9, 10 or 11
 *   joystick  {"type":"joystick","up":51,"down":47,"left":29,"right":32,"middle":59,"floating":true}
 *             ("floating" is optional; when absent the "new analog stick" setting decides)
 *   dpad      {"type":"dpad","up":51,"down":47,"left":29,"right":32}
 *   combo     {"type":"combo","name":"Copy","keys":["VK_LCONTROL","VK_C"],"sticky":false}
 *             Windows VK codes, as "VK_*" names or "0x.." hex
 *   wheel     {"type":"wheel","name":"Wheel","slots":[{"id":"key_29","name":"A","def":{key/mouse/combo}}, ...]}
 *             2 to 8 slots; see KeyRadialWheel
 */
public final class KeyElementFactory {

    public static final String TYPE_KEY = "key";
    public static final String TYPE_MOUSE = "mouse";
    public static final String TYPE_TOUCHPAD = "touchpad";
    public static final String TYPE_JOYSTICK = "joystick";
    public static final String TYPE_DPAD = "dpad";
    public static final String TYPE_COMBO = "combo";
    public static final String TYPE_WHEEL = "wheel";

    private static final int DEFAULT_BUTTON_UNITS = 10;

    private KeyElementFactory() {}

    /** An entry of the built-in catalog (keyboard.json plus imported custom keys). */
    public static final class CatalogItem {
        public enum Kind { GRID, JOYSTICK, DPAD }

        public final String elementId;
        public final String label;      // text shown in the "Add Keys" list
        public final JSONObject def;
        public final Kind kind;

        CatalogItem(String elementId, String label, JSONObject def, Kind kind) {
            this.elementId = elementId;
            this.label = label;
            this.def = def;
            this.kind = kind;
        }
    }

    /**
     * Loads the built-in elements in "Add Keys" order: keys, mouse buttons, joysticks,
     * d-pads, then imported custom keys. Returns an empty list if keyboard.json can't be read.
     */
    public static List<CatalogItem> loadCatalog(Context context) {
        List<CatalogItem> items = new ArrayList<>();

        JSONObject data;
        try (InputStream is = context.getAssets().open("config/keyboard.json")) {
            byte[] buffer = new byte[is.available()];
            int read = is.read(buffer);
            data = new JSONObject(new String(buffer, 0, Math.max(read, 0), StandardCharsets.UTF_8))
                    .getJSONObject("data");
        } catch (Exception e) {
            LimeLog.warning("Failed to load keyboard.json: " + e);
            return items;
        }

        try {
            JSONArray keystrokeList = data.getJSONArray("keystroke");
            for (int i = 0; i < keystrokeList.length(); i++) {
                JSONObject obj = keystrokeList.getJSONObject(i);
                int code = obj.optInt("code");
                boolean toggle = obj.optInt("switchButton") == 1;
                String name = obj.optString("name");
                JSONObject def = new JSONObject()
                        .put("type", TYPE_KEY)
                        .put("name", name)
                        .put("code", code)
                        .put("toggle", toggle);
                items.add(new CatalogItem((toggle ? "key_s_" : "key_") + code, name, def, CatalogItem.Kind.GRID));
            }

            JSONArray mouseList = data.getJSONArray("mouse");
            for (int i = 0; i < mouseList.length(); i++) {
                JSONObject obj = mouseList.getJSONObject(i);
                int code = obj.optInt("code");
                boolean toggle = obj.optInt("switchButton") == 1;
                String name = obj.optString("name");
                String elementId = (toggle ? "m_s_" : "m_") + code;
                boolean touchpad = !toggle && (code == 9 || code == 10 || code == 11);
                JSONObject def = new JSONObject()
                        .put("type", touchpad ? TYPE_TOUCHPAD : TYPE_MOUSE)
                        .put("name", name)
                        .put("code", code)
                        .put("toggle", toggle);
                items.add(new CatalogItem(elementId, name, def, CatalogItem.Kind.GRID));
            }

            JSONArray rockerList = data.getJSONArray("rocker");
            for (int i = 0; i < rockerList.length(); i++) {
                JSONObject obj = rockerList.getJSONObject(i);
                JSONObject def = new JSONObject()
                        .put("type", TYPE_JOYSTICK)
                        .put("up", obj.optInt("upCode"))
                        .put("down", obj.optInt("downCode"))
                        .put("left", obj.optInt("leftCode"))
                        .put("right", obj.optInt("rightCode"))
                        .put("middle", obj.optInt("middleCode"));
                items.add(new CatalogItem(obj.optString("elementId"),
                        obj.optString("name") + " (Joystick)", def, CatalogItem.Kind.JOYSTICK));
            }

            JSONArray dpadList = data.getJSONArray("dpad");
            for (int i = 0; i < dpadList.length(); i++) {
                JSONObject obj = dpadList.getJSONObject(i);
                JSONObject def = new JSONObject()
                        .put("type", TYPE_DPAD)
                        .put("up", obj.optInt("upCode"))
                        .put("down", obj.optInt("downCode"))
                        .put("left", obj.optInt("leftCode"))
                        .put("right", obj.optInt("rightCode"));
                items.add(new CatalogItem(obj.optString("elementId"),
                        obj.optString("name") + " (D-Pad)", def, CatalogItem.Kind.DPAD));
            }
        } catch (JSONException e) {
            LimeLog.warning("Malformed keyboard.json: " + e);
            return items;
        }

        items.addAll(loadCustomKeys(context));
        return items;
    }

    private static List<CatalogItem> loadCustomKeys(Context context) {
        List<CatalogItem> items = new ArrayList<>();
        SharedPreferences preferences = context.getSharedPreferences(GameMenu.PREF_NAME, Activity.MODE_PRIVATE);
        String value = preferences.getString(GameMenu.KEY_NAME, "");
        if (TextUtils.isEmpty(value)) {
            return items;
        }

        try {
            KeyConfigHelper.ShortcutFile shortcutFile = KeyConfigHelper.parseShortcutFile(value);
            if (shortcutFile == null || shortcutFile.data == null) {
                return items;
            }
            List<KeyConfigHelper.Shortcut> data = shortcutFile.data;
            for (int idx = 0; idx < data.size(); idx++) {
                KeyConfigHelper.Shortcut sc = data.get(idx);
                // Validate now so a bad file is reported once, like before
                parseKeyCodes(sc.keys);

                String id = (sc.id == null || sc.id.isEmpty()) ? Integer.toString(idx) : sc.id;
                JSONObject def = new JSONObject()
                        .put("type", TYPE_COMBO)
                        .put("name", sc.name)
                        .put("keys", new JSONArray(sc.keys))
                        .put("sticky", sc.sticky);
                items.add(new CatalogItem("custom_" + id,
                        context.getString(R.string.keyboard_key_custom, sc.name), def, CatalogItem.Kind.GRID));
            }
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(context, context.getString(R.string.wrong_import_format), Toast.LENGTH_SHORT).show();
            items.clear();
        }
        return items;
    }

    /** Whether a catalog item can be used as a wheel slot (keys, mouse buttons and combos). */
    public static boolean isWheelSlotType(JSONObject def) {
        String type = def.optString("type");
        return TYPE_KEY.equals(type) || TYPE_MOUSE.equals(type) || TYPE_COMBO.equals(type);
    }

    /**
     * Converts custom key names ("VK_*" constants of KeyMapper, or "0x.." hex) into
     * Windows VK codes.
     */
    public static short[] parseKeyCodes(List<String> keys) {
        short[] codes = new short[keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            String code = keys.get(i);
            int keycode;
            if (code.startsWith("0x")) {
                keycode = Integer.parseInt(code.substring(2), 16);
            } else if (code.startsWith("VK_")) {
                try {
                    Field field = KeyMapper.class.getDeclaredField(code);
                    keycode = field.getInt(null);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalArgumentException("Unknown key code: " + code, e);
                }
            } else {
                throw new IllegalArgumentException("Unknown key code: " + code);
            }
            codes[i] = (short) keycode;
        }
        return codes;
    }

    static List<String> jsonStrings(JSONArray array) throws JSONException {
        List<String> list = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            list.add(array.getString(i));
        }
        return list;
    }

    /** Grid units (of the 128x72 layout grid) for one regular button on this screen. */
    public static int buttonUnits(DisplayMetrics screen) {
        int units = DEFAULT_BUTTON_UNITS;
        int w = KeyBoardControllerConfigurationLoader.screenScale(units, screen.heightPixels);
        int maxW = screen.widthPixels / 18;
        if (w > maxW) {
            units = KeyBoardControllerConfigurationLoader.screenScaleSwitch(maxW, screen.heightPixels);
        }
        return units;
    }

    /** Size in pixels of one regular button on this screen. */
    public static int buttonSize(DisplayMetrics screen) {
        return KeyBoardControllerConfigurationLoader.screenScale(buttonUnits(screen), screen.heightPixels);
    }

    /** Default size of an element: joysticks and d-pads are 2.5 buttons wide, wheels 1.5. */
    public static int defaultSize(JSONObject def, int buttonSize) {
        String type = def.optString("type");
        if (TYPE_JOYSTICK.equals(type) || TYPE_DPAD.equals(type)) {
            return (int) (buttonSize * 2.5);
        }
        if (TYPE_WHEEL.equals(type)) {
            return (int) (buttonSize * 1.5);
        }
        return buttonSize;
    }

    /**
     * Builds the element described by def. Returns null for an unknown type, so a layout
     * saved by a newer build doesn't break an older one.
     */
    public static keyBoardVirtualControllerElement create(String elementId, JSONObject def,
                                                          KeyBoardController controller, NvConnection conn,
                                                          Context context, PreferenceConfiguration config)
            throws JSONException {
        String type = def.getString("type");
        switch (type) {
            case TYPE_KEY: {
                int code = def.getInt("code");
                KeyBoardDigitalButton button = KeyBoardControllerConfigurationLoader.createDigitalButton(
                        elementId, code, 0, 1, def.optString("name"), -1,
                        config.stickyModifierKey && KeyBoardControllerConfigurationLoader.isModifierKey(code),
                        controller, context);
                if (def.optBoolean("toggle")) {
                    button.setEnableSwitchDown(true);
                }
                return button;
            }
            case TYPE_MOUSE: {
                int code = def.getInt("code");
                KeyBoardDigitalButton button = KeyBoardControllerConfigurationLoader.createDigitalButton(
                        elementId, code, 1, 1, def.optString("name"), -1,
                        config.stickyModifierKey && KeyBoardControllerConfigurationLoader.isModifierKey(code),
                        controller, context);
                if (def.optBoolean("toggle")) {
                    button.setEnableSwitchDown(true);
                }
                return button;
            }
            case TYPE_TOUCHPAD:
                return KeyBoardControllerConfigurationLoader.createDigitalTouchButton(
                        elementId, def.getInt("code"), 1, 1, def.optString("name"), -1, controller, context);
            case TYPE_JOYSTICK: {
                int[] keys = new int[]{
                        def.getInt("up"), def.getInt("down"), def.getInt("left"), def.getInt("right"),
                        def.optInt("middle")
                };
                boolean floating = def.has("floating") ? def.getBoolean("floating") : config.enableNewAnalogStick;
                return floating
                        ? KeyBoardControllerConfigurationLoader.createKeyBoardAnalogStickButtonFree(controller, elementId, context, keys)
                        : KeyBoardControllerConfigurationLoader.createKeyBoardAnalogStickButton(controller, elementId, context, keys);
            }
            case TYPE_DPAD:
                return KeyBoardControllerConfigurationLoader.createDiaitalPadButton(
                        elementId, def.getInt("left"), def.getInt("right"), def.getInt("up"), def.getInt("down"),
                        controller, context);
            case TYPE_COMBO:
                return KeyBoardControllerConfigurationLoader.createCustomButton(
                        elementId, parseKeyCodes(jsonStrings(def.getJSONArray("keys"))), 1,
                        def.optString("name"), -1, def.optBoolean("sticky"), controller, conn, context);
            case TYPE_WHEEL:
                return new KeyRadialWheel(controller, conn, context, elementId, def);
            default:
                LimeLog.warning("Unknown special key element type: " + type);
                return null;
        }
    }
}
