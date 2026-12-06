package com.limelight.binding.input.special_keys;

import android.os.Handler;
import android.os.Looper;

import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.KeyboardPacket;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dispatches keyboard, mouse button, mouse move, and scroll events from Special Keys controls
 * to the host.
 *
 * Tracks reference counts for every held keyboard key and mouse button and maintains the active
 * modifier bitmask so combinations (e.g., toggled Shift + key press, or held LMB + touchpad aim)
 * work reliably and {@link #releaseAll()} always cleans up without stuck inputs.
 */
public class SpecialKeysInputDispatcher {

    public static final long DEFAULT_TAP_DURATION_MS = 50L;
    public static final long SCROLL_REPEAT_INTERVAL_MS = 110L;

    /** GFE/Sunshine VK prefix matching KeyboardTranslator. */
    private static final int KEY_PREFIX = 0x8000;

    public interface KeySink {
        boolean isConnected();
        void sendKeyboardInput(short keyCode, byte direction, byte modifiers, byte flags);
        default void sendMouseButtonDown(byte mouseButton) {}
        default void sendMouseButtonUp(byte mouseButton) {}
        default void sendMouseMove(short deltaX, short deltaY) {}
        default void sendMouseScroll(byte scrollClicks) {}
    }

    public interface Scheduler {
        void postDelayed(Runnable runnable, long delayMs);
        void removeCallbacks(Runnable runnable);
    }

    private final KeySink sink;
    private final Scheduler scheduler;

    /** Maps Win32 vkCode -> active hold count (> 0). Insertion order preserved for clean release. */
    private final Map<Integer, Integer> heldCounts = new LinkedHashMap<>();
    /** Maps MouseButtonPacket button -> active hold count (> 0). */
    private final Map<Byte, Integer> heldMouseCounts = new LinkedHashMap<>();
    /** Active repeating scroll runnables keyed by ACTION_SCROLL_UP / ACTION_SCROLL_DOWN. */
    private final Map<Integer, Runnable> activeScrollRepeats = new HashMap<>();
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

                    @Override
                    public void sendMouseButtonDown(byte mouseButton) {
                        conn.sendMouseButtonDown(mouseButton);
                    }

                    @Override
                    public void sendMouseButtonUp(byte mouseButton) {
                        conn.sendMouseButtonUp(mouseButton);
                    }

                    @Override
                    public void sendMouseMove(short deltaX, short deltaY) {
                        conn.sendMouseMove(deltaX, deltaY);
                    }

                    @Override
                    public void sendMouseScroll(byte scrollClicks) {
                        conn.sendMouseScroll(scrollClicks);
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

    /** Sends a relative mouse movement delta to the host. */
    public synchronized void moveMouse(short deltaX, short deltaY) {
        if ((deltaX != 0 || deltaY != 0) && sink.isConnected()) {
            sink.sendMouseMove(deltaX, deltaY);
        }
    }

    /** Sends vertical mouse scroll clicks (+1 = up, -1 = down). */
    public synchronized void scrollMouse(byte scrollClicks) {
        if (scrollClicks != 0 && sink.isConnected()) {
            sink.sendMouseScroll(scrollClicks);
        }
    }

    /**
     * Presses a keyboard key, mouse button, or starts repeating a scroll action.
     * Safe to call multiple times for overlapping controls.
     */
    public synchronized void pressKey(int actionCode) {
        byte scrollDelta = SpecialKeyCatalog.toScrollDelta(actionCode);
        if (scrollDelta != 0) {
            startScrollRepeat(actionCode, scrollDelta);
            return;
        }
        byte mouseBtn = SpecialKeyCatalog.toMouseButtonPacket(actionCode);
        if (mouseBtn != 0) {
            Integer prevObj = heldMouseCounts.get(mouseBtn);
            int prev = prevObj != null ? prevObj : 0;
            heldMouseCounts.put(mouseBtn, prev + 1);
            if (prev == 0 && sink.isConnected()) {
                sink.sendMouseButtonDown(mouseBtn);
            }
            return;
        }

        Integer prevObj = heldCounts.get(actionCode);
        int prev = prevObj != null ? prevObj : 0;
        heldCounts.put(actionCode, prev + 1);
        if (prev == 0 && sink.isConnected()) {
            byte modifiers = computeModifiers(actionCode, true);
            sink.sendKeyboardInput(encodeVk(actionCode), KeyboardPacket.KEY_DOWN, modifiers, (byte) 0);
        }
    }

    /** Releases one hold on a keyboard key, mouse button, or stops a repeating scroll action. */
    public synchronized void releaseKey(int actionCode) {
        if (SpecialKeyCatalog.isScrollAction(actionCode)) {
            stopScrollRepeat(actionCode);
            return;
        }
        byte mouseBtn = SpecialKeyCatalog.toMouseButtonPacket(actionCode);
        if (mouseBtn != 0) {
            Integer prev = heldMouseCounts.get(mouseBtn);
            if (prev == null || prev <= 0) {
                return;
            }
            if (prev > 1) {
                heldMouseCounts.put(mouseBtn, prev - 1);
                return;
            }
            heldMouseCounts.remove(mouseBtn);
            if (sink.isConnected()) {
                sink.sendMouseButtonUp(mouseBtn);
            }
            return;
        }

        Integer prev = heldCounts.get(actionCode);
        if (prev == null || prev <= 0) {
            return;
        }
        if (prev > 1) {
            heldCounts.put(actionCode, prev - 1);
            return;
        }
        heldCounts.remove(actionCode);
        if (sink.isConnected()) {
            byte modifiers = computeModifiers(actionCode, false);
            sink.sendKeyboardInput(encodeVk(actionCode), KeyboardPacket.KEY_UP, modifiers, (byte) 0);
        }
    }

    /** Presses and automatically releases a key or mouse button, or sends one scroll click. */
    public synchronized void tapKey(int actionCode, long durationMs) {
        byte scrollDelta = SpecialKeyCatalog.toScrollDelta(actionCode);
        if (scrollDelta != 0) {
            scrollMouse(scrollDelta);
            return;
        }
        pressKey(actionCode);
        final Runnable[] ref = new Runnable[1];
        ref[0] = () -> {
            synchronized (SpecialKeysInputDispatcher.this) {
                pendingTapReleases.remove(ref[0]);
                releaseKey(actionCode);
            }
        };
        pendingTapReleases.add(ref[0]);
        scheduler.postDelayed(ref[0], Math.max(1L, durationMs));
    }

    public void tapKey(int actionCode) {
        tapKey(actionCode, DEFAULT_TAP_DURATION_MS);
    }

    private void startScrollRepeat(int actionCode, byte scrollDelta) {
        stopScrollRepeat(actionCode);
        scrollMouse(scrollDelta);
        final Runnable[] ref = new Runnable[1];
        ref[0] = () -> {
            synchronized (SpecialKeysInputDispatcher.this) {
                if (activeScrollRepeats.get(actionCode) != ref[0]) {
                    return;
                }
                scrollMouse(scrollDelta);
                scheduler.postDelayed(ref[0], SCROLL_REPEAT_INTERVAL_MS);
            }
        };
        activeScrollRepeats.put(actionCode, ref[0]);
        scheduler.postDelayed(ref[0], SCROLL_REPEAT_INTERVAL_MS);
    }

    private void stopScrollRepeat(int actionCode) {
        Runnable existing = activeScrollRepeats.remove(actionCode);
        if (existing != null) {
            scheduler.removeCallbacks(existing);
        }
    }

    /** Cancels all pending taps/scroll repeats and releases every currently held key & mouse button. */
    public synchronized void releaseAll() {
        for (Runnable r : new ArrayList<>(pendingTapReleases)) {
            scheduler.removeCallbacks(r);
        }
        pendingTapReleases.clear();

        for (Runnable r : new ArrayList<>(activeScrollRepeats.values())) {
            scheduler.removeCallbacks(r);
        }
        activeScrollRepeats.clear();

        if (!heldMouseCounts.isEmpty()) {
            List<Byte> buttons = new ArrayList<>(heldMouseCounts.keySet());
            heldMouseCounts.clear();
            for (int i = buttons.size() - 1; i >= 0; i--) {
                if (sink.isConnected()) {
                    sink.sendMouseButtonUp(buttons.get(i));
                }
            }
        }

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
        return !heldCounts.isEmpty() || !heldMouseCounts.isEmpty() || !activeScrollRepeats.isEmpty();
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
