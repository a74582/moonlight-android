package com.limelight.binding.input.special_keys;

import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.utils.KeyMapper;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SpecialKeysInputDispatcherTest {

    private static final class RecordedEvent {
        final short keyCode;
        final byte direction;
        final byte modifiers;
        final byte flags;

        RecordedEvent(short keyCode, byte direction, byte modifiers, byte flags) {
            this.keyCode = keyCode;
            this.direction = direction;
            this.modifiers = modifiers;
            this.flags = flags;
        }
    }

    private final List<RecordedEvent> events = new ArrayList<>();
    private final List<String> mouseEvents = new ArrayList<>();
    private final List<Runnable> scheduled = new ArrayList<>();
    private boolean connected = true;
    private SpecialKeysInputDispatcher dispatcher;

    @Before
    public void setUp() {
        SpecialKeysInputDispatcher.KeySink sink = new SpecialKeysInputDispatcher.KeySink() {
            @Override
            public boolean isConnected() {
                return connected;
            }

            @Override
            public void sendKeyboardInput(short keyCode, byte direction, byte modifiers, byte flags) {
                events.add(new RecordedEvent(keyCode, direction, modifiers, flags));
            }

            @Override
            public void sendMouseButtonDown(byte mouseButton) {
                mouseEvents.add("DOWN:" + mouseButton);
            }

            @Override
            public void sendMouseButtonUp(byte mouseButton) {
                mouseEvents.add("UP:" + mouseButton);
            }

            @Override
            public void sendMouseMove(short deltaX, short deltaY) {
                mouseEvents.add("MOVE:" + deltaX + "," + deltaY);
            }

            @Override
            public void sendMouseScroll(byte scrollClicks) {
                mouseEvents.add("SCROLL:" + scrollClicks);
            }
        };
        SpecialKeysInputDispatcher.Scheduler scheduler = new SpecialKeysInputDispatcher.Scheduler() {
            @Override
            public void postDelayed(Runnable runnable, long delayMs) {
                scheduled.add(runnable);
            }

            @Override
            public void removeCallbacks(Runnable runnable) {
                scheduled.remove(runnable);
            }
        };
        dispatcher = new SpecialKeysInputDispatcher(sink, scheduler);
    }

    @Test
    public void refCountedPressAndRelease_sendsSingleDownAndSingleUp() {
        dispatcher.pressKey(KeyMapper.VK_E);
        dispatcher.pressKey(KeyMapper.VK_E);
        assertEquals(1, events.size());
        assertEquals(KeyboardPacket.KEY_DOWN, events.get(0).direction);
        assertEquals((short) (0x8000 | KeyMapper.VK_E), events.get(0).keyCode);

        dispatcher.releaseKey(KeyMapper.VK_E);
        assertEquals(1, events.size());
        assertTrue(dispatcher.hasHeldKeys());

        dispatcher.releaseKey(KeyMapper.VK_E);
        assertEquals(2, events.size());
        assertEquals(KeyboardPacket.KEY_UP, events.get(1).direction);
        assertFalse(dispatcher.hasHeldKeys());
    }

    @Test
    public void modifierState_propagatesToSubsequentKeys() {
        dispatcher.pressKey(KeyMapper.VK_LSHIFT);
        dispatcher.pressKey(KeyMapper.VK_TAB);
        dispatcher.releaseKey(KeyMapper.VK_TAB);
        dispatcher.releaseKey(KeyMapper.VK_LSHIFT);

        assertEquals(4, events.size());
        assertEquals(0, events.get(0).modifiers);
        assertEquals(KeyboardPacket.MODIFIER_SHIFT, events.get(1).modifiers);
        assertEquals(KeyboardPacket.MODIFIER_SHIFT, events.get(2).modifiers);
        assertEquals(0, events.get(3).modifiers);
    }

    @Test
    public void tapKey_schedulesReleaseAndReleaseAllCancelsWithoutStuckKeys() {
        dispatcher.pressKey(KeyMapper.VK_LCONTROL);
        dispatcher.tapKey(KeyMapper.VK_C, 50L);

        assertEquals(2, events.size());
        assertEquals(1, scheduled.size());
        assertTrue(dispatcher.hasHeldKeys());

        dispatcher.releaseAll();

        assertTrue(scheduled.isEmpty());
        assertFalse(dispatcher.hasHeldKeys());
        assertEquals(4, events.size());
        assertEquals((short) (0x8000 | KeyMapper.VK_C), events.get(2).keyCode);
        assertEquals(KeyboardPacket.KEY_UP, events.get(2).direction);
        assertEquals(KeyboardPacket.MODIFIER_CTRL, events.get(2).modifiers);

        assertEquals((short) (0x8000 | KeyMapper.VK_LCONTROL), events.get(3).keyCode);
        assertEquals(KeyboardPacket.KEY_UP, events.get(3).direction);
        assertEquals(0, events.get(3).modifiers);
    }

    @Test
    public void tapKey_scheduledRunnableReleasesCleanly() {
        dispatcher.tapKey(KeyMapper.VK_F5, 40L);
        assertEquals(1, events.size());
        assertEquals(1, scheduled.size());

        Runnable r = scheduled.remove(0);
        r.run();

        assertEquals(2, events.size());
        assertEquals(KeyboardPacket.KEY_UP, events.get(1).direction);
        assertFalse(dispatcher.hasHeldKeys());
    }

    @Test
    public void mouseButtons_refCountedAndReleasedByReleaseAll() {
        dispatcher.pressKey(SpecialKeyCatalog.ACTION_MOUSE_LEFT);
        dispatcher.pressKey(SpecialKeyCatalog.ACTION_MOUSE_LEFT);
        dispatcher.pressKey(SpecialKeyCatalog.ACTION_MOUSE_RIGHT);

        assertEquals(2, mouseEvents.size());
        assertEquals("DOWN:" + MouseButtonPacket.BUTTON_LEFT, mouseEvents.get(0));
        assertEquals("DOWN:" + MouseButtonPacket.BUTTON_RIGHT, mouseEvents.get(1));
        assertTrue(dispatcher.hasHeldKeys());

        dispatcher.releaseKey(SpecialKeyCatalog.ACTION_MOUSE_LEFT);
        assertEquals(2, mouseEvents.size()); // still held once

        dispatcher.releaseAll();
        assertFalse(dispatcher.hasHeldKeys());
        assertEquals(4, mouseEvents.size());
        assertEquals("UP:" + MouseButtonPacket.BUTTON_RIGHT, mouseEvents.get(2));
        assertEquals("UP:" + MouseButtonPacket.BUTTON_LEFT, mouseEvents.get(3));
    }

    @Test
    public void scrollAndMove_dispatchCleanlyAndCancelRepeats() {
        dispatcher.moveMouse((short) 12, (short) -8);
        dispatcher.tapKey(SpecialKeyCatalog.ACTION_SCROLL_UP);
        assertEquals("MOVE:12,-8", mouseEvents.get(0));
        assertEquals("SCROLL:1", mouseEvents.get(1));
        assertTrue(scheduled.isEmpty());

        // Holding scroll sends immediately and schedules repeat
        dispatcher.pressKey(SpecialKeyCatalog.ACTION_SCROLL_DOWN);
        assertEquals("SCROLL:-1", mouseEvents.get(2));
        assertEquals(1, scheduled.size());
        assertTrue(dispatcher.hasHeldKeys());

        // Running scheduled repeat fires another click
        Runnable tick = scheduled.remove(0);
        tick.run();
        assertEquals("SCROLL:-1", mouseEvents.get(3));
        assertEquals(1, scheduled.size());

        // Release stops repeats
        dispatcher.releaseKey(SpecialKeyCatalog.ACTION_SCROLL_DOWN);
        assertTrue(scheduled.isEmpty());
        assertFalse(dispatcher.hasHeldKeys());
    }
}
