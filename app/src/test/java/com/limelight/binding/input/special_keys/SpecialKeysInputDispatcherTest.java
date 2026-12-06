package com.limelight.binding.input.special_keys;

import com.limelight.nvstream.input.KeyboardPacket;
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
        // Shift down does not include itself
        assertEquals(0, events.get(0).modifiers);
        // Tab down and up both carry MODIFIER_SHIFT
        assertEquals(KeyboardPacket.MODIFIER_SHIFT, events.get(1).modifiers);
        assertEquals(KeyboardPacket.MODIFIER_SHIFT, events.get(2).modifiers);
        // Shift up has no remaining modifiers
        assertEquals(0, events.get(3).modifiers);
    }

    @Test
    public void tapKey_schedulesReleaseAndReleaseAllCancelsWithoutStuckKeys() {
        dispatcher.pressKey(KeyMapper.VK_LCONTROL);
        dispatcher.tapKey(KeyMapper.VK_C, 50L);

        assertEquals(2, events.size());
        assertEquals(1, scheduled.size());
        assertTrue(dispatcher.hasHeldKeys());

        // releaseAll should cancel pending tap runnable and release C before Ctrl
        dispatcher.releaseAll();

        assertTrue(scheduled.isEmpty());
        assertFalse(dispatcher.hasHeldKeys());
        assertEquals(4, events.size());
        // Non-modifier C released before modifier Ctrl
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
}
