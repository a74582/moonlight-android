package com.limelight.utils;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.limelight.R;
import com.limelight.binding.input.virtual_controller.keyboard.KeyBoardControllerConfigurationLoader;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;

import java.util.Arrays;
import java.util.Map;

/**
 * Quick toggle for the on-screen special keys, shown next to the profiles button.
 * Tap: turn special keys on/off for future streams.
 * Long press: choose which special key layout preset is used.
 */
public final class SpecialKeysButtonHelper {
    private static final String PREF_ENABLE_KEYBOARD = "checkbox_enable_keyboard";

    private SpecialKeysButtonHelper() {}

    public static void setup(Activity activity, ExtendedFloatingActionButton button) {
        if (button == null) {
            return;
        }
        button.setOnClickListener(v -> {
            setEnabled(activity, !isEnabled(activity));
            refresh(activity, button);
        });
        button.setOnLongClickListener(v -> {
            showPresetDialog(activity, button);
            return true;
        });
        refresh(activity, button);
    }

    public static void refresh(Activity activity, ExtendedFloatingActionButton button) {
        if (button == null) {
            return;
        }
        if (isEnabled(activity)) {
            button.setText(activity.getString(R.string.special_keys_button_on, getPresetName(activity)));
            button.setAlpha(1f);
        } else {
            button.setText(R.string.special_keys_button_off);
            button.setAlpha(0.6f);
        }
        button.extend();
    }

    private static boolean isEnabled(Activity activity) {
        // Read through the active profile so the button shows what the next stream will use
        return ProfilesManager.getInstance()
                .getOverlayingSharedPreferences(activity)
                .getBoolean(PREF_ENABLE_KEYBOARD, false);
    }

    private static void setEnabled(Activity activity, boolean enabled) {
        // If the active profile overrides this setting, the base value would be shadowed,
        // so write into the profile instead.
        ProfilesManager pm = ProfilesManager.getInstance();
        SettingsProfile active = pm.getActive();
        if (active != null && active.getOptions() != null
                && active.getOptions().containsKey(PREF_ENABLE_KEYBOARD)) {
            Map<String, Object> options = active.getOptions();
            options.put(PREF_ENABLE_KEYBOARD, enabled);
            active.setModifiedUtc(System.currentTimeMillis());
            pm.update(active);
        } else {
            PreferenceManager.getDefaultSharedPreferences(activity)
                    .edit()
                    .putBoolean(PREF_ENABLE_KEYBOARD, enabled)
                    .apply();
        }
    }

    // The layout preset is read from the base preferences by KeyBoardControllerConfigurationLoader
    // (not through profiles), so it is read and written there.
    private static String getPresetValue(Activity activity) {
        return PreferenceManager.getDefaultSharedPreferences(activity).getString(
                KeyBoardControllerConfigurationLoader.OSC_PREFERENCE,
                KeyBoardControllerConfigurationLoader.OSC_PREFERENCE_VALUE);
    }

    private static String getPresetName(Activity activity) {
        String[] names = activity.getResources().getStringArray(R.array.keyboard_axi_names);
        String[] values = activity.getResources().getStringArray(R.array.keyboard_axi_values);
        int index = Arrays.asList(values).indexOf(getPresetValue(activity));
        return names[Math.max(index, 0)];
    }

    private static void showPresetDialog(Activity activity, ExtendedFloatingActionButton button) {
        String[] names = activity.getResources().getStringArray(R.array.keyboard_axi_names);
        String[] values = activity.getResources().getStringArray(R.array.keyboard_axi_values);
        int current = Math.max(Arrays.asList(values).indexOf(getPresetValue(activity)), 0);

        new AlertDialog.Builder(activity)
                .setTitle(R.string.title_default_layout_scheme)
                .setSingleChoiceItems(names, current, (dialog, which) -> {
                    SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
                    prefs.edit()
                            .putString(KeyBoardControllerConfigurationLoader.OSC_PREFERENCE, values[which])
                            .apply();
                    // Picking a preset implies wanting the keys shown
                    if (!isEnabled(activity)) {
                        setEnabled(activity, true);
                    }
                    refresh(activity, button);
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
