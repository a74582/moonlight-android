package com.limelight.binding.input.special_keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.limelight.binding.input.special_keys.SpecialKeysModels.ControlElement;

/**
 * Base View for all placed Special Keys elements (keys, radial wheels, and future controls).
 *
 * Handles Edit Mode dragging, snapping, bounds clamping, aspect-ratio-locked or free resizing,
 * and tap-to-inspect cleanly in one place. Subclasses only implement active-mode drawing and
 * touch handling.
 */
public abstract class SpecialKeyElementView extends View {

    public interface Host {
        boolean isEditMode();
        boolean isPreviewingOpacity();
        boolean isSnapEnabled();
        float getOpacityFraction();
        int getOverlayWidth();
        int getOverlayHeight();
        void vibrateDown();
        void vibrateUp();
        void vibrateTick();
        void onElementTappedInEdit(SpecialKeyElementView view);
        void onElementGeometryChanged(SpecialKeyElementView view, boolean finished);
        /** Computes snapped (left, top) for moving this element and updates live guide lines. */
        int[] snapMovePosition(SpecialKeyElementView view, int proposedLeft, int proposedTop, int width, int height);
        void clearSnapGuides();
    }

    private enum EditGesture {
        NONE,
        MOVE,
        RESIZE
    }

    protected final Host host;
    protected final ControlElement element;

    private final Paint editPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path handlePath = new Path();
    private final RectF editOutlineRect = new RectF();

    private boolean selectedInEdit = false;
    private EditGesture editGesture = EditGesture.NONE;
    private boolean dragStarted = false;
    private float downRawX;
    private float downRawY;
    private int startLeft;
    private int startTop;
    private int startWidth;
    private int startHeight;

    protected SpecialKeyElementView(Context context, Host host, ControlElement element) {
        super(context);
        this.host = host;
        this.element = element;
    }

    @NonNull
    public ControlElement getElement() {
        return element;
    }

    public void setSelectedInEdit(boolean selected) {
        if (this.selectedInEdit != selected) {
            this.selectedInEdit = selected;
            invalidate();
        }
    }

    public boolean isSelectedInEdit() {
        return selectedInEdit;
    }

    /** Releases any held/toggled/dragging input immediately (e.g., when hidden or entering edit mode). */
    public abstract void releaseActiveInput();

    protected abstract void onActiveDraw(Canvas canvas);

    protected abstract boolean onActiveTouchEvent(MotionEvent event);

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        onActiveDraw(canvas);

        if (host.isEditMode() && !host.isPreviewingOpacity()) {
            drawEditDecorations(canvas);
        }
    }

    private void drawEditDecorations(Canvas canvas) {
        float strokeW = SpecialKeyStyle.dp(getContext(), selectedInEdit || editGesture != EditGesture.NONE ? 2.2f : 1.2f);
        float radius = (element.isWheel() || element.isJoystick())
                ? Math.min(getWidth(), getHeight()) / 2f
                : Math.min(SpecialKeyStyle.dp(getContext(), 10f), Math.min(getWidth(), getHeight()) * 0.24f);

        editPaint.setStyle(Paint.Style.STROKE);
        editPaint.setStrokeWidth(strokeW);
        editPaint.setColor(selectedInEdit || editGesture != EditGesture.NONE
                ? SpecialKeyStyle.COLOR_EDIT_SELECTED
                : 0x88FFFFFF);
        editOutlineRect.set(strokeW / 2f, strokeW / 2f, getWidth() - strokeW / 2f, getHeight() - strokeW / 2f);
        canvas.drawRoundRect(editOutlineRect, radius, radius, editPaint);

        // Corner resize handle (bottom-right triangle; filled = locked ratio, stroked = free resize)
        float handle = getResizeHandleSize();
        handlePath.reset();
        handlePath.moveTo(getWidth(), getHeight() - handle);
        handlePath.lineTo(getWidth(), getHeight());
        handlePath.lineTo(getWidth() - handle, getHeight());
        handlePath.close();

        editPaint.setColor(editGesture == EditGesture.RESIZE ? 0xFFF472B6 : SpecialKeyStyle.COLOR_EDIT_SELECTED);
        editPaint.setStyle(element.freeResize ? Paint.Style.STROKE : Paint.Style.FILL);
        editPaint.setStrokeWidth(SpecialKeyStyle.dp(getContext(), 1.6f));
        canvas.drawPath(handlePath, editPaint);
    }

    /** Override to return true when active mode tracks multiple pointers (e.g. 2-finger scroll). */
    protected boolean supportsMultiTouch() {
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!host.isEditMode()) {
            if (!supportsMultiTouch() && event.getActionIndex() != 0) {
                return true;
            }
            return onActiveTouchEvent(event);
        }
        if (event.getActionIndex() != 0) {
            return true;
        }
        return handleEditTouchEvent(event);
    }

    private boolean handleEditTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
                startLeft = lp != null ? lp.leftMargin : (int) getX();
                startTop = lp != null ? lp.topMargin : (int) getY();
                startWidth = getWidth();
                startHeight = getHeight();
                dragStarted = false;
                editGesture = isInResizeHandle(event.getX(), event.getY())
                        ? EditGesture.RESIZE
                        : EditGesture.MOVE;
                if (!element.isZone()) {
                    bringToFront();
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                if (!dragStarted) {
                    int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    if (dx * dx + dy * dy < slop * slop) {
                        return true;
                    }
                    dragStarted = true;
                }
                if (editGesture == EditGesture.MOVE) {
                    applyMove(Math.round(startLeft + dx), Math.round(startTop + dy));
                } else if (editGesture == EditGesture.RESIZE) {
                    applyResize(Math.round(dx), Math.round(dy));
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                boolean wasTap = !dragStarted;
                editGesture = EditGesture.NONE;
                host.clearSnapGuides();
                invalidate();
                if (wasTap) {
                    host.onElementTappedInEdit(this);
                } else {
                    syncNormalizedGeometry(true);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                editGesture = EditGesture.NONE;
                host.clearSnapGuides();
                invalidate();
                syncNormalizedGeometry(true);
                return true;
            }
            default:
                return true;
        }
    }

    private void applyMove(int proposedLeft, int proposedTop) {
        int containerW = host.getOverlayWidth();
        int containerH = host.getOverlayHeight();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        if (lp == null || containerW <= 0 || containerH <= 0) {
            return;
        }
        int clampedLeft = Math.max(0, Math.min(Math.max(0, containerW - lp.width), proposedLeft));
        int clampedTop = Math.max(0, Math.min(Math.max(0, containerH - lp.height), proposedTop));

        if (host.isSnapEnabled()) {
            int[] snapped = host.snapMovePosition(this, clampedLeft, clampedTop, lp.width, lp.height);
            clampedLeft = Math.max(0, Math.min(Math.max(0, containerW - lp.width), snapped[0]));
            clampedTop = Math.max(0, Math.min(Math.max(0, containerH - lp.height), snapped[1]));
        }

        if (lp.leftMargin != clampedLeft || lp.topMargin != clampedTop) {
            lp.leftMargin = clampedLeft;
            lp.topMargin = clampedTop;
            setLayoutParams(lp);
            syncNormalizedGeometry(false);
        }
    }

    private void applyResize(int dx, int dy) {
        int containerW = host.getOverlayWidth();
        int containerH = host.getOverlayHeight();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        if (lp == null || containerW <= 0 || containerH <= 0) {
            return;
        }

        int shortEdge = Math.max(1, Math.min(containerW, containerH));
        int minPx = Math.max(Math.round(SpecialKeyStyle.dp(getContext(), 32f)),
                Math.round(SpecialKeysModels.MIN_SIZE_REL * shortEdge));
        int maxH = Math.min(containerH - lp.topMargin, Math.round(element.maxHeightRel() * shortEdge));
        int maxW = Math.min(containerW - lp.leftMargin, Math.round(element.maxWidthRel() * shortEdge));

        int rawW = startWidth + dx;
        int rawH = startHeight + dy;

        int newW;
        int newH;
        if (!element.freeResize && startWidth > 0 && startHeight > 0) {
            // Project drag onto the original diagonal so resizing feels smooth in any direction
            float scale = (float) (rawW * startWidth + rawH * startHeight)
                    / (float) (startWidth * startWidth + startHeight * startHeight);
            float minScale = Math.max((float) minPx / startWidth, (float) minPx / startHeight);
            float maxScale = Math.min((float) Math.max(minPx, maxW) / startWidth,
                    (float) Math.max(minPx, maxH) / startHeight);
            scale = SpecialKeysModels.clamp(scale, minScale, Math.max(minScale, maxScale));
            newW = Math.round(startWidth * scale);
            newH = Math.round(startHeight * scale);
        } else {
            newW = Math.max(minPx, Math.min(Math.max(minPx, maxW), rawW));
            newH = Math.max(minPx, Math.min(Math.max(minPx, maxH), rawH));
        }

        if (lp.width != newW || lp.height != newH) {
            lp.width = newW;
            lp.height = newH;
            setLayoutParams(lp);
            syncNormalizedGeometry(false);
        }
    }

    private void syncNormalizedGeometry(boolean finished) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        if (lp != null) {
            element.updateFromPixelBounds(
                    lp.leftMargin, lp.topMargin, lp.width, lp.height,
                    host.getOverlayWidth(), host.getOverlayHeight());
            host.onElementGeometryChanged(this, finished);
        }
    }

    private float getResizeHandleSize() {
        float minSize = SpecialKeyStyle.dp(getContext(), 18f);
        float size = Math.max(Math.min(getWidth(), getHeight()) * 0.30f, minSize);
        return Math.min(size, Math.min(getWidth(), getHeight()) * 0.45f);
    }

    /** Matches the drawn bottom-right corner triangle (with a tiny touch forgiveness margin). */
    private boolean isInResizeHandle(float x, float y) {
        float handle = getResizeHandleSize() * 1.15f;
        float distFromRight = getWidth() - x;
        float distFromBottom = getHeight() - y;
        return distFromRight >= 0 && distFromBottom >= 0 && (distFromRight + distFromBottom) <= handle;
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            releaseActiveInput();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        releaseActiveInput();
        super.onDetachedFromWindow();
    }
}
