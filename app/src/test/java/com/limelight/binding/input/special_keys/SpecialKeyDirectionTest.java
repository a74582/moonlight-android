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
}
