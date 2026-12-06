package com.limelight.binding.input.special_keys;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.limelight.LimeLog;
import com.limelight.binding.input.special_keys.SpecialKeysModels.ControlElement;
import com.limelight.binding.input.special_keys.SpecialKeysModels.SpecialKeysLayout;
import com.limelight.binding.input.special_keys.SpecialKeysModels.SpecialKeysStore;
import com.limelight.binding.input.special_keys.SpecialKeysModels.WheelSlot;
import com.limelight.utils.KeyMapper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Persists unlimited named Special Keys layouts as JSON in internal storage.
 */
public class SpecialKeysRepository {

    private static final String DIR_NAME = "special_keys";
    private static final String FILE_NAME = "layouts.json";
    private static final String DEFAULT_LAYOUT_NAME = "Default";

    private static SpecialKeysRepository instance;

    private final File storageFile;
    private final Gson gson;
    private SpecialKeysStore store;

    public static synchronized SpecialKeysRepository getInstance(Context context) {
        if (instance == null) {
            File dir = new File(context.getApplicationContext().getFilesDir(), DIR_NAME);
            instance = new SpecialKeysRepository(new File(dir, FILE_NAME));
        }
        return instance;
    }

    /** Package-visible constructor for unit tests with a temporary file. */
    public SpecialKeysRepository(File storageFile) {
        this.storageFile = storageFile;
        this.gson = new GsonBuilder().setPrettyPrinting().create();
        load();
    }

    private synchronized void load() {
        SpecialKeysStore loaded = null;
        if (storageFile.exists()) {
            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(storageFile), StandardCharsets.UTF_8)) {
                loaded = gson.fromJson(reader, SpecialKeysStore.class);
            } catch (Exception e) {
                LimeLog.warning("Failed to load special keys layouts: " + e);
            }
        }
        if (loaded == null || loaded.layouts == null || loaded.layouts.isEmpty()) {
            store = new SpecialKeysStore();
            SpecialKeysLayout starter = createStarterLayout(DEFAULT_LAYOUT_NAME);
            store.layouts.add(starter);
            store.activeLayoutId = starter.id;
            persist();
        } else {
            store = loaded;
            sanitizeStore();
        }
    }

    private void sanitizeStore() {
        boolean changed = false;
        for (SpecialKeysLayout layout : store.layouts) {
            if (layout.id == null || layout.id.isEmpty()) {
                layout.id = UUID.randomUUID().toString();
                changed = true;
            }
            if (layout.name == null || layout.name.trim().isEmpty()) {
                layout.name = DEFAULT_LAYOUT_NAME;
                changed = true;
            }
            if (layout.elements == null) {
                layout.elements = new ArrayList<>();
                changed = true;
            }
            for (ControlElement e : layout.elements) {
                if (e.id == null || e.id.isEmpty()) {
                    e.id = UUID.randomUUID().toString();
                    changed = true;
                }
            }
        }
        if (findLayoutById(store.activeLayoutId) == null) {
            store.activeLayoutId = store.layouts.get(0).id;
            changed = true;
        }
        if (changed) {
            persist();
        }
    }

    private void persist() {
        File parent = storageFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            LimeLog.warning("Failed to create special keys directory: " + parent);
            return;
        }
        File temp = new File(parent, storageFile.getName() + ".tmp");
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8)) {
            gson.toJson(store, writer);
            writer.flush();
        } catch (IOException e) {
            LimeLog.warning("Failed to save special keys layouts: " + e);
            return;
        }
        if (!temp.renameTo(storageFile)) {
            // Fallback direct overwrite on filesystems where rename over existing fails
            try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(storageFile), StandardCharsets.UTF_8)) {
                gson.toJson(store, writer);
            } catch (IOException e) {
                LimeLog.warning("Failed to write special keys layouts: " + e);
            }
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    @Nullable
    private SpecialKeysLayout findLayoutById(@Nullable String id) {
        if (id == null) {
            return null;
        }
        for (SpecialKeysLayout layout : store.layouts) {
            if (id.equals(layout.id)) {
                return layout;
            }
        }
        return null;
    }

    @NonNull
    public synchronized List<SpecialKeysLayout> getLayouts() {
        return Collections.unmodifiableList(new ArrayList<>(store.layouts));
    }

    @NonNull
    public synchronized SpecialKeysLayout getActiveLayout() {
        SpecialKeysLayout active = findLayoutById(store.activeLayoutId);
        if (active == null) {
            if (store.layouts.isEmpty()) {
                active = createStarterLayout(DEFAULT_LAYOUT_NAME);
                store.layouts.add(active);
            } else {
                active = store.layouts.get(0);
            }
            store.activeLayoutId = active.id;
            persist();
        }
        return active;
    }

    @NonNull
    public synchronized SpecialKeysLayout setActiveLayout(String layoutId) {
        SpecialKeysLayout found = findLayoutById(layoutId);
        if (found != null) {
            store.activeLayoutId = found.id;
            persist();
            return found;
        }
        return getActiveLayout();
    }

    public synchronized void saveLayout(SpecialKeysLayout layout) {
        if (layout == null || layout.id == null) {
            return;
        }
        for (int i = 0; i < store.layouts.size(); i++) {
            if (layout.id.equals(store.layouts.get(i).id)) {
                store.layouts.set(i, layout);
                persist();
                return;
            }
        }
        store.layouts.add(layout);
        persist();
    }

    @NonNull
    public synchronized SpecialKeysLayout createLayout(String name) {
        String cleanName = sanitizeName(name);
        SpecialKeysLayout layout = new SpecialKeysLayout(UUID.randomUUID().toString(), cleanName);
        store.layouts.add(layout);
        store.activeLayoutId = layout.id;
        persist();
        return layout;
    }

    @NonNull
    public synchronized SpecialKeysLayout duplicateLayout(String sourceId, String newName) {
        SpecialKeysLayout source = findLayoutById(sourceId);
        if (source == null) {
            return createLayout(newName);
        }
        SpecialKeysLayout copy = source.deepCopy(UUID.randomUUID().toString(), sanitizeName(newName));
        store.layouts.add(copy);
        store.activeLayoutId = copy.id;
        persist();
        return copy;
    }

    public synchronized void renameLayout(String layoutId, String newName) {
        SpecialKeysLayout layout = findLayoutById(layoutId);
        if (layout == null) {
            return;
        }
        layout.name = sanitizeName(newName);
        persist();
    }

    @NonNull
    public synchronized SpecialKeysLayout deleteLayout(String layoutId) {
        SpecialKeysLayout target = findLayoutById(layoutId);
        if (target != null) {
            store.layouts.remove(target);
        }
        if (store.layouts.isEmpty()) {
            SpecialKeysLayout fallback = createStarterLayout(DEFAULT_LAYOUT_NAME);
            store.layouts.add(fallback);
            store.activeLayoutId = fallback.id;
        } else if (layoutId != null && layoutId.equals(store.activeLayoutId)) {
            store.activeLayoutId = store.layouts.get(0).id;
        }
        persist();
        return getActiveLayout();
    }

    public synchronized int getOpacityPercent(int fallbackPercent) {
        if (store.opacityPercent >= SpecialKeysModels.MIN_OPACITY_PERCENT
                && store.opacityPercent <= SpecialKeysModels.MAX_OPACITY_PERCENT) {
            return store.opacityPercent;
        }
        return Math.max(SpecialKeysModels.MIN_OPACITY_PERCENT,
                Math.min(SpecialKeysModels.MAX_OPACITY_PERCENT, fallbackPercent));
    }

    public synchronized void setOpacityPercent(int opacityPercent) {
        int clamped = Math.max(SpecialKeysModels.MIN_OPACITY_PERCENT,
                Math.min(SpecialKeysModels.MAX_OPACITY_PERCENT, opacityPercent));
        if (store.opacityPercent != clamped) {
            store.opacityPercent = clamped;
            persist();
        }
    }

    /** Resets the currently active layout back to the default starter keys. */
    @NonNull
    public synchronized SpecialKeysLayout resetActiveLayout() {
        SpecialKeysLayout active = getActiveLayout();
        SpecialKeysLayout starter = createStarterLayout(active.name);
        starter.id = active.id;
        saveLayout(starter);
        return starter;
    }

    public synchronized String exportLayoutJson(String layoutId) {
        SpecialKeysLayout layout = findLayoutById(layoutId);
        if (layout == null) {
            layout = getActiveLayout();
        }
        return gson.toJson(layout);
    }

    /** Imports a single layout JSON as a new named layout and makes it active. */
    @NonNull
    public synchronized SpecialKeysLayout importLayoutJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty layout JSON");
        }
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonObject()) {
            throw new IllegalArgumentException("Layout JSON must be an object");
        }
        JsonObject obj = root.getAsJsonObject();
        if (!obj.has("elements") || !obj.get("elements").isJsonArray()) {
            throw new IllegalArgumentException("Layout JSON is missing an 'elements' array");
        }
        SpecialKeysLayout parsed = gson.fromJson(obj, SpecialKeysLayout.class);
        if (parsed == null || parsed.elements == null) {
            throw new IllegalArgumentException("Invalid layout JSON");
        }
        String name = (parsed.name == null || parsed.name.trim().isEmpty())
                ? "Imported Layout"
                : parsed.name.trim();
        SpecialKeysLayout imported = parsed.deepCopy(UUID.randomUUID().toString(), uniqueName(name));
        store.layouts.add(imported);
        store.activeLayoutId = imported.id;
        persist();
        return imported;
    }

    private String sanitizeName(@Nullable String name) {
        if (name == null || name.trim().isEmpty()) {
            return uniqueName("Layout");
        }
        return name.trim();
    }

    private String uniqueName(String base) {
        String candidate = base;
        int suffix = 2;
        while (hasLayoutNamed(candidate)) {
            candidate = base + " " + suffix;
            suffix++;
        }
        return candidate;
    }

    private boolean hasLayoutNamed(String name) {
        for (SpecialKeysLayout l : store.layouts) {
            if (name.equalsIgnoreCase(l.name)) {
                return true;
            }
        }
        return false;
    }

    /** Clean, minimal starter layout so first-time users immediately have useful controls. */
    public static SpecialKeysLayout createStarterLayout(String name) {
        SpecialKeysLayout layout = new SpecialKeysLayout(UUID.randomUUID().toString(), name);
        layout.elements.add(ControlElement.createKey(KeyMapper.VK_ESCAPE, "Esc", 0.08f, 0.56f));
        layout.elements.add(ControlElement.createKey(KeyMapper.VK_TAB, "Tab", 0.08f, 0.70f));
        ControlElement shift = ControlElement.createKey(KeyMapper.VK_LSHIFT, "Shift", 0.17f, 0.70f);
        shift.behavior = SpecialKeysModels.BEHAVIOR_TOGGLE;
        layout.elements.add(shift);
        layout.elements.add(ControlElement.createKey(KeyMapper.VK_LCONTROL, "Ctrl", 0.09f, 0.84f));

        layout.elements.add(ControlElement.createKey(KeyMapper.VK_E, "E", 0.80f, 0.74f));
        layout.elements.add(ControlElement.createKey(KeyMapper.VK_F, "F", 0.87f, 0.74f));
        layout.elements.add(ControlElement.createKey(KeyMapper.VK_R, "R", 0.94f, 0.74f));
        layout.elements.add(ControlElement.createKey(KeyMapper.VK_SPACE, "Space", 0.87f, 0.88f));

        layout.elements.add(ControlElement.createWheel(Arrays.asList(
                new WheelSlot("1", KeyMapper.VK_1),
                new WheelSlot("2", KeyMapper.VK_2),
                new WheelSlot("3", KeyMapper.VK_3),
                new WheelSlot("4", KeyMapper.VK_4)
        ), 0.89f, 0.48f));

        return layout;
    }
}
