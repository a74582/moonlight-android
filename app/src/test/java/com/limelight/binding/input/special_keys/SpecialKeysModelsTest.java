package com.limelight.binding.input.special_keys;

import com.limelight.binding.input.special_keys.SpecialKeysModels.ControlElement;
import com.limelight.binding.input.special_keys.SpecialKeysModels.PixelBounds;
import com.limelight.binding.input.special_keys.SpecialKeysModels.WheelSlot;
import com.limelight.utils.KeyMapper;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SpecialKeysModelsTest {

    @Test
    public void toPixelBounds_clampsInsideContainerAcrossOrientations() {
        ControlElement cornerKey = ControlElement.createKey(KeyMapper.VK_ESCAPE, "ESC", 0.0f, 0.0f);
        cornerKey.centerX = 0.0f;
        cornerKey.centerY = 0.0f;

        PixelBounds landscape = cornerKey.toPixelBounds(2400, 1080);
        assertTrue(landscape.left >= 0);
        assertTrue(landscape.top >= 0);
        assertTrue(landscape.left + landscape.width <= 2400);
        assertTrue(landscape.top + landscape.height <= 1080);

        cornerKey.centerX = 1.0f;
        cornerKey.centerY = 1.0f;
        PixelBounds portrait = cornerKey.toPixelBounds(1080, 2400);
        assertTrue(portrait.left >= 0);
        assertTrue(portrait.top >= 0);
        assertTrue(portrait.left + portrait.width <= 1080);
        assertTrue(portrait.top + portrait.height <= 2400);
    }

    @Test
    public void updateFromPixelBounds_roundTripsNormalizedGeometry() {
        ControlElement key = ControlElement.createKey(KeyMapper.VK_SPACE, "SPACE", 0.5f, 0.5f);
        int cw = 2000;
        int ch = 1000;

        PixelBounds before = key.toPixelBounds(cw, ch);
        key.updateFromPixelBounds(before.left + 120, before.top - 80, before.width, before.height, cw, ch);
        PixelBounds after = key.toPixelBounds(cw, ch);

        assertEquals(before.left + 120, after.left, 2);
        assertEquals(before.top - 80, after.top, 2);
        assertEquals(before.width, after.width, 2);
        assertEquals(before.height, after.height, 2);
    }

    @Test
    public void restoreNaturalAspectRatio_restoresSquareWheelAndWideKey() {
        ControlElement wheel = ControlElement.createWheel(
                Arrays.asList(new WheelSlot("1", KeyMapper.VK_1), new WheelSlot("2", KeyMapper.VK_2)),
                0.5f, 0.5f);
        wheel.widthRel = 0.30f;
        wheel.heightRel = 0.12f;
        wheel.restoreNaturalAspectRatio();
        assertEquals(1.0f, wheel.widthRel / wheel.heightRel, 0.02f);

        ControlElement space = ControlElement.createKey(KeyMapper.VK_SPACE, "SPACE", 0.5f, 0.5f);
        float expectedRatio = space.naturalAspectRatio();
        assertTrue(expectedRatio > 2.0f);
        space.widthRel = 0.15f;
        space.heightRel = 0.15f;
        space.restoreNaturalAspectRatio();
        assertEquals(expectedRatio, space.widthRel / space.heightRel, 0.05f);
    }
}
