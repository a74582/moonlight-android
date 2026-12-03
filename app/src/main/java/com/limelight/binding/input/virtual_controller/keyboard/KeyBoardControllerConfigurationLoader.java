/**
 * Created by Karim Mreisi.
 */

package com.limelight.binding.input.virtual_controller.keyboard;

import static com.limelight.binding.input.KeyboardTranslator.getModifier;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.DisplayMetrics;
import android.view.KeyEvent;

import androidx.preference.PreferenceManager;

import com.limelight.LimeLog;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.preferences.PreferenceConfiguration;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class KeyBoardControllerConfigurationLoader {
    public static final String OSC_PREFERENCE = "keyboard_axi_list";
    public static final String OSC_PREFERENCE_VALUE = "OSC_Keyboard";

    /** Prefix of elements created by the user, whose definition is stored with their layout. */
    public static final String USER_ELEMENT_PREFIX = "user_";

    private static final Set<Integer> MODIFIER_KEY_CODES = new HashSet<>();

    static {
        MODIFIER_KEY_CODES.add(KeyEvent.KEYCODE_ALT_LEFT);
        MODIFIER_KEY_CODES.add(KeyEvent.KEYCODE_ALT_RIGHT);
        MODIFIER_KEY_CODES.add(KeyEvent.KEYCODE_CTRL_LEFT);
        MODIFIER_KEY_CODES.add(KeyEvent.KEYCODE_CTRL_RIGHT);
        MODIFIER_KEY_CODES.add(KeyEvent.KEYCODE_SHIFT_LEFT);
        MODIFIER_KEY_CODES.add(KeyEvent.KEYCODE_SHIFT_RIGHT);
        MODIFIER_KEY_CODES.add(KeyEvent.KEYCODE_META_LEFT);
        MODIFIER_KEY_CODES.add(KeyEvent.KEYCODE_META_RIGHT);
    }

    public static boolean isModifierKey(int keyCode) {
        return MODIFIER_KEY_CODES.contains(keyCode);
    }

    // The default controls are specified using a grid of 128*72 cells at 16:9
    public static int screenScale(int units, int height) {
        return (int) (((float) height / (float) 72) * (float) units);
    }

    public static int screenScaleSwitch(int result, int height) {
        return result * 72 / height;
    }

    public static KeyboardDigitalPadButton createDiaitalPadButton(String elementId, int keyCodeLeft, int keyCodeRight, int keyCodeUp, int keyCodeDown, final KeyBoardController controller, final Context context) {
        KeyboardDigitalPadButton button = new KeyboardDigitalPadButton(controller, context, elementId);
        button.addDigitalPadListener(new KeyboardDigitalPadButton.DigitalPadListener() {
            @Override
            public void onDirectionChange(int direction) {
                if ((direction & KeyboardDigitalPadButton.DIGITAL_PAD_DIRECTION_LEFT) != 0) {
                    KeyEvent event = new KeyEvent(KeyEvent.ACTION_DOWN, keyCodeLeft);
                    event.setSource(3);
                    controller.sendKeyEvent(event);
                } else {
                    KeyEvent event = new KeyEvent(KeyEvent.ACTION_UP, keyCodeLeft);
                    event.setSource(3);
                    controller.sendKeyEvent(event);
                }
                if ((direction & KeyboardDigitalPadButton.DIGITAL_PAD_DIRECTION_RIGHT) != 0) {
                    KeyEvent event = new KeyEvent(KeyEvent.ACTION_DOWN, keyCodeRight);
                    event.setSource(3);
                    controller.sendKeyEvent(event);
                } else {
                    KeyEvent event = new KeyEvent(KeyEvent.ACTION_UP, keyCodeRight);
                    event.setSource(3);
                    controller.sendKeyEvent(event);
                }
                if ((direction & KeyboardDigitalPadButton.DIGITAL_PAD_DIRECTION_UP) != 0) {
                    KeyEvent event = new KeyEvent(KeyEvent.ACTION_DOWN, keyCodeUp);
                    event.setSource(3);
                    controller.sendKeyEvent(event);
                } else {
                    KeyEvent event = new KeyEvent(KeyEvent.ACTION_UP, keyCodeUp);
                    event.setSource(3);
                    controller.sendKeyEvent(event);
                }
                if ((direction & KeyboardDigitalPadButton.DIGITAL_PAD_DIRECTION_DOWN) != 0) {
                    KeyEvent event = new KeyEvent(KeyEvent.ACTION_DOWN, keyCodeDown);
                    event.setSource(3);
                    controller.sendKeyEvent(event);
                } else {
                    KeyEvent event = new KeyEvent(KeyEvent.ACTION_UP, keyCodeDown);
                    event.setSource(3);
                    controller.sendKeyEvent(event);
                }
            }
        });
        return button;
    }


    public static KeyBoardAnalogStickButton createKeyBoardAnalogStickButton(final KeyBoardController controller, String elementId, final Context context, int[] keylist) {

        KeyBoardAnalogStickButton analogStick = new KeyBoardAnalogStickButton(controller, elementId, context, keylist);
        analogStick.setListener(new KeyBoardAnalogStickButton.KeyBoardAnalogStickListener() {
            @Override
            public void onkeyEvent(int code, boolean isPress) {
                KeyEvent keyEvent = new KeyEvent(isPress ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, code);
                keyEvent.setSource(2);
                controller.sendKeyEvent(keyEvent);
            }
        });

        return analogStick;

    }

    static KeyBoardAnalogStickButtonFree createKeyBoardAnalogStickButtonFree(final KeyBoardController controller, String elementId, final Context context, int[] keylist) {

        KeyBoardAnalogStickButtonFree analogStick = new KeyBoardAnalogStickButtonFree(controller, elementId, context, keylist);
        analogStick.setListener(new KeyBoardAnalogStickButtonFree.KeyBoardAnalogStickListener() {
            @Override
            public void onkeyEvent(int code, boolean isPress) {
                KeyEvent keyEvent = new KeyEvent(isPress ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, code);
                keyEvent.setSource(2);
                controller.sendKeyEvent(keyEvent);
            }
        });

        return analogStick;

    }

    public static KeyBoardDigitalButton createDigitalButton(
            final String elementId,
            final int keyShort,
            final int type,
            final int layer,
            final String text,
            final int icon,
            final boolean sticky,
            final KeyBoardController controller,
            final Context context) {
        KeyBoardDigitalButton button = new KeyBoardDigitalButton(controller, elementId, layer, context);
        button.setText(text);
        button.setIcon(icon);

        if (elementId.startsWith("m_s_") || elementId.startsWith("key_s_")) {
            button.setEnableSwitchDown(true);
        }

        if (sticky) {
            button.addDigitalButtonListener(new KeyBoardDigitalButton.DigitalButtonListener() {
                @Override
                public void onClick() {
                    if (button.isSticky()) {
                        button.setSticky(false);
                        return;
                    }
                    KeyEvent keyEvent = new KeyEvent(KeyEvent.ACTION_DOWN, keyShort);
                    keyEvent.setSource(type);
                    controller.sendKeyEvent(keyEvent);
                }

                @Override
                public void onLongClick() {
                    button.setSticky(true);
                    controller.vibrate(-1);
                }

                @Override
                public void onRelease() {
                    if (button.isSticky()) {
                        return;
                    }
                    KeyEvent keyEvent = new KeyEvent(KeyEvent.ACTION_UP, keyShort);
                    keyEvent.setSource(type);
                    controller.sendKeyEvent(keyEvent);
                }
            });
        } else {
            button.addDigitalButtonListener(new KeyBoardDigitalButton.DigitalButtonListener() {
                @Override
                public void onClick() {
                    KeyEvent keyEvent = new KeyEvent(KeyEvent.ACTION_DOWN, keyShort);
                    keyEvent.setSource(type);
                    controller.sendKeyEvent(keyEvent);
                }

                @Override
                public void onLongClick() {
                }

                @Override
                public void onRelease() {
                    KeyEvent keyEvent = new KeyEvent(KeyEvent.ACTION_UP, keyShort);
                    keyEvent.setSource(type);
                    controller.sendKeyEvent(keyEvent);
                }
            });
        }

        return button;
    }

    public static KeyBoardDigitalButton createCustomButton(
            String elementId,
            final short[] keys,
            final int layer,
            final String text,
            final int icon,
            final boolean sticky,
            final KeyBoardController controller,
            final NvConnection conn,
            final Context context
    ) {
        KeyBoardDigitalButton button = new KeyBoardDigitalButton(controller, elementId, layer, context);
        button.setText(text);
        button.setIcon(icon);

        if (sticky) {
            button.addDigitalButtonListener(new KeyBoardDigitalButton.DigitalButtonListener() {
                @Override
                public void onClick() {
                    if (button.isSticky()) {
                        button.setSticky(false);
                        return;
                    }

                    final byte[] modifier = {(byte) 0};

                    for (short key : keys) {
                        conn.sendKeyboardInput(key, KeyboardPacket.KEY_DOWN, modifier[0], (byte) 0);

                        modifier[0] |= getModifier(key);
                    }
                }

                @Override
                public void onLongClick() {
                    button.setSticky(true);
                    controller.vibrate(-1);
                }

                @Override
                public void onRelease() {
                    if (button.isSticky()) {
                        return;
                    }

                    final byte[] modifier = {(byte) 0};

                    for (int i = keys.length - 1; i >= 0; i--) {
                        modifier[0] &= (byte) ~getModifier(keys[i]);
                        conn.sendKeyboardInput(keys[i], KeyboardPacket.KEY_UP, modifier[0], (byte) 0);
                    }
                }
            });
        } else {
            button.addDigitalButtonListener(new KeyBoardDigitalButton.DigitalButtonListener() {
                private final byte[] modifier = new byte[1];

                @Override
                public void onClick() {
                    controller.vibrate(KeyEvent.ACTION_DOWN);
                    // Press keys down
                    modifier[0] = 0;
                    for (short key : keys) {
                        conn.sendKeyboardInput(key, KeyboardPacket.KEY_DOWN, modifier[0], (byte) 0);
                        modifier[0] |= getModifier(key);
                    }
                }

                @Override
                public void onLongClick() {
                    // Nothing to do for non-sticky buttons
                }

                @Override
                public void onRelease() {
                    controller.vibrate(KeyEvent.ACTION_UP);
                    // Release keys
                    for (int i = keys.length - 1; i >= 0; i--) {
                        short key = keys[i];
                        modifier[0] &= (byte) ~getModifier(key);
                        conn.sendKeyboardInput(key, KeyboardPacket.KEY_UP, modifier[0], (byte) 0);
                    }
                }
            });
        }
        return button;
    }


    public static KeyBoardTouchPadButton createDigitalTouchButton(
            final String elementId,
            final int keyShort,
            final int type,
            final int layer,
            final String text,
            final int icon,
            final KeyBoardController controller,
            final Context context) {
        KeyBoardTouchPadButton button = new KeyBoardTouchPadButton(controller, elementId, layer, context);
        button.setText(text);
        button.setIcon(icon);
        button.addDigitalButtonListener(new KeyBoardTouchPadButton.DigitalButtonListener() {
            @Override
            public void onClick() {
                int code = keyShort == 9 ? 3 : 1;
                KeyEvent keyEvent = new KeyEvent(KeyEvent.ACTION_DOWN, code);
                keyEvent.setSource(type);
                controller.sendKeyEvent(keyEvent);
            }

            @Override
            public void onLongClick() {
            }

            @Override
            public void onMove(int x, int y) {
                controller.sendMouseMove(x, y);
            }

            @Override
            public void onRelease() {
                int code = keyShort == 9 ? 3 : 1;
                KeyEvent keyEvent = new KeyEvent(KeyEvent.ACTION_UP, code);
                keyEvent.setSource(type);
                controller.sendKeyEvent(keyEvent);

            }
        });

        return button;
    }

    // Fixed positions of the built-in joystick and d-pad, in units of the 128x72 grid
    private static final int DPAD_X = 92;
    private static final int STICK_X = 4;
    private static final int STICK_Y = 41;
    private static final int GRID_COLUMNS = 14;

    public static void createDefaultLayout(final KeyBoardController controller, final Context context, final NvConnection conn) {
        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        PreferenceConfiguration config = PreferenceConfiguration.readPreferences(context);

        int height = screen.heightPixels;
        int rightDisplacement = screen.widthPixels - screen.heightPixels * 16 / 9;
        int units = KeyElementFactory.buttonUnits(screen);
        int w = screenScale(units, height);

        List<KeyElementFactory.CatalogItem> catalog = KeyElementFactory.loadCatalog(context);

        // Joysticks and d-pads first, then the button grid, to keep the original stacking order
        for (KeyElementFactory.CatalogItem item : catalog) {
            if (item.kind == KeyElementFactory.CatalogItem.Kind.DPAD) {
                addCatalogElement(item, controller, conn, context, config,
                        screenScale(DPAD_X, height) + rightDisplacement, screenScale(STICK_Y, height), (int) (w * 2.5));
            }
        }
        for (KeyElementFactory.CatalogItem item : catalog) {
            if (item.kind == KeyElementFactory.CatalogItem.Kind.JOYSTICK) {
                addCatalogElement(item, controller, conn, context, config,
                        screenScale(STICK_X, height), screenScale(STICK_Y, height), (int) (w * 2.5));
            }
        }

        int i = 0;
        for (KeyElementFactory.CatalogItem item : catalog) {
            if (item.kind != KeyElementFactory.CatalogItem.Kind.GRID) {
                continue;
            }
            int x = screenScale(1 + (i % GRID_COLUMNS) * units, height);
            int y = screenScale(units + (i / GRID_COLUMNS) * units, height);
            addCatalogElement(item, controller, conn, context, config, x, y, w);
            i++;
        }
    }

    private static void addCatalogElement(KeyElementFactory.CatalogItem item, KeyBoardController controller,
                                          NvConnection conn, Context context, PreferenceConfiguration config,
                                          int x, int y, int size) {
        try {
            keyBoardVirtualControllerElement element =
                    KeyElementFactory.create(item.elementId, item.def, controller, conn, context, config);
            if (element != null) {
                controller.addElement(element, x, y, size, size);
            }
        } catch (Exception e) {
            LimeLog.warning("Failed to create special key " + item.elementId + ": " + e);
        }
    }

    /**
     * Creates the elements the user added (stored as "user_*" entries with a "DEF" definition
     * in the current layout preset). Their position, size and state are applied afterwards by
     * loadFromPreferences(), like for every other element.
     */
    public static void loadUserElements(final KeyBoardController controller, final Context context, final NvConnection conn) {
        String name = PreferenceManager.getDefaultSharedPreferences(context).getString(OSC_PREFERENCE, OSC_PREFERENCE_VALUE);
        SharedPreferences pref = context.getSharedPreferences(name, Activity.MODE_PRIVATE);
        PreferenceConfiguration config = PreferenceConfiguration.readPreferences(context);

        for (Map.Entry<String, ?> entry : pref.getAll().entrySet()) {
            String elementId = entry.getKey();
            if (!elementId.startsWith(USER_ELEMENT_PREFIX) || !(entry.getValue() instanceof String)) {
                continue;
            }
            try {
                JSONObject configuration = new JSONObject((String) entry.getValue());
                JSONObject def = configuration.optJSONObject("DEF");
                if (def == null) {
                    continue;
                }
                keyBoardVirtualControllerElement element =
                        KeyElementFactory.create(elementId, def, controller, conn, context, config);
                if (element == null) {
                    // Unknown type (e.g. saved by a newer build): leave the entry untouched
                    continue;
                }
                element.setUserDefinition(def);
                controller.addElement(element,
                        configuration.getInt("LEFT"), configuration.getInt("TOP"),
                        configuration.getInt("WIDTH"), configuration.getInt("HEIGHT"));
            } catch (Exception e) {
                LimeLog.warning("Failed to load special key " + elementId + ": " + e);
            }
        }
    }

    /**
     * Presses (down) or releases (up) a combo of Windows VK codes, keeping the modifier flags
     * consistent: keys go down in order and come up in reverse order.
     */
    static void sendCombo(NvConnection conn, short[] keys, boolean down) {
        byte modifier = 0;
        if (down) {
            for (short key : keys) {
                conn.sendKeyboardInput(key, KeyboardPacket.KEY_DOWN, modifier, (byte) 0);
                modifier |= getModifier(key);
            }
        } else {
            for (short key : keys) {
                modifier |= getModifier(key);
            }
            for (int i = keys.length - 1; i >= 0; i--) {
                modifier &= (byte) ~getModifier(keys[i]);
                conn.sendKeyboardInput(keys[i], KeyboardPacket.KEY_UP, modifier, (byte) 0);
            }
        }
    }

    /** Removes one element's saved entry from the current layout preset. */
    public static void removeFromProfile(final Context context, final String elementId) {
        String name = PreferenceManager.getDefaultSharedPreferences(context).getString(OSC_PREFERENCE, OSC_PREFERENCE_VALUE);
        context.getSharedPreferences(name, Activity.MODE_PRIVATE).edit().remove(elementId).apply();
    }

    public static void saveProfile(final KeyBoardController controller,
                                   final Context context) {
        String name = PreferenceManager.getDefaultSharedPreferences(context).getString(OSC_PREFERENCE, OSC_PREFERENCE_VALUE);

        SharedPreferences.Editor prefEditor = context.getSharedPreferences(name, Activity.MODE_PRIVATE).edit();

        for (keyBoardVirtualControllerElement element : controller.getElements()) {
            String prefKey = "" + element.elementId;
            try {
                prefEditor.putString(prefKey, element.getConfiguration().toString());
            } catch (JSONException e) {
                e.printStackTrace();
            }
        }
        prefEditor.apply();
    }

    public static void loadFromPreferences(final KeyBoardController controller, final Context context) {
        String name = PreferenceManager.getDefaultSharedPreferences(context).getString(OSC_PREFERENCE, OSC_PREFERENCE_VALUE);

        SharedPreferences pref = context.getSharedPreferences(name, Activity.MODE_PRIVATE);

        for (keyBoardVirtualControllerElement element : controller.getElements()) {
            String prefKey = "" + element.elementId;

            String jsonConfig = pref.getString(prefKey, null);
            if (jsonConfig != null) {
                try {
                    element.loadConfiguration(new JSONObject(jsonConfig));
                } catch (JSONException e) {
                    e.printStackTrace();

                    // Remove the corrupt element from the preferences
                    pref.edit().remove(prefKey).apply();
                }
            }
        }
    }
}
