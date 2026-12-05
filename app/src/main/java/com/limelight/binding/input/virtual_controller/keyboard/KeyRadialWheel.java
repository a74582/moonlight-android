package com.limelight.binding.input.virtual_controller.keyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.limelight.LimeLog;
import com.limelight.nvstream.NvConnection;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * A button that opens a ring of slots while held. Dragging toward a slot and releasing taps
 * that slot's key, mouse button or key combo. Releasing inside the button cancels.
 *
 * Definition: {"type":"wheel","name":"Wheel","slots":[{"id":"key_29","name":"A","def":{...}}, ...]}
 * where each slot "def" is a key, mouse or combo definition (see KeyElementFactory).
 */
public class KeyRadialWheel extends keyBoardVirtualControllerElement {

    public static final int MIN_SLOTS = 2;
    public static final int MAX_SLOTS = 8;

    /** How long a slot's key is held down when it is tapped, so games register it. */
    private static final long TAP_DURATION_MS = 50;

    private static final class Slot {
        final String name;
        final JSONObject def;
        final short[] comboKeys; // only for combo slots

        Slot(String name, JSONObject def, short[] comboKeys) {
            this.name = name;
            this.def = def;
            this.comboKeys = comboKeys;
        }
    }

    private final NvConnection conn;
    private final List<Slot> slots = new ArrayList<>();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private WheelOverlay overlay = null;
    private int selectedSlot = -1;

    public KeyRadialWheel(KeyBoardController controller, NvConnection conn, Context context,
                          String elementId, JSONObject def) throws JSONException {
        super(controller, context, elementId);
        this.conn = conn;

        JSONArray slotArray = def.getJSONArray("slots");
        for (int i = 0; i < slotArray.length() && slots.size() < MAX_SLOTS; i++) {
            JSONObject slot = slotArray.getJSONObject(i);
            JSONObject slotDef = slot.getJSONObject("def");
            short[] comboKeys = null;
            if (KeyElementFactory.TYPE_COMBO.equals(slotDef.optString("type"))) {
                comboKeys = KeyElementFactory.parseKeyCodes(KeyElementFactory.jsonStrings(slotDef.getJSONArray("keys")));
            }
            slots.add(new Slot(slot.optString("name", slotDef.optString("name")), slotDef, comboKeys));
        }
        if (slots.size() < MIN_SLOTS) {
            throw new JSONException("A wheel needs at least " + MIN_SLOTS + " slots");
        }
    }

    @Override
    protected void onElementDraw(Canvas canvas) {
        canvas.drawColor(Color.TRANSPARENT);

        float stroke = getDefaultStrokeWidth();
        paint.setStrokeWidth(stroke);
        paint.setColor(isPressed() ? pressedColor : getDefaultColor());
        paint.setStyle(isPressed() ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);

        rect.set(stroke, stroke, getWidth() - stroke, getHeight() - stroke);
        canvas.drawOval(rect, paint);

        // Each slot's label sits in the direction you drag to pick it
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float outer = Math.min(cx, cy) - stroke;
        int count = slots.size();
        float labelRadius = count == 1 ? 0 : outer * 0.6f;
        // Room for one label: the gap to the neighbouring labels, capped by the ring itself
        float labelSpace = Math.min(2f * labelRadius * (float) Math.sin(Math.PI / count), outer * 0.8f);

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < count; i++) {
            String label = slots.get(i).name;
            float textSize = labelSpace * 0.6f;
            paint.setTextSize(textSize);
            float textWidth = paint.measureText(label);
            if (textWidth > labelSpace * 0.95f) {
                // Shrink long labels (e.g. combos) to fit, but keep them readable
                textSize = Math.max(textSize * labelSpace * 0.95f / textWidth, outer * 0.15f);
                paint.setTextSize(textSize);
            }
            double angle = slotAngle(i);
            float tx = cx + (float) Math.sin(angle) * labelRadius;
            float ty = cy - (float) Math.cos(angle) * labelRadius + textSize / 3f;
            canvas.drawText(label, tx, ty, paint);
        }
    }

    /** Angle of slot i in radians: slot 0 at the top, going clockwise. */
    private double slotAngle(int i) {
        return 2 * Math.PI * i / slots.size();
    }

    private int slotAt(float dx, float dy) {
        float deadZone = Math.min(getWidth(), getHeight()) / 2f;
        if (dx * dx + dy * dy < deadZone * deadZone) {
            return -1;
        }
        double angle = Math.atan2(dx, -dy); // 0 = up, clockwise positive
        if (angle < 0) {
            angle += 2 * Math.PI;
        }
        double slice = 2 * Math.PI / slots.size();
        return (int) Math.floor((angle + slice / 2) / slice) % slots.size();
    }

    @Override
    public boolean onElementTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                setPressed(true);
                selectedSlot = -1;
                showOverlay();
                virtualController.vibrate(KeyEvent.ACTION_DOWN);
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE: {
                int slot = slotAt(event.getX() - getWidth() / 2f, event.getY() - getHeight() / 2f);
                if (slot != selectedSlot) {
                    selectedSlot = slot;
                    if (slot >= 0) {
                        virtualController.vibrate(-1);
                    }
                    if (overlay != null) {
                        overlay.invalidate();
                    }
                }
                return true;
            }

            case MotionEvent.ACTION_UP: {
                int slot = slotAt(event.getX() - getWidth() / 2f, event.getY() - getHeight() / 2f);
                dismissOverlay();
                setPressed(false);
                invalidate();
                if (slot >= 0) {
                    tapSlot(slots.get(slot));
                }
                return true;
            }

            case MotionEvent.ACTION_CANCEL:
                dismissOverlay();
                setPressed(false);
                invalidate();
                return true;

            default:
                return true;
        }
    }

    private void tapSlot(Slot slot) {
        sendSlot(slot, true);
        virtualController.getHandler().postDelayed(() -> sendSlot(slot, false), TAP_DURATION_MS);
    }

    private void sendSlot(Slot slot, boolean down) {
        try {
            String type = slot.def.optString("type");
            if (KeyElementFactory.TYPE_COMBO.equals(type)) {
                KeyBoardControllerConfigurationLoader.sendCombo(conn, slot.comboKeys, down);
            } else {
                // Regular keys (source 0) and mouse buttons (source 1) go through the same path
                // as the normal special-key buttons.
                KeyEvent keyEvent = new KeyEvent(down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP,
                        slot.def.getInt("code"));
                keyEvent.setSource(KeyElementFactory.TYPE_MOUSE.equals(type) ? 1 : 0);
                virtualController.sendKeyEvent(keyEvent);
            }
        } catch (JSONException e) {
            LimeLog.warning("Wheel slot without a key code: " + e);
        }
    }

    private void showOverlay() {
        dismissOverlay();
        FrameLayout parent = virtualController.getFrameLayout();
        if (parent == null) {
            return;
        }
        overlay = new WheelOverlay(getContext());
        parent.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void dismissOverlay() {
        if (overlay != null) {
            ViewGroup parent = (ViewGroup) overlay.getParent();
            if (parent != null) {
                parent.removeView(overlay);
            }
            overlay = null;
        }
        selectedSlot = -1;
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            // Hidden while held (e.g. special keys toggled off): close without sending anything
            dismissOverlay();
            setPressed(false);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        dismissOverlay();
        super.onDetachedFromWindow();
    }

    /** Full-screen, non-touchable view that draws the open ring around the wheel. */
    private final class WheelOverlay extends View {
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcRect = new RectF();

        WheelOverlay(Context context) {
            super(context);
            setClickable(false);
            setFocusable(false);
            textPaint.setColor(Color.WHITE);
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        private float dp(float value) {
            return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
        }

        @Override
        protected void onDraw(Canvas canvas) {
            View wheel = KeyRadialWheel.this;
            float cx = wheel.getX() + wheel.getWidth() / 2f;
            float cy = wheel.getY() + wheel.getHeight() / 2f;
            float innerRadius = Math.min(wheel.getWidth(), wheel.getHeight()) / 2f;
            float outerRadius = Math.max(innerRadius * 3f, dp(120));
            float midRadius = (innerRadius + outerRadius) / 2f;

            int count = slots.size();
            float sweep = 360f / count;
            arcRect.set(cx - midRadius, cy - midRadius, cx + midRadius, cy + midRadius);

            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(outerRadius - innerRadius);
            for (int i = 0; i < count; i++) {
                // Android arcs start at 3 o'clock; slot 0 is centered at 12 o'clock
                float start = -90f + i * sweep - sweep / 2f;
                ringPaint.setColor(i == selectedSlot ? 0xC03D7BFF : 0x90202020);
                canvas.drawArc(arcRect, start + 1f, sweep - 2f, false, ringPaint);
            }

            textPaint.setTextSize(dp(14));
            for (int i = 0; i < count; i++) {
                double angle = slotAngle(i);
                float tx = cx + (float) Math.sin(angle) * midRadius;
                float ty = cy - (float) Math.cos(angle) * midRadius + textPaint.getTextSize() / 3f;
                canvas.drawText(slots.get(i).name, tx, ty, textPaint);
            }
        }
    }
}
