package com.limelight.utils;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.preference.PreferenceManager;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.limelight.R;
import com.limelight.binding.input.special_keys.SpecialKeysModels;
import com.limelight.binding.input.special_keys.SpecialKeysRepository;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;

import java.util.List;
import java.util.Map;

/**
 * Quick toggle for the on-screen special keys, shown next to the profiles button.
 * Tap: turn special keys on/off for future streams.
 * Long press: choose or create an unlimited special-keys layout.
 */
public final class SpecialKeysButtonHelper {
    private static final String PREF_ENABLE_KEYBOARD = "checkbox_enable_keyboard";

    private SpecialKeysButtonHelper() {}

    public static void setup(Activity activity, ExtendedFloatingActionButton button) {
        if (button == null) {
            return;
        }
        if (!activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)) {
            button.setVisibility(View.GONE);
            return;
        }
        button.setOnClickListener(v -> {
            setEnabled(activity, !isEnabled(activity));
            refresh(activity, button);
        });
        button.setOnLongClickListener(v -> {
            showLayoutPickerDialog(activity, button);
            return true;
        });
        refresh(activity, button);
    }

    public static void refresh(Activity activity, ExtendedFloatingActionButton button) {
        if (button == null || button.getVisibility() == View.GONE) {
            return;
        }
        if (isEnabled(activity)) {
            String layoutName = SpecialKeysRepository.getInstance(activity).getActiveLayout().name;
            button.setText(activity.getString(R.string.special_keys_button_on, layoutName));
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

    private static void showLayoutPickerDialog(Activity activity, ExtendedFloatingActionButton button) {
        SpecialKeysRepository repo = SpecialKeysRepository.getInstance(activity);
        List<SpecialKeysModels.SpecialKeysLayout> layouts = repo.getLayouts();
        SpecialKeysModels.SpecialKeysLayout active = repo.getActiveLayout();

        String[] names = new String[layouts.size()];
        int current = 0;
        for (int i = 0; i < layouts.size(); i++) {
            names[i] = layouts.get(i).name;
            if (layouts.get(i).id.equals(active.id)) {
                current = i;
            }
        }

        new AlertDialog.Builder(activity)
                .setTitle(R.string.special_keys_layouts_title)
                .setSingleChoiceItems(names, current, (dialog, which) -> {
                    repo.setActiveLayout(layouts.get(which).id);
                    // Picking a layout implies wanting special keys enabled on the next stream
                    if (!isEnabled(activity)) {
                        setEnabled(activity, true);
                    }
                    refresh(activity, button);
                    dialog.dismiss();
                })
                .setNeutralButton(R.string.special_keys_layout_new, (dialog, which) ->
                        promptCreateLayout(activity, button))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void promptCreateLayout(Activity activity, ExtendedFloatingActionButton button) {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);

        FrameLayout wrapper = new FrameLayout(activity);
        int pad = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        wrapper.setPadding(pad, pad / 2, pad, 0);
        wrapper.addView(input);

        new AlertDialog.Builder(activity)
                .setTitle(R.string.special_keys_layout_new)
                .setView(wrapper)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) {
                        SpecialKeysRepository.getInstance(activity).createLayout(name);
                        if (!isEnabled(activity)) {
                            setEnabled(activity, true);
                        }
                        refresh(activity, button);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
