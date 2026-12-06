package info.ata4.bspsrc.decompiler.modules.geom;

import info.ata4.bspsrc.lib.struct.DPlane;
import info.ata4.bspsrc.lib.vector.Vector3d;
import info.ata4.bspsrc.lib.vector.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RotatedGatePlaneTest {

    private static DPlane plane(float x, float y, float z, float dist) {
        var p = new DPlane();
        p.normal = new Vector3f(x, y, z);
        p.dist = dist;
        return p;
    }

    @Test
    void yawFlipReversesNormalAndKeepsDistance() {
        DPlane r = BrushSource.rotatePlane(plane(1, 0, 0, 8), new Vector3d(0, 180, 0));
        assertEquals(-1f, r.normal.x(), 1e-5f);
        assertEquals(0f, r.normal.y(), 1e-5f);
        assertEquals(8f, r.dist, 0f);
    }

    /**
     * The gate must reject a triple whose written normal is the unrotated
     * stored normal when the entity is rotated, and accept the oriented one.
     */
    @Test
    void gateUsesRotatedPlane() {
        DPlane stored = plane(1, 0, 0, 8);
        DPlane gate = BrushSource.rotatePlane(stored, new Vector3d(0, 180, 0));
        // Face x = -8 in world space, normal -x: (p0-p1) x (p2-p1) points to -x.
        Vector3d a = new Vector3d(-8, 0, 16);
        Vector3d b = new Vector3d(-8, 0, 0);
        Vector3d c = new Vector3d(-8, 16, 0);
        assertTrue(HammerPlane.matchesWritten(a, b, c, gate, null, 8));
        // Reversed order faces +x (dist -8) and must not pass.
        assertFalse(HammerPlane.matchesWritten(c, b, a, gate, null, 8));
    }
}
