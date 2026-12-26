package info.ata4.bspsrc.decompiler.modules.entity;

import info.ata4.bspsrc.lib.vector.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AreaportalWindowTest {

    @Test
    void onlyTheWindowKeepsOriginAndAngles() {
        assertTrue(EntitySource.writesAreaportalTransform("func_areaportalwindow"));
        assertFalse(EntitySource.writesAreaportalTransform("func_areaportal"));
        assertFalse(EntitySource.writesAreaportalTransform("func_occluder"));
        assertFalse(EntitySource.writesAreaportalTransform("func_brush"));
    }

    @Test
    void rotfixDoesNotBakeTheBrushAWindowTargets() {
        assertFalse(EntitySource.bakeBrushRotation(true, 35, true));
        assertFalse(EntitySource.skipBakedAnglesKey(true, 35, true));
        assertTrue(EntitySource.bakeBrushRotation(true, 35, false));
        assertTrue(EntitySource.skipBakedAnglesKey(true, 35, false));
        assertFalse(EntitySource.bakeBrushRotation(true, -1, false));
        assertFalse(EntitySource.skipBakedAnglesKey(true, -1, false));
        assertFalse(EntitySource.bakeBrushRotation(false, 35, false));
        assertFalse(EntitySource.skipBakedAnglesKey(false, 35, false));
    }

    @Test
    void windowBrushShiftsOnlyForItsOwnNonZeroOrigin() {
        assertNull(EntitySource.areaportalBrushOrigin("func_areaportal", new Vector3f(-656, 0, -128)));
        assertNull(EntitySource.areaportalBrushOrigin("func_brush", new Vector3f(-657.5f, 0, -64)));
        assertNull(EntitySource.areaportalBrushOrigin("func_areaportalwindow", null));
        assertNull(EntitySource.areaportalBrushOrigin("func_areaportalwindow", new Vector3f(0, 0, 0)));
        var shifted = EntitySource.areaportalBrushOrigin("func_areaportalwindow", new Vector3f(-656, 0, -128));
        assertEquals(-656, shifted.x(), 0);
        assertEquals(0, shifted.y(), 0);
        assertEquals(-128, shifted.z(), 0);
    }
}
