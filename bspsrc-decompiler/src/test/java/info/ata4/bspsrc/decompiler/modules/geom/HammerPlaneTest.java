package info.ata4.bspsrc.decompiler.modules.geom;

import info.ata4.bspsrc.lib.struct.DPlane;
import info.ata4.bspsrc.lib.vector.Vector3d;
import info.ata4.bspsrc.lib.vector.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HammerPlaneTest {

    @Test
    void axialWindingSnapsBackToStoredPlane() {
        DPlane plane = axialZ(288);
        var winding = List.of(
                new Vector3d(0, 0, 288),
                new Vector3d(0, 256, 288),
                new Vector3d(256, 256, 288),
                new Vector3d(256, 0, 288)
        );

        Vector3d[] points = HammerPlane.choose(winding, plane);

        assertTrue(points != null);
        HammerPlane.Snap snap = HammerPlane.snapPlane(points[0], points[1], points[2]);
        assertTrue(HammerPlane.matches(snap, plane));
        assertEquals(0, snap.normal().x(), 0);
        assertEquals(0, snap.normal().y(), 0);
        assertEquals(1, snap.normal().z(), 0);
        assertEquals(288, snap.dist(), 0);
        assertNull(HammerPlane.checkFace(winding, points[0], points[1], points[2]));

        var opposite = List.of(
                new Vector3d(0, 0, 288),
                new Vector3d(256, 0, 288),
                new Vector3d(256, 256, 288),
                new Vector3d(0, 256, 288)
        );
        assertNull(HammerPlane.checkFace(opposite, points[0], points[1], points[2]));
    }

    @Test
    void verticesWithinOneHundredthRoundBeforeTheSnap() {
        DPlane plane = axialZ(288);
        var winding = List.of(
                new Vector3d(0.004, -0.004, 287.996),
                new Vector3d(0.004, 256.004, 288.004),
                new Vector3d(255.996, 256.004, 288.004),
                new Vector3d(255.996, -0.004, 287.996)
        );

        Vector3d[] points = HammerPlane.choose(winding, plane);

        assertTrue(points != null);
        for (Vector3d point : points) {
            assertEquals(Math.rint(point.x()), point.x(), 0);
            assertEquals(Math.rint(point.y()), point.y(), 0);
            assertEquals(288, point.z(), 0);
        }
        assertTrue(HammerPlane.matches(HammerPlane.snapPlane(points[0], points[1], points[2]), plane));
        assertEquals(0.02, HammerPlane.roundVertexComponent(0.02), 0);
    }

    @Test
    void axialNormalDoesNotForceDistanceToAnInteger() {
        HammerPlane.Snap snap = HammerPlane.snapPlane(
                new Vector3d(0, 0, 10.4),
                new Vector3d(0, 1, 10.4),
                new Vector3d(1, 1, 10.4)
        );

        assertEquals(1, snap.normal().z(), 0);
        assertEquals(10.4f, (float) snap.dist(), 0f);

        HammerPlane.Snap nearInteger = HammerPlane.snapPlane(
                new Vector3d(0, 0, 10.004),
                new Vector3d(0, 1, 10.004),
                new Vector3d(1, 1, 10.004)
        );
        assertEquals(10, nearInteger.dist(), 0);
        assertEquals(-8, HammerPlane.roundInt(-8.004), 0);
    }

    @Test
    void positiveAreaAxialFaceIsNotACap() {
        DPlane plane = axialZ(0);
        assertTrue(HammerPlane.isAxialCap(plane, 0));
        assertTrue(!HammerPlane.isAxialCap(plane, 0.005));

        DPlane sloped = new DPlane();
        sloped.normal = new Vector3f(0, 0.6f, 0.8f);
        sloped.dist = 0;
        assertTrue(!HammerPlane.isAxialCap(sloped, 0));
    }

    @Test
    void oneUnitTriangleAtLargeCoordinatesDrifts() {
        Vector3d anchor = new Vector3d(12000, -8000, 300);
        Vector3d farU = new Vector3d(12256, -8000, 420);
        Vector3d farV = new Vector3d(12000, -7744, 180);
        HammerPlane.Snap wide = HammerPlane.snapPlane(anchor, farU, farV);
        DPlane plane = new DPlane();
        plane.normal = new Vector3f(
                (float) wide.normal().x(),
                (float) wide.normal().y(),
                (float) wide.normal().z()
        );
        plane.dist = (float) wide.dist();

        Vector3d normal = plane.normal.toDouble().normalize();
        Vector3d onPlane = anchor.sub(normal.scalar(normal.dot(anchor) - plane.dist));
        Vector3d tangent = normal.cross(Math.abs(normal.z()) < 0.9 ? Vector3d.BASE_VECTOR_Z : Vector3d.BASE_VECTOR_X).normalize();
        Vector3d bitangent = normal.cross(tangent).normalize();
        assertTrue(!HammerPlane.matches(
                HammerPlane.snapPlane(onPlane.add(tangent), onPlane, onPlane.add(bitangent)),
                plane
        ));

        HammerPlane.Choice choice = HammerPlane.chooseChoice(List.of(anchor), plane);
        assertTrue(choice != null);
        assertEquals(HammerPlane.PlaneSource.BASIS, choice.source());
        Vector3d[] points = choice.points();
        assertTrue(points[0].sub(points[1]).length() >= 64 - 0.02);
        assertTrue(HammerPlane.matches(HammerPlane.snapPlane(points[0], points[1], points[2]), plane));
    }

    @Test
    void writtenPlaneTextMatchesTheStoredPlane() {
        DPlane plane = axialZ(288);
        var p0 = new Vector3d(0, 0, 288);
        var p1 = new Vector3d(0, 256, 288);
        var p2 = new Vector3d(256, 256, 288);

        assertEquals("(0 0 288) (0 256 288) (256 256 288)", HammerPlane.formatPlane(p0, p1, p2, 8));
        assertTrue(HammerPlane.matchesWritten(p0, p1, p2, plane, null, 8));
    }

    @Test
    void entityOriginIsRemovedBeforeComparing() {
        DPlane local = axialZ(0);
        var origin = new Vector3d(10, -20, 64);
        var p0 = new Vector3d(10, -20, 64);
        var p1 = new Vector3d(10, 108, 64);
        var p2 = new Vector3d(138, 108, 64);

        assertTrue(HammerPlane.matchesWritten(p0, p1, p2, local, origin, 8));
        assertTrue(!HammerPlane.matchesWritten(p0, p1, p2, local, null, 8));
    }

    @Test
    void widestTripleIsFirst() {
        var winding = List.of(
                new Vector3d(0, 0, 0),
                new Vector3d(1, 0, 0),
                new Vector3d(1, 1, 0),
                new Vector3d(0, 1, 0),
                new Vector3d(200, 0, 0)
        );
        var triples = HammerPlane.widestTriples(winding);
        assertTrue(!triples.isEmpty());
        assertTrue(triples.get(0).area() >= triples.get(triples.size() - 1).area());
        assertTrue(triples.get(0).area() > 100);
    }

    @Test
    void collapsedFanSideStillSnapsBack() {
        DPlane plane = new DPlane();
        plane.normal = new Vector3f(
                Float.parseFloat("0.6969951"),
                Float.parseFloat("0.55759263"),
                Float.parseFloat("0.45087516")
        );
        plane.dist = Float.parseFloat("954.433");
        plane.type = 3;

        Vector3d[] points = HammerPlane.basisOnPlane(plane);

        assertTrue(points != null);
        assertTrue(points[0].sub(points[1]).length() >= 64 - 0.02);
        assertTrue(HammerPlane.matchesWritten(points[0], points[1], points[2], plane, null, 8));
        assertNull(HammerPlane.checkFace(List.of(points[0], points[1], points[2]), points[0], points[1], points[2]));
    }

    @Test
    void shortEdgeFailsCheckFace() {
        var p0 = new Vector3d(0, 0, 0);
        var p1 = new Vector3d(0.05, 0, 0);
        var p2 = new Vector3d(0, 1, 0);

        assertEquals("edge is too small", HammerPlane.checkFace(List.of(p0, p1, p2), p0, p1, p2));
    }

    private static DPlane axialZ(float dist) {
        DPlane plane = new DPlane();
        plane.normal = new Vector3f(0, 0, 1);
        plane.dist = dist;
        return plane;
    }
}
