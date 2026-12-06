package com.limelight.binding.input.special_keys;

import com.limelight.binding.input.special_keys.SpecialKeysModels.ControlElement;
import com.limelight.binding.input.special_keys.SpecialKeysModels.SpecialKeysLayout;
import com.limelight.binding.input.special_keys.SpecialKeysModels.WheelSlot;
import com.limelight.utils.KeyMapper;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class SpecialKeysRepositoryTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void firstLaunch_createsStarterLayoutAndPersists() throws Exception {
        File storage = new File(tempFolder.newFolder(), "layouts.json");
        SpecialKeysRepository repo = new SpecialKeysRepository(storage);

        assertTrue(storage.exists());
        List<SpecialKeysLayout> layouts = repo.getLayouts();
        assertEquals(1, layouts.size());

        SpecialKeysLayout active = repo.getActiveLayout();
        assertEquals("Default", active.name);
        assertFalse(active.elements.isEmpty());

        boolean hasWheel = false;
        for (ControlElement e : active.elements) {
            if (e.isWheel()) {
                hasWheel = true;
                assertTrue(e.slots != null && e.slots.size() >= SpecialKeysModels.WHEEL_MIN_SLOTS);
            }
        }
        assertTrue("Starter layout should include a radial wheel", hasWheel);
    }

    @Test
    public void unlimitedLayouts_createDuplicateRenameDeleteAndReload() throws Exception {
        File storage = new File(tempFolder.newFolder(), "layouts.json");
        SpecialKeysRepository repo = new SpecialKeysRepository(storage);

        // Create multiple named layouts (beyond the old 4-slot limit)
        SpecialKeysLayout mmorpg = repo.createLayout("MMO Bar");
        mmorpg.elements.add(ControlElement.createKey(KeyMapper.VK_1, "1", 0.2f, 0.8f));
        mmorpg.elements.add(ControlElement.createWheel(
                Arrays.asList(
                        new WheelSlot("Q", KeyMapper.VK_Q),
                        new WheelSlot("E", KeyMapper.VK_E),
                        new WheelSlot("R", KeyMapper.VK_R)),
                0.8f, 0.5f));
        repo.saveLayout(mmorpg);

        SpecialKeysLayout rts = repo.createLayout("RTS");
        SpecialKeysLayout fps = repo.createLayout("FPS");
        SpecialKeysLayout sim = repo.createLayout("Flight Sim");
        SpecialKeysLayout dup = repo.duplicateLayout(mmorpg.id, "MMO Copy");

        assertEquals(6, repo.getLayouts().size());
        assertEquals(dup.id, repo.getActiveLayout().id);
        assertEquals(2, dup.elements.size());
        assertNotEquals(mmorpg.elements.get(0).id, dup.elements.get(0).id);

        // Rename
        repo.renameLayout(fps.id, "Arena FPS");
        assertEquals("Arena FPS", repo.setActiveLayout(fps.id).name);

        // Reload from disk in a fresh repository instance
        SpecialKeysRepository reloaded = new SpecialKeysRepository(storage);
        assertEquals(6, reloaded.getLayouts().size());
        assertEquals(fps.id, reloaded.getActiveLayout().id);
        assertEquals("Arena FPS", reloaded.getActiveLayout().name);

        // Delete active layout falls back cleanly
        SpecialKeysLayout fallback = reloaded.deleteLayout(fps.id);
        assertNotNull(fallback);
        assertEquals(5, reloaded.getLayouts().size());
        assertNotEquals(fps.id, fallback.id);

        // Deleting down to the last layout resets it to a fresh starter instead of leaving 0 layouts
        reloaded.deleteLayout(mmorpg.id);
        reloaded.deleteLayout(rts.id);
        reloaded.deleteLayout(sim.id);
        reloaded.deleteLayout(dup.id);
        assertEquals(1, reloaded.getLayouts().size());

        String lastId = reloaded.getActiveLayout().id;
        SpecialKeysLayout afterDeletingLast = reloaded.deleteLayout(lastId);
        assertEquals(1, reloaded.getLayouts().size());
        assertNotNull(afterDeletingLast);
        assertFalse(afterDeletingLast.elements.isEmpty());
    }

    @Test
    public void exportAndImportJson_roundTripsLayoutAsNewCopy() throws Exception {
        File storage = new File(tempFolder.newFolder(), "layouts.json");
        SpecialKeysRepository repo = new SpecialKeysRepository(storage);

        SpecialKeysLayout custom = repo.createLayout("Boss Fight");
        ControlElement shift = ControlElement.createKey(KeyMapper.VK_LSHIFT, "Sprint", 0.15f, 0.7f);
        shift.behavior = SpecialKeysModels.BEHAVIOR_TOGGLE;
        shift.accentColor = 0xFF34D399;
        custom.elements.add(shift);
        repo.saveLayout(custom);

        String json = repo.exportLayoutJson(custom.id);
        assertNotNull(json);

        SpecialKeysLayout imported = repo.importLayoutJson(json);
        assertNotEquals(custom.id, imported.id);
        assertEquals("Boss Fight 2", imported.name);
        assertEquals(1, imported.elements.size());
        assertEquals("Sprint", imported.elements.get(0).label);
        assertEquals(SpecialKeysModels.BEHAVIOR_TOGGLE, imported.elements.get(0).behavior);
        assertEquals(0xFF34D399, imported.elements.get(0).accentColor);
    }

    @Test(expected = IllegalArgumentException.class)
    public void importInvalidJson_throwsIllegalArgumentException() throws Exception {
        File storage = new File(tempFolder.newFolder(), "layouts.json");
        SpecialKeysRepository repo = new SpecialKeysRepository(storage);
        repo.importLayoutJson("{}");
    }

    @Test
    public void opacityPercent_fallsBackUntilSetThenPersistsAcrossReload() throws Exception {
        File storage = new File(tempFolder.newFolder(), "layouts.json");
        SpecialKeysRepository repo = new SpecialKeysRepository(storage);

        assertEquals(65, repo.getOpacityPercent(65));

        repo.setOpacityPercent(35);
        assertEquals(35, repo.getOpacityPercent(80));

        // Clamps to valid range [10..100]
        repo.setOpacityPercent(2);
        assertEquals(SpecialKeysModels.MIN_OPACITY_PERCENT, repo.getOpacityPercent(80));
        repo.setOpacityPercent(250);
        assertEquals(SpecialKeysModels.MAX_OPACITY_PERCENT, repo.getOpacityPercent(80));

        repo.setOpacityPercent(42);
        SpecialKeysRepository reloaded = new SpecialKeysRepository(storage);
        assertEquals(42, reloaded.getOpacityPercent(80));
    }

    @Test
    public void phase2Controls_touchpadJoystickDpadAndMouseButtonsRoundTrip() throws Exception {
        File storage = new File(tempFolder.newFolder(), "layouts.json");
        SpecialKeysRepository repo = new SpecialKeysRepository(storage);

        SpecialKeysLayout layout = repo.createLayout("Shooter Controls");
        ControlElement touchpad = ControlElement.createTouchpad(0.75f, 0.55f);
        touchpad.sensitivity = 1.8f;
        touchpad.tapToClick = false;
        layout.elements.add(touchpad);

        ControlElement joystick = ControlElement.createJoystick(SpecialKeysModels.BINDING_ARROWS, true, 0.2f, 0.7f);
        layout.elements.add(joystick);

        ControlElement dpad = ControlElement.createDpad(SpecialKeysModels.BINDING_WASD, 0.3f, 0.3f);
        layout.elements.add(dpad);

        ControlElement rmb = ControlElement.createKey(SpecialKeyCatalog.ACTION_MOUSE_RIGHT, "ADS", 0.85f, 0.25f);
        rmb.behavior = SpecialKeysModels.BEHAVIOR_TOGGLE;
        layout.elements.add(rmb);

        repo.saveLayout(layout);

        SpecialKeysRepository reloaded = new SpecialKeysRepository(storage);
        SpecialKeysLayout active = reloaded.getActiveLayout();
        assertEquals(4, active.elements.size());

        ControlElement rTouchpad = active.elements.get(0);
        assertTrue(rTouchpad.isTouchpad());
        assertEquals(1.8f, rTouchpad.sensitivity, 0.01f);
        assertFalse(rTouchpad.tapToClick);

        ControlElement rJoystick = active.elements.get(1);
        assertTrue(rJoystick.isJoystick());
        assertEquals(SpecialKeysModels.BINDING_ARROWS, rJoystick.binding);
        assertTrue(rJoystick.floating);

        ControlElement rDpad = active.elements.get(2);
        assertTrue(rDpad.isDpad());
        assertEquals(SpecialKeysModels.BINDING_WASD, rDpad.binding);

        ControlElement rRmb = active.elements.get(3);
        assertTrue(rRmb.isKey());
        assertEquals(SpecialKeyCatalog.ACTION_MOUSE_RIGHT, rRmb.vkCode);
        assertEquals(SpecialKeysModels.BEHAVIOR_TOGGLE, rRmb.behavior);
    }

    @Test
    public void floatingJoystickZone_roundTripsAndSupportsFullHeightRange() throws Exception {
        File storage = new File(tempFolder.newFolder(), "layouts.json");
        SpecialKeysRepository repo = new SpecialKeysRepository(storage);

        SpecialKeysLayout layout = repo.createLayout("Mobile Action");
        ControlElement zone = ControlElement.createFloatingJoystick(SpecialKeysModels.BINDING_ARROWS, 0.25f, 0.5f);
        zone.stickSizeRel = 0.34f;
        zone.updateFromPixelBounds(0, 0, 1200, 1080, 2400, 1080);
        layout.elements.add(zone);
        repo.saveLayout(layout);

        SpecialKeysRepository reloaded = new SpecialKeysRepository(storage);
        ControlElement loaded = reloaded.getActiveLayout().elements.get(0);
        assertTrue(loaded.isFloatingJoystick());
        assertTrue(loaded.isZone());
        assertEquals(SpecialKeysModels.BINDING_ARROWS, loaded.binding);
        assertEquals(0.34f, loaded.stickSizeRel, 0.01f);

        SpecialKeysModels.PixelBounds bounds = loaded.toPixelBounds(2400, 1080);
        assertEquals(1200, bounds.width);
        assertEquals(1080, bounds.height);
    }
}
