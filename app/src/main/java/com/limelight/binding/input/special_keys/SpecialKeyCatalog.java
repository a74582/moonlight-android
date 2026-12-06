package com.limelight.binding.input.special_keys;

import androidx.annotation.Nullable;

import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.utils.KeyMapper;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Defines the standard keyboard keys, their Windows VK codes, display labels, and arranged
 * physical layout rows for the visual keyboard picker.
 */
public final class SpecialKeyCatalog {

    public static final class KeySpec {
        public final int vkCode;
        public final String label;
        /** Relative width in keyboard units (1.0 = standard letter key) for the picker layout. */
        public final float pickerUnits;
        /** Default width / height aspect ratio when placed on the overlay. */
        public final float defaultAspectRatio;

        KeySpec(int vkCode, String label, float pickerUnits, float defaultAspectRatio) {
            this.vkCode = vkCode;
            this.label = label;
            this.pickerUnits = pickerUnits;
            this.defaultAspectRatio = defaultAspectRatio;
        }
    }

    /** Entry in a visual keyboard row: either a key or a spacer gap (spec == null). */
    public static final class RowItem {
        @Nullable
        public final KeySpec spec;
        public final float units;

        private RowItem(@Nullable KeySpec spec, float units) {
            this.spec = spec;
            this.units = units;
        }

        static RowItem key(int vkCode, String label, float pickerUnits, float defaultAspectRatio) {
            return new RowItem(new KeySpec(vkCode, label, pickerUnits, defaultAspectRatio), pickerUnits);
        }

        static RowItem key(int vkCode, String label) {
            return key(vkCode, label, 1.0f, 1.0f);
        }

        static RowItem spacer(float units) {
            return new RowItem(null, units);
        }
    }

    /** Virtual action codes for mouse buttons and scroll wheel (disjoint from Win32 VK 0x01..0xFE). */
    public static final int ACTION_MOUSE_LEFT = 0x1001;
    public static final int ACTION_MOUSE_RIGHT = 0x1002;
    public static final int ACTION_MOUSE_MIDDLE = 0x1003;
    public static final int ACTION_MOUSE_X1 = 0x1004;
    public static final int ACTION_MOUSE_X2 = 0x1005;
    public static final int ACTION_SCROLL_UP = 0x1010;
    public static final int ACTION_SCROLL_DOWN = 0x1011;

    public static final List<List<RowItem>> FUNCTION_ROW;
    public static final List<List<RowItem>> MAIN_ROWS;
    public static final List<List<RowItem>> NAV_ROWS;
    public static final KeySpec ARROW_UP;
    public static final KeySpec ARROW_LEFT;
    public static final KeySpec ARROW_DOWN;
    public static final KeySpec ARROW_RIGHT;

    public static final KeySpec MOUSE_LEFT;
    public static final KeySpec MOUSE_RIGHT;
    public static final KeySpec MOUSE_MIDDLE;
    public static final KeySpec MOUSE_X1;
    public static final KeySpec MOUSE_X2;
    public static final KeySpec SCROLL_UP;
    public static final KeySpec SCROLL_DOWN;

    private static final Map<Integer, KeySpec> BY_VK = new HashMap<>();

    static {
        List<RowItem> fnRow = new ArrayList<>();
        fnRow.add(RowItem.key(KeyMapper.VK_ESCAPE, "Esc", 1.0f, 1.15f));
        fnRow.add(RowItem.spacer(0.45f));
        fnRow.add(RowItem.key(KeyMapper.VK_F1, "F1"));
        fnRow.add(RowItem.key(KeyMapper.VK_F2, "F2"));
        fnRow.add(RowItem.key(KeyMapper.VK_F3, "F3"));
        fnRow.add(RowItem.key(KeyMapper.VK_F4, "F4"));
        fnRow.add(RowItem.spacer(0.28f));
        fnRow.add(RowItem.key(KeyMapper.VK_F5, "F5"));
        fnRow.add(RowItem.key(KeyMapper.VK_F6, "F6"));
        fnRow.add(RowItem.key(KeyMapper.VK_F7, "F7"));
        fnRow.add(RowItem.key(KeyMapper.VK_F8, "F8"));
        fnRow.add(RowItem.spacer(0.28f));
        fnRow.add(RowItem.key(KeyMapper.VK_F9, "F9"));
        fnRow.add(RowItem.key(KeyMapper.VK_F10, "F10"));
        fnRow.add(RowItem.key(KeyMapper.VK_F11, "F11"));
        fnRow.add(RowItem.key(KeyMapper.VK_F12, "F12"));
        FUNCTION_ROW = Collections.singletonList(Collections.unmodifiableList(fnRow));

        List<List<RowItem>> main = new ArrayList<>();

        // Row 1: numbers
        List<RowItem> r1 = new ArrayList<>();
        r1.add(RowItem.key(KeyMapper.VK_OEM_3, "`"));
        r1.add(RowItem.key(KeyMapper.VK_1, "1"));
        r1.add(RowItem.key(KeyMapper.VK_2, "2"));
        r1.add(RowItem.key(KeyMapper.VK_3, "3"));
        r1.add(RowItem.key(KeyMapper.VK_4, "4"));
        r1.add(RowItem.key(KeyMapper.VK_5, "5"));
        r1.add(RowItem.key(KeyMapper.VK_6, "6"));
        r1.add(RowItem.key(KeyMapper.VK_7, "7"));
        r1.add(RowItem.key(KeyMapper.VK_8, "8"));
        r1.add(RowItem.key(KeyMapper.VK_9, "9"));
        r1.add(RowItem.key(KeyMapper.VK_0, "0"));
        r1.add(RowItem.key(KeyMapper.VK_OEM_MINUS, "-"));
        r1.add(RowItem.key(KeyMapper.VK_OEM_PLUS, "="));
        r1.add(RowItem.key(KeyMapper.VK_BACK, "Bksp", 1.8f, 1.35f));
        main.add(Collections.unmodifiableList(r1));

        // Row 2: QWERTY
        List<RowItem> r2 = new ArrayList<>();
        r2.add(RowItem.key(KeyMapper.VK_TAB, "Tab", 1.4f, 1.2f));
        r2.add(RowItem.key(KeyMapper.VK_Q, "Q"));
        r2.add(RowItem.key(KeyMapper.VK_W, "W"));
        r2.add(RowItem.key(KeyMapper.VK_E, "E"));
        r2.add(RowItem.key(KeyMapper.VK_R, "R"));
        r2.add(RowItem.key(KeyMapper.VK_T, "T"));
        r2.add(RowItem.key(KeyMapper.VK_Y, "Y"));
        r2.add(RowItem.key(KeyMapper.VK_U, "U"));
        r2.add(RowItem.key(KeyMapper.VK_I, "I"));
        r2.add(RowItem.key(KeyMapper.VK_O, "O"));
        r2.add(RowItem.key(KeyMapper.VK_P, "P"));
        r2.add(RowItem.key(KeyMapper.VK_OEM_4, "["));
        r2.add(RowItem.key(KeyMapper.VK_OEM_6, "]"));
        r2.add(RowItem.key(KeyMapper.VK_OEM_5, "\\", 1.4f, 1.0f));
        main.add(Collections.unmodifiableList(r2));

        // Row 3: ASDF
        List<RowItem> r3 = new ArrayList<>();
        r3.add(RowItem.key(KeyMapper.VK_CAPITAL, "Caps", 1.7f, 1.3f));
        r3.add(RowItem.key(KeyMapper.VK_A, "A"));
        r3.add(RowItem.key(KeyMapper.VK_S, "S"));
        r3.add(RowItem.key(KeyMapper.VK_D, "D"));
        r3.add(RowItem.key(KeyMapper.VK_F, "F"));
        r3.add(RowItem.key(KeyMapper.VK_G, "G"));
        r3.add(RowItem.key(KeyMapper.VK_H, "H"));
        r3.add(RowItem.key(KeyMapper.VK_J, "J"));
        r3.add(RowItem.key(KeyMapper.VK_K, "K"));
        r3.add(RowItem.key(KeyMapper.VK_L, "L"));
        r3.add(RowItem.key(KeyMapper.VK_OEM_1, ";"));
        r3.add(RowItem.key(KeyMapper.VK_OEM_7, "'"));
        r3.add(RowItem.key(KeyMapper.VK_RETURN, "Enter", 2.1f, 1.45f));
        main.add(Collections.unmodifiableList(r3));

        // Row 4: ZXCV
        List<RowItem> r4 = new ArrayList<>();
        r4.add(RowItem.key(KeyMapper.VK_LSHIFT, "Shift", 2.15f, 1.45f));
        r4.add(RowItem.key(KeyMapper.VK_Z, "Z"));
        r4.add(RowItem.key(KeyMapper.VK_X, "X"));
        r4.add(RowItem.key(KeyMapper.VK_C, "C"));
        r4.add(RowItem.key(KeyMapper.VK_V, "V"));
        r4.add(RowItem.key(KeyMapper.VK_B, "B"));
        r4.add(RowItem.key(KeyMapper.VK_N, "N"));
        r4.add(RowItem.key(KeyMapper.VK_M, "M"));
        r4.add(RowItem.key(KeyMapper.VK_OEM_COMMA, ","));
        r4.add(RowItem.key(KeyMapper.VK_OEM_PERIOD, "."));
        r4.add(RowItem.key(KeyMapper.VK_OEM_2, "/"));
        r4.add(RowItem.key(KeyMapper.VK_RSHIFT, "RShift", 2.65f, 1.45f));
        main.add(Collections.unmodifiableList(r4));

        // Row 5: Modifiers & Space
        List<RowItem> r5 = new ArrayList<>();
        r5.add(RowItem.key(KeyMapper.VK_LCONTROL, "Ctrl", 1.4f, 1.35f));
        r5.add(RowItem.key(KeyMapper.VK_LWIN, "Win", 1.25f, 1.15f));
        r5.add(RowItem.key(KeyMapper.VK_LMENU, "Alt", 1.25f, 1.15f));
        r5.add(RowItem.key(KeyMapper.VK_SPACE, "Space", 6.2f, 2.5f));
        r5.add(RowItem.key(KeyMapper.VK_RMENU, "RAlt", 1.25f, 1.15f));
        r5.add(RowItem.key(KeyMapper.VK_APPS, "Menu", 1.25f, 1.15f));
        r5.add(RowItem.key(KeyMapper.VK_RCONTROL, "RCtrl", 2.2f, 1.35f));
        main.add(Collections.unmodifiableList(r5));

        MAIN_ROWS = Collections.unmodifiableList(main);

        // Navigation cluster
        List<List<RowItem>> nav = new ArrayList<>();
        List<RowItem> nav1 = new ArrayList<>();
        nav1.add(RowItem.key(KeyMapper.VK_INSERT, "Ins", 1.0f, 1.15f));
        nav1.add(RowItem.key(KeyMapper.VK_HOME, "Home", 1.0f, 1.15f));
        nav1.add(RowItem.key(KeyMapper.VK_PRIOR, "PgUp", 1.0f, 1.15f));
        nav.add(Collections.unmodifiableList(nav1));

        List<RowItem> nav2 = new ArrayList<>();
        nav2.add(RowItem.key(KeyMapper.VK_DELETE, "Del", 1.0f, 1.15f));
        nav2.add(RowItem.key(KeyMapper.VK_END, "End", 1.0f, 1.15f));
        nav2.add(RowItem.key(KeyMapper.VK_NEXT, "PgDn", 1.0f, 1.15f));
        nav.add(Collections.unmodifiableList(nav2));
        NAV_ROWS = Collections.unmodifiableList(nav);

        ARROW_UP = new KeySpec(KeyMapper.VK_UP, "↑", 1.0f, 1.0f);
        ARROW_LEFT = new KeySpec(KeyMapper.VK_LEFT, "←", 1.0f, 1.0f);
        ARROW_DOWN = new KeySpec(KeyMapper.VK_DOWN, "↓", 1.0f, 1.0f);
        ARROW_RIGHT = new KeySpec(KeyMapper.VK_RIGHT, "→", 1.0f, 1.0f);

        registerRows(FUNCTION_ROW);
        registerRows(MAIN_ROWS);
        registerRows(NAV_ROWS);
        BY_VK.put(ARROW_UP.vkCode, ARROW_UP);
        BY_VK.put(ARROW_LEFT.vkCode, ARROW_LEFT);
        BY_VK.put(ARROW_DOWN.vkCode, ARROW_DOWN);
        BY_VK.put(ARROW_RIGHT.vkCode, ARROW_RIGHT);

        MOUSE_LEFT = new KeySpec(ACTION_MOUSE_LEFT, "LMB", 1.2f, 1.2f);
        MOUSE_RIGHT = new KeySpec(ACTION_MOUSE_RIGHT, "RMB", 1.2f, 1.2f);
        MOUSE_MIDDLE = new KeySpec(ACTION_MOUSE_MIDDLE, "MMB", 1.1f, 1.1f);
        MOUSE_X1 = new KeySpec(ACTION_MOUSE_X1, "M4", 1.0f, 1.15f);
        MOUSE_X2 = new KeySpec(ACTION_MOUSE_X2, "M5", 1.0f, 1.15f);
        SCROLL_UP = new KeySpec(ACTION_SCROLL_UP, "Scr ↑", 1.0f, 1.1f);
        SCROLL_DOWN = new KeySpec(ACTION_SCROLL_DOWN, "Scr ↓", 1.0f, 1.1f);

        BY_VK.put(MOUSE_LEFT.vkCode, MOUSE_LEFT);
        BY_VK.put(MOUSE_RIGHT.vkCode, MOUSE_RIGHT);
        BY_VK.put(MOUSE_MIDDLE.vkCode, MOUSE_MIDDLE);
        BY_VK.put(MOUSE_X1.vkCode, MOUSE_X1);
        BY_VK.put(MOUSE_X2.vkCode, MOUSE_X2);
        BY_VK.put(SCROLL_UP.vkCode, SCROLL_UP);
        BY_VK.put(SCROLL_DOWN.vkCode, SCROLL_DOWN);
    }

    private SpecialKeyCatalog() {}

    private static void registerRows(List<List<RowItem>> rows) {
        for (List<RowItem> row : rows) {
            for (RowItem item : row) {
                if (item.spec != null) {
                    BY_VK.put(item.spec.vkCode, item.spec);
                }
            }
        }
    }

    @Nullable
    public static KeySpec findByVk(int vkCode) {
        return BY_VK.get(vkCode);
    }

    public static String labelForVk(int vkCode) {
        KeySpec spec = BY_VK.get(vkCode);
        if (spec != null) {
            return spec.label;
        }
        return String.format("0x%02X", vkCode & 0xFF);
    }

    public static float defaultAspectRatioForVk(int vkCode) {
        KeySpec spec = BY_VK.get(vkCode);
        return spec != null ? spec.defaultAspectRatio : 1.0f;
    }

    public static boolean isMouseAction(int actionCode) {
        return (actionCode & 0xFF00) == 0x1000;
    }

    public static boolean isScrollAction(int actionCode) {
        return actionCode == ACTION_SCROLL_UP || actionCode == ACTION_SCROLL_DOWN;
    }

    /** Maps a virtual mouse button action code to {@link MouseButtonPacket}, or 0 if not a mouse button. */
    public static byte toMouseButtonPacket(int actionCode) {
        switch (actionCode) {
            case ACTION_MOUSE_LEFT:
                return MouseButtonPacket.BUTTON_LEFT;
            case ACTION_MOUSE_RIGHT:
                return MouseButtonPacket.BUTTON_RIGHT;
            case ACTION_MOUSE_MIDDLE:
                return MouseButtonPacket.BUTTON_MIDDLE;
            case ACTION_MOUSE_X1:
                return MouseButtonPacket.BUTTON_X1;
            case ACTION_MOUSE_X2:
                return MouseButtonPacket.BUTTON_X2;
            default:
                return 0;
        }
    }

    /** Returns +1 for Scroll Up, -1 for Scroll Down, or 0 for non-scroll actions. */
    public static byte toScrollDelta(int actionCode) {
        if (actionCode == ACTION_SCROLL_UP) {
            return 1;
        }
        if (actionCode == ACTION_SCROLL_DOWN) {
            return -1;
        }
        return 0;
    }

    /** Returns the Moonlight KeyboardPacket modifier flag for a Windows VK code, or 0. */
    public static byte getModifierFlag(int vkCode) {
        if (vkCode == KeyMapper.VK_LSHIFT || vkCode == KeyMapper.VK_RSHIFT || vkCode == KeyMapper.VK_SHIFT) {
            return KeyboardPacket.MODIFIER_SHIFT;
        }
        if (vkCode == KeyMapper.VK_LCONTROL || vkCode == KeyMapper.VK_RCONTROL || vkCode == KeyMapper.VK_CONTROL) {
            return KeyboardPacket.MODIFIER_CTRL;
        }
        if (vkCode == KeyMapper.VK_LMENU || vkCode == KeyMapper.VK_RMENU || vkCode == KeyMapper.VK_MENU) {
            return KeyboardPacket.MODIFIER_ALT;
        }
        if (vkCode == KeyMapper.VK_LWIN || vkCode == KeyMapper.VK_RWIN) {
            return KeyboardPacket.MODIFIER_META;
        }
        return 0;
    }

    /**
     * Converts custom key names ("VK_*" constants of KeyMapper, or "0x.." hex) into
     * Windows VK codes. Used by GameMenu custom shortcuts.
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
}
