package com.limelight.binding.input.special_keys;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.KeyboardPacket;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dispatches keyboard events from Special Keys controls to the host.
 *
 * Tracks reference counts for every held VK code and maintains the active modifier bitmask so
 * combinations (e.g., toggled Shift + key press) work reliably and {@link #releaseAll()} can
 * always clean up every held key when the overlay is hidden, edited, or disconnected.
 */
public class SpecialKeysInputDispatcher {

    public static final long DEFAULT_TAP_DURATION_MS = 50L;

    /** GFE/Sunshine VK prefix matching KeyboardTranslator. */
    private static final int KEY_PREFIX = 0x8000;

    public interface KeySink {
        boolean isConnected();
        void sendKeyboardInput(short keyCode, byte direction, byte modifiers, byte flags);
    }

    public interface Scheduler {
        void postDelayed(Runnable runnable, long delayMs);
        void removeCallbacks(Runnable runnable);
    }

    private final KeySink sink;
    private final Scheduler scheduler;

    /** Maps vkCode -> active hold count (> 0). Insertion order preserved for clean release. */
    private final Map<Integer, Integer> heldCounts = new LinkedHashMap<>();
    private final List<Runnable> pendingTapReleases = new ArrayList<>();

    public SpecialKeysInputDispatcher(NvConnection conn, ConnectedSupplier connectedSupplier) {
        this(
                new KeySink() {
                    @Override
                    public boolean isConnected() {
                        return conn != null && connectedSupplier.isConnected();
                    }

                    @Override
                    public void sendKeyboardInput(short keyCode, byte direction, byte modifiers, byte flags) {
                        conn.sendKeyboardInput(keyCode, direction, modifiers, flags);
                    }
                },
                createMainLooperScheduler()
        );
    }

    public SpecialKeysInputDispatcher(KeySink sink, Scheduler scheduler) {
        this.sink = sink;
        this.scheduler = scheduler;
    }

    public interface ConnectedSupplier {
        boolean isConnected();
    }

    private static Scheduler createMainLooperScheduler() {
        Handler handler = new Handler(Looper.getMainLooper());
        return new Scheduler() {
            @Override
            public void postDelayed(Runnable runnable, long delayMs) {
                handler.postDelayed(runnable, delayMs);
            }

            @Override
            public void removeCallbacks(Runnable runnable) {
                handler.removeCallbacks(runnable);
            }
        };
    }

    /** Presses a key down. Safe to call multiple times for overlapping controls. */
    public synchronized void pressKey(int vkCode) {
        int prev = heldCounts.containsKey(vkCode) ? heldCounts.get(vkCode) : 0;
        heldCounts.put(vkCode, prev + 1);
        if (prev == 0 && sink.isConnected()) {
            byte modifiers = computeModifiers(vkCode, true);
            sink.sendKeyboardInput(encodeVk(vkCode), KeyboardPacket.KEY_DOWN, modifiers, (byte) 0);
        }
    }

    /** Releases one hold on a key. Sends KEY_UP only when the last hold is released. */
    public synchronized void releaseKey(int vkCode) {
        Integer prev = heldCounts.get(vkCode);
        if (prev == null || prev <= 0) {
            return;
        }
        if (prev > 1) {
            heldCounts.put(vkCode, prev - 1);
            return;
        }
        heldCounts.remove(vkCode);
        if (sink.isConnected()) {
            byte modifiers = computeModifiers(vkCode, false);
            sink.sendKeyboardInput(encodeVk(vkCode), KeyboardPacket.KEY_UP, modifiers, (byte) 0);
        }
    }

    /** Presses and automatically releases a key after {@code durationMs}. */
    public synchronized void tapKey(int vkCode, long durationMs) {
        pressKey(vkCode);
        final Runnable[] ref = new Runnable[1];
        ref[0] = () -> {
            synchronized (SpecialKeysInputDispatcher.this) {
                pendingTapReleases.remove(ref[0]);
                releaseKey(vkCode);
            }
        };
        pendingTapReleases.add(ref[0]);
        scheduler.postDelayed(ref[0], Math.max(1L, durationMs));
    }

    public void tapKey(int vkCode) {
        tapKey(vkCode, DEFAULT_TAP_DURATION_MS);
    }

    /** Cancels all pending tap releases and releases every currently held key cleanly. */
    public synchronized void releaseAll() {
        for (Runnable r : new ArrayList<>(pendingTapReleases)) {
            scheduler.removeCallbacks(r);
        }
        pendingTapReleases.clear();

        if (heldCounts.isEmpty()) {
            return;
        }
        // Release non-modifiers first, then modifiers in reverse order
        List<Integer> nonModifiers = new ArrayList<>();
        List<Integer> modifiers = new ArrayList<>();
        for (Integer vk : heldCounts.keySet()) {
            if (SpecialKeyCatalog.getModifierFlag(vk) != 0) {
                modifiers.add(vk);
            } else {
                nonModifiers.add(vk);
            }
        }
        for (int i = nonModifiers.size() - 1; i >= 0; i--) {
            forceRelease(nonModifiers.get(i));
        }
        for (int i = modifiers.size() - 1; i >= 0; i--) {
            forceRelease(modifiers.get(i));
        }
        heldCounts.clear();
    }

    public synchronized boolean hasHeldKeys() {
        return !heldCounts.isEmpty();
    }

    private void forceRelease(int vkCode) {
        heldCounts.remove(vkCode);
        if (sink.isConnected()) {
            byte mod = computeModifiers(vkCode, false);
            sink.sendKeyboardInput(encodeVk(vkCode), KeyboardPacket.KEY_UP, mod, (byte) 0);
        }
    }

    /**
     * Computes active modifier flags across all held keys.
     * Note: on a modifier's own key-down, we do not include its own flag (InputStream.c applies
     * GFE fixups where required, while Sunshine handles standard modifier state cleanly).
     */
    private byte computeModifiers(int eventVk, boolean isDown) {
        byte flags = 0;
        for (Integer vk : heldCounts.keySet()) {
            if (isDown && vk == eventVk) {
                continue;
            }
            flags |= SpecialKeyCatalog.getModifierFlag(vk);
        }
        return flags;
    }

    static short encodeVk(int vkCode) {
        return (short) (KEY_PREFIX | (vkCode & 0xFF));
    }
}
