package com.limelight.binding.input.special_keys;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SpecialKeyWheelGeometryTest {

    @Test
    public void deadZone_cancelsAtCenterAndStaysSmallRelativeToFace() {
        float faceR = 50f;
        float deadZone = SpecialKeyWheelView.computeDeadZoneRadius(faceR, 1.0f);
        assertTrue(deadZone >= 8f && deadZone <= faceR * 0.30f);

        // Points inside dead zone cancel (-1)
        assertEquals(-1, SpecialKeyWheelView.slotAtPoint(50f, 50f, 50f, 50f, deadZone, 4));
        assertEquals(-1, SpecialKeyWheelView.slotAtPoint(50f + deadZone * 0.5f, 50f, 50f, 50f, deadZone, 4));
    }

    @Test
    public void fourSlots_selectClockwiseFromTopInsideAndBeyondRim() {
        float cx = 60f;
        float cy = 60f;
        float deadZone = 14f;

        // Inside the wheel wedges
        assertEquals(0, SpecialKeyWheelView.slotAtPoint(60f, 30f, cx, cy, deadZone, 4));
        assertEquals(1, SpecialKeyWheelView.slotAtPoint(90f, 60f, cx, cy, deadZone, 4));
        assertEquals(2, SpecialKeyWheelView.slotAtPoint(60f, 90f, cx, cy, deadZone, 4));
        assertEquals(3, SpecialKeyWheelView.slotAtPoint(30f, 60f, cx, cy, deadZone, 4));

        // Dragging past the outer boundary still selects the matching slot
        assertEquals(0, SpecialKeyWheelView.slotAtPoint(60f, -40f, cx, cy, deadZone, 4));
        assertEquals(1, SpecialKeyWheelView.slotAtPoint(180f, 60f, cx, cy, deadZone, 4));
        assertEquals(2, SpecialKeyWheelView.slotAtPoint(60f, 200f, cx, cy, deadZone, 4));
        assertEquals(3, SpecialKeyWheelView.slotAtPoint(-50f, 60f, cx, cy, deadZone, 4));
    }

    @Test
    public void twoAndEightSlots_resolveEverySectorCleanly() {
        float cx = 100f;
        float cy = 100f;
        float deadZone = 20f;

        // 2 slots: top (0) and bottom (1)
        assertEquals(0, SpecialKeyWheelView.slotAtPoint(100f, 40f, cx, cy, deadZone, 2));
        assertEquals(1, SpecialKeyWheelView.slotAtPoint(100f, 160f, cx, cy, deadZone, 2));

        // 8 slots: every 45° clockwise from 12 o'clock
        for (int i = 0; i < 8; i++) {
            double rad = Math.toRadians(i * 45.0);
            float x = cx + (float) Math.sin(rad) * 60f;
            float y = cy - (float) Math.cos(rad) * 60f;
            assertEquals("Slot " + i, i, SpecialKeyWheelView.slotAtPoint(x, y, cx, cy, deadZone, 8));
        }
    }

    @Test
    public void fewerThanTwoSlots_returnsCancel() {
        assertEquals(-1, SpecialKeyWheelView.slotAtPoint(100f, 20f, 100f, 100f, 15f, 1));
        assertEquals(-1, SpecialKeyWheelView.slotAtPoint(100f, 20f, 100f, 100f, 15f, 0));
    }
}
