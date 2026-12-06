package com.limelight.binding.input.special_keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;

import com.limelight.binding.input.special_keys.SpecialKeysModels.ControlElement;
import com.limelight.binding.input.special_keys.SpecialKeysModels.WheelSlot;

import java.util.Collections;
import java.util.List;

/**
 * Non-expanding segmented radial wheel control in Style B (Tactile Keycap).
 *
 * The wheel itself is divided into visually distinct wedges around a small central cancel dead
 * zone, with each slot's label drawn directly inside its segment. Touching and dragging toward
 * any label (or tapping a segment directly) highlights the active wedge in place; releasing fires
 * that slot's key, while releasing inside the center dead zone cancels cleanly.
 */
public class SpecialKeyWheelView extends SpecialKeyElementView {

    /** Center dead-zone radius as a fraction of the wheel face radius. */
    static final float DEAD_ZONE_RATIO = 0.24f;

    private final SpecialKeysInputDispatcher dispatcher;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wedgePath = new Path();
    private final RectF outerOval = new RectF();
    private final RectF innerOval = new RectF();

    private boolean dragging = false;
    private int selectedSlot = -1;

    public SpecialKeyWheelView(
            Context context,
            Host host,
            SpecialKeysInputDispatcher dispatcher,
            ControlElement element
    ) {
        super(context, host, element);
        this.dispatcher = dispatcher;

        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
    }

    private List<WheelSlot> getSlots() {
        return element.slots != null ? element.slots : Collections.emptyList();
    }

    static float computeDeadZoneRadius(float faceRadius, float density) {
        float minDeadZone = 8f * density;
        float maxDeadZone = faceRadius * 0.30f;
        return Math.min(maxDeadZone, Math.max(minDeadZone, faceRadius * DEAD_ZONE_RATIO));
    }

    /**
     * Resolves a local touch point {@code (x, y)} relative to the wheel center {@code (cx, cy)}
     * into a clockwise slot index (0 at 12 o'clock), or {@code -1} if inside the center dead zone.
     */
    static int slotAtPoint(float x, float y, float cx, float cy, float deadZoneRadius, int slotCount) {
        if (slotCount < SpecialKeysModels.WHEEL_MIN_SLOTS) {
            return -1;
        }
        float dx = x - cx;
        float dy = y - cy;
        if (dx * dx + dy * dy < deadZoneRadius * deadZoneRadius) {
            return -1;
        }
        double angle = Math.atan2(dx, -dy); // 0 = 12 o'clock, clockwise positive
        if (angle < 0.0) {
            angle += 2.0 * Math.PI;
        }
        double slice = 2.0 * Math.PI / slotCount;
        return (int) Math.floor((angle + slice / 2.0) / slice) % slotCount;
    }

    @Override
    protected void onActiveDraw(Canvas canvas) {
        float opacity = host.getOpacityFraction();
        float rimScale = SpecialKeyStyle.strokeOpacity(opacity);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float strokeW = SpecialKeyStyle.dp(getContext(), 1.4f);
        float outerR = Math.min(cx, cy) - strokeW;
        if (outerR <= 6f) {
            return;
        }

        float lipOffset = Math.min(SpecialKeyStyle.dp(getContext(), 3f), outerR * 0.08f);
        float faceInset = SpecialKeyStyle.dp(getContext(), 2.5f);
        float faceR = Math.max(6f, outerR - faceInset);
        float faceCy = dragging ? cy : cy - lipOffset * 0.55f;
        float density = getResources().getDisplayMetrics().density;
        float deadZoneR = computeDeadZoneRadius(faceR, density);
        float ringGap = SpecialKeyStyle.dp(getContext(), 2f);
        float wedgeInnerR = Math.min(faceR - 4f, deadZoneR + ringGap);

        int accent = element.accentColor != 0 ? element.accentColor : SpecialKeyStyle.COLOR_WHEEL_ACTIVE;
        int accentStroke = element.accentColor != 0 ? element.accentColor : SpecialKeyStyle.COLOR_WHEEL_ACTIVE_STROKE;

        // 1. Dark tactile base circle (also shows through the grooves between segmented wedges)
        fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(
                dragging ? SpecialKeyStyle.COLOR_PRESSED_BASE : SpecialKeyStyle.COLOR_BASE_DARK,
                dragging ? 232 : 220,
                dragging ? Math.min(1f, opacity + 0.12f) : opacity));
        canvas.drawCircle(cx, cy, outerR, fillPaint);

        // Outer rim border
        boolean hasActiveSelection = dragging && selectedSlot >= 0;
        strokePaint.setStrokeWidth(hasActiveSelection ? SpecialKeyStyle.dp(getContext(), 1.8f) : strokeW);
        strokePaint.setColor(SpecialKeyStyle.withScaledAlpha(
                hasActiveSelection ? accentStroke
                        : (element.accentColor != 0 ? element.accentColor : Color.WHITE),
                hasActiveSelection ? 240 : (element.accentColor != 0 ? 180 : 72),
                hasActiveSelection ? Math.min(1f, opacity + 0.22f) : rimScale));
        canvas.drawCircle(cx, cy, outerR, strokePaint);

        // 2. Segmented tactile wedges
        List<WheelSlot> slots = getSlots();
        int count = slots.size();
        if (count >= SpecialKeysModels.WHEEL_MIN_SLOTS && faceR > wedgeInnerR + 2f) {
            float sweep = 360f / count;
            float gapDeg = Math.min(4.0f, Math.max(2.2f, sweep * 0.06f));
            float midR = (wedgeInnerR + faceR) / 2f;

            outerOval.set(cx - faceR, faceCy - faceR, cx + faceR, faceCy + faceR);
            innerOval.set(cx - wedgeInnerR, faceCy - wedgeInnerR, cx + wedgeInnerR, faceCy + wedgeInnerR);

            for (int i = 0; i < count; i++) {
                float startCanvasDeg = i * sweep - sweep / 2f - 90f + gapDeg / 2f;
                float sectorSweep = Math.max(1f, sweep - gapDeg);
                buildWedgePath(startCanvasDeg, sectorSweep);

                boolean isSel = dragging && i == selectedSlot;

                // Wedge body fill
                if (isSel) {
                    fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(
                            accent, 235, Math.min(1f, opacity + 0.20f)));
                } else {
                    fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(
                            SpecialKeyStyle.COLOR_CAP_FACE, 222, opacity));
                }
                canvas.drawPath(wedgePath, fillPaint);

                // Subtle custom accent tint on idle wedges
                if (!isSel && element.accentColor != 0) {
                    fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(element.accentColor, 30, opacity));
                    canvas.drawPath(wedgePath, fillPaint);
                }

                // Wedge border highlight
                strokePaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), isSel ? 1.8f : 0.9f));
                strokePaint.setColor(SpecialKeyStyle.withScaledAlpha(
                        isSel ? accentStroke : Color.WHITE,
                        isSel ? 250 : 48,
                        isSel ? Math.min(1f, opacity + 0.25f) : rimScale));
                canvas.drawPath(wedgePath, strokePaint);

                // Slot label centered directly inside its wedge
                double angle = 2.0 * Math.PI * i / count;
                float tx = cx + (float) Math.sin(angle) * midR;
                float ty = faceCy - (float) Math.cos(angle) * midR;
                float chord = 2f * midR * (float) Math.sin(Math.PI / count) * 0.78f;
                float radialSpace = (faceR - wedgeInnerR) * 0.80f;
                SpecialKeyStyle.drawFittedLabel(
                        canvas,
                        slots.get(i).label,
                        tx,
                        ty,
                        Math.max(SpecialKeyStyle.dp(getContext(), 12f), chord),
                        Math.max(SpecialKeyStyle.dp(getContext(), 12f), radialSpace),
                        isSel ? Color.WHITE : SpecialKeyStyle.COLOR_NORMAL_TEXT,
                        isSel ? Math.min(1f, opacity + 0.25f) : opacity,
                        isSel,
                        textPaint
                );
            }
        }

        // 3. Small center dead-zone hub (release here to cancel)
        boolean inDeadZoneWhileDragging = dragging && selectedSlot < 0;
        fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(
                SpecialKeyStyle.COLOR_WHEEL_HUB,
                inDeadZoneWhileDragging ? 238 : 225,
                dragging ? Math.min(1f, opacity + 0.12f) : opacity));
        canvas.drawCircle(cx, faceCy, deadZoneR, fillPaint);

        strokePaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), inDeadZoneWhileDragging ? 1.5f : 1.0f));
        strokePaint.setColor(SpecialKeyStyle.withScaledAlpha(
                inDeadZoneWhileDragging ? 0xFFE2E8F0 : Color.WHITE,
                inDeadZoneWhileDragging ? 210 : 60,
                inDeadZoneWhileDragging ? Math.min(1f, opacity + 0.20f) : rimScale));
        canvas.drawCircle(cx, faceCy, deadZoneR, strokePaint);

        if (inDeadZoneWhileDragging) {
            // Subtle cancel '×' inside the dead-zone hub when holding in center
            float crossR = deadZoneR * 0.36f;
            strokePaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), 1.4f));
            strokePaint.setColor(SpecialKeyStyle.withScaledAlpha(0xFFCBD5E1, 220, Math.min(1f, opacity + 0.20f)));
            canvas.drawLine(cx - crossR, faceCy - crossR, cx + crossR, faceCy + crossR, strokePaint);
            canvas.drawLine(cx + crossR, faceCy - crossR, cx - crossR, faceCy + crossR, strokePaint);
        }
    }

    private void buildWedgePath(float startDeg, float sweepDeg) {
        wedgePath.reset();
        wedgePath.arcTo(outerOval, startDeg, sweepDeg, true);
        wedgePath.arcTo(innerOval, startDeg + sweepDeg, -sweepDeg, false);
        wedgePath.close();
    }

    private int resolveSlotForTouch(float x, float y) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float strokeW = SpecialKeyStyle.dp(getContext(), 1.4f);
        float outerR = Math.min(cx, cy) - strokeW;
        float faceR = Math.max(6f, outerR - SpecialKeyStyle.dp(getContext(), 2.5f));
        float deadZoneR = computeDeadZoneRadius(faceR, getResources().getDisplayMetrics().density);
        return slotAtPoint(x, y, cx, cy, deadZoneR, getSlots().size());
    }

    @Override
    protected boolean onActiveTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();

        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                if (getSlots().size() < SpecialKeysModels.WHEEL_MIN_SLOTS) {
                    return true;
                }
                dragging = true;
                selectedSlot = resolveSlotForTouch(event.getX(), event.getY());
                host.vibrateDown();
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                if (!dragging) {
                    return true;
                }
                int slot = resolveSlotForTouch(event.getX(), event.getY());
                if (slot != selectedSlot) {
                    selectedSlot = slot;
                    if (slot >= 0) {
                        host.vibrateTick();
                    }
                    invalidate();
                }
                return true;
            }

            case MotionEvent.ACTION_UP: {
                if (!dragging) {
                    return true;
                }
                int slot = resolveSlotForTouch(event.getX(), event.getY());
                List<WheelSlot> slots = getSlots();
                dragging = false;
                selectedSlot = -1;
                invalidate();
                if (slot >= 0 && slot < slots.size()) {
                    dispatcher.tapKey(slots.get(slot).vkCode);
                    host.vibrateUp();
                }
                return true;
            }

            case MotionEvent.ACTION_CANCEL: {
                releaseActiveInput();
                return true;
            }

            default:
                return true;
        }
    }

    @Override
    public void releaseActiveInput() {
        boolean wasDragging = dragging || selectedSlot >= 0;
        dragging = false;
        selectedSlot = -1;
        if (wasDragging) {
            invalidate();
        }
    }
}
