package com.limelight.binding.input.special_keys;

import org.junit.Test;

import static com.limelight.binding.input.special_keys.SpecialKeyJoystickView.DIR_DOWN;
import static com.limelight.binding.input.special_keys.SpecialKeyJoystickView.DIR_LEFT;
import static com.limelight.binding.input.special_keys.SpecialKeyJoystickView.DIR_RIGHT;
import static com.limelight.binding.input.special_keys.SpecialKeyJoystickView.DIR_UP;
import static org.junit.Assert.assertEquals;

public class SpecialKeyDirectionTest {

    @Test
    public void insideDeadZone_returnsZero() {
        assertEquals(0, SpecialKeyJoystickView.computeDirectionMask(0f, 0f, 100f));
        assertEquals(0, SpecialKeyJoystickView.computeDirectionMask(10f, -10f, 100f));
        assertEquals(0, SpecialKeyJoystickView.computeDirectionMask(20f, 0f, 100f));
    }

    @Test
    public void cardinals_resolveCleanly() {
        assertEquals(DIR_UP, SpecialKeyJoystickView.computeDirectionMask(0f, -80f, 100f));
        assertEquals(DIR_RIGHT, SpecialKeyJoystickView.computeDirectionMask(80f, 0f, 100f));
        assertEquals(DIR_DOWN, SpecialKeyJoystickView.computeDirectionMask(0f, 80f, 100f));
        assertEquals(DIR_LEFT, SpecialKeyJoystickView.computeDirectionMask(-80f, 0f, 100f));
    }

    @Test
    public void diagonals_resolveBothAxesSimultaneously() {
        assertEquals(DIR_UP | DIR_RIGHT, SpecialKeyJoystickView.computeDirectionMask(60f, -60f, 100f));
        assertEquals(DIR_RIGHT | DIR_DOWN, SpecialKeyJoystickView.computeDirectionMask(60f, 60f, 100f));
        assertEquals(DIR_DOWN | DIR_LEFT, SpecialKeyJoystickView.computeDirectionMask(-60f, 60f, 100f));
        assertEquals(DIR_LEFT | DIR_UP, SpecialKeyJoystickView.computeDirectionMask(-60f, -60f, 100f));
    }

    @Test
    public void clampSpawnOrigin_spawnsAtTapInsideZoneAndClampsNearEdges() {
        // Middle of a 600px zone with 100px stick radius: spawns at exact touch point
        assertEquals(320f, SpecialKeyJoystickView.clampSpawnOrigin(320f, 600f, 100f), 0.01f);
        // Near left/top edge: clamped to margin so stick ring stays unclipped
        assertEquals(100f, SpecialKeyJoystickView.clampSpawnOrigin(15f, 600f, 100f), 0.01f);
        // Near right/bottom edge: clamped to span - margin
        assertEquals(500f, SpecialKeyJoystickView.clampSpawnOrigin(585f, 600f, 100f), 0.01f);
        // Very narrow zone smaller than 2*margin: centers cleanly
        assertEquals(80f, SpecialKeyJoystickView.clampSpawnOrigin(20f, 160f, 100f), 0.01f);
    }
}
