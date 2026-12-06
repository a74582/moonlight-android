package com.limelight.binding.input.special_keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.TypedValue;

/**
 * Style B (Tactile Keycap) drawing helpers with configurable global opacity and optional
 * per-element accent colors.
 */
public final class SpecialKeyStyle {

    /** Preset accent colors shown in the Element Inspector (0 = default neutral slate). */
    public static final int[] ACCENT_SWATCHES = new int[] {
            0,          // Default
            0xFF38BDF8, // Sky Blue
            0xFF34D399, // Emerald
            0xFFFBBF24, // Amber
            0xFFF87171, // Coral Red
            0xFFA78BFA  // Violet
    };

    // Base palette (Style B: Tactile Keycap)
    public static final int COLOR_BASE_DARK = 0xFF0B1018;
    public static final int COLOR_CAP_FACE = 0xFF1E2532;
    public static final int COLOR_PRESSED_BASE = 0xFF1E293B;
    public static final int COLOR_PRESSED_ACCENT = 0xFF3B82F6;
    public static final int COLOR_PRESSED_STROKE = 0xFF60A5FA;
    public static final int COLOR_TOGGLE_ACCENT = 0xFF34D399;
    public static final int COLOR_TOGGLE_TEXT = 0xFFECFDF5;
    public static final int COLOR_NORMAL_TEXT = 0xFFE2E8F0;
    public static final int COLOR_WHEEL_ACTIVE = 0xFF2563EB;
    public static final int COLOR_WHEEL_ACTIVE_STROKE = 0xFF93C5FD;
    public static final int COLOR_WHEEL_HUB = 0xFF151C28;
    public static final int COLOR_EDIT_SELECTED = 0xFF38BDF8;

    private SpecialKeyStyle() {}

    public static float dp(Context context, float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics());
    }

    /** Combines an RGB color with a target alpha scaled by {@code opacityFraction} (0.10..1.0). */
    public static int withScaledAlpha(int color, int baseAlpha, float opacityFraction) {
        int a = Math.max(0, Math.min(255, Math.round(baseAlpha * opacityFraction)));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    /** Slightly boosts stroke visibility at low opacity while still smoothly fading down to 10%. */
    public static float strokeOpacity(float opacityFraction) {
        return Math.min(1f, opacityFraction * 1.12f + 0.06f);
    }

    /** Keeps labels crisp yet smoothly responsive across the entire 10%–100% transparency range. */
    public static float labelOpacity(float opacityFraction) {
        return Math.min(1f, opacityFraction * 1.15f + 0.10f);
    }

    /**
     * Draws a Style B Tactile Keycap filling {@code (0, 0, width, height)}.
     * All Paint / RectF objects are passed in by the caller to avoid per-frame allocations.
     */
    public static void drawKeycap(
            Canvas canvas,
            Context context,
            float width,
            float height,
            String label,
            boolean pressed,
            boolean toggled,
            int accentColor,
            float opacityFraction,
            Paint fillPaint,
            Paint strokePaint,
            Paint textPaint,
            RectF outerRect,
            RectF faceRect
    ) {
        float strokeW = dp(context, 1.3f);
        float radius = Math.min(dp(context, 10f), Math.min(width, height) * 0.24f);
        float lip = Math.min(dp(context, 4.5f), height * 0.10f);
        float inset = dp(context, 2.5f);
        float pad = strokeW;

        int activeStroke = accentColor != 0 ? accentColor : COLOR_PRESSED_STROKE;
        int toggleColor = accentColor != 0 ? accentColor : COLOR_TOGGLE_ACCENT;
        float rimAlphaScale = strokeOpacity(opacityFraction);

        if (pressed) {
            // Depressed keycap shifts down by half the lip height
            float shift = lip * 0.65f;
            outerRect.set(pad, pad + shift, width - pad, height - pad);
            fillPaint.setColor(withScaledAlpha(COLOR_PRESSED_BASE, 232, Math.min(1f, opacityFraction + 0.12f)));
            canvas.drawRoundRect(outerRect, radius, radius, fillPaint);

            faceRect.set(outerRect.left + inset, outerRect.top + inset,
                    outerRect.right - inset, outerRect.bottom - inset);
            fillPaint.setColor(withScaledAlpha(accentColor != 0 ? accentColor : COLOR_PRESSED_ACCENT, 86,
                    Math.min(1f, opacityFraction + 0.15f)));
            canvas.drawRoundRect(faceRect, Math.max(2f, radius - inset), Math.max(2f, radius - inset), fillPaint);

            strokePaint.setStrokeWidth(dp(context, 1.8f));
            strokePaint.setColor(withScaledAlpha(activeStroke, 245, Math.min(1f, opacityFraction + 0.20f)));
            canvas.drawRoundRect(outerRect, radius, radius, strokePaint);

            drawFittedLabel(canvas, label, outerRect.centerX(), outerRect.centerY(),
                    outerRect.width() - dp(context, 10f), outerRect.height() - dp(context, 8f),
                    Color.WHITE, Math.min(1f, opacityFraction + 0.15f), true, textPaint);
            return;
        }

        // Base body (creates the physical bottom lip)
        outerRect.set(pad, pad, width - pad, height - pad);
        fillPaint.setColor(withScaledAlpha(COLOR_BASE_DARK, 215, opacityFraction));
        canvas.drawRoundRect(outerRect, radius, radius, fillPaint);

        // Outer border
        strokePaint.setStrokeWidth(toggled ? dp(context, 1.7f) : strokeW);
        if (toggled) {
            strokePaint.setColor(withScaledAlpha(toggleColor, 240, Math.min(1f, opacityFraction + 0.20f)));
        } else if (accentColor != 0) {
            strokePaint.setColor(withScaledAlpha(accentColor, 180, rimAlphaScale));
        } else {
            strokePaint.setColor(withScaledAlpha(Color.WHITE, 68, rimAlphaScale));
        }
        canvas.drawRoundRect(outerRect, radius, radius, strokePaint);

        // Raised top keycap face
        float faceRadius = Math.max(2f, radius - inset * 0.8f);
        faceRect.set(outerRect.left + inset, outerRect.top + dp(context, 1.5f),
                outerRect.right - inset, outerRect.bottom - lip);
        fillPaint.setColor(withScaledAlpha(COLOR_CAP_FACE, 220, opacityFraction));
        canvas.drawRoundRect(faceRect, faceRadius, faceRadius, fillPaint);

        if (accentColor != 0 && !toggled) {
            fillPaint.setColor(withScaledAlpha(accentColor, 34, opacityFraction));
            canvas.drawRoundRect(faceRect, faceRadius, faceRadius, fillPaint);
        } else if (toggled) {
            fillPaint.setColor(withScaledAlpha(toggleColor, 42, Math.min(1f, opacityFraction + 0.10f)));
            canvas.drawRoundRect(faceRect, faceRadius, faceRadius, fillPaint);
        }

        // Subtle inner keycap rim highlight
        strokePaint.setStrokeWidth(dp(context, 0.9f));
        strokePaint.setColor(withScaledAlpha(Color.WHITE, 48, rimAlphaScale));
        canvas.drawRoundRect(faceRect, faceRadius, faceRadius, strokePaint);

        // Glowing corner LED dot when toggled on
        if (toggled) {
            float ledR = Math.min(dp(context, 3.6f), Math.min(width, height) * 0.08f);
            float ledX = faceRect.left + ledR * 2.4f;
            float ledY = faceRect.top + ledR * 2.4f;
            float ledOpacity = Math.min(1f, opacityFraction + 0.25f);
            fillPaint.setColor(withScaledAlpha(toggleColor, 95, ledOpacity));
            canvas.drawCircle(ledX, ledY, ledR * 1.7f, fillPaint);
            fillPaint.setColor(withScaledAlpha(toggleColor, 255, ledOpacity));
            canvas.drawCircle(ledX, ledY, ledR, fillPaint);
        }

        int labelColor = toggled ? COLOR_TOGGLE_TEXT : COLOR_NORMAL_TEXT;
        drawFittedLabel(canvas, label, faceRect.centerX(), faceRect.centerY(),
                faceRect.width() - dp(context, 8f), faceRect.height() - dp(context, 6f),
                labelColor, opacityFraction, toggled, textPaint);
    }

    public static void drawFittedLabel(
            Canvas canvas,
            String text,
            float cx,
            float cy,
            float maxWidth,
            float maxHeight,
            int color,
            float opacityFraction,
            boolean bold,
            Paint textPaint
    ) {
        if (text == null || text.isEmpty() || maxWidth <= 2f || maxHeight <= 2f) {
            return;
        }
        textPaint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(withScaledAlpha(color, 245, labelOpacity(opacityFraction)));

        float size = Math.min(maxHeight * 0.48f, maxWidth * 0.55f);
        size = Math.max(8f, size);
        textPaint.setTextSize(size);
        float measured = textPaint.measureText(text);
        if (measured > maxWidth) {
            size = Math.max(8f, size * (maxWidth / measured));
            textPaint.setTextSize(size);
        }
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseline = cy - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(text, cx, baseline, textPaint);
    }
}
