package com.limelight.binding.input.special_keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;

import com.limelight.binding.input.special_keys.SpecialKeysModels.ControlElement;
import com.limelight.utils.KeyMapper;

/**
 * Style B tactile cross-shaped 8-way D-Pad bound to Arrow keys (default) or WASD.
 * Supports direct presses and sliding smoothly across arms and diagonals.
 */
public class SpecialKeyDpadView extends SpecialKeyElementView {

    private final SpecialKeysInputDispatcher dispatcher;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF armRect = new RectF();
    private final RectF faceRect = new RectF();

    private boolean active = false;
    private int activeDirMask = 0;

    public SpecialKeyDpadView(
            Context context,
            Host host,
            SpecialKeysInputDispatcher dispatcher,
            ControlElement element
    ) {
        super(context, host, element);
        this.dispatcher = dispatcher;
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
    }

    private int[] getDirectionVks() {
        if (SpecialKeysModels.BINDING_WASD.equals(element.binding)) {
            return new int[]{KeyMapper.VK_W, KeyMapper.VK_D, KeyMapper.VK_S, KeyMapper.VK_A};
        }
        return new int[]{KeyMapper.VK_UP, KeyMapper.VK_RIGHT, KeyMapper.VK_DOWN, KeyMapper.VK_LEFT};
    }

    private String[] getDirectionLabels() {
        if (SpecialKeysModels.BINDING_WASD.equals(element.binding)) {
            return new String[]{"W", "D", "S", "A"};
        }
        return new String[]{"▲", "▶", "▼", "◀"};
    }

    @Override
    protected void onActiveDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float size = Math.min(w, h);
        if (size <= 16f) {
            return;
        }
        float ox = (w - size) / 2f;
        float oy = (h - size) / 2f;
        float pad = SpecialKeyStyle.dp(getContext(), 2f);
        float armThick = size * 0.34f;
        float centerX = ox + size / 2f;
        float centerY = oy + size / 2f;
        float halfArm = armThick / 2f;
        float cornerR = Math.min(SpecialKeyStyle.dp(getContext(), 8f), armThick * 0.26f);

        float opacity = host.getOpacityFraction();
        float rimScale = SpecialKeyStyle.strokeOpacity(opacity);
        int accent = element.accentColor != 0 ? element.accentColor : SpecialKeyStyle.COLOR_WHEEL_ACTIVE;
        int accentStroke = element.accentColor != 0 ? element.accentColor : SpecialKeyStyle.COLOR_PRESSED_STROKE;

        // Draw cross tactile base (vertical + horizontal bars)
        fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(SpecialKeyStyle.COLOR_BASE_DARK, 220, opacity));
        armRect.set(centerX - halfArm, oy + pad, centerX + halfArm, oy + size - pad);
        canvas.drawRoundRect(armRect, cornerR, cornerR, fillPaint);
        armRect.set(ox + pad, centerY - halfArm, ox + size - pad, centerY + halfArm);
        canvas.drawRoundRect(armRect, cornerR, cornerR, fillPaint);

        // Draw 4 individual tactile arm caps (Up, Right, Down, Left)
        float inset = SpecialKeyStyle.dp(getContext(), 2.5f);
        float gap = SpecialKeyStyle.dp(getContext(), 2f);
        String[] labels = getDirectionLabels();
        int[] flags = {
                SpecialKeyJoystickView.DIR_UP,
                SpecialKeyJoystickView.DIR_RIGHT,
                SpecialKeyJoystickView.DIR_DOWN,
                SpecialKeyJoystickView.DIR_LEFT
        };

        // Up
        drawArmCap(canvas,
                centerX - halfArm + inset, oy + pad + inset,
                centerX + halfArm - inset, centerY - halfArm - gap,
                labels[0], (activeDirMask & flags[0]) != 0,
                cornerR * 0.8f, accent, accentStroke, opacity, rimScale);

        // Right
        drawArmCap(canvas,
                centerX + halfArm + gap, centerY - halfArm + inset,
                ox + size - pad - inset, centerY + halfArm - inset,
                labels[1], (activeDirMask & flags[1]) != 0,
                cornerR * 0.8f, accent, accentStroke, opacity, rimScale);

        // Down
        drawArmCap(canvas,
                centerX - halfArm + inset, centerY + halfArm + gap,
                centerX + halfArm - inset, oy + size - pad - inset,
                labels[2], (activeDirMask & flags[2]) != 0,
                cornerR * 0.8f, accent, accentStroke, opacity, rimScale);

        // Left
        drawArmCap(canvas,
                ox + pad + inset, centerY - halfArm + inset,
                centerX - halfArm - gap, centerY + halfArm - inset,
                labels[3], (activeDirMask & flags[3]) != 0,
                cornerR * 0.8f, accent, accentStroke, opacity, rimScale);

        // Center tactile pivot dimple
        float pivotR = halfArm * 0.45f;
        fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(SpecialKeyStyle.COLOR_WHEEL_HUB, 230, opacity));
        canvas.drawCircle(centerX, centerY, pivotR, fillPaint);
        strokePaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), 1.0f));
        strokePaint.setColor(SpecialKeyStyle.withScaledAlpha(Color.WHITE, 46, rimScale));
        canvas.drawCircle(centerX, centerY, pivotR, strokePaint);
    }

    private void drawArmCap(
            Canvas canvas,
            float left, float top, float right, float bottom,
            String label,
            boolean pressed,
            float radius,
            int accent,
            int accentStroke,
            float opacity,
            float rimScale
    ) {
        if (right <= left + 4f || bottom <= top + 4f) {
            return;
        }
        float lip = pressed ? 0f : SpecialKeyStyle.dp(getContext(), 2f);
        faceRect.set(left, top + (pressed ? SpecialKeyStyle.dp(getContext(), 1.2f) : 0f),
                right, bottom - lip);

        fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(
                pressed ? accent : SpecialKeyStyle.COLOR_CAP_FACE,
                pressed ? 232 : 220,
                pressed ? Math.min(1f, opacity + 0.20f) : opacity));
        canvas.drawRoundRect(faceRect, radius, radius, fillPaint);

        if (!pressed && element.accentColor != 0) {
            fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(element.accentColor, 30, opacity));
            canvas.drawRoundRect(faceRect, radius, radius, fillPaint);
        }

        strokePaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), pressed ? 1.7f : 1.0f));
        strokePaint.setColor(SpecialKeyStyle.withScaledAlpha(
                pressed ? accentStroke : (element.accentColor != 0 ? element.accentColor : Color.WHITE),
                pressed ? 245 : (element.accentColor != 0 ? 170 : 54),
                pressed ? Math.min(1f, opacity + 0.25f) : rimScale));
        canvas.drawRoundRect(faceRect, radius, radius, strokePaint);

        SpecialKeyStyle.drawFittedLabel(
                canvas,
                label,
                faceRect.centerX(),
                faceRect.centerY(),
                faceRect.width() - SpecialKeyStyle.dp(getContext(), 6f),
                faceRect.height() - SpecialKeyStyle.dp(getContext(), 6f),
                pressed ? Color.WHITE : SpecialKeyStyle.COLOR_NORMAL_TEXT,
                pressed ? Math.min(1f, opacity + 0.25f) : opacity,
                pressed,
                textPaint
        );
    }

    @Override
    protected boolean onActiveTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(cx, cy);

        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                active = true;
                int mask = SpecialKeyJoystickView.computeDirectionMask(
                        event.getX() - cx, event.getY() - cy, radius);
                applyDirectionMask(mask);
                host.vibrateDown();
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                if (!active) {
                    return true;
                }
                int mask = SpecialKeyJoystickView.computeDirectionMask(
                        event.getX() - cx, event.getY() - cy, radius);
                if (mask != activeDirMask) {
                    applyDirectionMask(mask);
                    invalidate();
                }
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                releaseActiveInput();
                return true;
            }

            default:
                return true;
        }
    }

    private void applyDirectionMask(int nextMask) {
        if (nextMask == activeDirMask) {
            return;
        }
        int prev = activeDirMask;
        activeDirMask = nextMask;

        int[] vks = getDirectionVks();
        int[] flags = {
                SpecialKeyJoystickView.DIR_UP,
                SpecialKeyJoystickView.DIR_RIGHT,
                SpecialKeyJoystickView.DIR_DOWN,
                SpecialKeyJoystickView.DIR_LEFT
        };
        for (int i = 0; i < 4; i++) {
            boolean wasOn = (prev & flags[i]) != 0;
            boolean isOn = (nextMask & flags[i]) != 0;
            if (wasOn && !isOn) {
                dispatcher.releaseKey(vks[i]);
            } else if (!wasOn && isOn) {
                dispatcher.pressKey(vks[i]);
            }
        }
        if (prev != nextMask && nextMask != 0) {
            host.vibrateTick();
        }
    }

    @Override
    public void releaseActiveInput() {
        boolean wasActive = active || activeDirMask != 0;
        active = false;
        applyDirectionMask(0);
        if (wasActive) {
            invalidate();
        }
    }
}
