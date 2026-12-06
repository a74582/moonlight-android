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
import android.widget.FrameLayout;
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
 * Arranged visual picker for adding keyboard keys, visual mouse buttons, bundling 2..8 selected
 * keys/mouse buttons into a Radial Wheel, or adding Touchpad / Joystick / D-Pad controls.
 */
public class VisualKeyboardPickerDialog {

    public interface Listener {
        void onAddKeys(List<KeySpec> selectedKeys);
        void onAddWheel(List<KeySpec> selectedKeys);
        void onAddTouchpad();
        void onAddJoystick();
        void onAddFloatingJoystick();
        void onAddDpad();
    }

    private final Context context;
    private final Set<Integer> existingVkCodes;
    private final boolean wheelEditMode;
    private final Listener listener;

    /** Selected keys & mouse actions in tap order (preserves wheel slot ordering). */
    private final List<KeySpec> selectedKeys = new ArrayList<>();
    private final Map<Integer, TextView> keyViewsByVk = new HashMap<>();

    private Dialog dialog;
    private TextView keyboardTabBtn;
    private TextView mouseTabBtn;
    private View keyboardTabPane;
    private View mouseTabPane;
    private boolean showingMouseTab = false;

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
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.gravity = Gravity.CENTER;
            window.setAttributes(lp);
        }

        refreshTabUi();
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

        // Header (title + Keyboard / Mouse & Controls switcher + legend + close)
        root.addView(buildHeader());
        root.addView(makeDivider(dp(compactHeight ? 6 : 10)));

        // Body container switching between Arranged Keyboard and Visual Mouse & Controls
        ScrollView vScroll = new ScrollView(context);
        vScroll.setFillViewport(false);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        vScroll.setLayoutParams(scrollLp);

        FrameLayout tabContent = new FrameLayout(context);

        HorizontalScrollView hScroll = new HorizontalScrollView(context);
        hScroll.setFillViewport(true);
        hScroll.setHorizontalScrollBarEnabled(false);
        hScroll.addView(buildArrangedKeyboard(compactHeight));
        keyboardTabPane = hScroll;
        tabContent.addView(keyboardTabPane, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mouseTabPane = buildMouseAndControlsPane(compactHeight);
        tabContent.addView(mouseTabPane, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        vScroll.addView(tabContent);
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
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(title);

        TextView subtitle = new TextView(context);
        subtitle.setText(wheelEditMode
                ? context.getString(R.string.special_keys_picker_wheel_hint,
                        SpecialKeysModels.WHEEL_MIN_SLOTS, SpecialKeysModels.WHEEL_MAX_SLOTS)
                : context.getString(R.string.special_keys_picker_hint));
        subtitle.setTextColor(0xFF94A3B8);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        titleCol.addView(subtitle);
        header.addView(titleCol, titleLp);

        // 2-tab segmented switcher: Keyboard | Mouse & Controls
        LinearLayout tabs = new LinearLayout(context);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(makeRoundedBg(0xFF1A2233, dp(16), 0x22FFFFFF, dp(1)));
        tabs.setPadding(dp(3), dp(3), dp(3), dp(3));

        keyboardTabBtn = makeTabButton(R.string.special_keys_tab_keyboard);
        keyboardTabBtn.setOnClickListener(v -> {
            showingMouseTab = false;
            refreshTabUi();
        });
        tabs.addView(keyboardTabBtn);

        mouseTabBtn = makeTabButton(R.string.special_keys_tab_mouse_controls);
        mouseTabBtn.setOnClickListener(v -> {
            showingMouseTab = true;
            refreshTabUi();
        });
        tabs.addView(mouseTabBtn);

        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabsLp.setMarginStart(dp(8));
        header.addView(tabs, tabsLp);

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

    private TextView makeTabButton(int labelRes) {
        TextView tv = new TextView(context);
        tv.setText(labelRes);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(12), dp(6), dp(12), dp(6));
        return tv;
    }

    private void refreshTabUi() {
        keyboardTabPane.setVisibility(showingMouseTab ? View.GONE : View.VISIBLE);
        mouseTabPane.setVisibility(showingMouseTab ? View.VISIBLE : View.GONE);

        keyboardTabBtn.setBackground(!showingMouseTab ? makeRoundedBg(0xFF0EA5E9, dp(13), 0, 0) : null);
        keyboardTabBtn.setTextColor(!showingMouseTab ? Color.WHITE : 0xFF94A3B8);

        mouseTabBtn.setBackground(showingMouseTab ? makeRoundedBg(0xFF0EA5E9, dp(13), 0, 0) : null);
        mouseTabBtn.setTextColor(showingMouseTab ? Color.WHITE : 0xFF94A3B8);
    }

    private View makeLegendDot(int color, String label) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.setMarginStart(dp(10));
        box.setLayoutParams(boxLp);

        View dot = new View(context);
        dot.setBackground(makeRoundedBg(color, dp(4), 0, 0));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotLp.setMarginEnd(dp(4));
        box.addView(dot, dotLp);

        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextColor(0xFF94A3B8);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        box.addView(tv);
        return box;
    }

    // -------------------------------------------------------------------------
    // Tab 1: Arranged Physical Keyboard
    // -------------------------------------------------------------------------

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

        View topSpacer = new View(context);
        LinearLayout.LayoutParams topSpacerLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, fnH);
        topSpacerLp.bottomMargin = dp(5);
        rightBlock.addView(topSpacer, topSpacerLp);

        rightBlock.addView(buildWeightedRow(SpecialKeyCatalog.NAV_ROWS.get(0), keyH, gap, gap));
        rightBlock.addView(buildWeightedRow(SpecialKeyCatalog.NAV_ROWS.get(1), keyH, gap, gap));

        View midSpacer = new View(context);
        LinearLayout.LayoutParams midSpacerLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyH);
        midSpacerLp.bottomMargin = gap;
        rightBlock.addView(midSpacer, midSpacerLp);

        LinearLayout upRow = new LinearLayout(context);
        upRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams upRowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyH);
        upRowLp.bottomMargin = gap;
        upRow.addView(makeSpacer(1f, gap));
        upRow.addView(makeKeyButton(SpecialKeyCatalog.ARROW_UP, 1f, keyH, gap));
        upRow.addView(makeSpacer(1f, 0));
        rightBlock.addView(upRow, upRowLp);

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

    // -------------------------------------------------------------------------
    // Tab 2: Visual Mouse Diagram & Control Pads (Touchpad / Joystick / D-Pad)
    // -------------------------------------------------------------------------

    private View buildMouseAndControlsPane(boolean compactHeight) {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        boolean stacked = !wheelEditMode && dm.widthPixels < dp(520);

        LinearLayout outer = new LinearLayout(context);
        outer.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        outer.setGravity(stacked ? Gravity.CENTER_HORIZONTAL : Gravity.TOP);

        // Left/Top: Visual Mouse Diagram
        LinearLayout mouseCol = new LinearLayout(context);
        mouseCol.setOrientation(LinearLayout.VERTICAL);
        mouseCol.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams mouseColLp = stacked
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, wheelEditMode ? 1f : 1.05f);

        TextView mouseHeader = new TextView(context);
        mouseHeader.setText(R.string.special_keys_mouse_section);
        mouseHeader.setTextColor(0xFF94A3B8);
        mouseHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        mouseHeader.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams mhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mhLp.bottomMargin = dp(compactHeight ? 6 : 10);
        mouseCol.addView(mouseHeader, mhLp);

        mouseCol.addView(buildVisualMouse(compactHeight));
        outer.addView(mouseCol, mouseColLp);

        // Right/Bottom: Special Control Pads (hidden in wheel edit mode since pads can't be wheel slots)
        if (!wheelEditMode) {
            LinearLayout padsCol = new LinearLayout(context);
            padsCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams padsColLp = stacked
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f);
            if (stacked) {
                padsColLp.topMargin = dp(12);
            } else {
                padsColLp.setMarginStart(dp(16));
            }

            TextView padsHeader = new TextView(context);
            padsHeader.setText(R.string.special_keys_pads_section);
            padsHeader.setTextColor(0xFF94A3B8);
            padsHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            padsHeader.setTypeface(Typeface.DEFAULT_BOLD);
            LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            phLp.bottomMargin = dp(compactHeight ? 6 : 10);
            padsCol.addView(padsHeader, phLp);

            padsCol.addView(makeControlPadCard(
                    "⊞",
                    R.string.special_keys_pad_touchpad_title,
                    R.string.special_keys_pad_touchpad_desc,
                    compactHeight,
                    () -> {
                        dismiss();
                        listener.onAddTouchpad();
                    }));

            padsCol.addView(makeControlPadCard(
                    "◎",
                    R.string.special_keys_pad_joystick_title,
                    R.string.special_keys_pad_joystick_desc,
                    compactHeight,
                    () -> {
                        dismiss();
                        listener.onAddJoystick();
                    }));

            padsCol.addView(makeControlPadCard(
                    "⊹",
                    R.string.special_keys_pad_floating_joystick_title,
                    R.string.special_keys_pad_floating_joystick_desc,
                    compactHeight,
                    () -> {
                        dismiss();
                        listener.onAddFloatingJoystick();
                    }));

            padsCol.addView(makeControlPadCard(
                    "✚",
                    R.string.special_keys_pad_dpad_title,
                    R.string.special_keys_pad_dpad_desc,
                    compactHeight,
                    () -> {
                        dismiss();
                        listener.onAddDpad();
                    }));

            outer.addView(padsCol, padsColLp);
        }

        return outer;
    }

    /** Arranged physical mouse diagram: thumb buttons on left + LMB / Scroll-MMB / RMB shell. */
    private View buildVisualMouse(boolean compactHeight) {
        int topBtnH = dp(compactHeight ? 84 : 104);
        int scrollBtnH = dp(compactHeight ? 26 : 32);
        int sideBtnH = dp(compactHeight ? 36 : 44);
        int gap = dp(4);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        // Left side thumb buttons (M5 Forward on top, M4 Back below)
        LinearLayout thumbCol = new LinearLayout(context);
        thumbCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams thumbLp = new LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT);
        thumbLp.setMarginEnd(dp(6));
        thumbLp.topMargin = dp(compactHeight ? 18 : 26);

        TextView m5 = makeMouseButton(SpecialKeyCatalog.MOUSE_X2, "M5\nFwd", dp(52), sideBtnH);
        LinearLayout.LayoutParams m5Lp = (LinearLayout.LayoutParams) m5.getLayoutParams();
        m5Lp.bottomMargin = gap;
        thumbCol.addView(m5);

        TextView m4 = makeMouseButton(SpecialKeyCatalog.MOUSE_X1, "M4\nBack", dp(52), sideBtnH);
        thumbCol.addView(m4);
        row.addView(thumbCol, thumbLp);

        // Main mouse shell silhouette
        LinearLayout shell = new LinearLayout(context);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackground(makeRoundedBg(0xFF131A26, dp(42), 0x30FFFFFF, dp(1.5f)));
        int shellPad = dp(10);
        shell.setPadding(shellPad, shellPad, shellPad, dp(compactHeight ? 14 : 20));
        LinearLayout.LayoutParams shellLp = new LinearLayout.LayoutParams(dp(206), ViewGroup.LayoutParams.WRAP_CONTENT);

        // Top row: LMB | Scroll column (Scr ↑ / MMB / Scr ↓) | RMB
        LinearLayout topButtons = new LinearLayout(context);
        topButtons.setOrientation(LinearLayout.HORIZONTAL);
        topButtons.setGravity(Gravity.CENTER_VERTICAL);

        TextView lmb = makeMouseButton(SpecialKeyCatalog.MOUSE_LEFT, "LMB", 0, topBtnH);
        LinearLayout.LayoutParams lmbLp = new LinearLayout.LayoutParams(0, topBtnH, 1.15f);
        lmbLp.setMarginEnd(gap);
        lmb.setLayoutParams(lmbLp);
        topButtons.addView(lmb);

        LinearLayout scrollCol = new LinearLayout(context);
        scrollCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f);
        scLp.setMarginEnd(gap);

        TextView scrUp = makeMouseButton(SpecialKeyCatalog.SCROLL_UP, "Scr ↑", ViewGroup.LayoutParams.MATCH_PARENT, scrollBtnH);
        ((LinearLayout.LayoutParams) scrUp.getLayoutParams()).bottomMargin = dp(3);
        scrollCol.addView(scrUp);

        TextView mmb = makeMouseButton(SpecialKeyCatalog.MOUSE_MIDDLE, "MMB", ViewGroup.LayoutParams.MATCH_PARENT, scrollBtnH);
        ((LinearLayout.LayoutParams) mmb.getLayoutParams()).bottomMargin = dp(3);
        scrollCol.addView(mmb);

        TextView scrDn = makeMouseButton(SpecialKeyCatalog.SCROLL_DOWN, "Scr ↓", ViewGroup.LayoutParams.MATCH_PARENT, scrollBtnH);
        scrollCol.addView(scrDn);
        topButtons.addView(scrollCol, scLp);

        TextView rmb = makeMouseButton(SpecialKeyCatalog.MOUSE_RIGHT, "RMB", 0, topBtnH);
        LinearLayout.LayoutParams rmbLp = new LinearLayout.LayoutParams(0, topBtnH, 1.15f);
        rmb.setLayoutParams(rmbLp);
        topButtons.addView(rmb);

        shell.addView(topButtons);

        // Palm-rest accent line to complete the mouse silhouette
        View palmDivider = new View(context);
        palmDivider.setBackgroundColor(0x18FFFFFF);
        LinearLayout.LayoutParams pdLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        pdLp.topMargin = dp(compactHeight ? 10 : 14);
        pdLp.bottomMargin = dp(compactHeight ? 12 : 18);
        shell.addView(palmDivider, pdLp);

        TextView palmLabel = new TextView(context);
        palmLabel.setText(R.string.special_keys_mouse_label);
        palmLabel.setTextColor(0x44CBD5E1);
        palmLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        palmLabel.setTypeface(Typeface.DEFAULT_BOLD);
        palmLabel.setGravity(Gravity.CENTER);
        shell.addView(palmLabel);

        row.addView(shell, shellLp);
        return row;
    }

    private TextView makeMouseButton(KeySpec spec, String displayText, int widthPx, int heightPx) {
        TextView tv = new TextView(context);
        tv.setText(displayText);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, displayText.contains("\n") ? 10f : 11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(2), dp(2), dp(2), dp(2));
        tv.setLayoutParams(new LinearLayout.LayoutParams(widthPx, heightPx));
        tv.setOnClickListener(v -> toggleKeySelection(spec));
        keyViewsByVk.put(spec.vkCode, tv);
        styleKeyView(spec.vkCode, tv);
        return tv;
    }

    private View makeControlPadCard(String iconGlyph, int titleRes, int descRes, boolean compactHeight, Runnable onAdd) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(makeRoundedBg(0xFF172030, dp(12), 0x26FFFFFF, dp(1)));
        int vPad = dp(compactHeight ? 8 : 11);
        card.setPadding(dp(12), vPad, dp(12), vPad);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(compactHeight ? 6 : 8);
        card.setLayoutParams(cardLp);
        card.setOnClickListener(v -> onAdd.run());

        TextView icon = new TextView(context);
        icon.setText(iconGlyph);
        icon.setTextColor(0xFF38BDF8);
        icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(makeRoundedBg(0x280EA5E9, dp(10), 0x5538BDF8, dp(1)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        iconLp.setMarginEnd(dp(10));
        card.addView(icon, iconLp);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView title = new TextView(context);
        title.setText(titleRes);
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(title);

        TextView desc = new TextView(context);
        desc.setText(descRes);
        desc.setTextColor(0xFF94A3B8);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        textCol.addView(desc);
        card.addView(textCol, textLp);

        TextView addPill = new TextView(context);
        addPill.setText(R.string.special_keys_toolbar_add);
        addPill.setTextColor(Color.WHITE);
        addPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        addPill.setTypeface(Typeface.DEFAULT_BOLD);
        addPill.setPadding(dp(10), dp(5), dp(10), dp(5));
        addPill.setBackground(makeRoundedBg(0xFF0EA5E9, dp(14), 0, 0));
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.setMarginStart(dp(8));
        card.addView(addPill, addLp);

        return card;
    }

    // -------------------------------------------------------------------------
    // Shared Keyboard Row / Selection Helpers
    // -------------------------------------------------------------------------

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
            tv.setBackground(makeRoundedBg(0x550EA5E9, dp(9), 0xFF38BDF8, dp(2)));
            tv.setTextColor(Color.WHITE);
        } else if (onLayout) {
            tv.setBackground(makeRoundedBg(0x2E10B981, dp(9), 0xFF34D399, dp(1)));
            tv.setTextColor(0xFFECFDF5);
        } else {
            tv.setBackground(makeRoundedBg(0xFF1B2332, dp(9), 0x22FFFFFF, dp(1)));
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
