package com.limelight.binding.input.special_keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;

import com.limelight.binding.input.special_keys.SpecialKeysModels.ControlElement;

/**
 * Style B tactile touchpad surface for relative mouse movement, optional tap-to-click,
 * and two-finger vertical scrolling.
 */
public class SpecialKeyTouchpadView extends SpecialKeyElementView {

    private static final long TAP_MAX_DURATION_MS = 220L;
    private static final float SCROLL_STEP_DP = 18f;

    private final SpecialKeysInputDispatcher dispatcher;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF outerRect = new RectF();
    private final RectF faceRect = new RectF();

    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private int secondaryPointerId = MotionEvent.INVALID_POINTER_ID;
    private float lastX;
    private float lastY;
    private float downX;
    private float downY;
    private long downTimeMs;
    private boolean movedPastSlop = false;
    private boolean twoFingerMode = false;
    private float lastTwoFingerY;
    private float residualX = 0f;
    private float residualY = 0f;
    private float scrollAccum = 0f;
    private float touchIndicatorX = -1f;
    private float touchIndicatorY = -1f;

    public SpecialKeyTouchpadView(
            Context context,
            Host host,
            SpecialKeysInputDispatcher dispatcher,
            ControlElement element
    ) {
        super(context, host, element);
        this.dispatcher = dispatcher;
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        dotPaint.setStyle(Paint.Style.FILL);
    }

    @Override
    protected boolean supportsMultiTouch() {
        return true;
    }

    @Override
    protected void onActiveDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 8f || h <= 8f) {
            return;
        }
        float opacity = host.getOpacityFraction();
        float rimScale = SpecialKeyStyle.strokeOpacity(opacity);
        boolean active = activePointerId != MotionEvent.INVALID_POINTER_ID;
        int accent = element.accentColor != 0 ? element.accentColor : SpecialKeyStyle.COLOR_PRESSED_STROKE;

        float pad = SpecialKeyStyle.dp(getContext(), 1.5f);
        float radius = SpecialKeyStyle.dp(getContext(), 14f);
        float inset = SpecialKeyStyle.dp(getContext(), 3f);

        // Outer tactile frame
        outerRect.set(pad, pad, w - pad, h - pad);
        fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(
                SpecialKeyStyle.COLOR_BASE_DARK, active ? 185 : 155, opacity));
        canvas.drawRoundRect(outerRect, radius, radius, fillPaint);

        strokePaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), active ? 1.8f : 1.2f));
        strokePaint.setColor(SpecialKeyStyle.withScaledAlpha(
                active ? accent : (element.accentColor != 0 ? element.accentColor : Color.WHITE),
                active ? 235 : (element.accentColor != 0 ? 165 : 64),
                active ? Math.min(1f, opacity + 0.20f) : rimScale));
        canvas.drawRoundRect(outerRect, radius, radius, strokePaint);

        // Recessed inner pad surface
        float faceRadius = Math.max(4f, radius - inset);
        faceRect.set(outerRect.left + inset, outerRect.top + inset,
                outerRect.right - inset, outerRect.bottom - inset);
        fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(
                SpecialKeyStyle.COLOR_CAP_FACE, active ? 165 : 135, opacity));
        canvas.drawRoundRect(faceRect, faceRadius, faceRadius, fillPaint);

        if (element.accentColor != 0) {
            fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(element.accentColor, 24, opacity));
            canvas.drawRoundRect(faceRect, faceRadius, faceRadius, fillPaint);
        }

        // Subtle tactile dot-grid texture across the interior
        float dotStep = SpecialKeyStyle.dp(getContext(), 18f);
        float dotR = SpecialKeyStyle.dp(getContext(), 1.2f);
        dotPaint.setColor(SpecialKeyStyle.withScaledAlpha(Color.WHITE, active ? 52 : 34, rimScale));
        float startX = faceRect.left + dotStep;
        float startY = faceRect.top + dotStep;
        for (float y = startY; y <= faceRect.bottom - dotStep * 0.6f; y += dotStep) {
            for (float x = startX; x <= faceRect.right - dotStep * 0.6f; x += dotStep) {
                canvas.drawCircle(x, y, dotR, dotPaint);
            }
        }

        // Compact label near top-center so it stays unobtrusive
        String label = (element.label != null && !element.label.isEmpty()) ? element.label : "Touchpad";
        float labelBandH = Math.min(SpecialKeyStyle.dp(getContext(), 24f), faceRect.height() * 0.28f);
        SpecialKeyStyle.drawFittedLabel(
                canvas,
                label,
                faceRect.centerX(),
                faceRect.top + labelBandH * 0.65f,
                faceRect.width() - SpecialKeyStyle.dp(getContext(), 16f),
                labelBandH,
                SpecialKeyStyle.COLOR_NORMAL_TEXT,
                opacity * 0.85f,
                false,
                textPaint
        );

        // Soft touch feedback ring under active finger
        if (active && touchIndicatorX >= 0f && touchIndicatorY >= 0f) {
            float ringR = SpecialKeyStyle.dp(getContext(), twoFingerMode ? 18f : 14f);
            fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(accent, 42, Math.min(1f, opacity + 0.25f)));
            canvas.drawCircle(touchIndicatorX, touchIndicatorY, ringR, fillPaint);
            strokePaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), 1.3f));
            strokePaint.setColor(SpecialKeyStyle.withScaledAlpha(accent, 175, Math.min(1f, opacity + 0.25f)));
            canvas.drawCircle(touchIndicatorX, touchIndicatorY, ringR, strokePaint);
        }
    }

    @Override
    protected boolean onActiveTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int actionIndex = event.getActionIndex();
        float slop = SpecialKeyStyle.dp(getContext(), 10f);
        float sensitivity = SpecialKeysModels.clamp(
                element.sensitivity > 0f ? element.sensitivity : 1.0f, 0.25f, 3.0f);

        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                activePointerId = event.getPointerId(0);
                secondaryPointerId = MotionEvent.INVALID_POINTER_ID;
                downX = lastX = touchIndicatorX = event.getX(0);
                downY = lastY = touchIndicatorY = event.getY(0);
                downTimeMs = SystemClock.uptimeMillis();
                movedPastSlop = false;
                twoFingerMode = false;
                residualX = 0f;
                residualY = 0f;
                scrollAccum = 0f;
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_POINTER_DOWN: {
                if (activePointerId != MotionEvent.INVALID_POINTER_ID
                        && secondaryPointerId == MotionEvent.INVALID_POINTER_ID) {
                    secondaryPointerId = event.getPointerId(actionIndex);
                    twoFingerMode = true;
                    movedPastSlop = true; // never tap-click after two-finger gesture
                    int p1 = event.findPointerIndex(activePointerId);
                    if (p1 >= 0) {
                        lastTwoFingerY = (event.getY(p1) + event.getY(actionIndex)) / 2f;
                    } else {
                        lastTwoFingerY = event.getY(actionIndex);
                    }
                    scrollAccum = 0f;
                    invalidate();
                }
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                    return true;
                }
                int p1 = event.findPointerIndex(activePointerId);
                if (p1 < 0) {
                    return true;
                }
                float x = event.getX(p1);
                float y = event.getY(p1);
                touchIndicatorX = x;
                touchIndicatorY = y;

                if (twoFingerMode && secondaryPointerId != MotionEvent.INVALID_POINTER_ID) {
                    int p2 = event.findPointerIndex(secondaryPointerId);
                    if (p2 >= 0) {
                        float midY = (y + event.getY(p2)) / 2f;
                        float dy = midY - lastTwoFingerY;
                        lastTwoFingerY = midY;
                        scrollAccum += dy;
                        float stepPx = SpecialKeyStyle.dp(getContext(), SCROLL_STEP_DP);
                        while (Math.abs(scrollAccum) >= stepPx) {
                            // Dragging down scrolls page up (natural touch scroll direction)
                            byte clicks = (byte) (scrollAccum > 0 ? 1 : -1);
                            dispatcher.scrollMouse(clicks);
                            scrollAccum -= Math.signum(scrollAccum) * stepPx;
                        }
                        lastX = x;
                        lastY = y;
                        invalidate();
                        return true;
                    }
                }

                float dx = x - lastX;
                float dy = y - lastY;
                lastX = x;
                lastY = y;

                if (!movedPastSlop && Math.hypot(x - downX, y - downY) > slop) {
                    movedPastSlop = true;
                }

                // Accumulate fractional movement scaled by sensitivity so slow tracking stays smooth
                residualX += dx * sensitivity;
                residualY += dy * sensitivity;
                int sendX = (int) residualX;
                int sendY = (int) residualY;
                if (sendX != 0 || sendY != 0) {
                    residualX -= sendX;
                    residualY -= sendY;
                    dispatcher.moveMouse(clampShort(sendX), clampShort(sendY));
                }
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_POINTER_UP: {
                int liftedId = event.getPointerId(actionIndex);
                if (liftedId == secondaryPointerId) {
                    secondaryPointerId = MotionEvent.INVALID_POINTER_ID;
                    twoFingerMode = false;
                    int p1 = event.findPointerIndex(activePointerId);
                    if (p1 >= 0) {
                        lastX = event.getX(p1);
                        lastY = event.getY(p1);
                    }
                } else if (liftedId == activePointerId) {
                    if (secondaryPointerId != MotionEvent.INVALID_POINTER_ID) {
                        activePointerId = secondaryPointerId;
                        secondaryPointerId = MotionEvent.INVALID_POINTER_ID;
                        twoFingerMode = false;
                        int newP = event.findPointerIndex(activePointerId);
                        if (newP >= 0) {
                            lastX = touchIndicatorX = event.getX(newP);
                            lastY = touchIndicatorY = event.getY(newP);
                        }
                    } else {
                        resetTouchState();
                    }
                }
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_UP: {
                boolean shouldTapClick = activePointerId != MotionEvent.INVALID_POINTER_ID
                        && element.tapToClick
                        && !movedPastSlop
                        && !twoFingerMode
                        && (SystemClock.uptimeMillis() - downTimeMs) <= TAP_MAX_DURATION_MS;
                resetTouchState();
                if (shouldTapClick) {
                    dispatcher.tapKey(SpecialKeyCatalog.ACTION_MOUSE_LEFT);
                    host.vibrateUp();
                }
                invalidate();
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

    private void resetTouchState() {
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        secondaryPointerId = MotionEvent.INVALID_POINTER_ID;
        twoFingerMode = false;
        movedPastSlop = false;
        residualX = 0f;
        residualY = 0f;
        scrollAccum = 0f;
        touchIndicatorX = -1f;
        touchIndicatorY = -1f;
    }

    private static short clampShort(int value) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, value));
    }

    @Override
    public void releaseActiveInput() {
        boolean wasActive = activePointerId != MotionEvent.INVALID_POINTER_ID;
        resetTouchState();
        if (wasActive) {
            invalidate();
        }
    }
}
