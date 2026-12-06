package info.ata4.bspsrc.decompiler.modules.geom;

import info.ata4.bspsrc.lib.struct.DPlane;
import info.ata4.bspsrc.lib.vector.Vector3d;
import info.ata4.bspsrc.lib.vector.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VbspPlaneTableTest {

    private static HammerPlane.Snap axial(float dist) {
        return new HammerPlane.Snap(new Vector3d(0, 0, 1), dist);
    }

    private static DPlane plane(float x, float y, float z, float dist) {
        DPlane stored = new DPlane();
        stored.normal = new Vector3f(x, y, z);
        stored.dist = dist;
        return stored;
    }

    @Test
    void queryInsideEpsilonReturnsTheEarlierPlane() {
        VbspPlaneTable table = new VbspPlaneTable();
        float base = 100.4f;
        table.insert(axial(base));

        HammerPlane.Snap found = table.find(axial(base + 0.009f));

        assertNotNull(found);
        assertEquals(base, (float) found.dist(), 0f);
    }

    @Test
    void distanceAtTheEpsilonDoesNotMatch() {
        VbspPlaneTable table = new VbspPlaneTable();
        float base = 100.4f;
        table.insert(axial(base));

        assertNull(table.find(axial(base + 0.01f)));
        assertNull(table.find(axial(base + 0.02f)));
    }

    @Test
    void neighborBucketWinsOverANewerPlaneInTheQueryBucket() {
        VbspPlaneTable table = new VbspPlaneTable();
        // SnapPlane would round 7.995 to 8. Stored unsnapped, its bucket is
        // (int) 7.995 / 8 == 0 while 8 is bucket 1. The query searches bucket 0 first.
        table.insertUnsnapped(axial(7.995f));
        table.insertUnsnapped(axial(8f));

        HammerPlane.Snap found = table.find(axial(8f));

        assertNotNull(found);
        assertEquals(7.995f, (float) found.dist(), 0f);
    }

    @Test
    void oppositeNormalDoesNotMatchTheOriginal() {
        VbspPlaneTable table = new VbspPlaneTable();
        float base = 100.4f;
        table.insert(axial(base));

        assertNull(table.find(new HammerPlane.Snap(new Vector3d(0, 0, -1), base)));
        HammerPlane.Snap opposite = table.find(new HammerPlane.Snap(new Vector3d(0, 0, -1), -base));
        assertNotNull(opposite);
        assertEquals(-1f, (float) opposite.normal().z(), 0f);
        assertEquals(-base, (float) opposite.dist(), 0f);
    }

    @Test
    void insertingAMatchDoesNotChangeTheWinner() {
        VbspPlaneTable table = new VbspPlaneTable();
        float base = 100.4f;
        table.insert(axial(base));
        table.insert(axial(base + 0.005f));

        HammerPlane.Snap found = table.find(axial(base + 0.005f));

        assertNotNull(found);
        assertEquals(base, (float) found.dist(), 0f);
    }

    @Test
    void restoreDropsPlanesInsertedAfterTheSnapshot() {
        VbspPlaneTable table = new VbspPlaneTable();
        table.insert(axial(100.4f));
        VbspPlaneTable.Snapshot saved = table.snapshot();
        table.insert(axial(200.4f));

        table.restore(saved);

        assertNotNull(table.find(axial(100.4f)));
        assertNull(table.find(axial(200.4f)));
    }

    @Test
    void shiftedFollowerResolvesToTheFirstSide() {
        Vector3d origin = new Vector3d(0, 0, 400);
        Vector3d a = new Vector3d(0, 0, 1000.4);
        Vector3d b = new Vector3d(0, 64, 1000.4);
        Vector3d c = new Vector3d(64, 0, 1000.4);
        // (a - b) × (c - b) points up.
        HammerPlane.Snap world = HammerPlane.worldSnap(a, b, c, 8);
        assertNotNull(world);
        assertTrue((float) world.normal().z() > 0f, world.toString());
        HammerPlane.Snap model = HammerPlane.shiftOrigin(world, origin);
        assertNotNull(model);

        Vector3d a2 = new Vector3d(0, 0, 1000.406);
        Vector3d b2 = new Vector3d(0, 64, 1000.406);
        Vector3d c2 = new Vector3d(64, 0, 1000.406);
        HammerPlane.Snap world2 = HammerPlane.worldSnap(a2, b2, c2, 8);
        assertNotNull(world2);
        HammerPlane.Snap model2 = HammerPlane.shiftOrigin(world2, origin);
        DPlane stored = plane(
                (float) model.normal().x(), (float) model.normal().y(), (float) model.normal().z(),
                (float) model.dist());
        assertFalse(HammerPlane.sameExact(model2, stored), model2 + " vs " + stored.dist);

        VbspPlaneTable table = new VbspPlaneTable();
        table.commitWritten(a, b, c, origin, 8);

        assertTrue(table.resolvesExact(a2, b2, c2, stored, origin, 8),
                "world " + world + " / " + world2 + " model " + model + " / " + model2);
    }

    @Test
    void missingAxialBoundsAreInsertedFromTheWindings() {
        VbspPlaneTable table = new VbspPlaneTable();
        HammerPlane.Snap positiveX = new HammerPlane.Snap(new Vector3d(1, 0, 0), 64);
        table.insert(positiveX);
        var square = List.of(
                new Vector3d(0, 0, 0),
                new Vector3d(64, 32, 16)
        );

        table.commitAxialBounds(List.of(positiveX), List.of(square));

        assertEquals(64f, (float) table.find(positiveX).dist(), 0f);
        assertEquals(0f, (float) table.find(new HammerPlane.Snap(new Vector3d(-1, 0, 0), 0)).dist(), 0f);
        assertEquals(32f, (float) table.find(new HammerPlane.Snap(new Vector3d(0, 1, 0), 32)).dist(), 0f);
        assertEquals(0f, (float) table.find(new HammerPlane.Snap(new Vector3d(0, -1, 0), 0)).dist(), 0f);
        assertEquals(16f, (float) table.find(new HammerPlane.Snap(new Vector3d(0, 0, 1), 16)).dist(), 0f);
        assertEquals(0f, (float) table.find(new HammerPlane.Snap(new Vector3d(0, 0, -1), 0)).dist(), 0f);
    }
}
