package com.limelight.binding.input.special_keys;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Data models for the Special Keys overlay. Every placed control is stored with normalized
 * coordinates so layouts adapt cleanly across orientations, screen sizes, and exports.
 *
 * Extensible by design: future control types (mouse, touchpad, joystick, d-pad, macro) add
 * new TYPE_* values and optional fields without changing the layout container format.
 */
public final class SpecialKeysModels {

    public static final int STORE_VERSION = 1;

    public static final String TYPE_KEY = "key";
    public static final String TYPE_WHEEL = "wheel";
    public static final String TYPE_TOUCHPAD = "touchpad";
    public static final String TYPE_JOYSTICK = "joystick";
    public static final String TYPE_FLOATING_JOYSTICK = "floating_joystick";
    public static final String TYPE_DPAD = "dpad";

    public static final String BEHAVIOR_HOLD = "hold";
    public static final String BEHAVIOR_TOGGLE = "toggle";
    public static final String BEHAVIOR_TAP = "tap";

    public static final String BINDING_WASD = "wasd";
    public static final String BINDING_ARROWS = "arrows";

    public static final int WHEEL_MIN_SLOTS = 2;
    public static final int WHEEL_MAX_SLOTS = 8;

    public static final int MIN_OPACITY_PERCENT = 10;
    public static final int MAX_OPACITY_PERCENT = 100;
    public static final int DEFAULT_OPACITY_PERCENT = 75;

    /** Default height of a standard key as a fraction of min(overlayWidth, overlayHeight). */
    public static final float DEFAULT_KEY_HEIGHT_REL = 0.115f;
    /** Default diameter of a radial wheel as a fraction of min(overlayWidth, overlayHeight). */
    public static final float DEFAULT_WHEEL_SIZE_REL = 0.24f;
    public static final float DEFAULT_JOYSTICK_SIZE_REL = 0.30f;
    public static final float DEFAULT_FLOATING_ZONE_WIDTH_REL = 0.72f;
    public static final float DEFAULT_FLOATING_ZONE_HEIGHT_REL = 0.65f;
    public static final float DEFAULT_STICK_SIZE_REL = 0.28f;
    public static final float MIN_STICK_SIZE_REL = 0.16f;
    public static final float MAX_STICK_SIZE_REL = 0.44f;
    public static final float DEFAULT_DPAD_SIZE_REL = 0.28f;
    public static final float DEFAULT_TOUCHPAD_WIDTH_REL = 0.44f;
    public static final float DEFAULT_TOUCHPAD_HEIGHT_REL = 0.34f;
    public static final float MIN_SIZE_REL = 0.06f;
    public static final float MAX_SIZE_REL = 0.75f;
    public static final float MAX_ZONE_HEIGHT_REL = 1.0f;
    public static final float MAX_ZONE_WIDTH_REL = 3.0f;

    private SpecialKeysModels() {}

    /** Root persisted container for all unlimited named layouts. */
    public static final class SpecialKeysStore {
        @SerializedName("version")
        public int version = STORE_VERSION;

        @SerializedName("activeLayoutId")
        public String activeLayoutId;

        /** Special Keys overlay opacity in [10..100]; 0 means unset (use fallback). */
        @SerializedName("opacityPercent")
        public int opacityPercent = 0;

        @SerializedName("layouts")
        public List<SpecialKeysLayout> layouts = new ArrayList<>();
    }

    /** One named layout containing an arbitrary list of placed controls. */
    public static final class SpecialKeysLayout {
        @SerializedName("id")
        public String id;

        @SerializedName("name")
        public String name;

        @SerializedName("elements")
        public List<ControlElement> elements = new ArrayList<>();

        public SpecialKeysLayout() {}

        public SpecialKeysLayout(String id, String name) {
            this.id = id;
            this.name = name;
        }

        public SpecialKeysLayout deepCopy(String newId, String newName) {
            SpecialKeysLayout copy = new SpecialKeysLayout(newId, newName);
            if (elements != null) {
                for (ControlElement e : elements) {
                    copy.elements.add(e.copyWithNewId());
                }
            }
            return copy;
        }
    }

    /** One slot inside a radial wheel (structured so future mouse/macro actions plug in). */
    public static final class WheelSlot {
        @SerializedName("label")
        public String label;

        @SerializedName("vkCode")
        public int vkCode;

        public WheelSlot() {}

        public WheelSlot(String label, int vkCode) {
            this.label = label;
            this.vkCode = vkCode;
        }

        public WheelSlot copy() {
            return new WheelSlot(label, vkCode);
        }
    }

    /** Pixel bounds converted to/from normalized layout coordinates. */
    public static final class PixelBounds {
        public final int left;
        public final int top;
        public final int width;
        public final int height;

        public PixelBounds(int left, int top, int width, int height) {
            this.left = left;
            this.top = top;
            this.width = width;
            this.height = height;
        }
    }

    /** A single placed element on a SpecialKeysLayout. */
    public static final class ControlElement {
        @SerializedName("id")
        public String id;

        @SerializedName("type")
        public String type;

        @SerializedName("label")
        public String label;

        /** Normalized center X in [0..1] of the overlay container width. */
        @SerializedName("centerX")
        public float centerX;

        /** Normalized center Y in [0..1] of the overlay container height. */
        @SerializedName("centerY")
        public float centerY;

        /** Width as a fraction of min(containerWidth, containerHeight). */
        @SerializedName("widthRel")
        public float widthRel;

        /** Height as a fraction of min(containerWidth, containerHeight). */
        @SerializedName("heightRel")
        public float heightRel;

        /** When false (default), resizing preserves the element's aspect ratio. */
        @SerializedName("freeResize")
        public boolean freeResize = false;

        /** Optional ARGB accent color; 0 uses the theme default. */
        @SerializedName("accentColor")
        public int accentColor = 0;

        /** Behavior for TYPE_KEY: "hold", "toggle", or "tap". */
        @SerializedName("behavior")
        public String behavior = BEHAVIOR_HOLD;

        /** Windows VK code for TYPE_KEY. */
        @SerializedName("vkCode")
        public int vkCode;

        /** Slots for TYPE_WHEEL (2..8). */
        @SerializedName("slots")
        @Nullable
        public List<WheelSlot> slots;

        /** Directional binding for TYPE_JOYSTICK and TYPE_DPAD: "wasd" or "arrows". */
        @SerializedName("binding")
        @Nullable
        public String binding;

        /** For TYPE_JOYSTICK: when true, touching anywhere in the pad re-centers the stick. */
        @SerializedName("floating")
        public boolean floating = false;

        /** For TYPE_FLOATING_JOYSTICK: diameter of the spawned stick as a fraction of shortEdge. */
        @SerializedName("stickSizeRel")
        public float stickSizeRel = DEFAULT_STICK_SIZE_REL;

        /** For TYPE_TOUCHPAD: pointer movement multiplier (0.25..3.0). */
        @SerializedName("sensitivity")
        public float sensitivity = 1.0f;

        /** For TYPE_TOUCHPAD: quick tap sends left mouse click. */
        @SerializedName("tapToClick")
        public boolean tapToClick = true;

        public ControlElement() {}

        public static ControlElement createKey(int vkCode, String label, float centerX, float centerY) {
            ControlElement e = new ControlElement();
            e.id = UUID.randomUUID().toString();
            e.type = TYPE_KEY;
            e.vkCode = vkCode;
            e.label = (label != null && !label.isEmpty()) ? label : SpecialKeyCatalog.labelForVk(vkCode);
            e.centerX = clamp(centerX, 0.05f, 0.95f);
            e.centerY = clamp(centerY, 0.05f, 0.95f);
            e.heightRel = DEFAULT_KEY_HEIGHT_REL;
            e.widthRel = DEFAULT_KEY_HEIGHT_REL * SpecialKeyCatalog.defaultAspectRatioForVk(vkCode);
            e.behavior = BEHAVIOR_HOLD;
            return e;
        }

        public static ControlElement createWheel(List<WheelSlot> slots, float centerX, float centerY) {
            ControlElement e = new ControlElement();
            e.id = UUID.randomUUID().toString();
            e.type = TYPE_WHEEL;
            e.label = "Wheel";
            e.centerX = clamp(centerX, 0.08f, 0.92f);
            e.centerY = clamp(centerY, 0.08f, 0.92f);
            e.widthRel = DEFAULT_WHEEL_SIZE_REL;
            e.heightRel = DEFAULT_WHEEL_SIZE_REL;
            e.slots = new ArrayList<>();
            if (slots != null) {
                for (int i = 0; i < slots.size() && i < WHEEL_MAX_SLOTS; i++) {
                    e.slots.add(slots.get(i).copy());
                }
            }
            return e;
        }

        public static ControlElement createTouchpad(float centerX, float centerY) {
            ControlElement e = new ControlElement();
            e.id = UUID.randomUUID().toString();
            e.type = TYPE_TOUCHPAD;
            e.label = "Touchpad";
            e.centerX = clamp(centerX, 0.12f, 0.88f);
            e.centerY = clamp(centerY, 0.12f, 0.88f);
            e.widthRel = DEFAULT_TOUCHPAD_WIDTH_REL;
            e.heightRel = DEFAULT_TOUCHPAD_HEIGHT_REL;
            e.freeResize = true;
            e.sensitivity = 1.0f;
            e.tapToClick = true;
            return e;
        }

        public static ControlElement createJoystick(String binding, boolean floating, float centerX, float centerY) {
            ControlElement e = new ControlElement();
            e.id = UUID.randomUUID().toString();
            e.type = TYPE_JOYSTICK;
            e.binding = BINDING_ARROWS.equals(binding) ? BINDING_ARROWS : BINDING_WASD;
            e.floating = floating;
            e.label = BINDING_ARROWS.equals(e.binding) ? "Arrows" : "WASD";
            e.centerX = clamp(centerX, 0.10f, 0.90f);
            e.centerY = clamp(centerY, 0.10f, 0.90f);
            e.widthRel = DEFAULT_JOYSTICK_SIZE_REL;
            e.heightRel = DEFAULT_JOYSTICK_SIZE_REL;
            e.freeResize = false;
            return e;
        }

        public static ControlElement createFloatingJoystick(String binding, float centerX, float centerY) {
            ControlElement e = new ControlElement();
            e.id = UUID.randomUUID().toString();
            e.type = TYPE_FLOATING_JOYSTICK;
            e.binding = BINDING_ARROWS.equals(binding) ? BINDING_ARROWS : BINDING_WASD;
            e.floating = true;
            e.label = BINDING_ARROWS.equals(e.binding) ? "Arrows" : "WASD";
            e.centerX = clamp(centerX, 0.05f, 0.95f);
            e.centerY = clamp(centerY, 0.05f, 0.95f);
            e.widthRel = DEFAULT_FLOATING_ZONE_WIDTH_REL;
            e.heightRel = DEFAULT_FLOATING_ZONE_HEIGHT_REL;
            e.stickSizeRel = DEFAULT_STICK_SIZE_REL;
            e.freeResize = true;
            return e;
        }

        public static ControlElement createDpad(String binding, float centerX, float centerY) {
            ControlElement e = new ControlElement();
            e.id = UUID.randomUUID().toString();
            e.type = TYPE_DPAD;
            e.binding = BINDING_WASD.equals(binding) ? BINDING_WASD : BINDING_ARROWS;
            e.label = BINDING_WASD.equals(e.binding) ? "WASD" : "D-Pad";
            e.centerX = clamp(centerX, 0.10f, 0.90f);
            e.centerY = clamp(centerY, 0.10f, 0.90f);
            e.widthRel = DEFAULT_DPAD_SIZE_REL;
            e.heightRel = DEFAULT_DPAD_SIZE_REL;
            e.freeResize = false;
            return e;
        }

        public ControlElement copyWithNewId() {
            ControlElement c = new ControlElement();
            c.id = UUID.randomUUID().toString();
            c.type = type;
            c.label = label;
            c.centerX = centerX;
            c.centerY = centerY;
            c.widthRel = widthRel;
            c.heightRel = heightRel;
            c.freeResize = freeResize;
            c.accentColor = accentColor;
            c.behavior = behavior;
            c.vkCode = vkCode;
            c.binding = binding;
            c.floating = floating;
            c.stickSizeRel = stickSizeRel;
            c.sensitivity = sensitivity;
            c.tapToClick = tapToClick;
            if (slots != null) {
                c.slots = new ArrayList<>(slots.size());
                for (WheelSlot slot : slots) {
                    c.slots.add(slot.copy());
                }
            }
            return c;
        }

        public boolean isKey() {
            return TYPE_KEY.equals(type);
        }

        public boolean isWheel() {
            return TYPE_WHEEL.equals(type);
        }

        public boolean isTouchpad() {
            return TYPE_TOUCHPAD.equals(type);
        }

        public boolean isJoystick() {
            return TYPE_JOYSTICK.equals(type);
        }

        public boolean isFloatingJoystick() {
            return TYPE_FLOATING_JOYSTICK.equals(type);
        }

        public boolean isDpad() {
            return TYPE_DPAD.equals(type);
        }

        /** True for background activation zones that sit behind buttons and can resize up to full screen. */
        public boolean isZone() {
            return isFloatingJoystick();
        }

        public float maxWidthRel() {
            return isZone() ? MAX_ZONE_WIDTH_REL : MAX_SIZE_REL * 2.5f;
        }

        public float maxHeightRel() {
            return isZone() ? MAX_ZONE_HEIGHT_REL : MAX_SIZE_REL;
        }

        public float naturalAspectRatio() {
            if (isWheel() || isJoystick() || isDpad()) {
                return 1.0f;
            }
            if (isFloatingJoystick()) {
                return DEFAULT_FLOATING_ZONE_WIDTH_REL / DEFAULT_FLOATING_ZONE_HEIGHT_REL;
            }
            if (isTouchpad()) {
                return DEFAULT_TOUCHPAD_WIDTH_REL / DEFAULT_TOUCHPAD_HEIGHT_REL;
            }
            return SpecialKeyCatalog.defaultAspectRatioForVk(vkCode);
        }

        /** Converts normalized coordinates into clamped pixel bounds within a container. */
        @NonNull
        public PixelBounds toPixelBounds(int containerWidth, int containerHeight) {
            int shortEdge = Math.max(1, Math.min(containerWidth, containerHeight));
            float clampedWRel = clamp(widthRel > 0 ? widthRel : DEFAULT_KEY_HEIGHT_REL, MIN_SIZE_REL, maxWidthRel());
            float clampedHRel = clamp(heightRel > 0 ? heightRel : DEFAULT_KEY_HEIGHT_REL, MIN_SIZE_REL, maxHeightRel());
            int w = Math.max(24, Math.min(containerWidth, Math.round(clampedWRel * shortEdge)));
            int h = Math.max(24, Math.min(containerHeight, Math.round(clampedHRel * shortEdge)));
            int left = Math.round(centerX * containerWidth - w / 2f);
            int top = Math.round(centerY * containerHeight - h / 2f);
            left = Math.max(0, Math.min(Math.max(0, containerWidth - w), left));
            top = Math.max(0, Math.min(Math.max(0, containerHeight - h), top));
            return new PixelBounds(left, top, w, h);
        }

        /** Updates normalized coordinates from pixel bounds inside a container. */
        public void updateFromPixelBounds(int left, int top, int width, int height,
                                          int containerWidth, int containerHeight) {
            if (containerWidth <= 0 || containerHeight <= 0) {
                return;
            }
            int shortEdge = Math.max(1, Math.min(containerWidth, containerHeight));
            widthRel = clamp(width / (float) shortEdge, MIN_SIZE_REL, maxWidthRel());
            heightRel = clamp(height / (float) shortEdge, MIN_SIZE_REL, maxHeightRel());
            centerX = clamp((left + width / 2f) / containerWidth, 0f, 1f);
            centerY = clamp((top + height / 2f) / containerHeight, 0f, 1f);
        }

        /** Restores natural width/height ratio while preserving area. */
        public void restoreNaturalAspectRatio() {
            float ratio = naturalAspectRatio();
            double area = (double) Math.max(MIN_SIZE_REL, widthRel) * Math.max(MIN_SIZE_REL, heightRel);
            float newH = (float) Math.sqrt(area / ratio);
            float newW = newH * ratio;
            heightRel = clamp(newH, MIN_SIZE_REL, maxHeightRel());
            widthRel = clamp(newW, MIN_SIZE_REL, maxWidthRel());
        }
    }

    public static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
