package com.limelight.binding.input.special_keys;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.limelight.R;
import com.limelight.binding.input.special_keys.SpecialKeyCatalog.KeySpec;
import com.limelight.binding.input.special_keys.SpecialKeyCatalog.RowItem;
import com.limelight.binding.input.special_keys.SpecialKeysModels.WheelSlot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Arranged visual keyboard picker for adding individual keys or bundling 2..8 selected keys
 * into a Radial Wheel (or editing an existing wheel's slots).
 */
public class VisualKeyboardPickerDialog {

    public interface Listener {
        void onAddKeys(List<KeySpec> selectedKeys);
        void onAddWheel(List<KeySpec> selectedKeys);
    }

    private final Context context;
    private final Set<Integer> existingVkCodes;
    private final boolean wheelEditMode;
    private final Listener listener;

    /** Selected keys in tap order (preserves wheel slot ordering). */
    private final List<KeySpec> selectedKeys = new ArrayList<>();
    private final Map<Integer, TextView> keyViewsByVk = new HashMap<>();

    private Dialog dialog;
    private LinearLayout chipsContainer;
    private TextView selectedCountLabel;
    private TextView clearButton;
    private TextView wheelButton;
    private TextView primaryButton;

    public VisualKeyboardPickerDialog(
            Context context,
            Set<Integer> existingVkCodes,
            @Nullable List<WheelSlot> editingWheelSlots,
            Listener listener
    ) {
        this.context = context;
        this.existingVkCodes = existingVkCodes;
        this.wheelEditMode = editingWheelSlots != null;
        this.listener = listener;
        if (editingWheelSlots != null) {
            for (WheelSlot slot : editingWheelSlots) {
                KeySpec spec = SpecialKeyCatalog.findByVk(slot.vkCode);
                if (spec != null) {
                    selectedKeys.add(spec);
                } else {
                    selectedKeys.add(new KeySpec(slot.vkCode, slot.label, 1f, 1f));
                }
            }
        }
    }

    public void show() {
        dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        View content = buildContentView();
        dialog.setContentView(content);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            int width = Math.min(dm.widthPixels - dp(24), dp(960));
            int maxHeight = dm.heightPixels - dp(24);
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.gravity = Gravity.CENTER;
            if (maxHeight > 0) {
                // Keep within viewport on small landscape phones
                content.setLayoutParams(new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            window.setAttributes(lp);
        }

        refreshSelectionUi();
        dialog.show();
    }

    public void dismiss() {
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    private View buildContentView() {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        boolean compactHeight = dm.heightPixels < dp(460);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(makeRoundedBg(0xF50F141E, dp(16), 0x2BFFFFFF, dp(1)));
        int pad = dp(compactHeight ? 10 : 14);
        root.setPadding(pad, pad, pad, pad);

        // Header
        root.addView(buildHeader());
        root.addView(makeDivider(dp(compactHeight ? 6 : 10)));

        // Keyboard body (scrollable vertically on tiny screens, horizontally in narrow portrait)
        ScrollView vScroll = new ScrollView(context);
        vScroll.setFillViewport(false);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        vScroll.setLayoutParams(scrollLp);

        HorizontalScrollView hScroll = new HorizontalScrollView(context);
        hScroll.setFillViewport(true);
        hScroll.setHorizontalScrollBarEnabled(false);

        View keyboard = buildArrangedKeyboard(compactHeight);
        hScroll.addView(keyboard);
        vScroll.addView(hScroll);
        root.addView(vScroll);

        // Footer
        root.addView(makeDivider(dp(compactHeight ? 6 : 10)));
        root.addView(buildFooter());

        return root;
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(context);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView title = new TextView(context);
        title.setText(wheelEditMode
                ? R.string.special_keys_edit_wheel_title
                : R.string.special_keys_picker_title);
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(title);

        TextView subtitle = new TextView(context);
        subtitle.setText(wheelEditMode
                ? context.getString(R.string.special_keys_picker_wheel_hint,
                        SpecialKeysModels.WHEEL_MIN_SLOTS, SpecialKeysModels.WHEEL_MAX_SLOTS)
                : context.getString(R.string.special_keys_picker_hint));
        subtitle.setTextColor(0xFF94A3B8);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        titleCol.addView(subtitle);
        header.addView(titleCol, titleLp);

        // Legend dots
        header.addView(makeLegendDot(0xFF38BDF8, context.getString(R.string.special_keys_legend_selected)));
        if (!wheelEditMode) {
            header.addView(makeLegendDot(0xFF34D399, context.getString(R.string.special_keys_legend_on_layout)));
        }

        // Close button
        TextView close = new TextView(context);
        close.setText("✕");
        close.setTextColor(0xFFCBD5E1);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setGravity(Gravity.CENTER);
        close.setBackground(makeRoundedBg(0xFF1E293B, dp(16), 0x22FFFFFF, dp(1)));
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(32), dp(32));
        closeLp.setMarginStart(dp(10));
        close.setOnClickListener(v -> dismiss());
        header.addView(close, closeLp);

        return header;
    }

    private View makeLegendDot(int color, String label) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.setMarginStart(dp(12));
        box.setLayoutParams(boxLp);

        View dot = new View(context);
        dot.setBackground(makeRoundedBg(color, dp(4), 0, 0));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotLp.setMarginEnd(dp(5));
        box.addView(dot, dotLp);

        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextColor(0xFF94A3B8);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        box.addView(tv);
        return box;
    }

    private View buildArrangedKeyboard(boolean compactHeight) {
        int keyH = dp(compactHeight ? 32 : 40);
        int fnH = dp(compactHeight ? 27 : 33);
        int gap = dp(3);

        // Two-column keyboard: main typing block (left) + nav & arrow cluster (right)
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.HORIZONTAL);
        container.setMinimumWidth(dp(640));

        // Left: Main block (weight 15.2)
        LinearLayout mainBlock = new LinearLayout(context);
        mainBlock.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mainLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 15.2f);
        mainLp.setMarginEnd(dp(10));

        // Function row
        mainBlock.addView(buildWeightedRow(SpecialKeyCatalog.FUNCTION_ROW.get(0), fnH, gap, dp(5)));
        // 5 main rows
        for (int i = 0; i < SpecialKeyCatalog.MAIN_ROWS.size(); i++) {
            int bottomMargin = (i == SpecialKeyCatalog.MAIN_ROWS.size() - 1) ? 0 : gap;
            mainBlock.addView(buildWeightedRow(SpecialKeyCatalog.MAIN_ROWS.get(i), keyH, gap, bottomMargin));
        }
        container.addView(mainBlock, mainLp);

        // Right: Nav & Arrows block (weight 3.1)
        LinearLayout rightBlock = new LinearLayout(context);
        rightBlock.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 3.1f);

        // Align with function row spacer
        View topSpacer = new View(context);
        LinearLayout.LayoutParams topSpacerLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, fnH);
        topSpacerLp.bottomMargin = dp(5);
        rightBlock.addView(topSpacer, topSpacerLp);

        // Nav rows 1 & 2 (aligned with Number & QWERTY rows)
        rightBlock.addView(buildWeightedRow(SpecialKeyCatalog.NAV_ROWS.get(0), keyH, gap, gap));
        rightBlock.addView(buildWeightedRow(SpecialKeyCatalog.NAV_ROWS.get(1), keyH, gap, gap));

        // Middle gap aligned with ASDF row
        View midSpacer = new View(context);
        LinearLayout.LayoutParams midSpacerLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyH);
        midSpacerLp.bottomMargin = gap;
        rightBlock.addView(midSpacer, midSpacerLp);

        // Up arrow row (aligned with ZXCV row)
        LinearLayout upRow = new LinearLayout(context);
        upRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams upRowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyH);
        upRowLp.bottomMargin = gap;
        upRow.addView(makeSpacer(1f, gap));
        upRow.addView(makeKeyButton(SpecialKeyCatalog.ARROW_UP, 1f, keyH, gap));
        upRow.addView(makeSpacer(1f, 0));
        rightBlock.addView(upRow, upRowLp);

        // Left / Down / Right arrow row (aligned with Space row)
        LinearLayout lrRow = new LinearLayout(context);
        lrRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lrRowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyH);
        lrRow.addView(makeKeyButton(SpecialKeyCatalog.ARROW_LEFT, 1f, keyH, gap));
        lrRow.addView(makeKeyButton(SpecialKeyCatalog.ARROW_DOWN, 1f, keyH, gap));
        lrRow.addView(makeKeyButton(SpecialKeyCatalog.ARROW_RIGHT, 1f, keyH, 0));
        rightBlock.addView(lrRow, lrRowLp);

        container.addView(rightBlock, rightLp);
        return container;
    }

    private View buildWeightedRow(List<RowItem> items, int heightPx, int gapPx, int bottomMarginPx) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heightPx);
        rowLp.bottomMargin = bottomMarginPx;
        row.setLayoutParams(rowLp);

        for (int i = 0; i < items.size(); i++) {
            RowItem item = items.get(i);
            int marginEnd = (i == items.size() - 1) ? 0 : gapPx;
            if (item.spec == null) {
                row.addView(makeSpacer(item.units, marginEnd));
            } else {
                row.addView(makeKeyButton(item.spec, item.units, heightPx, marginEnd));
            }
        }
        return row;
    }

    private View makeSpacer(float weight, int marginEnd) {
        View v = new View(context);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
        lp.setMarginEnd(marginEnd);
        v.setLayoutParams(lp);
        return v;
    }

    private TextView makeKeyButton(KeySpec spec, float weight, int heightPx, int marginEnd) {
        TextView tv = new TextView(context);
        tv.setText(spec.label);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spec.label.length() > 3 ? 10f : 12f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(2), 0, dp(2), 0);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, heightPx, weight);
        lp.setMarginEnd(marginEnd);
        tv.setLayoutParams(lp);

        tv.setOnClickListener(v -> toggleKeySelection(spec));
        keyViewsByVk.put(spec.vkCode, tv);
        styleKeyView(spec.vkCode, tv);
        return tv;
    }

    private void toggleKeySelection(KeySpec spec) {
        int existingIdx = findSelectedIndex(spec.vkCode);
        if (existingIdx >= 0) {
            selectedKeys.remove(existingIdx);
        } else {
            selectedKeys.add(spec);
        }
        refreshSelectionUi();
    }

    private int findSelectedIndex(int vkCode) {
        for (int i = 0; i < selectedKeys.size(); i++) {
            if (selectedKeys.get(i).vkCode == vkCode) {
                return i;
            }
        }
        return -1;
    }

    private View buildFooter() {
        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);

        selectedCountLabel = new TextView(context);
        selectedCountLabel.setTextColor(0xFF94A3B8);
        selectedCountLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        selectedCountLabel.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        countLp.setMarginEnd(dp(8));
        footer.addView(selectedCountLabel, countLp);

        HorizontalScrollView chipsScroll = new HorizontalScrollView(context);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chipsContainer = new LinearLayout(context);
        chipsContainer.setOrientation(LinearLayout.HORIZONTAL);
        chipsContainer.setGravity(Gravity.CENTER_VERTICAL);
        chipsScroll.addView(chipsContainer);
        LinearLayout.LayoutParams chipsLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        chipsLp.setMarginEnd(dp(8));
        footer.addView(chipsScroll, chipsLp);

        clearButton = new TextView(context);
        clearButton.setText(R.string.special_keys_clear_selection);
        clearButton.setTextColor(0xFF94A3B8);
        clearButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        clearButton.setTypeface(Typeface.DEFAULT_BOLD);
        clearButton.setPadding(dp(8), dp(6), dp(8), dp(6));
        clearButton.setOnClickListener(v -> {
            selectedKeys.clear();
            refreshSelectionUi();
        });
        footer.addView(clearButton);

        if (!wheelEditMode) {
            wheelButton = makeActionButton(false);
            LinearLayout.LayoutParams wheelLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wheelLp.setMarginStart(dp(6));
            wheelButton.setOnClickListener(v -> {
                if (isValidWheelCount(selectedKeys.size())) {
                    List<KeySpec> copy = new ArrayList<>(selectedKeys);
                    dismiss();
                    listener.onAddWheel(copy);
                }
            });
            footer.addView(wheelButton, wheelLp);
        }

        primaryButton = makeActionButton(true);
        LinearLayout.LayoutParams primLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        primLp.setMarginStart(dp(8));
        primaryButton.setOnClickListener(v -> {
            if (wheelEditMode) {
                if (isValidWheelCount(selectedKeys.size())) {
                    List<KeySpec> copy = new ArrayList<>(selectedKeys);
                    dismiss();
                    listener.onAddWheel(copy);
                }
            } else if (!selectedKeys.isEmpty()) {
                List<KeySpec> copy = new ArrayList<>(selectedKeys);
                dismiss();
                listener.onAddKeys(copy);
            }
        });
        footer.addView(primaryButton, primLp);

        return footer;
    }

    private TextView makeActionButton(boolean primary) {
        TextView btn = new TextView(context);
        btn.setGravity(Gravity.CENTER);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setPadding(dp(14), dp(8), dp(14), dp(8));
        btn.setTextColor(primary ? Color.WHITE : 0xFF7DD3FC);
        return btn;
    }

    private boolean isValidWheelCount(int count) {
        return count >= SpecialKeysModels.WHEEL_MIN_SLOTS && count <= SpecialKeysModels.WHEEL_MAX_SLOTS;
    }

    private void refreshSelectionUi() {
        for (Map.Entry<Integer, TextView> entry : keyViewsByVk.entrySet()) {
            styleKeyView(entry.getKey(), entry.getValue());
        }

        int count = selectedKeys.size();
        selectedCountLabel.setText(context.getString(R.string.special_keys_selected_count, count));
        clearButton.setVisibility(count > 0 ? View.VISIBLE : View.GONE);

        chipsContainer.removeAllViews();
        for (int i = 0; i < count; i++) {
            final KeySpec spec = selectedKeys.get(i);
            TextView chip = new TextView(context);
            chip.setText(spec.label + " ×");
            chip.setTextColor(0xFFE0F2FE);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setTypeface(Typeface.DEFAULT_BOLD);
            chip.setPadding(dp(9), dp(4), dp(9), dp(4));
            chip.setBackground(makeRoundedBg(0x400EA5E9, dp(12), 0xFF38BDF8, dp(1)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(5));
            chip.setOnClickListener(v -> {
                selectedKeys.remove(spec);
                refreshSelectionUi();
            });
            chipsContainer.addView(chip, lp);
        }

        boolean wheelValid = isValidWheelCount(count);
        if (wheelEditMode) {
            primaryButton.setText(context.getString(R.string.special_keys_save_wheel, count));
            primaryButton.setEnabled(wheelValid);
            primaryButton.setAlpha(wheelValid ? 1f : 0.4f);
            primaryButton.setBackground(makeRoundedBg(0xFF0EA5E9, dp(18), 0, 0));
        } else {
            if (wheelButton != null) {
                wheelButton.setText(count > 0
                        ? context.getString(R.string.special_keys_add_as_wheel_count, count)
                        : context.getString(R.string.special_keys_add_as_wheel));
                wheelButton.setEnabled(wheelValid);
                wheelButton.setAlpha(wheelValid ? 1f : 0.35f);
                wheelButton.setBackground(makeRoundedBg(0xFF1E293B, dp(18), 0xAA38BDF8, dp(1)));
            }
            primaryButton.setText(count == 1
                    ? context.getString(R.string.special_keys_add_one_key)
                    : context.getString(R.string.special_keys_add_keys_count, count));
            primaryButton.setEnabled(count > 0);
            primaryButton.setAlpha(count > 0 ? 1f : 0.4f);
            primaryButton.setBackground(makeRoundedBg(0xFF0EA5E9, dp(18), 0, 0));
        }
    }

    private void styleKeyView(int vkCode, TextView tv) {
        boolean isSelected = findSelectedIndex(vkCode) >= 0;
        boolean onLayout = !wheelEditMode && existingVkCodes.contains(vkCode);
        if (isSelected) {
            tv.setBackground(makeRoundedBg(0x550EA5E9, dp(7), 0xFF38BDF8, dp(2)));
            tv.setTextColor(Color.WHITE);
        } else if (onLayout) {
            tv.setBackground(makeRoundedBg(0x2E10B981, dp(7), 0xFF34D399, dp(1)));
            tv.setTextColor(0xFFECFDF5);
        } else {
            tv.setBackground(makeRoundedBg(0xFF1B2332, dp(7), 0x22FFFFFF, dp(1)));
            tv.setTextColor(0xFFE2E8F0);
        }
    }

    private View makeDivider(int verticalMargin) {
        View v = new View(context);
        v.setBackgroundColor(0x1CFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = verticalMargin;
        lp.bottomMargin = verticalMargin;
        v.setLayoutParams(lp);
        return v;
    }

    private GradientDrawable makeRoundedBg(int fillColor, int radiusPx, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0 && strokeColor != 0) {
            d.setStroke(strokePx, strokeColor);
        }
        return d;
    }

    private int dp(float v) {
        return Math.round(SpecialKeyStyle.dp(context, v));
    }
}
