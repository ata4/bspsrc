package info.ata4.bspsrc.decompiler.modules.geom;

import info.ata4.bspsrc.lib.struct.DPlane;
import info.ata4.bspsrc.lib.vector.Vector3d;
import info.ata4.bspsrc.lib.vector.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BasisCandidatesTest {

    /** sp_a1_intro1 brush 374 side 6: a slightly skewed plane far from the origin. */
    @Test
    void candidatesLieOnThePlaneAndGrow() {
        DPlane plane = new DPlane();
        plane.normal = new Vector3f(0.31463f, 0.00428f, -0.94920f);
        plane.dist = -2839.939f;
        Vector3d n = plane.normal.toDouble();
        Vector3d a = n.scalar(plane.dist);
        Vector3d u = n.cross(Vector3d.BASE_VECTOR_Z).normalize();
        Vector3d v = n.cross(u).normalize();
        List<Vector3d> winding = List.of(a, a.add(u.scalar(12)), a.add(u.scalar(12)).add(v.scalar(10)), a.add(v.scalar(10)));

        List<Vector3d[]> candidates = HammerPlane.basisCandidates(winding, plane);

        assertFalse(candidates.isEmpty());
        double previous = 0;
        for (Vector3d[] triangle : candidates) {
            assertTrue(HammerPlane.matches(HammerPlane.snapPlane(triangle[0], triangle[1], triangle[2]), plane));
            double edge = triangle[0].sub(triangle[1]).length();
            assertTrue(edge + 1 >= previous);
            previous = edge;
        }
    }
}
