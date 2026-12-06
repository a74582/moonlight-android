package com.limelight.binding.input.special_keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;

import com.limelight.R;
import com.limelight.binding.input.special_keys.SpecialKeysModels.ControlElement;
import com.limelight.utils.KeyMapper;

/**
 * Style B tactile 8-way virtual movement joystick bound to WASD or Arrow keys.
 *
 * Supports two modes:
 * - {@link SpecialKeysModels#TYPE_JOYSTICK}: fixed circular pad (or compact floating circle).
 * - {@link SpecialKeysModels#TYPE_FLOATING_JOYSTICK}: user-sized rectangular screen zone that
 *   stays completely invisible while untouched during gameplay and spawns a tactile joystick
 *   right where the user taps inside the zone.
 */
public class SpecialKeyJoystickView extends SpecialKeyElementView {

    static final int DIR_UP = 1;
    static final int DIR_RIGHT = 1 << 1;
    static final int DIR_DOWN = 1 << 2;
    static final int DIR_LEFT = 1 << 3;

    static final float DEAD_ZONE_RATIO = 0.22f;

    private final SpecialKeysInputDispatcher dispatcher;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF zoneRect = new RectF();

    private boolean active = false;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    /** Visual center of the joystick base (clamped so the ring never clips outside the view). */
    private float originX;
    private float originY;
    /** Exact touch-down point used to measure drag displacement cleanly near zone borders. */
    private float touchOriginX;
    private float touchOriginY;
    private float knobOffsetX = 0f;
    private float knobOffsetY = 0f;
    private int activeDirMask = 0;

    public SpecialKeyJoystickView(
            Context context,
            Host host,
            SpecialKeysInputDispatcher dispatcher,
            ControlElement element
    ) {
        super(context, host, element);
        this.dispatcher = dispatcher;
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        dashPaint.setStyle(Paint.Style.STROKE);
        dashPaint.setPathEffect(new DashPathEffect(new float[]{
                SpecialKeyStyle.dp(context, 4f), SpecialKeyStyle.dp(context, 4f)
        }, 0));
    }

    /**
     * Converts a joystick displacement {@code (dx, dy)} into an 8-way direction bitmask
     * using clean 22.5-degree octant boundaries and a central dead zone.
     */
    static int computeDirectionMask(float dx, float dy, float maxRadius) {
        if (maxRadius <= 0f) {
            return 0;
        }
        float dist = (float) Math.hypot(dx, dy);
        if (dist < maxRadius * DEAD_ZONE_RATIO) {
            return 0;
        }
        // Clock degrees: 0 = up, 90 = right, 180 = down, 270 = left
        double deg = Math.toDegrees(Math.atan2(dx, -dy));
        if (deg < 0.0) {
            deg += 360.0;
        }
        int octant = (int) Math.floor((deg + 22.5) / 45.0) % 8;
        switch (octant) {
            case 0:
                return DIR_UP;
            case 1:
                return DIR_UP | DIR_RIGHT;
            case 2:
                return DIR_RIGHT;
            case 3:
                return DIR_RIGHT | DIR_DOWN;
            case 4:
                return DIR_DOWN;
            case 5:
                return DIR_DOWN | DIR_LEFT;
            case 6:
                return DIR_LEFT;
            case 7:
                return DIR_LEFT | DIR_UP;
            default:
                return 0;
        }
    }

    /**
     * Clamps a spawned joystick's visual center inside {@code [margin, span - margin]} so the
     * spawned ring never clips outside the zone bounds. Falls back to {@code span / 2} if the
     * zone is narrower than twice the margin.
     */
    static float clampSpawnOrigin(float touchCoord, float viewSpan, float margin) {
        if (viewSpan <= margin * 2f) {
            return viewSpan / 2f;
        }
        return SpecialKeysModels.clamp(touchCoord, margin, viewSpan - margin);
    }

    @Override
    protected boolean supportsMultiTouch() {
        return true;
    }

    private boolean isFloatingZone() {
        return element.isFloatingJoystick();
    }

    private int[] getDirectionVks() {
        if (SpecialKeysModels.BINDING_ARROWS.equals(element.binding)) {
            return new int[]{KeyMapper.VK_UP, KeyMapper.VK_RIGHT, KeyMapper.VK_DOWN, KeyMapper.VK_LEFT};
        }
        return new int[]{KeyMapper.VK_W, KeyMapper.VK_D, KeyMapper.VK_S, KeyMapper.VK_A};
    }

    private String[] getDirectionLabels() {
        if (SpecialKeysModels.BINDING_ARROWS.equals(element.binding)) {
            return new String[]{"↑", "→", "↓", "←"};
        }
        return new String[]{"W", "D", "S", "A"};
    }

    private float computeZoneWellRadius() {
        int shortEdge = Math.max(1, Math.min(host.getOverlayWidth(), host.getOverlayHeight()));
        float stickRel = SpecialKeysModels.clamp(
                element.stickSizeRel > 0f ? element.stickSizeRel : SpecialKeysModels.DEFAULT_STICK_SIZE_REL,
                SpecialKeysModels.MIN_STICK_SIZE_REL,
                SpecialKeysModels.MAX_STICK_SIZE_REL);
        float desiredR = (stickRel * shortEdge) / 2f;
        float maxFittingR = Math.max(10f, Math.min(getWidth(), getHeight()) / 2f - SpecialKeyStyle.dp(getContext(), 2f));
        return Math.min(desiredR, maxFittingR);
    }

    private float getWellRadius() {
        if (isFloatingZone()) {
            return computeZoneWellRadius();
        }
        float outerR = Math.min(getWidth(), getHeight()) / 2f - SpecialKeyStyle.dp(getContext(), 1.4f);
        return element.floating ? outerR * 0.80f : outerR;
    }

    private float getMaxKnobTravel(float wellR) {
        float knobR = wellR * 0.40f;
        return Math.max(8f, wellR - knobR);
    }

    @Override
    protected void onActiveDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 12f || h <= 12f) {
            return;
        }

        if (isFloatingZone()) {
            drawFloatingZone(canvas, w, h);
            return;
        }

        float defaultCx = w / 2f;
        float defaultCy = h / 2f;
        float strokeW = SpecialKeyStyle.dp(getContext(), 1.4f);
        float outerR = Math.min(defaultCx, defaultCy) - strokeW;
        if (outerR <= 10f) {
            return;
        }

        float opacity = host.getOpacityFraction();
        float rimScale = SpecialKeyStyle.strokeOpacity(opacity);

        // Legacy floating-circle option on fixed joystick
        if (element.floating) {
            dashPaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), 1.0f));
            dashPaint.setColor(SpecialKeyStyle.withScaledAlpha(Color.WHITE, active ? 48 : 34, rimScale));
            canvas.drawCircle(defaultCx, defaultCy, outerR, dashPaint);
        }

        float baseCx = (active && element.floating) ? originX : defaultCx;
        float baseCy = (active && element.floating) ? originY : defaultCy;
        float wellR = element.floating ? outerR * 0.80f : outerR;
        drawTactileJoystick(canvas, baseCx, baseCy, wellR, opacity, active);
    }

    private void drawFloatingZone(Canvas canvas, float w, float h) {
        float opacity = host.getOpacityFraction();
        int accent = element.accentColor != 0 ? element.accentColor : SpecialKeyStyle.COLOR_PRESSED_STROKE;
        float wellR = computeZoneWellRadius();

        if (host.isEditMode()) {
            boolean previewingOpacity = host.isPreviewingOpacity();
            if (!previewingOpacity) {
                float pad = SpecialKeyStyle.dp(getContext(), 2f);
                float cornerR = SpecialKeyStyle.dp(getContext(), 14f);
                zoneRect.set(pad, pad, w - pad, h - pad);

                // Translucent activation area fill
                fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(accent, 22, 1f));
                canvas.drawRoundRect(zoneRect, cornerR, cornerR, fillPaint);

                // Dashed range border
                dashPaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), 1.4f));
                dashPaint.setColor(SpecialKeyStyle.withScaledAlpha(accent, 140, 1f));
                canvas.drawRoundRect(zoneRect, cornerR, cornerR, dashPaint);

                // Top badge indicating this is a floating joystick spawn zone
                String bindingLabel = SpecialKeysModels.BINDING_ARROWS.equals(element.binding)
                        ? getContext().getString(R.string.special_keys_binding_arrows)
                        : getContext().getString(R.string.special_keys_binding_wasd);
                String badge = getContext().getString(R.string.special_keys_floating_zone_badge, bindingLabel);
                float bandH = Math.min(SpecialKeyStyle.dp(getContext(), 24f), h * 0.24f);
                SpecialKeyStyle.drawFittedLabel(
                        canvas,
                        badge,
                        w / 2f,
                        pad + bandH * 0.72f,
                        w - SpecialKeyStyle.dp(getContext(), 20f),
                        bandH,
                        0xFFE2E8F0,
                        0.92f,
                        true,
                        textPaint
                );
            }

            // Ghost stick preview at the center showing actual spawned size & live opacity
            drawTactileJoystick(canvas, w / 2f, h / 2f, wellR,
                    previewingOpacity ? opacity : opacity * 0.58f, false);
            return;
        }

        // Active gameplay: completely invisible while idle; spawns right where the user taps
        if (!active) {
            return;
        }
        drawTactileJoystick(canvas, originX, originY, wellR, opacity, true);
    }

    private void drawTactileJoystick(
            Canvas canvas,
            float baseCx,
            float baseCy,
            float wellR,
            float opacity,
            boolean isActive
    ) {
        if (wellR <= 10f) {
            return;
        }
        float rimScale = SpecialKeyStyle.strokeOpacity(opacity);
        int accent = element.accentColor != 0 ? element.accentColor : SpecialKeyStyle.COLOR_PRESSED_STROKE;
        float knobR = wellR * 0.40f;

        // Recessed circular tactile well
        fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(
                SpecialKeyStyle.COLOR_BASE_DARK, isActive ? 210 : 190, opacity));
        canvas.drawCircle(baseCx, baseCy, wellR, fillPaint);

        strokePaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), isActive ? 1.7f : 1.3f));
        strokePaint.setColor(SpecialKeyStyle.withScaledAlpha(
                isActive ? accent : (element.accentColor != 0 ? element.accentColor : Color.WHITE),
                isActive ? 220 : (element.accentColor != 0 ? 175 : 68),
                isActive ? Math.min(1f, opacity + 0.20f) : rimScale));
        canvas.drawCircle(baseCx, baseCy, wellR, strokePaint);

        // Subtle inner dead-zone ring
        dashPaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), 1.0f));
        dashPaint.setColor(SpecialKeyStyle.withScaledAlpha(Color.WHITE, 46, rimScale));
        canvas.drawCircle(baseCx, baseCy, (wellR - knobR) * DEAD_ZONE_RATIO + knobR * 0.35f, dashPaint);

        // Cardinal directional hints around the inner rim
        String[] labels = getDirectionLabels();
        int[] flags = {DIR_UP, DIR_RIGHT, DIR_DOWN, DIR_LEFT};
        float labelR = wellR * 0.78f;
        float labelBox = wellR * 0.34f;
        for (int i = 0; i < 4; i++) {
            double rad = i * Math.PI / 2.0;
            float lx = baseCx + (float) Math.sin(rad) * labelR;
            float ly = baseCy - (float) Math.cos(rad) * labelR;
            boolean dirActive = isActive && (activeDirMask & flags[i]) != 0;
            SpecialKeyStyle.drawFittedLabel(
                    canvas,
                    labels[i],
                    lx,
                    ly,
                    labelBox,
                    labelBox,
                    dirActive ? accent : SpecialKeyStyle.COLOR_NORMAL_TEXT,
                    dirActive ? Math.min(1f, opacity + 0.30f) : opacity * 0.75f,
                    dirActive,
                    textPaint
            );
        }

        // Movable Style B tactile thumbcap
        float knobCx = baseCx + (isActive ? knobOffsetX : 0f);
        float knobCy = baseCy + (isActive ? knobOffsetY : 0f);
        float lip = SpecialKeyStyle.dp(getContext(), 2.2f);

        // Thumbcap base shadow/lip
        fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(
                SpecialKeyStyle.COLOR_BASE_DARK, 230, isActive ? Math.min(1f, opacity + 0.12f) : opacity));
        canvas.drawCircle(knobCx, knobCy + (isActive ? 0f : lip * 0.6f), knobR, fillPaint);

        // Raised thumbcap face
        fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(
                isActive && activeDirMask != 0 ? SpecialKeyStyle.COLOR_PRESSED_BASE : SpecialKeyStyle.COLOR_CAP_FACE,
                235,
                isActive ? Math.min(1f, opacity + 0.15f) : opacity));
        canvas.drawCircle(knobCx, knobCy, knobR - SpecialKeyStyle.dp(getContext(), 1.5f), fillPaint);

        if (isActive && activeDirMask != 0) {
            fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(accent, 68, Math.min(1f, opacity + 0.20f)));
            canvas.drawCircle(knobCx, knobCy, knobR - SpecialKeyStyle.dp(getContext(), 1.5f), fillPaint);
        } else if (element.accentColor != 0) {
            fillPaint.setColor(SpecialKeyStyle.withScaledAlpha(element.accentColor, 34, opacity));
            canvas.drawCircle(knobCx, knobCy, knobR - SpecialKeyStyle.dp(getContext(), 1.5f), fillPaint);
        }

        strokePaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), isActive ? 1.8f : 1.1f));
        strokePaint.setColor(SpecialKeyStyle.withScaledAlpha(
                isActive ? accent : Color.WHITE,
                isActive ? 245 : 70,
                isActive ? Math.min(1f, opacity + 0.25f) : rimScale));
        canvas.drawCircle(knobCx, knobCy, knobR - SpecialKeyStyle.dp(getContext(), 1.2f), strokePaint);
    }

    @Override
    protected boolean onActiveTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        float defaultCx = getWidth() / 2f;
        float defaultCy = getHeight() / 2f;
        float wellR = getWellRadius();
        float maxTravel = getMaxKnobTravel(wellR);

        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                active = true;
                activePointerId = event.getPointerId(0);
                float tx = event.getX(0);
                float ty = event.getY(0);

                if (isFloatingZone()) {
                    float margin = wellR + SpecialKeyStyle.dp(getContext(), 2f);
                    originX = clampSpawnOrigin(tx, getWidth(), margin);
                    originY = clampSpawnOrigin(ty, getHeight(), margin);
                    touchOriginX = tx;
                    touchOriginY = ty;
                    knobOffsetX = 0f;
                    knobOffsetY = 0f;
                    applyDirectionMask(0);
                } else if (element.floating) {
                    float outerR = Math.min(defaultCx, defaultCy);
                    float pad = outerR * 0.35f;
                    originX = clampSpawnOrigin(tx, getWidth(), pad);
                    originY = clampSpawnOrigin(ty, getHeight(), pad);
                    touchOriginX = tx;
                    touchOriginY = ty;
                    knobOffsetX = 0f;
                    knobOffsetY = 0f;
                    applyDirectionMask(0);
                } else {
                    originX = defaultCx;
                    originY = defaultCy;
                    touchOriginX = defaultCx;
                    touchOriginY = defaultCy;
                    updateStickFromPoint(tx, ty, maxTravel);
                }
                host.vibrateDown();
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                if (!active || activePointerId == MotionEvent.INVALID_POINTER_ID) {
                    return true;
                }
                int idx = event.findPointerIndex(activePointerId);
                if (idx < 0) {
                    return true;
                }
                updateStickFromPoint(event.getX(idx), event.getY(idx), maxTravel);
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_POINTER_UP: {
                int idx = event.getActionIndex();
                if (event.getPointerId(idx) == activePointerId) {
                    releaseActiveInput();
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

    private void updateStickFromPoint(float x, float y, float maxTravel) {
        float dx = x - touchOriginX;
        float dy = y - touchOriginY;
        float dist = (float) Math.hypot(dx, dy);
        if (dist > maxTravel && dist > 0f) {
            float scale = maxTravel / dist;
            knobOffsetX = dx * scale;
            knobOffsetY = dy * scale;
        } else {
            knobOffsetX = dx;
            knobOffsetY = dy;
        }
        int nextMask = computeDirectionMask(dx, dy, maxTravel);
        applyDirectionMask(nextMask);
    }

    private void applyDirectionMask(int nextMask) {
        if (nextMask == activeDirMask) {
            return;
        }
        int prev = activeDirMask;
        activeDirMask = nextMask;

        int[] vks = getDirectionVks();
        int[] flags = {DIR_UP, DIR_RIGHT, DIR_DOWN, DIR_LEFT};
        for (int i = 0; i < 4; i++) {
            boolean wasOn = (prev & flags[i]) != 0;
            boolean isOn = (nextMask & flags[i]) != 0;
            if (wasOn && !isOn) {
                dispatcher.releaseKey(vks[i]);
            } else if (!wasOn && isOn) {
                dispatcher.pressKey(vks[i]);
            }
        }
        if (prev == 0 && nextMask != 0) {
            host.vibrateTick();
        }
    }

    @Override
    public void releaseActiveInput() {
        boolean wasActive = active || activeDirMask != 0 || knobOffsetX != 0f || knobOffsetY != 0f;
        active = false;
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        knobOffsetX = 0f;
        knobOffsetY = 0f;
        applyDirectionMask(0);
        if (wasActive) {
            invalidate();
        }
    }
}
