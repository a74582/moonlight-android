package com.limelight.binding.input.special_keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;

import com.limelight.binding.input.special_keys.SpecialKeysModels.ControlElement;

/**
 * Tactile Keycap button supporting Hold, Toggle, and Tap behaviors with clean cancellation
 * and automatic key release on hide/detach.
 */
public class SpecialKeyButtonView extends SpecialKeyElementView {

    private final SpecialKeysInputDispatcher dispatcher;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF outerRect = new RectF();
    private final RectF faceRect = new RectF();

    private boolean fingerDown = false;
    private boolean keyHeld = false;
    private boolean toggledLatched = false;
    /** Tracks whether the current finger touch is releasing an already-latched toggle. */
    private boolean toggleReleasingOnUp = false;

    public SpecialKeyButtonView(Context context, Host host, SpecialKeysInputDispatcher dispatcher, ControlElement element) {
        super(context, host, element);
        this.dispatcher = dispatcher;
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
    }

    @Override
    protected void onActiveDraw(Canvas canvas) {
        SpecialKeyStyle.drawKeycap(
                canvas,
                getContext(),
                getWidth(),
                getHeight(),
                element.label,
                fingerDown,
                toggledLatched,
                element.accentColor,
                host.getOpacityFraction(),
                fillPaint,
                strokePaint,
                textPaint,
                outerRect,
                faceRect
        );
    }

    @Override
    protected boolean onActiveTouchEvent(MotionEvent event) {
        String behavior = element.behavior != null ? element.behavior : SpecialKeysModels.BEHAVIOR_HOLD;
        int action = event.getActionMasked();

        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                fingerDown = true;
                host.vibrateDown();

                if (SpecialKeysModels.BEHAVIOR_TOGGLE.equals(behavior)) {
                    if (toggledLatched) {
                        // Second tap: mark for release on lift
                        toggleReleasingOnUp = true;
                    } else {
                        // First tap: press key down immediately and latch on UP
                        toggleReleasingOnUp = false;
                        toggledLatched = true;
                        pressKey();
                    }
                } else if (SpecialKeysModels.BEHAVIOR_HOLD.equals(behavior)) {
                    pressKey();
                }
                // BEHAVIOR_TAP sends the tap on ACTION_UP so cancelled touches don't trigger it
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_UP: {
                if (!fingerDown) {
                    return true;
                }
                fingerDown = false;
                if (SpecialKeysModels.BEHAVIOR_TOGGLE.equals(behavior)) {
                    if (toggleReleasingOnUp) {
                        toggleReleasingOnUp = false;
                        toggledLatched = false;
                        releaseKey();
                        host.vibrateUp();
                    }
                    // Otherwise first tap completes: stay latched down
                } else if (SpecialKeysModels.BEHAVIOR_TAP.equals(behavior)) {
                    dispatcher.tapKey(element.vkCode);
                    host.vibrateUp();
                } else {
                    releaseKey();
                    host.vibrateUp();
                }
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_CANCEL: {
                if (!fingerDown) {
                    return true;
                }
                fingerDown = false;
                if (SpecialKeysModels.BEHAVIOR_TOGGLE.equals(behavior)) {
                    // Cancelled gesture: undo latch if it was the first tap, or release if releasing
                    toggleReleasingOnUp = false;
                    toggledLatched = false;
                    releaseKey();
                } else if (SpecialKeysModels.BEHAVIOR_HOLD.equals(behavior)) {
                    releaseKey();
                }
                invalidate();
                return true;
            }

            default:
                return true;
        }
    }

    private void pressKey() {
        if (!keyHeld) {
            keyHeld = true;
            dispatcher.pressKey(element.vkCode);
        }
    }

    private void releaseKey() {
        if (keyHeld) {
            keyHeld = false;
            dispatcher.releaseKey(element.vkCode);
        }
    }

    @Override
    public void releaseActiveInput() {
        boolean changed = fingerDown || toggledLatched || keyHeld;
        fingerDown = false;
        toggledLatched = false;
        toggleReleasingOnUp = false;
        releaseKey();
        if (changed) {
            invalidate();
        }
    }
}
