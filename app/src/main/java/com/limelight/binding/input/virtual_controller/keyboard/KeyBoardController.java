/**
 * Created by Karim Mreisi.
 */

package com.limelight.binding.input.virtual_controller.keyboard;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.limelight.Game;
import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.binding.input.ControllerHandler;
import com.limelight.nvstream.NvConnection;
import com.limelight.preferences.PreferenceConfiguration;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class KeyBoardController {

    public enum ControllerMode {
        Active,
        MoveButtons,
        ResizeButtons,
        DisableEnableButtons
    }

    public boolean shown = false;

    private static final boolean _PRINT_DEBUG_INFORMATION = false;

    private final NvConnection conn;
    private final Context context;
    private final Handler handler;

    private FrameLayout frame_layout = null;

    ControllerMode currentMode = ControllerMode.Active;

    private Map<Integer, Runnable> keyEventRunnableMap = new HashMap<>();

    private Button buttonConfigure = null;
    private Button buttonClearAll = null;
    private Button buttonAddKeys = null;
    private Button buttonAddWheel = null;

    private Vibrator vibrator;
    private List<keyBoardVirtualControllerElement> elements = new ArrayList<>();

    public KeyBoardController(final NvConnection conn, FrameLayout layout, final Context context) {
        this.conn = conn;
        this.frame_layout = layout;
        this.context = context;
        this.handler = new Handler(Looper.getMainLooper());

        this.vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);

        // Configure button
        buttonConfigure = new Button(context);
        buttonConfigure.setAlpha(0.5f);
        buttonConfigure.setFocusable(false);
        buttonConfigure.setBackgroundResource(R.drawable.ic_keyboard_setting);

        // Add long click listener for moving the configure button
        buttonConfigure.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                Toast.makeText(context, context.getString(R.string.keyboard_configure_movable), Toast.LENGTH_SHORT).show();
                buttonConfigure.setTag("movable");
                vibrator.vibrate(100); // Give haptic feedback
                return true;
            }
        });

        // Add touch listener for moving
        buttonConfigure.setOnTouchListener(new View.OnTouchListener() {
            private float dX, dY;
            private float lastTouchX, lastTouchY;
            private boolean isMoving = false;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if ("movable".equals(view.getTag())) {
                    switch (event.getAction()) {
                        case MotionEvent.ACTION_DOWN:
                            dX = view.getX() - event.getRawX();
                            dY = view.getY() - event.getRawY();
                            lastTouchX = event.getRawX();
                            lastTouchY = event.getRawY();
                            isMoving = false;
                            break;

                        case MotionEvent.ACTION_MOVE:
                            float newX = event.getRawX() + dX;
                            float newY = event.getRawY() + dY;
                            
                            // Check if actually moving (to differentiate from simple touch)
                            if (Math.abs(event.getRawX() - lastTouchX) > 5 || 
                                Math.abs(event.getRawY() - lastTouchY) > 5) {
                                isMoving = true;
                            }
                            
                            if (isMoving) {
                                // Keep button within screen bounds
                                newX = Math.max(0, Math.min(newX, frame_layout.getWidth() - view.getWidth()));
                                newY = Math.max(0, Math.min(newY, frame_layout.getHeight() - view.getHeight()));
                                
                                view.setX(newX);
                                view.setY(newY);
                            }
                            break;

                        case MotionEvent.ACTION_UP:
                            view.setTag(null);
                            if (!isMoving) {
                                // If not moving, trigger the click event
                                view.performClick();
                            }
                            break;
                    }
                    return true;
                }
                return false;
            }
        });

        buttonConfigure.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String message;

                if (currentMode == ControllerMode.Active) {
                    currentMode = ControllerMode.DisableEnableButtons;
                    showElements();
                    showControlButtons(true);
                    message = context.getString(R.string.configuration_mode_disable_enable_buttons);
                } else if (currentMode == ControllerMode.DisableEnableButtons) {
                    currentMode = ControllerMode.MoveButtons;
                    showEnabledElements();
                    showControlButtons(false);
                    message = context.getString(R.string.configuration_mode_move_buttons);
                } else if (currentMode == ControllerMode.MoveButtons) {
                    currentMode = ControllerMode.ResizeButtons;
                    message = context.getString(R.string.configuration_mode_resize_buttons);
                } else {
                    currentMode = ControllerMode.Active;
                    KeyBoardControllerConfigurationLoader.saveProfile(KeyBoardController.this, context);
                    message = context.getString(R.string.configuration_mode_exiting);
                }

                Toast.makeText(context, message, Toast.LENGTH_SHORT).show();

                buttonConfigure.invalidate();

                for (keyBoardVirtualControllerElement element : elements) {
                    element.invalidate();
                }
            }
        });

        // Clear All button
        buttonClearAll = new Button(context);
        buttonClearAll.setBackgroundColor(Color.DKGRAY);
        buttonClearAll.setText(context.getString(R.string.keyboard_clear_all));
        buttonClearAll.setAlpha(0.7f);
        buttonClearAll.setVisibility(View.GONE);
        buttonClearAll.setOnClickListener(v -> {
            AlertDialog.Builder builder = new AlertDialog.Builder(context);
            builder.setTitle(context.getString(R.string.keyboard_clear_all_confirm_title));
            builder.setMessage(context.getString(R.string.keyboard_clear_all_confirm_message));
            builder.setPositiveButton(context.getString(R.string.yes), (dialog, which) -> {
                // Instead of removing elements, mark them as hidden
                for (keyBoardVirtualControllerElement element : elements) {
                    if (element.getUserDefinition() != null) {
                        // User-created elements can't be re-added from Add Keys, so only disable
                        // them: they stay visible (greyed out) in this mode and can be deleted
                        element.enabled = false;
                        element.invalidate();
                        continue;
                    }
                    element.hidden = true;
                    element.setVisibility(View.GONE);
                }
                // Save the new state
                KeyBoardControllerConfigurationLoader.saveProfile(KeyBoardController.this, context);
                vibrate(KeyEvent.ACTION_DOWN);
            });
            builder.setNegativeButton(context.getString(R.string.no), null);
            builder.show();
        });

        // Add Keys button
        buttonAddKeys = new Button(context);
        buttonAddKeys.setBackgroundColor(Color.DKGRAY);
        buttonAddKeys.setText(context.getString(R.string.keyboard_add_keys));
        buttonAddKeys.setAlpha(0.7f);
        buttonAddKeys.setVisibility(View.GONE);
        buttonAddKeys.setOnClickListener(v -> showKeySelectionDialog());

        // Add Wheel button
        buttonAddWheel = new Button(context);
        buttonAddWheel.setBackgroundColor(Color.DKGRAY);
        buttonAddWheel.setText(context.getString(R.string.keyboard_add_wheel));
        buttonAddWheel.setAlpha(0.7f);
        buttonAddWheel.setVisibility(View.GONE);
        buttonAddWheel.setOnClickListener(v -> showWheelSlotDialog(null));

        refreshLayout();
    }

    Handler getHandler() {
        return handler;
    }

    FrameLayout getFrameLayout() {
        return frame_layout;
    }

    public void hide(boolean temporary) {
        for (keyBoardVirtualControllerElement element : elements) {
            element.setVisibility(View.GONE);
        }

        buttonConfigure.setVisibility(View.GONE);
        if (!temporary) {
            shown = false;
        };
    }

    public void hide() {
        hide(false);
    }

    public void show() {
        showEnabledElements();
        buttonConfigure.setVisibility(View.VISIBLE);
        shown = true;
    }

    public void showElements() {
        for (keyBoardVirtualControllerElement element : elements) {
            // In configuration mode, show all non-hidden elements
            if (currentMode == ControllerMode.DisableEnableButtons) {
                element.setVisibility(element.hidden ? View.GONE : View.VISIBLE);
            } else {
                element.setVisibility((element.hidden || !element.enabled) ? View.GONE : View.VISIBLE);
            }
        }
    }

    public void showEnabledElements() {
        for (keyBoardVirtualControllerElement element : elements) {
            // In configuration mode, show all non-hidden elements
            if (currentMode == ControllerMode.DisableEnableButtons) {
                element.setVisibility(element.hidden ? View.GONE : View.VISIBLE);
            } else {
                element.setVisibility((!element.hidden && element.enabled) ? View.VISIBLE : View.GONE);
            }
        }
    }

    public void toggleVisibility() {
        if (buttonConfigure.getVisibility() == View.VISIBLE) {
            hide();
        } else {
            show();
        }
    }

    public void removeElements() {
        for (keyBoardVirtualControllerElement element : elements) {
            frame_layout.removeView(element);
        }
        elements.clear();

        frame_layout.removeView(buttonConfigure);
        frame_layout.removeView(buttonClearAll);
        frame_layout.removeView(buttonAddKeys);
        frame_layout.removeView(buttonAddWheel);
    }

    public void setOpacity(int opacity) {
        for (keyBoardVirtualControllerElement element : elements) {
            element.setOpacity(opacity);
        }
    }

    public void addElement(keyBoardVirtualControllerElement element, int x, int y, int width, int height) {
        elements.add(element);
        FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(width, height);
        layoutParams.setMargins(x, y, 0, 0);

        frame_layout.addView(element, layoutParams);
    }

    public List<keyBoardVirtualControllerElement> getElements() {
        return elements;
    }

    private static final void _DBG(String text) {
        if (_PRINT_DEBUG_INFORMATION) {
            LimeLog.info("VirtualController: " + text);
        }
    }

    public void refreshLayout() {
        removeElements();

        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        int buttonSize = (int) (screen.heightPixels * 0.06f);

        // Configure button at original position
        FrameLayout.LayoutParams configParams = new FrameLayout.LayoutParams(buttonSize, buttonSize);
        configParams.leftMargin = 20 + buttonSize;
        configParams.topMargin = 15;
        frame_layout.addView(buttonConfigure, configParams);

        // Measure the widths of the edit-mode buttons
        buttonClearAll.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        buttonAddKeys.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        buttonAddWheel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int clearAllWidth = buttonClearAll.getMeasuredWidth();
        int addKeysWidth = buttonAddKeys.getMeasuredWidth();
        int addWheelWidth = buttonAddWheel.getMeasuredWidth();

        // Calculate center positions
        int totalWidth = clearAllWidth + addKeysWidth + addWheelWidth + 6; // 3 pixels spacing
        int screenCenter = screen.widthPixels / 2;
        int startX = screenCenter - (totalWidth / 2);

        // Clear All button
        FrameLayout.LayoutParams clearParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        );
        clearParams.leftMargin = startX;
        clearParams.topMargin = 15;
        frame_layout.addView(buttonClearAll, clearParams);

        // Add Keys button
        FrameLayout.LayoutParams addParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        );
        addParams.leftMargin = startX + clearAllWidth + 3; // Position right after Clear All with 3px spacing
        addParams.topMargin = 15;
        frame_layout.addView(buttonAddKeys, addParams);

        // Add Wheel button
        FrameLayout.LayoutParams wheelParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        );
        wheelParams.leftMargin = addParams.leftMargin + addKeysWidth + 3;
        wheelParams.topMargin = 15;
        frame_layout.addView(buttonAddWheel, wheelParams);

        // Apply default layout
        KeyBoardControllerConfigurationLoader.createDefaultLayout(this, context, conn);
        KeyBoardControllerConfigurationLoader.loadUserElements(this, context, conn);
        KeyBoardControllerConfigurationLoader.loadFromPreferences(this, context);
        setOpacity(PreferenceConfiguration.readPreferences(context).oscOpacity);
    }

    public ControllerMode getControllerMode() {
        return currentMode;
    }

    public void sendKeyEvent(KeyEvent keyEvent) {
        if (Game.instance == null || !Game.instance.connected) {
            return;
        }
        //1-鼠标 0-按键 2-摇杆 3-十字键
        if (keyEvent.getSource() == 1) {
            Game.instance.mouseButtonEvent(keyEvent.getKeyCode(), KeyEvent.ACTION_DOWN == keyEvent.getAction());
        } else {
            Game.instance.onKey(null, keyEvent.getKeyCode(), keyEvent);
        }

        if (keyEvent.getSource() != 2) {
            vibrate(keyEvent.getAction());
        }
    }

    public void sendMouseMove(int x,int y){
        if (Game.instance == null || !Game.instance.connected) {
            return;
        }
        Game.instance.mouseMove(x,y);
    }

    public void vibrate(int action) {
        if (PreferenceConfiguration.readPreferences(context).enableKeyboardVibrate && vibrator.hasVibrator()) {
            switch (action) {
                case KeyEvent.ACTION_DOWN:
                    frame_layout.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    break;
                case KeyEvent.ACTION_UP:
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        frame_layout.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE);
                    } else {
                        frame_layout.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    }
                    break;
                default:
                    frame_layout.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            }
        }
    }

    private void showControlButtons(boolean show) {
        int visibility = show ? View.VISIBLE : View.GONE;
        buttonClearAll.setVisibility(visibility);
        buttonAddKeys.setVisibility(visibility);
        buttonAddWheel.setVisibility(visibility);
    }

    /**
     * Picks the slots of a wheel: creates a new wheel when existing is null, otherwise
     * replaces the slots of that wheel.
     */
    private void showWheelSlotDialog(keyBoardVirtualControllerElement existing) {
        List<KeyElementFactory.CatalogItem> candidates = new ArrayList<>();
        for (KeyElementFactory.CatalogItem item : KeyElementFactory.loadCatalog(context)) {
            if (KeyElementFactory.isWheelSlotType(item.def)) {
                candidates.add(item);
            }
        }

        // Pre-check the current slots when editing
        Set<String> currentSlotIds = new HashSet<>();
        JSONObject existingDef = existing != null ? existing.getUserDefinition() : null;
        if (existingDef != null) {
            JSONArray slots = existingDef.optJSONArray("slots");
            for (int i = 0; slots != null && i < slots.length(); i++) {
                JSONObject slot = slots.optJSONObject(i);
                if (slot != null) {
                    currentSlotIds.add(slot.optString("id"));
                }
            }
        }

        String[] names = new String[candidates.size()];
        boolean[] checked = new boolean[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            names[i] = candidates.get(i).label;
            checked[i] = currentSlotIds.contains(candidates.get(i).elementId);
        }

        new AlertDialog.Builder(context)
                .setTitle(context.getString(R.string.keyboard_wheel_select_slots,
                        KeyRadialWheel.MIN_SLOTS, KeyRadialWheel.MAX_SLOTS))
                .setMultiChoiceItems(names, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(existing == null ? R.string.keyboard_add : android.R.string.ok, (dialog, which) -> {
                    try {
                        JSONArray slots = new JSONArray();
                        for (int i = 0; i < candidates.size(); i++) {
                            if (checked[i]) {
                                KeyElementFactory.CatalogItem item = candidates.get(i);
                                slots.put(new JSONObject()
                                        .put("id", item.elementId)
                                        .put("name", item.def.optString("name"))
                                        .put("def", item.def));
                            }
                        }
                        if (slots.length() < KeyRadialWheel.MIN_SLOTS || slots.length() > KeyRadialWheel.MAX_SLOTS) {
                            Toast.makeText(context, context.getString(R.string.keyboard_wheel_slot_count,
                                    KeyRadialWheel.MIN_SLOTS, KeyRadialWheel.MAX_SLOTS), Toast.LENGTH_LONG).show();
                            return;
                        }

                        if (existing == null) {
                            JSONObject def = new JSONObject()
                                    .put("type", KeyElementFactory.TYPE_WHEEL)
                                    .put("name", context.getString(R.string.keyboard_wheel_default_name))
                                    .put("slots", slots);
                            if (addUserElement(def) != null) {
                                vibrate(KeyEvent.ACTION_DOWN);
                            }
                        } else {
                            JSONObject def = new JSONObject(existingDef.toString()).put("slots", slots);
                            replaceUserElement(existing, def);
                        }
                    } catch (JSONException e) {
                        LimeLog.warning("Failed to build wheel: " + e);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * Called in the enable/disable mode when a user-created element is tapped: offers
     * enable/disable, editing (for wheels) and deleting.
     */
    void showUserElementMenu(keyBoardVirtualControllerElement element) {
        JSONObject def = element.getUserDefinition();
        boolean isWheel = def != null && KeyElementFactory.TYPE_WHEEL.equals(def.optString("type"));

        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        labels.add(context.getString(element.enabled ? R.string.keyboard_element_disable : R.string.keyboard_element_enable));
        actions.add(element::toggleEnabled);
        if (isWheel) {
            labels.add(context.getString(R.string.keyboard_wheel_edit_slots));
            actions.add(() -> showWheelSlotDialog(element));
        }
        labels.add(context.getString(R.string.keyboard_element_delete));
        actions.add(() -> new AlertDialog.Builder(context)
                .setMessage(R.string.keyboard_element_delete_confirm)
                .setPositiveButton(R.string.yes, (d, w) -> removeUserElement(element))
                .setNegativeButton(R.string.no, null)
                .show());

        new AlertDialog.Builder(context)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> actions.get(which).run())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Deletes a user-created element from the screen and from the saved layout. */
    private void removeUserElement(keyBoardVirtualControllerElement element) {
        frame_layout.removeView(element);
        elements.remove(element);
        KeyBoardControllerConfigurationLoader.removeFromProfile(context, element.elementId);
        vibrate(KeyEvent.ACTION_DOWN);
    }

    /** Rebuilds a user-created element with a new definition, keeping its id, place and state. */
    private void replaceUserElement(keyBoardVirtualControllerElement old, JSONObject def) {
        PreferenceConfiguration config = PreferenceConfiguration.readPreferences(context);
        keyBoardVirtualControllerElement element;
        try {
            element = KeyElementFactory.create(old.elementId, def, this, conn, context, config);
        } catch (Exception e) {
            LimeLog.warning("Failed to update special key: " + e);
            return;
        }
        if (element == null) {
            return;
        }
        element.setUserDefinition(def);
        element.enabled = old.enabled;
        element.hidden = old.hidden;
        element.setVisibility(old.getVisibility());
        element.setOpacity(config.oscOpacity);

        FrameLayout.LayoutParams oldParams = (FrameLayout.LayoutParams) old.getLayoutParams();
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(oldParams.width, oldParams.height);
        params.setMargins(oldParams.leftMargin, oldParams.topMargin, 0, 0);

        int index = elements.indexOf(old);
        int viewIndex = frame_layout.indexOfChild(old);
        frame_layout.removeView(old);
        elements.set(index, element);
        frame_layout.addView(element, viewIndex, params);
        KeyBoardControllerConfigurationLoader.saveProfile(this, context);
    }

    private void showKeySelectionDialog() {
        List<KeyElementFactory.CatalogItem> catalog = KeyElementFactory.loadCatalog(context);
        if (catalog.isEmpty()) {
            Toast.makeText(context, context.getString(R.string.keyboard_load_error, "keyboard.json"), Toast.LENGTH_SHORT).show();
            return;
        }

        String[] keyNames = new String[catalog.size()];
        for (int i = 0; i < catalog.size(); i++) {
            keyNames[i] = catalog.get(i).label;
        }
        boolean[] checkedItems = new boolean[keyNames.length];

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(context.getString(R.string.keyboard_select_keys));
        builder.setMultiChoiceItems(keyNames, checkedItems, (dialog, which, isChecked) -> {
            checkedItems[which] = isChecked;
        });

        builder.setPositiveButton(context.getString(R.string.keyboard_add), (dialog, which) -> {
            int w = KeyElementFactory.buttonSize(context.getResources().getDisplayMetrics());
            PreferenceConfiguration config = PreferenceConfiguration.readPreferences(context);

            // Every element that already exists, visible or not. Adding a key whose element
            // already exists must reuse that element; creating a second one with the same
            // elementId makes both save to the same preference key.
            Map<String, keyBoardVirtualControllerElement> existingElements = new HashMap<>();
            Set<String> visibleElementIds = new HashSet<>();
            for (keyBoardVirtualControllerElement element : elements) {
                existingElements.put(element.elementId, element);
                if (element.getVisibility() != View.GONE) {
                    visibleElementIds.add(element.elementId);
                }
            }
            List<Rect> existingPositions = getVisibleElementBounds();

            int elementsAdded = 0;
            int duplicatesFound = 0;
            for (int i = 0; i < checkedItems.length; i++) {
                if (!checkedItems[i]) {
                    continue;
                }
                KeyElementFactory.CatalogItem item = catalog.get(i);

                if (visibleElementIds.contains(item.elementId)) {
                    duplicatesFound++;
                    continue;
                }

                try {
                    keyBoardVirtualControllerElement existing = existingElements.get(item.elementId);
                    if (existing != null) {
                        // The element exists but is hidden or disabled: bring it back at a
                        // free position instead of creating a duplicate.
                        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) existing.getLayoutParams();
                        Point position = findNonOverlappingPosition(existingPositions, Math.max(params.width, params.height));
                        params.leftMargin = position.x;
                        params.topMargin = position.y;
                        existing.hidden = false;
                        existing.enabled = true;
                        existing.setVisibility(View.VISIBLE);
                        existing.setLayoutParams(params);
                        existing.invalidate();
                        existingPositions.add(new Rect(position.x, position.y,
                                position.x + params.width, position.y + params.height));
                    } else {
                        keyBoardVirtualControllerElement newElement =
                                KeyElementFactory.create(item.elementId, item.def, this, conn, context, config);
                        if (newElement == null) {
                            continue;
                        }
                        int size = KeyElementFactory.defaultSize(item.def, w);
                        Point position = findNonOverlappingPosition(existingPositions, size);
                        addElement(newElement, position.x, position.y, size, size);
                        newElement.setOpacity(config.oscOpacity);
                        existingPositions.add(new Rect(position.x, position.y, position.x + size, position.y + size));
                    }

                    visibleElementIds.add(item.elementId);
                    elementsAdded++;
                    vibrate(KeyEvent.ACTION_DOWN);
                } catch (Exception e) {
                    LimeLog.warning("Error adding key " + item.elementId + ": " + e);
                }
            }

            StringBuilder feedback = new StringBuilder();
            if (elementsAdded > 0) {
                KeyBoardControllerConfigurationLoader.saveProfile(KeyBoardController.this, context);
                feedback.append(context.getString(R.string.keyboard_keys_added, elementsAdded));
            }
            if (duplicatesFound > 0) {
                if (feedback.length() > 0) {
                    feedback.append("\n");
                }
                feedback.append(context.getString(R.string.keyboard_duplicates_skipped, duplicatesFound));
            }
            if (feedback.length() > 0) {
                Toast.makeText(context, feedback.toString(), Toast.LENGTH_LONG).show();
            }
        });

        builder.setNegativeButton(context.getString(R.string.cancel), null);
        builder.show();
    }

    /**
     * Adds a new user-created element described by def (see KeyElementFactory) at a free
     * position, and saves it with the current layout preset.
     *
     * @return the new element, or null if the definition couldn't be built
     */
    public keyBoardVirtualControllerElement addUserElement(JSONObject def) {
        String elementId = KeyBoardControllerConfigurationLoader.USER_ELEMENT_PREFIX + UUID.randomUUID();
        PreferenceConfiguration config = PreferenceConfiguration.readPreferences(context);
        keyBoardVirtualControllerElement element;
        try {
            element = KeyElementFactory.create(elementId, def, this, conn, context, config);
        } catch (Exception e) {
            LimeLog.warning("Failed to create special key: " + e);
            return null;
        }
        if (element == null) {
            return null;
        }

        element.setUserDefinition(def);
        int size = KeyElementFactory.defaultSize(def, KeyElementFactory.buttonSize(context.getResources().getDisplayMetrics()));
        Point position = findNonOverlappingPosition(getVisibleElementBounds(), size);
        addElement(element, position.x, position.y, size, size);
        element.setOpacity(config.oscOpacity);
        KeyBoardControllerConfigurationLoader.saveProfile(this, context);
        return element;
    }

    private List<Rect> getVisibleElementBounds() {
        List<Rect> bounds = new ArrayList<>();
        for (keyBoardVirtualControllerElement element : elements) {
            if (element.getVisibility() == View.GONE) {
                continue;
            }
            if (element.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) element.getLayoutParams();
                bounds.add(new Rect(params.leftMargin, params.topMargin,
                        params.leftMargin + params.width, params.topMargin + params.height));
            } else {
                bounds.add(new Rect((int) element.getX(), (int) element.getY(),
                        (int) element.getX() + element.getWidth(), (int) element.getY() + element.getHeight()));
            }
        }
        return bounds;
    }

    private Point findNonOverlappingPosition(List<Rect> existingPositions, int elementSize) {
        // 1. Try to find space next to existing elements
        Point position = findPositionNextToExisting(existingPositions, elementSize);
        if (position != null) {
            return position;
        }

        // 2. If not found, search from top-left
        return findNonOverlappingPositionFromTopLeft(existingPositions, elementSize);
    }

    private Point findPositionNextToExisting(List<Rect> existingPositions, int elementSize) {
        int spacing = 10;

        for (Rect existingRect : existingPositions) {
            // Potential positions around the existing rectangle
            Point[] potentialPositions = {
                    new Point(existingRect.right + spacing, existingRect.top), // Right
                    new Point(existingRect.left - elementSize - spacing, existingRect.top), // Left
                    new Point(existingRect.left, existingRect.bottom + spacing), // Bottom
                    new Point(existingRect.left, existingRect.top - elementSize - spacing) // Top
            };

            for (Point p : potentialPositions) {
                if (isPositionFree(p, elementSize, existingPositions)) {
                    return p;
                }
            }
        }

        return null; // No free spot found
    }

    private boolean isPositionFree(Point pos, int elementSize, List<Rect> existingPositions) {
        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        int screenWidth = screen.widthPixels;
        int screenHeight = screen.heightPixels;
        int spacing = 10;

        Rect newRect = new Rect(pos.x, pos.y, pos.x + elementSize, pos.y + elementSize);

        // Check screen bounds, leaving a margin
        if (newRect.left < spacing || newRect.right > screenWidth - spacing || newRect.top < 100 || newRect.bottom > screenHeight - 50) {
            return false;
        }

        // Check for overlap with other elements
        for (Rect existing : existingPositions) {
            if (Rect.intersects(existing, newRect)) {
                return false;
            }
        }

        // Check against configure button area (top left corner)
        Rect configButtonArea = new Rect(0, 0, 150, 100);
        return !Rect.intersects(configButtonArea, newRect);
    }


    private Point findNonOverlappingPositionFromTopLeft(List<Rect> existingPositions, int elementSize) {
        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        int spacing = 10; // Minimum spacing between elements

        // Start from top of screen with some margin (avoid configure button area)
        int startY = 100;
        int x = spacing;
        int y = startY;

        while (isPositionFree(new Point(x, y), elementSize, existingPositions)) {
            // Move right
            x += elementSize + spacing;

            // If reached screen width, move to next row
            if (!isPositionFree(new Point(x, y), elementSize, existingPositions)) {
                x = spacing;
                y += elementSize + spacing;
            }

            // If a free spot is found, return it
            if (isPositionFree(new Point(x, y), elementSize, existingPositions)) {
                return new Point(x, y);
            }
        }


        // If no space found, place at a default location (might overlap)
        return new Point(spacing, startY);
    }

    private int screenScale(int units, int height) {
        return (int) (((float) height / (float) 72) * (float) units);
    }
}
