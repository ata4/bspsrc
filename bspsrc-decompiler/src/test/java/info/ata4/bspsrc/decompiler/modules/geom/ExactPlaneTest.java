package info.ata4.bspsrc.decompiler.modules.geom;

import info.ata4.bspsrc.lib.struct.DPlane;
import info.ata4.bspsrc.lib.vector.Vector3d;
import info.ata4.bspsrc.lib.vector.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExactPlaneTest {

    private static DPlane plane(float x, float y, float z, float dist) {
        DPlane p = new DPlane();
        p.normal = new Vector3f(x, y, z);
        p.dist = dist;
        return p;
    }

    @Test
    void pointsOnThePlaneAreExact() {
        DPlane p = plane(0, 0, 1, 64);
        Vector3d a = new Vector3d(0, 0, 64);
        Vector3d b = new Vector3d(0, 128, 64);
        Vector3d c = new Vector3d(128, 0, 64);
        // (a - b) × (c - b) points down for this order, so use the order that gives +z.
        assertTrue(HammerPlane.matchesWrittenExactly(c, b, a, p, null, 8)
                || HammerPlane.matchesWrittenExactly(a, b, c, p, null, 8));
    }

    /** A plane 0.005 units away is inside the vbsp epsilon but is not the stored plane. */
    @Test
    void nearPlaneIsLooseButNotExact() {
        DPlane p = plane(0, 0, 1, 64.005f);
        Vector3d a = new Vector3d(0, 0, 64);
        Vector3d b = new Vector3d(0, 128, 64);
        Vector3d c = new Vector3d(128, 0, 64);
        Vector3d[] order = HammerPlane.matchesWritten(c, b, a, p, null, 8)
                ? new Vector3d[] {c, b, a} : new Vector3d[] {a, b, c};
        assertTrue(HammerPlane.matchesWritten(order[0], order[1], order[2], p, null, 8));
        assertFalse(HammerPlane.matchesWrittenExactly(order[0], order[1], order[2], p, null, 8));
    }

    /** 0.001 is inside the old fixed 2e-3 slack and outside two ulps of 64. */
    @Test
    void oneThousandthIsLooseButNotExact() {
        DPlane p = plane(0, 0, 1, 64.001f);
        Vector3d a = new Vector3d(0, 0, 64);
        Vector3d b = new Vector3d(0, 128, 64);
        Vector3d c = new Vector3d(128, 0, 64);
        Vector3d[] order = HammerPlane.matchesWritten(c, b, a, p, null, 8)
                ? new Vector3d[] {c, b, a} : new Vector3d[] {a, b, c};
        assertTrue(HammerPlane.matchesWritten(order[0], order[1], order[2], p, null, 8));
        assertFalse(HammerPlane.matchesWrittenExactly(order[0], order[1], order[2], p, null, 8));
    }
}
