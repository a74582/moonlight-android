package com.limelight.binding.input.special_keys;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Vibrator;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.content.res.ColorStateList;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.limelight.Game;
import com.limelight.R;
import com.limelight.binding.input.special_keys.SpecialKeyCatalog.KeySpec;
import com.limelight.binding.input.special_keys.SpecialKeysModels.ControlElement;
import com.limelight.binding.input.special_keys.SpecialKeysModels.PixelBounds;
import com.limelight.binding.input.special_keys.SpecialKeysModels.SpecialKeysLayout;
import com.limelight.binding.input.special_keys.SpecialKeysModels.WheelSlot;
import com.limelight.nvstream.NvConnection;
import com.limelight.preferences.PreferenceConfiguration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Manages the redesigned Special Keys overlay:
 * - Active mode: clean screen with only the placed keys and radial wheels.
 * - Edit mode: floating toolbar with live unlimited layout switcher, visual keyboard picker,
 *   snap toggle, drag/resize with bounds clamping & snap guides, and tap-to-edit inspector.
 */
public class SpecialKeysOverlayController implements SpecialKeyElementView.Host {

    private final Context context;
    private final FrameLayout rootLayout;
    private final SpecialKeysRepository repository;
    private final SpecialKeysInputDispatcher dispatcher;
    private final Vibrator vibrator;

    /**
     * Attached directly to {@link #rootLayout} (rather than wrapped in a full-screen container)
     * so Android's ViewGroup touch-splitting allows simultaneous multi-touch between special key
     * controls (such as a joystick zone on one side) and {@code backgroundTouchView} mouse input
     * on the rest of the screen.
     */
    private final EditBackdropView editBackdropView;
    private final HorizontalScrollView toolbarScroll;
    private final LinearLayout opacityBar;
    private final View.OnLayoutChangeListener rootLayoutListener;
    private TextView layoutButton;
    private TextView opacityButton;
    private TextView snapButton;
    private SeekBar opacitySeekBar;
    private TextView opacityValueLabel;

    private final List<SpecialKeyElementView> elementViews = new ArrayList<>();
    private SpecialKeysLayout activeLayout;

    private boolean shown = false;
    private boolean editing = false;
    private boolean opacityBarVisible = false;
    private boolean previewingOpacity = false;
    private boolean snapEnabled = true;
    private int opacityPercent = SpecialKeysModels.DEFAULT_OPACITY_PERCENT;
    private float opacityFraction = SpecialKeysModels.DEFAULT_OPACITY_PERCENT / 100f;
    private int lastOverlayWidth = 0;
    private int lastOverlayHeight = 0;

    @Nullable
    private SpecialKeyElementView inspectedView = null;
    @Nullable
    private Dialog inspectorDialog = null;

    public SpecialKeysOverlayController(NvConnection conn, FrameLayout rootLayout, Context context) {
        this.context = context;
        this.rootLayout = rootLayout;
        this.repository = SpecialKeysRepository.getInstance(context);
        this.dispatcher = new SpecialKeysInputDispatcher(conn, () -> Game.instance != null && Game.instance.connected);
        this.vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);

        this.rootLayout.setMotionEventSplittingEnabled(true);

        this.editBackdropView = new EditBackdropView(context);
        this.editBackdropView.setVisibility(View.GONE);
        this.rootLayout.addView(editBackdropView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        this.toolbarScroll = buildEditToolbar();
        this.toolbarScroll.setVisibility(View.GONE);
        FrameLayout.LayoutParams tbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        tbLp.topMargin = dp(10);
        this.rootLayout.addView(toolbarScroll, tbLp);

        this.opacityBar = buildOpacityBar();
        this.opacityBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams opLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        opLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        opLp.topMargin = dp(56);
        this.rootLayout.addView(opacityBar, opLp);

        this.rootLayoutListener = (v, left, top, right, bottom,
                                   oldLeft, oldTop, oldRight, oldBottom) -> {
            int w = right - left;
            int h = bottom - top;
            if (w > 0 && h > 0 && (w != lastOverlayWidth || h != lastOverlayHeight)) {
                lastOverlayWidth = w;
                lastOverlayHeight = h;
                relayoutElementViews();
            }
        };
        this.rootLayout.addOnLayoutChangeListener(rootLayoutListener);

        setOpacity(repository.getOpacityPercent(PreferenceConfiguration.readPreferences(context).oscOpacity));
        loadActiveLayout();
    }

    public boolean isShown() {
        return shown;
    }

    public boolean isEditing() {
        return editing;
    }

    public void show() {
        shown = true;
        for (SpecialKeyElementView v : elementViews) {
            v.setVisibility(View.VISIBLE);
        }
        normalizeZOrder();
        relayoutElementViews();
    }

    public void hide(boolean temporary) {
        if (editing) {
            exitEditMode();
        }
        releaseAllActiveInputs();
        for (SpecialKeyElementView v : elementViews) {
            v.setVisibility(View.GONE);
        }
        if (!temporary) {
            shown = false;
        }
    }

    public void hide() {
        hide(false);
    }

    public void toggleVisibility() {
        if (shown) {
            hide();
        } else {
            show();
        }
    }

    public void setOpacity(int opacityPercent) {
        int clampedPercent = Math.max(SpecialKeysModels.MIN_OPACITY_PERCENT,
                Math.min(SpecialKeysModels.MAX_OPACITY_PERCENT, opacityPercent));
        this.opacityPercent = clampedPercent;
        this.opacityFraction = clampedPercent / 100f;
        if (opacitySeekBar != null) {
            int progress = clampedPercent - SpecialKeysModels.MIN_OPACITY_PERCENT;
            if (opacitySeekBar.getProgress() != progress) {
                opacitySeekBar.setProgress(progress);
            }
        }
        if (opacityValueLabel != null) {
            opacityValueLabel.setText(context.getString(R.string.special_keys_opacity_percent, clampedPercent));
        }
        updateToolbarLabels();
        for (SpecialKeyElementView v : elementViews) {
            v.invalidate();
        }
    }

    /**
     * Re-projects elements for viewport/configuration changes without losing unsaved edit-mode
     * changes or unexpectedly making a hidden overlay visible.
     */
    public void refreshLayout() {
        setOpacity(repository.getOpacityPercent(PreferenceConfiguration.readPreferences(context).oscOpacity));
        if (!editing) {
            SpecialKeysLayout current = repository.getActiveLayout();
            if (activeLayout == null || !current.id.equals(activeLayout.id)) {
                loadActiveLayout();
            }
        }
        relayoutElementViews();
    }

    public void enterEditMode() {
        if (!shown) {
            show();
        }
        if (editing) {
            return;
        }
        editing = true;
        setOpacityBarVisible(false);
        releaseAllActiveInputs();
        editBackdropView.setVisibility(View.VISIBLE);
        toolbarScroll.setVisibility(View.VISIBLE);
        updateToolbarLabels();
        normalizeZOrder();
        for (SpecialKeyElementView v : elementViews) {
            v.invalidate();
        }
        Toast.makeText(context, R.string.special_keys_edit_hint, Toast.LENGTH_LONG).show();
    }

    public void exitEditMode() {
        if (!editing) {
            return;
        }
        dismissInspector();
        setOpacityBarVisible(false);
        editing = false;
        clearSnapGuides();
        editBackdropView.setVisibility(View.GONE);
        toolbarScroll.setVisibility(View.GONE);
        normalizeZOrder();
        persistCurrentLayout();
        for (SpecialKeyElementView v : elementViews) {
            v.setSelectedInEdit(false);
            v.invalidate();
        }
    }

    public void destroy() {
        dismissInspector();
        releaseAllActiveInputs();
        rootLayout.removeOnLayoutChangeListener(rootLayoutListener);
        for (SpecialKeyElementView v : elementViews) {
            rootLayout.removeView(v);
        }
        elementViews.clear();
        rootLayout.removeView(editBackdropView);
        rootLayout.removeView(toolbarScroll);
        rootLayout.removeView(opacityBar);
    }

    private void releaseAllActiveInputs() {
        for (SpecialKeyElementView v : elementViews) {
            v.releaseActiveInput();
        }
        dispatcher.releaseAll();
    }

    private void loadActiveLayout() {
        releaseAllActiveInputs();
        dismissInspector();
        activeLayout = repository.getActiveLayout();
        rebuildElementViews();
        updateToolbarLabels();
    }

    private void persistCurrentLayout() {
        if (activeLayout != null) {
            repository.saveLayout(activeLayout);
        }
    }

    private void rebuildElementViews() {
        for (SpecialKeyElementView v : elementViews) {
            rootLayout.removeView(v);
        }
        elementViews.clear();

        if (activeLayout == null || activeLayout.elements == null) {
            return;
        }
        for (ControlElement element : activeLayout.elements) {
            SpecialKeyElementView view = createViewForElement(element);
            if (view != null) {
                view.setVisibility(shown ? View.VISIBLE : View.GONE);
                elementViews.add(view);
                rootLayout.addView(view, makeLayoutParamsFor(element));
            }
        }
        normalizeZOrder();
    }

    /**
     * Keeps background zone controls (such as Floating Joystick Zones) behind regular keys and
     * pads so buttons placed inside a zone remain tappable, and keeps Edit Mode chrome on top.
     */
    private void normalizeZOrder() {
        if (editing) {
            editBackdropView.bringToFront();
        }
        for (SpecialKeyElementView v : elementViews) {
            if (v.getElement().isZone()) {
                v.bringToFront();
            }
        }
        for (SpecialKeyElementView v : elementViews) {
            if (!v.getElement().isZone()) {
                v.bringToFront();
            }
        }
        if (editing) {
            toolbarScroll.bringToFront();
            if (opacityBarVisible) {
                opacityBar.bringToFront();
            }
        }
    }

    @Nullable
    private SpecialKeyElementView createViewForElement(ControlElement element) {
        if (element.isKey()) {
            return new SpecialKeyButtonView(context, this, dispatcher, element);
        }
        if (element.isWheel()) {
            return new SpecialKeyWheelView(context, this, dispatcher, element);
        }
        if (element.isTouchpad()) {
            return new SpecialKeyTouchpadView(context, this, dispatcher, element);
        }
        if (element.isJoystick() || element.isFloatingJoystick()) {
            return new SpecialKeyJoystickView(context, this, dispatcher, element);
        }
        if (element.isDpad()) {
            return new SpecialKeyDpadView(context, this, dispatcher, element);
        }
        return null;
    }

    private FrameLayout.LayoutParams makeLayoutParamsFor(ControlElement element) {
        int w = getOverlayWidth();
        int h = getOverlayHeight();
        PixelBounds bounds = element.toPixelBounds(w, h);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(bounds.width, bounds.height);
        lp.leftMargin = bounds.left;
        lp.topMargin = bounds.top;
        return lp;
    }

    private void relayoutElementViews() {
        int w = getOverlayWidth();
        int h = getOverlayHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        for (SpecialKeyElementView v : elementViews) {
            PixelBounds bounds = v.getElement().toPixelBounds(w, h);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
            if (lp == null) {
                lp = new FrameLayout.LayoutParams(bounds.width, bounds.height);
            }
            if (lp.width != bounds.width || lp.height != bounds.height
                    || lp.leftMargin != bounds.left || lp.topMargin != bounds.top) {
                lp.width = bounds.width;
                lp.height = bounds.height;
                lp.leftMargin = bounds.left;
                lp.topMargin = bounds.top;
                v.setLayoutParams(lp);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Edit Mode Toolbar & Layout Management (Live Unlimited Switching)
    // -------------------------------------------------------------------------

    private HorizontalScrollView buildEditToolbar() {
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);

        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(makeRoundedBg(0xEB0F141F, dp(24), 0x30FFFFFF, dp(1)));
        bar.setPadding(dp(6), dp(5), dp(6), dp(5));

        layoutButton = makeToolbarPill(0xFF1E293B, 0xFF38BDF8, 0xFFF8FAFC);
        layoutButton.setOnClickListener(v -> showLayoutSwitcherDialog());
        bar.addView(layoutButton);

        TextView addBtn = makeToolbarPill(0xFF0EA5E9, 0, Color.WHITE);
        addBtn.setText(R.string.special_keys_toolbar_add);
        addBtn.setOnClickListener(v -> {
            setOpacityBarVisible(false);
            openVisualKeyboardPicker(null);
        });
        bar.addView(addBtn);

        opacityButton = makeToolbarPill(0xFF1E293B, 0x26FFFFFF, 0xFFE2E8F0);
        opacityButton.setOnClickListener(v -> {
            dismissInspector();
            setOpacityBarVisible(!opacityBarVisible);
            vibrateTick();
        });
        bar.addView(opacityButton);

        snapButton = makeToolbarPill(0xFF1E293B, 0x26FFFFFF, 0xFFE2E8F0);
        snapButton.setOnClickListener(v -> {
            snapEnabled = !snapEnabled;
            updateToolbarLabels();
            editBackdropView.invalidate();
            vibrateTick();
        });
        bar.addView(snapButton);

        TextView clearBtn = makeToolbarPill(0xFF1E293B, 0x26FFFFFF, 0xFFFCA5A5);
        clearBtn.setText(R.string.special_keys_toolbar_clear);
        clearBtn.setOnClickListener(v -> {
            setOpacityBarVisible(false);
            confirmClearLayout();
        });
        bar.addView(clearBtn);

        TextView doneBtn = makeToolbarPill(0xFF22C55E, 0, 0xFF052E16);
        doneBtn.setText(R.string.special_keys_toolbar_done);
        doneBtn.setOnClickListener(v -> exitEditMode());
        bar.addView(doneBtn);

        scroll.addView(bar);
        return scroll;
    }

    private LinearLayout buildOpacityBar() {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(makeRoundedBg(0xEB0F141F, dp(20), 0x3838BDF8, dp(1)));
        bar.setPadding(dp(14), dp(8), dp(14), dp(8));

        TextView label = new TextView(context);
        label.setText(R.string.special_keys_opacity_label);
        label.setTextColor(0xFFE2E8F0);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(label);

        opacitySeekBar = new SeekBar(context);
        opacitySeekBar.setMax(SpecialKeysModels.MAX_OPACITY_PERCENT - SpecialKeysModels.MIN_OPACITY_PERCENT);
        opacitySeekBar.setProgress(opacityPercent - SpecialKeysModels.MIN_OPACITY_PERCENT);
        opacitySeekBar.setProgressTintList(ColorStateList.valueOf(0xFF38BDF8));
        opacitySeekBar.setThumbTintList(ColorStateList.valueOf(0xFF38BDF8));
        opacitySeekBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x55FFFFFF));
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(dp(180), ViewGroup.LayoutParams.WRAP_CONTENT);
        seekLp.setMarginStart(dp(8));
        seekLp.setMarginEnd(dp(8));
        bar.addView(opacitySeekBar, seekLp);

        opacityValueLabel = new TextView(context);
        opacityValueLabel.setText(context.getString(R.string.special_keys_opacity_percent, opacityPercent));
        opacityValueLabel.setTextColor(0xFF38BDF8);
        opacityValueLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        opacityValueLabel.setTypeface(Typeface.DEFAULT_BOLD);
        opacityValueLabel.setMinWidth(dp(38));
        opacityValueLabel.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        bar.addView(opacityValueLabel);

        opacitySeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    setOpacity(SpecialKeysModels.MIN_OPACITY_PERCENT + progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                setPreviewingOpacity(true);
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                setPreviewingOpacity(false);
                repository.setOpacityPercent(opacityPercent);
            }
        });

        return bar;
    }

    private void setOpacityBarVisible(boolean visible) {
        if (opacityBarVisible == visible) {
            return;
        }
        opacityBarVisible = visible;
        if (opacityBar != null) {
            opacityBar.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (visible) {
                opacityBar.bringToFront();
            }
        }
        if (!visible) {
            setPreviewingOpacity(false);
        }
        updateToolbarLabels();
        editBackdropView.invalidate();
    }

    private void setPreviewingOpacity(boolean previewing) {
        if (previewingOpacity == previewing) {
            return;
        }
        previewingOpacity = previewing;
        editBackdropView.invalidate();
        for (SpecialKeyElementView v : elementViews) {
            v.invalidate();
        }
    }

    private TextView makeToolbarPill(int fillColor, int strokeColor, int textColor) {
        TextView tv = new TextView(context);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(textColor);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(12), dp(7), dp(12), dp(7));
        tv.setBackground(makeRoundedBg(fillColor, dp(18), strokeColor, strokeColor != 0 ? dp(1) : 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(3));
        lp.setMarginEnd(dp(3));
        tv.setLayoutParams(lp);
        return tv;
    }

    private void updateToolbarLabels() {
        if (layoutButton != null && activeLayout != null) {
            layoutButton.setText(context.getString(R.string.special_keys_toolbar_layout, activeLayout.name));
        }
        if (opacityButton != null) {
            opacityButton.setText(context.getString(R.string.special_keys_toolbar_opacity, opacityPercent));
            opacityButton.setBackground(makeRoundedBg(
                    opacityBarVisible ? 0xFF1E3A5F : 0xFF1E293B,
                    dp(18),
                    opacityBarVisible ? 0xFF38BDF8 : 0x26FFFFFF,
                    dp(1)));
        }
        if (snapButton != null) {
            snapButton.setText(snapEnabled
                    ? R.string.special_keys_toolbar_snap_on
                    : R.string.special_keys_toolbar_snap_off);
        }
    }

    private void showLayoutSwitcherDialog() {
        setOpacityBarVisible(false);
        persistCurrentLayout();
        List<SpecialKeysLayout> layouts = repository.getLayouts();
        List<String> items = new ArrayList<>();
        for (SpecialKeysLayout l : layouts) {
            String prefix = (activeLayout != null && l.id.equals(activeLayout.id)) ? "✓  " : "     ";
            int count = l.elements != null ? l.elements.size() : 0;
            items.add(prefix + l.name + "  (" + count + ")");
        }
        int newIdx = items.size();
        items.add(context.getString(R.string.special_keys_layout_new));
        int dupIdx = items.size();
        items.add(context.getString(R.string.special_keys_layout_duplicate));
        int renameIdx = items.size();
        items.add(context.getString(R.string.special_keys_layout_rename));
        int deleteIdx = items.size();
        items.add(context.getString(R.string.special_keys_layout_delete));

        new AlertDialog.Builder(context)
                .setTitle(R.string.special_keys_layouts_title)
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    if (which < layouts.size()) {
                        repository.setActiveLayout(layouts.get(which).id);
                        loadActiveLayout();
                        vibrateTick();
                    } else if (which == newIdx) {
                        promptLayoutName(context.getString(R.string.special_keys_layout_new), "", name -> {
                            repository.createLayout(name);
                            loadActiveLayout();
                        });
                    } else if (which == dupIdx && activeLayout != null) {
                        promptLayoutName(context.getString(R.string.special_keys_layout_duplicate),
                                activeLayout.name + " Copy", name -> {
                                    repository.duplicateLayout(activeLayout.id, name);
                                    loadActiveLayout();
                                });
                    } else if (which == renameIdx && activeLayout != null) {
                        promptLayoutName(context.getString(R.string.special_keys_layout_rename),
                                activeLayout.name, name -> {
                                    repository.renameLayout(activeLayout.id, name);
                                    loadActiveLayout();
                                });
                    } else if (which == deleteIdx && activeLayout != null) {
                        new AlertDialog.Builder(context)
                                .setTitle(R.string.special_keys_layout_delete)
                                .setMessage(context.getString(R.string.special_keys_layout_delete_confirm, activeLayout.name))
                                .setPositiveButton(R.string.yes, (cd, w) -> {
                                    repository.deleteLayout(activeLayout.id);
                                    loadActiveLayout();
                                })
                                .setNegativeButton(R.string.no, null)
                                .show();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private interface NameCallback {
        void onName(String name);
    }

    private void promptLayoutName(String title, String initial, NameCallback callback) {
        EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setText(initial);
        input.setSelection(initial.length());
        int pad = dp(18);
        FrameLayout wrapper = new FrameLayout(context);
        wrapper.setPadding(pad, dp(8), pad, 0);
        wrapper.addView(input);

        new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(wrapper)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String val = input.getText().toString().trim();
                    if (!val.isEmpty()) {
                        callback.onName(val);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmClearLayout() {
        if (activeLayout == null || activeLayout.elements.isEmpty()) {
            return;
        }
        new AlertDialog.Builder(context)
                .setTitle(R.string.keyboard_clear_all_confirm_title)
                .setMessage(R.string.special_keys_clear_confirm_message)
                .setPositiveButton(R.string.yes, (d, w) -> {
                    dismissInspector();
                    activeLayout.elements.clear();
                    rebuildElementViews();
                    persistCurrentLayout();
                    vibrateDown();
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }

    // -------------------------------------------------------------------------
    // Visual Keyboard Picker (Add Keys / Add Wheel / Edit Wheel Slots)
    // -------------------------------------------------------------------------

    private void openVisualKeyboardPicker(@Nullable SpecialKeyWheelView editingWheel) {
        Set<Integer> existingVks = new HashSet<>();
        if (activeLayout != null) {
            for (ControlElement e : activeLayout.elements) {
                if (e.isKey()) {
                    existingVks.add(e.vkCode);
                }
            }
        }

        List<WheelSlot> existingSlots = editingWheel != null ? editingWheel.getElement().slots : null;
        new VisualKeyboardPickerDialog(context, existingVks, existingSlots, new VisualKeyboardPickerDialog.Listener() {
            @Override
            public void onAddKeys(List<KeySpec> selectedKeys) {
                addKeyElements(selectedKeys);
            }

            @Override
            public void onAddWheel(List<KeySpec> selectedKeys) {
                if (editingWheel != null) {
                    updateWheelSlots(editingWheel, selectedKeys);
                } else {
                    addWheelElement(selectedKeys);
                }
            }

            @Override
            public void onAddTouchpad() {
                addSingleControlElement(ControlElement.createTouchpad(0.70f, 0.55f));
            }

            @Override
            public void onAddJoystick() {
                addSingleControlElement(ControlElement.createJoystick(SpecialKeysModels.BINDING_WASD, false, 0.20f, 0.70f));
            }

            @Override
            public void onAddFloatingJoystick() {
                addSingleControlElement(ControlElement.createFloatingJoystick(SpecialKeysModels.BINDING_WASD, 0.24f, 0.62f));
            }

            @Override
            public void onAddDpad() {
                addSingleControlElement(ControlElement.createDpad(SpecialKeysModels.BINDING_ARROWS, 0.22f, 0.68f));
            }
        }).show();
    }

    private void addSingleControlElement(ControlElement element) {
        if (activeLayout == null) {
            return;
        }
        int overlayW = getOverlayWidth();
        int overlayH = getOverlayHeight();
        if (!element.isZone()) {
            PixelBounds defaultSize = element.toPixelBounds(overlayW, overlayH);
            int[] pos = findFreePosition(collectElementBounds(), defaultSize.width, defaultSize.height, overlayW, overlayH);
            element.updateFromPixelBounds(pos[0], pos[1], defaultSize.width, defaultSize.height, overlayW, overlayH);
        }

        activeLayout.elements.add(element);
        SpecialKeyElementView view = createViewForElement(element);
        if (view != null) {
            view.setVisibility(shown ? View.VISIBLE : View.GONE);
            elementViews.add(view);
            rootLayout.addView(view, makeLayoutParamsFor(element));
        }
        normalizeZOrder();
        persistCurrentLayout();
        vibrateDown();
    }

    private void addKeyElements(List<KeySpec> specs) {
        if (activeLayout == null || specs.isEmpty()) {
            return;
        }
        List<Rect> occupied = collectElementBounds();
        int overlayW = getOverlayWidth();
        int overlayH = getOverlayHeight();

        for (KeySpec spec : specs) {
            ControlElement element = ControlElement.createKey(spec.vkCode, spec.label, 0.5f, 0.5f);
            PixelBounds defaultSize = element.toPixelBounds(overlayW, overlayH);
            int[] pos = findFreePosition(occupied, defaultSize.width, defaultSize.height, overlayW, overlayH);
            element.updateFromPixelBounds(pos[0], pos[1], defaultSize.width, defaultSize.height, overlayW, overlayH);
            occupied.add(new Rect(pos[0], pos[1], pos[0] + defaultSize.width, pos[1] + defaultSize.height));

            activeLayout.elements.add(element);
            SpecialKeyElementView view = createViewForElement(element);
            if (view != null) {
                view.setVisibility(shown ? View.VISIBLE : View.GONE);
                elementViews.add(view);
                rootLayout.addView(view, makeLayoutParamsFor(element));
            }
        }
        normalizeZOrder();
        persistCurrentLayout();
        vibrateDown();
    }

    private void addWheelElement(List<KeySpec> specs) {
        if (activeLayout == null || specs.size() < SpecialKeysModels.WHEEL_MIN_SLOTS) {
            return;
        }
        List<WheelSlot> slots = new ArrayList<>();
        for (int i = 0; i < specs.size() && i < SpecialKeysModels.WHEEL_MAX_SLOTS; i++) {
            slots.add(new WheelSlot(specs.get(i).label, specs.get(i).vkCode));
        }
        addSingleControlElement(ControlElement.createWheel(slots, 0.5f, 0.5f));
    }

    private void updateWheelSlots(SpecialKeyWheelView wheelView, List<KeySpec> specs) {
        if (specs.size() < SpecialKeysModels.WHEEL_MIN_SLOTS) {
            return;
        }
        List<WheelSlot> slots = new ArrayList<>();
        for (int i = 0; i < specs.size() && i < SpecialKeysModels.WHEEL_MAX_SLOTS; i++) {
            slots.add(new WheelSlot(specs.get(i).label, specs.get(i).vkCode));
        }
        wheelView.getElement().slots = slots;
        wheelView.invalidate();
        persistCurrentLayout();
        vibrateTick();
    }

    private List<Rect> collectElementBounds() {
        List<Rect> rects = new ArrayList<>();
        int w = getOverlayWidth();
        int h = getOverlayHeight();
        for (SpecialKeyElementView v : elementViews) {
            if (v.getElement().isZone()) {
                continue;
            }
            PixelBounds b = v.getElement().toPixelBounds(w, h);
            rects.add(new Rect(b.left, b.top, b.left + b.width, b.top + b.height));
        }
        return rects;
    }

    /** Scans a clean grid across the playable area for the first non-overlapping slot. */
    private int[] findFreePosition(List<Rect> occupied, int elemW, int elemH, int containerW, int containerH) {
        int margin = dp(10);
        int topMargin = dp(74); // leave room for Edit Mode toolbar
        int stepX = Math.max(dp(16), elemW + margin);
        int stepY = Math.max(dp(16), elemH + margin);

        for (int y = topMargin; y + elemH <= containerH - margin; y += stepY) {
            for (int x = margin; x + elemW <= containerW - margin; x += stepX) {
                Rect candidate = new Rect(x, y, x + elemW, y + elemH);
                if (!intersectsAny(candidate, occupied)) {
                    return new int[]{x, y};
                }
            }
        }
        // Fallback: center of screen
        return new int[]{
                Math.max(margin, (containerW - elemW) / 2),
                Math.max(topMargin, (containerH - elemH) / 2)
        };
    }

    private static boolean intersectsAny(Rect candidate, List<Rect> list) {
        for (Rect r : list) {
            if (Rect.intersects(candidate, r)) {
                return true;
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Element Inspector (Tap a key or wheel in Edit Mode)
    // -------------------------------------------------------------------------

    @Override
    public void onElementTappedInEdit(SpecialKeyElementView view) {
        setOpacityBarVisible(false);
        showElementInspector(view);
    }

    private void dismissInspector() {
        if (inspectorDialog != null && inspectorDialog.isShowing()) {
            inspectorDialog.dismiss();
        }
        inspectorDialog = null;
        if (inspectedView != null) {
            inspectedView.setSelectedInEdit(false);
            inspectedView = null;
        }
    }

    private void showElementInspector(SpecialKeyElementView targetView) {
        dismissInspector();
        inspectedView = targetView;
        targetView.setSelectedInEdit(true);

        ControlElement elem = targetView.getElement();
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> {
            if (inspectedView == targetView) {
                targetView.setSelectedInEdit(false);
                inspectedView = null;
            }
            inspectorDialog = null;
        });

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(makeRoundedBg(0xF5111827, dp(16), 0x7038BDF8, dp(1)));
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad);

        // Title row
        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(context);
        title.setText(getInspectorTitle(elem));
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (elem.isKey()) {
            TextView vkBadge = new TextView(context);
            vkBadge.setText(SpecialKeyCatalog.labelForVk(elem.vkCode));
            vkBadge.setTextColor(0xFF94A3B8);
            vkBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            titleRow.addView(vkBadge);
        }
        card.addView(titleRow);

        // Behavior segmented selector (Keys & Mouse Buttons; Scroll supports Hold/Repeat & Tap)
        if (elem.isKey()) {
            card.addView(makeSectionHeader(R.string.special_keys_inspector_behavior));
            boolean isScroll = SpecialKeyCatalog.isScrollAction(elem.vkCode);
            String[] modes = isScroll
                    ? new String[]{SpecialKeysModels.BEHAVIOR_HOLD, SpecialKeysModels.BEHAVIOR_TAP}
                    : new String[]{SpecialKeysModels.BEHAVIOR_HOLD, SpecialKeysModels.BEHAVIOR_TOGGLE, SpecialKeysModels.BEHAVIOR_TAP};
            int[] modeLabels = isScroll
                    ? new int[]{R.string.special_keys_behavior_hold, R.string.special_keys_behavior_tap}
                    : new int[]{R.string.special_keys_behavior_hold, R.string.special_keys_behavior_toggle, R.string.special_keys_behavior_tap};
            card.addView(buildSegmentedRow(
                    modes,
                    modeLabels,
                    elem.behavior != null ? elem.behavior : SpecialKeysModels.BEHAVIOR_HOLD,
                    selected -> {
                        elem.behavior = selected;
                        targetView.releaseActiveInput();
                        targetView.invalidate();
                        persistCurrentLayout();
                    }));
        }

        // Wheel slots editor button
        if (elem.isWheel() && targetView instanceof SpecialKeyWheelView) {
            TextView editSlotsBtn = makeInspectorSecondaryButton(
                    context.getString(R.string.keyboard_wheel_edit_slots));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(12);
            editSlotsBtn.setOnClickListener(v -> {
                dialog.dismiss();
                openVisualKeyboardPicker((SpecialKeyWheelView) targetView);
            });
            card.addView(editSlotsBtn, lp);
        }

        // Touchpad controls: Sensitivity slider + Tap-to-Click toggle
        if (elem.isTouchpad()) {
            card.addView(makeSectionHeader(R.string.special_keys_inspector_sensitivity));
            LinearLayout sensRow = new LinearLayout(context);
            sensRow.setOrientation(LinearLayout.HORIZONTAL);
            sensRow.setGravity(Gravity.CENTER_VERTICAL);

            float currentSens = SpecialKeysModels.clamp(
                    elem.sensitivity > 0f ? elem.sensitivity : 1.0f, 0.3f, 3.0f);
            TextView sensValue = new TextView(context);
            sensValue.setText(context.getString(R.string.special_keys_sensitivity_value, currentSens));
            sensValue.setTextColor(0xFF38BDF8);
            sensValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            sensValue.setTypeface(Typeface.DEFAULT_BOLD);
            sensValue.setMinWidth(dp(38));
            sensValue.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

            SeekBar sensSeek = new SeekBar(context);
            sensSeek.setMax(27); // 0.3 .. 3.0 in 0.1 steps
            sensSeek.setProgress(Math.round((currentSens - 0.3f) * 10f));
            sensSeek.setProgressTintList(ColorStateList.valueOf(0xFF38BDF8));
            sensSeek.setThumbTintList(ColorStateList.valueOf(0xFF38BDF8));
            sensSeek.setProgressBackgroundTintList(ColorStateList.valueOf(0x44FFFFFF));
            sensSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        float val = 0.3f + progress * 0.1f;
                        elem.sensitivity = val;
                        sensValue.setText(context.getString(R.string.special_keys_sensitivity_value, val));
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {}

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    persistCurrentLayout();
                }
            });
            sensRow.addView(sensSeek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            sensRow.addView(sensValue);
            card.addView(sensRow);

            TextView tapBtn = makeInspectorSecondaryButton(context.getString(
                    elem.tapToClick ? R.string.special_keys_tap_to_click_on : R.string.special_keys_tap_to_click_off));
            LinearLayout.LayoutParams tapLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tapLp.topMargin = dp(10);
            tapBtn.setOnClickListener(v -> {
                elem.tapToClick = !elem.tapToClick;
                tapBtn.setText(context.getString(
                        elem.tapToClick ? R.string.special_keys_tap_to_click_on : R.string.special_keys_tap_to_click_off));
                persistCurrentLayout();
            });
            card.addView(tapBtn, tapLp);
        }

        // Joystick, Floating Joystick Zone & D-Pad directional binding (WASD / Arrows)
        if (elem.isJoystick() || elem.isFloatingJoystick() || elem.isDpad()) {
            card.addView(makeSectionHeader(R.string.special_keys_inspector_binding));
            String currentBinding = elem.binding != null
                    ? elem.binding
                    : (elem.isDpad() ? SpecialKeysModels.BINDING_ARROWS : SpecialKeysModels.BINDING_WASD);
            card.addView(buildSegmentedRow(
                    new String[]{SpecialKeysModels.BINDING_WASD, SpecialKeysModels.BINDING_ARROWS},
                    new int[]{R.string.special_keys_binding_wasd, R.string.special_keys_binding_arrows},
                    currentBinding,
                    selected -> {
                        elem.binding = selected;
                        targetView.releaseActiveInput();
                        targetView.invalidate();
                        persistCurrentLayout();
                    }));
        }

        // Floating Joystick Zone: configurable spawned stick diameter (independent of zone size)
        if (elem.isFloatingJoystick()) {
            card.addView(makeSectionHeader(R.string.special_keys_inspector_stick_size));
            LinearLayout sizeRow = new LinearLayout(context);
            sizeRow.setOrientation(LinearLayout.HORIZONTAL);
            sizeRow.setGravity(Gravity.CENTER_VERTICAL);

            int currentPct = Math.round(SpecialKeysModels.clamp(
                    elem.stickSizeRel > 0f ? elem.stickSizeRel : SpecialKeysModels.DEFAULT_STICK_SIZE_REL,
                    SpecialKeysModels.MIN_STICK_SIZE_REL,
                    SpecialKeysModels.MAX_STICK_SIZE_REL) * 100f);
            int minPct = Math.round(SpecialKeysModels.MIN_STICK_SIZE_REL * 100f);
            int maxPct = Math.round(SpecialKeysModels.MAX_STICK_SIZE_REL * 100f);

            TextView sizeValue = new TextView(context);
            sizeValue.setText(context.getString(R.string.special_keys_stick_size_percent, currentPct));
            sizeValue.setTextColor(0xFF38BDF8);
            sizeValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            sizeValue.setTypeface(Typeface.DEFAULT_BOLD);
            sizeValue.setMinWidth(dp(40));
            sizeValue.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

            SeekBar sizeSeek = new SeekBar(context);
            sizeSeek.setMax(maxPct - minPct);
            sizeSeek.setProgress(currentPct - minPct);
            sizeSeek.setProgressTintList(ColorStateList.valueOf(0xFF38BDF8));
            sizeSeek.setThumbTintList(ColorStateList.valueOf(0xFF38BDF8));
            sizeSeek.setProgressBackgroundTintList(ColorStateList.valueOf(0x44FFFFFF));
            sizeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        int pct = minPct + progress;
                        elem.stickSizeRel = pct / 100f;
                        sizeValue.setText(context.getString(R.string.special_keys_stick_size_percent, pct));
                        targetView.invalidate();
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {}

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    persistCurrentLayout();
                }
            });
            sizeRow.addView(sizeSeek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            sizeRow.addView(sizeValue);
            card.addView(sizeRow);
        }

        // Fixed Joystick: Fixed vs Floating origin
        if (elem.isJoystick()) {
            card.addView(makeSectionHeader(R.string.special_keys_inspector_stick_mode));
            card.addView(buildSegmentedRow(
                    new String[]{"fixed", "floating"},
                    new int[]{R.string.special_keys_stick_fixed, R.string.special_keys_stick_floating},
                    elem.floating ? "floating" : "fixed",
                    selected -> {
                        elem.floating = "floating".equals(selected);
                        targetView.releaseActiveInput();
                        targetView.invalidate();
                        persistCurrentLayout();
                    }));
        }

        // Appearance row: Label + Aspect ratio lock
        card.addView(makeSectionHeader(R.string.special_keys_inspector_appearance));
        LinearLayout appRow = new LinearLayout(context);
        appRow.setOrientation(LinearLayout.HORIZONTAL);

        if (elem.isKey() || elem.isTouchpad()) {
            TextView labelBtn = makeInspectorSecondaryButton(
                    context.getString(R.string.special_keys_inspector_label, elem.label));
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lblLp.setMarginEnd(dp(8));
            labelBtn.setOnClickListener(v -> promptLayoutName(
                    context.getString(R.string.special_keys_inspector_rename_key),
                    elem.label,
                    newLabel -> {
                        elem.label = newLabel;
                        labelBtn.setText(context.getString(R.string.special_keys_inspector_label, elem.label));
                        title.setText(getInspectorTitle(elem));
                        targetView.invalidate();
                        persistCurrentLayout();
                    }));
            appRow.addView(labelBtn, lblLp);
        }

        TextView ratioBtn = makeInspectorSecondaryButton(context.getString(
                elem.freeResize ? R.string.special_keys_ratio_free : R.string.special_keys_ratio_locked));
        ratioBtn.setOnClickListener(v -> {
            elem.freeResize = !elem.freeResize;
            if (!elem.freeResize) {
                elem.restoreNaturalAspectRatio();
                relayoutElementViews();
            }
            ratioBtn.setText(context.getString(
                    elem.freeResize ? R.string.special_keys_ratio_free : R.string.special_keys_ratio_locked));
            targetView.invalidate();
            persistCurrentLayout();
        });
        appRow.addView(ratioBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(appRow);

        // Accent color swatches
        LinearLayout swatchRow = new LinearLayout(context);
        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
        swatchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams swatchRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swatchRowLp.topMargin = dp(10);
        View[] swatchViews = new View[SpecialKeyStyle.ACCENT_SWATCHES.length];

        Runnable refreshSwatches = () -> {
            for (int i = 0; i < SpecialKeyStyle.ACCENT_SWATCHES.length; i++) {
                int color = SpecialKeyStyle.ACCENT_SWATCHES[i];
                int display = color == 0 ? 0xFF64748B : color;
                boolean selected = elem.accentColor == color;
                swatchViews[i].setBackground(makeRoundedBg(display, dp(13),
                        selected ? Color.WHITE : 0x33FFFFFF, dp(selected ? 2.5f : 1f)));
            }
        };

        for (int i = 0; i < SpecialKeyStyle.ACCENT_SWATCHES.length; i++) {
            final int color = SpecialKeyStyle.ACCENT_SWATCHES[i];
            View swatch = new View(context);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(dp(26), dp(26));
            sLp.setMarginEnd(dp(10));
            swatch.setOnClickListener(v -> {
                elem.accentColor = color;
                targetView.invalidate();
                persistCurrentLayout();
                refreshSwatches.run();
            });
            swatchViews[i] = swatch;
            swatchRow.addView(swatch, sLp);
        }
        refreshSwatches.run();
        card.addView(swatchRow, swatchRowLp);

        // Footer divider + Duplicate / Delete
        View divider = new View(context);
        divider.setBackgroundColor(0x1EFFFFFF);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divLp.topMargin = dp(14);
        divLp.bottomMargin = dp(10);
        card.addView(divider, divLp);

        LinearLayout footerRow = new LinearLayout(context);
        footerRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView duplicateBtn = new TextView(context);
        duplicateBtn.setText(R.string.special_keys_inspector_duplicate);
        duplicateBtn.setTextColor(0xFFCBD5E1);
        duplicateBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        duplicateBtn.setTypeface(Typeface.DEFAULT_BOLD);
        duplicateBtn.setPadding(dp(4), dp(6), dp(12), dp(6));
        duplicateBtn.setOnClickListener(v -> {
            dialog.dismiss();
            duplicateElement(elem);
        });
        footerRow.addView(duplicateBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView deleteBtn = new TextView(context);
        deleteBtn.setText(R.string.keyboard_element_delete);
        deleteBtn.setTextColor(0xFFF87171);
        deleteBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        deleteBtn.setTypeface(Typeface.DEFAULT_BOLD);
        deleteBtn.setPadding(dp(12), dp(6), dp(4), dp(6));
        deleteBtn.setOnClickListener(v -> {
            dialog.dismiss();
            deleteElement(targetView);
        });
        footerRow.addView(deleteBtn);
        card.addView(footerRow);

        ScrollView scrollWrapper = new ScrollView(context);
        scrollWrapper.addView(card);
        dialog.setContentView(scrollWrapper);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(dp(310), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        inspectorDialog = dialog;
        dialog.show();
    }

    private String getInspectorTitle(ControlElement elem) {
        if (elem.isWheel()) {
            return context.getString(R.string.special_keys_inspector_wheel_title,
                    elem.slots != null ? elem.slots.size() : 0);
        }
        if (elem.isTouchpad()) {
            return context.getString(R.string.special_keys_inspector_touchpad_title);
        }
        if (elem.isJoystick()) {
            return context.getString(R.string.special_keys_inspector_joystick_title);
        }
        if (elem.isFloatingJoystick()) {
            return context.getString(R.string.special_keys_inspector_floating_joystick_title);
        }
        if (elem.isDpad()) {
            return context.getString(R.string.special_keys_inspector_dpad_title);
        }
        return context.getString(R.string.special_keys_inspector_key_title, elem.label);
    }

    private LinearLayout buildSegmentedRow(String[] values, int[] labelResIds, String initialValue, NameCallback onSelected) {
        LinearLayout seg = new LinearLayout(context);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(makeRoundedBg(0xFF1E293B, dp(10), 0, 0));
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));

        final String[] current = {initialValue};
        TextView[] views = new TextView[values.length];
        Runnable refresh = () -> {
            for (int i = 0; i < values.length; i++) {
                boolean active = values[i].equals(current[0]);
                views[i].setBackground(active ? makeRoundedBg(0xFF0EA5E9, dp(8), 0, 0) : null);
                views[i].setTextColor(active ? Color.WHITE : 0xFF94A3B8);
            }
        };

        for (int i = 0; i < values.length; i++) {
            final String value = values[i];
            TextView btn = new TextView(context);
            btn.setText(labelResIds[i]);
            btn.setGravity(Gravity.CENTER);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            btn.setTypeface(Typeface.DEFAULT_BOLD);
            btn.setPadding(dp(6), dp(7), dp(6), dp(7));
            btn.setOnClickListener(v -> {
                current[0] = value;
                refresh.run();
                onSelected.onName(value);
            });
            views[i] = btn;
            seg.addView(btn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        refresh.run();
        return seg;
    }

    private TextView makeSectionHeader(int resId) {
        TextView tv = new TextView(context);
        tv.setText(resId);
        tv.setTextColor(0xFF94A3B8);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setAllCaps(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView makeInspectorSecondaryButton(String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(0xFFE2E8F0);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(10), dp(8), dp(10), dp(8));
        tv.setBackground(makeRoundedBg(0xFF1E293B, dp(9), 0x24FFFFFF, dp(1)));
        return tv;
    }

    private void duplicateElement(ControlElement source) {
        if (activeLayout == null) {
            return;
        }
        ControlElement copy = source.copyWithNewId();
        int overlayW = getOverlayWidth();
        int overlayH = getOverlayHeight();
        PixelBounds b = copy.toPixelBounds(overlayW, overlayH);
        int[] pos = findFreePosition(collectElementBounds(), b.width, b.height, overlayW, overlayH);
        copy.updateFromPixelBounds(pos[0], pos[1], b.width, b.height, overlayW, overlayH);

        activeLayout.elements.add(copy);
        SpecialKeyElementView view = createViewForElement(copy);
        if (view != null) {
            view.setVisibility(shown ? View.VISIBLE : View.GONE);
            elementViews.add(view);
            rootLayout.addView(view, makeLayoutParamsFor(copy));
        }
        normalizeZOrder();
        persistCurrentLayout();
        vibrateTick();
    }

    private void deleteElement(SpecialKeyElementView view) {
        view.releaseActiveInput();
        rootLayout.removeView(view);
        elementViews.remove(view);
        if (activeLayout != null) {
            activeLayout.elements.remove(view.getElement());
        }
        persistCurrentLayout();
        vibrateDown();
    }

    // -------------------------------------------------------------------------
    // SpecialKeyElementView.Host implementation
    // -------------------------------------------------------------------------

    @Override
    public boolean isEditMode() {
        return editing;
    }

    @Override
    public boolean isPreviewingOpacity() {
        return previewingOpacity || opacityBarVisible;
    }

    @Override
    public boolean isSnapEnabled() {
        return snapEnabled;
    }

    @Override
    public float getOpacityFraction() {
        return opacityFraction;
    }

    @Override
    public int getOverlayWidth() {
        int w = rootLayout.getWidth();
        return w > 0 ? w : context.getResources().getDisplayMetrics().widthPixels;
    }

    @Override
    public int getOverlayHeight() {
        int h = rootLayout.getHeight();
        return h > 0 ? h : context.getResources().getDisplayMetrics().heightPixels;
    }

    @Override
    public void vibrateDown() {
        performHaptic(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    @Override
    public void vibrateUp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            performHaptic(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE);
        } else {
            performHaptic(HapticFeedbackConstants.VIRTUAL_KEY);
        }
    }

    @Override
    public void vibrateTick() {
        performHaptic(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    private void performHaptic(int constant) {
        if (vibrator != null && vibrator.hasVibrator()
                && PreferenceConfiguration.readPreferences(context).enableKeyboardVibrate) {
            rootLayout.performHapticFeedback(constant);
        }
    }

    @Override
    public void onElementGeometryChanged(SpecialKeyElementView view, boolean finished) {
        if (finished) {
            normalizeZOrder();
            persistCurrentLayout();
        }
    }

    @Override
    public int[] snapMovePosition(SpecialKeyElementView moving, int proposedLeft, int proposedTop, int width, int height) {
        int threshold = dp(9);
        int spacing = dp(6);
        int snappedX = proposedLeft;
        int snappedY = proposedTop;
        int guideX = -1;
        int guideY = -1;

        int movingCx = proposedLeft + width / 2;
        int movingCy = proposedTop + height / 2;
        int movingRight = proposedLeft + width;
        int movingBottom = proposedTop + height;

        for (SpecialKeyElementView other : elementViews) {
            if (other == moving) {
                continue;
            }
            FrameLayout.LayoutParams op = (FrameLayout.LayoutParams) other.getLayoutParams();
            if (op == null) {
                continue;
            }
            int oLeft = op.leftMargin;
            int oTop = op.topMargin;
            int oRight = oLeft + op.width;
            int oBottom = oTop + op.height;
            int oCx = oLeft + op.width / 2;
            int oCy = oTop + op.height / 2;

            // X alignments (left, right, center, adjacent spacing)
            if (Math.abs(proposedLeft - oLeft) <= threshold) {
                snappedX = oLeft;
                guideX = oLeft;
            } else if (Math.abs(movingRight - oRight) <= threshold) {
                snappedX = oRight - width;
                guideX = oRight;
            } else if (Math.abs(movingCx - oCx) <= threshold) {
                snappedX = oCx - width / 2;
                guideX = oCx;
            } else if (Math.abs(proposedLeft - (oRight + spacing)) <= threshold) {
                snappedX = oRight + spacing;
                guideX = oRight + spacing;
            } else if (Math.abs(movingRight - (oLeft - spacing)) <= threshold) {
                snappedX = oLeft - spacing - width;
                guideX = oLeft - spacing;
            }

            // Y alignments (top, bottom, center, adjacent spacing)
            if (Math.abs(proposedTop - oTop) <= threshold) {
                snappedY = oTop;
                guideY = oTop;
            } else if (Math.abs(movingBottom - oBottom) <= threshold) {
                snappedY = oBottom - height;
                guideY = oBottom;
            } else if (Math.abs(movingCy - oCy) <= threshold) {
                snappedY = oCy - height / 2;
                guideY = oCy;
            } else if (Math.abs(proposedTop - (oBottom + spacing)) <= threshold) {
                snappedY = oBottom + spacing;
                guideY = oBottom + spacing;
            } else if (Math.abs(movingBottom - (oTop - spacing)) <= threshold) {
                snappedY = oTop - spacing - height;
                guideY = oTop - spacing;
            }
        }

        editBackdropView.setGuides(guideX, guideY);
        return new int[]{snappedX, snappedY};
    }

    @Override
    public void clearSnapGuides() {
        editBackdropView.setGuides(-1, -1);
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

    /** Dimmed edit-mode backdrop that draws the subtle alignment grid and live snap guide lines. */
    private final class EditBackdropView extends View {
        private final Paint gridPaint = new Paint();
        private final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int guideX = -1;
        private int guideY = -1;

        EditBackdropView(Context context) {
            super(context);
            setClickable(false);
            setFocusable(false);
            gridPaint.setColor(0x14FFFFFF);
            gridPaint.setStrokeWidth(1f);

            guidePaint.setColor(0xCC38BDF8);
            guidePaint.setStrokeWidth(SpecialKeyStyle.dp(context, 1.5f));
            guidePaint.setPathEffect(new DashPathEffect(new float[]{
                    SpecialKeyStyle.dp(context, 5f), SpecialKeyStyle.dp(context, 4f)
            }, 0));
        }

        void setGuides(int x, int y) {
            if (this.guideX != x || this.guideY != y) {
                this.guideX = x;
                this.guideY = y;
                invalidate();
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            // While the user is adjusting opacity, hide the dim scrim and grid so they can judge
            // the true transparency directly over the live game video.
            if (opacityBarVisible || previewingOpacity) {
                return;
            }
            // Subtle dim scrim so edit-mode handles and guides pop cleanly over bright games
            canvas.drawColor(0x52070A10);

            if (snapEnabled) {
                int step = Math.max(dp(36), Math.min(getWidth(), getHeight()) / 12);
                for (int x = step; x < getWidth(); x += step) {
                    canvas.drawLine(x, 0, x, getHeight(), gridPaint);
                }
                for (int y = step; y < getHeight(); y += step) {
                    canvas.drawLine(0, y, getWidth(), y, gridPaint);
                }
            }
            if (guideX >= 0) {
                canvas.drawLine(guideX, 0, guideX, getHeight(), guidePaint);
            }
            if (guideY >= 0) {
                canvas.drawLine(0, guideY, getWidth(), guideY, guidePaint);
            }
        }
    }
}
