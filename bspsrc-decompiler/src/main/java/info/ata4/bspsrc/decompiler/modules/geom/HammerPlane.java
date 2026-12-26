package info.ata4.bspsrc.decompiler.modules.geom;

import info.ata4.bspsrc.lib.struct.DPlane;
import info.ata4.bspsrc.lib.vector.Vector3d;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Hammer and VBSP plane rules used when a VMF side is written.
 *
 * <p>Plane points are accepted only when {@code PlaneFromPoints} in
 * {@code utils/vbsp/map.cpp} snaps back to the stored BSP plane. That function
 * runs in {@code vec_t} (float): each subtract, cross product, normalize, and
 * dot is rounded to float before the next step. {@code g_snapAxialPlanes} stays
 * off, so an axial normal does not force the distance onto an integer. Hammer
 * then accepts the face only when {@code CheckFace} in {@code hammer/ssolid.cpp} does.
 */
public final class HammerPlane {

    /** Vertices this close to an integer are rounded. {@code ROUND_VERTEX_EPSILON}. */
    public static final double ROUND_VERTEX_EPSILON = 0.01;
    /** A point farther than this from the face plane is rejected. {@code ON_PLANE_EPSILON}. */
    public static final double ON_PLANE_EPSILON = 0.5;
    /** Edges shorter than this are rejected. {@code MIN_EDGE_LENGTH_EPSILON}. */
    public static final double MIN_EDGE_LENGTH_EPSILON = 0.1;
    /** A normal component this close to ±1 becomes that axis. {@code RENDER_NORMAL_EPSILON}. */
    public static final double RENDER_NORMAL_EPSILON = 0.00001;
    /** A distance this close to an integer is rounded. {@code RENDER_DIST_EPSILON}. */
    public static final double RENDER_DIST_EPSILON = 0.01;
    /** Hammer coordinate limit. {@code MAX_COORD_INTEGER}. */
    public static final double MAX_COORD = 16384;
    /**
     * Axial sides at or below this area are the zero-area AABB caps
     * {@code EmitBrushes} appends. A 0.1 by 0.1 triangle (area 0.005) stays.
     */
    public static final double AXIAL_CAP_AREA = 1e-4;
    /** Brute-force point search stops after this many winding vertices. */
    private static final int MAX_TRIPLE_VERTS = 12;
    /**
     * Shortest constructed basis edge. A 1-unit triangle loses the normal at
     * large coordinates because float32's ulp there is about 0.001.
     */
    private static final double MIN_BASIS_EDGE = 64;
    /** {@code FLT_EPSILON}, added inside {@code VectorNormalize}. */
    private static final float FLT_EPSILON = Float.intBitsToFloat(0x34000000);
    /** One float32 ulp near 1 is 1.2e-7; this allows a few. */
    private static final float EXACT_NORMAL = 5e-7f;

    private HammerPlane() {
    }

    /** Normal and distance after {@code SnapPlane(normal, dist, p0, p1, p2)}. */
    public record Snap(Vector3d normal, double dist) {
    }

    /**
     * {@code rint} in {@code mapsolid.cpp}: a component moves to the nearest
     * integer only when it is strictly inside {@link #ROUND_VERTEX_EPSILON}.
     */
    public static double roundVertexComponent(double value) {
        double rounded = Math.rint(value);
        if (value != rounded && Math.abs(value - rounded) < ROUND_VERTEX_EPSILON) {
            return rounded;
        }
        return value;
    }

    public static Vector3d roundVertex(Vector3d value) {
        return new Vector3d(
                roundVertexComponent(value.x()),
                roundVertexComponent(value.y()),
                roundVertexComponent(value.z())
        );
    }

    /** Valve {@code RoundInt}: {@code floor(in + 0.5)}, not half-to-even. */
    public static double roundInt(double value) {
        return Math.floor(value + 0.5);
    }

    /**
     * {@code SnapVector}. The first component within {@link #RENDER_NORMAL_EPSILON}
     * of ±1 replaces the whole normal. Other nearly-axial normals are unchanged.
     */
    public static Vector3d snapVector(Vector3d normal) {
        double[] components = {normal.x(), normal.y(), normal.z()};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(components[i] - 1) < RENDER_NORMAL_EPSILON) {
                return axis(i, 1);
            }
            if (Math.abs(components[i] + 1) < RENDER_NORMAL_EPSILON) {
                return axis(i, -1);
            }
        }
        return normal;
    }

    public static boolean isAxial(DPlane plane) {
        if (plane == null || plane.normal == null) {
            return false;
        }
        Vector3d normal = plane.normal.toDouble();
        return !snapVector(normal).equals(normal) || isExactAxis(normal);
    }

    /**
     * True for an axis-aligned side whose winding area is the empty cap
     * {@code EmitBrushes} adds. Authored axial faces with real area stay.
     */
    public static boolean isAxialCap(DPlane plane, double area) {
        return isAxial(plane) && area <= AXIAL_CAP_AREA;
    }

    /** Where the three plane points came from. */
    public enum PlaneSource {
        /** A triple of winding vertices. */
        WINDING,
        /** A constructed triangle on the stored plane. */
        BASIS
    }

    /** Three points and the path that produced them. */
    public record Choice(Vector3d[] points, PlaneSource source) {
    }

    /**
     * Float32 {@code PlaneFromPoints} up to the {@code FindFloatPlane} lookup.
     * Returns null when the three points do not define a direction.
     * {@code VectorNormalize} is the scalar form in {@code mathlib_base.cpp}:
     * {@code v *= 1 / (sqrt(v·v) + FLT_EPSILON)}.
     */
    public static Snap snapPlane(Vector3d p0, Vector3d p1, Vector3d p2) {
        if (p0 == null || p1 == null || p2 == null) {
            return null;
        }
        float ax = (float) p0.x();
        float ay = (float) p0.y();
        float az = (float) p0.z();
        float bx = (float) p1.x();
        float by = (float) p1.y();
        float bz = (float) p1.z();
        float cx = (float) p2.x();
        float cy = (float) p2.y();
        float cz = (float) p2.z();

        float t1x = ax - bx;
        float t1y = ay - by;
        float t1z = az - bz;
        float t2x = cx - bx;
        float t2y = cy - by;
        float t2z = cz - bz;
        float nx = t1y * t2z - t1z * t2y;
        float ny = t1z * t2x - t1x * t2z;
        float nz = t1x * t2y - t1y * t2x;
        float sum = nx * nx + ny * ny + nz * nz;
        if (!(sum > 0f) || !Float.isFinite(sum)) {
            return null;
        }
        float iradius = 1f / ((float) Math.sqrt(sum) + FLT_EPSILON);
        nx *= iradius;
        ny *= iradius;
        nz *= iradius;
        if (!Float.isFinite(nx) || !Float.isFinite(ny) || !Float.isFinite(nz)) {
            return null;
        }

        float dist = ax * nx + ay * ny + az * nz;
        if (nearUnit(nx)) {
            nx = nx > 0f ? 1f : -1f;
            ny = 0f;
            nz = 0f;
            dist = centroidDot(nx, ny, nz, ax, ay, az, bx, by, bz, cx, cy, cz);
        } else if (nearUnit(ny)) {
            nx = 0f;
            ny = ny > 0f ? 1f : -1f;
            nz = 0f;
            dist = centroidDot(nx, ny, nz, ax, ay, az, bx, by, bz, cx, cy, cz);
        } else if (nearUnit(nz)) {
            nx = 0f;
            ny = 0f;
            nz = nz > 0f ? 1f : -1f;
            dist = centroidDot(nx, ny, nz, ax, ay, az, bx, by, bz, cx, cy, cz);
        }

        float rounded = (float) Math.floor(dist + 0.5f);
        if (Math.abs(dist - rounded) < 0.01f) {
            dist = rounded;
        }
        if (!Float.isFinite(dist)) {
            return null;
        }
        return new Snap(new Vector3d(nx, ny, nz), dist);
    }

    /** True when the float32 snap matches the BSP plane inside the VBSP epsilons. */
    public static boolean matches(Snap snap, DPlane plane) {
        if (snap == null || plane == null || plane.normal == null) {
            return false;
        }
        if (!normalMatches((float) snap.normal.x(), plane.normal.x())) {
            return false;
        }
        if (!normalMatches((float) snap.normal.y(), plane.normal.y())) {
            return false;
        }
        if (!normalMatches((float) snap.normal.z(), plane.normal.z())) {
            return false;
        }
        return Math.abs((float) snap.dist - plane.dist) < 0.01f;
    }

    /**
     * One winding triple, widest area first. Points are still in brush space.
     * The write path places them, then accepts them only through {@link #matchesWritten}.
     */
    public record Triple(Vector3d p0, Vector3d p1, Vector3d p2, double area) {
    }

    /**
     * Winding triples ordered by descending area. A short triple is tried only
     * after every wider one has failed the text gate.
     */
    public static List<Triple> widestTriples(List<Vector3d> winding) {
        if (winding == null || winding.size() < 3) {
            return List.of();
        }
        int count = winding.size();
        int limit = Math.min(count, MAX_TRIPLE_VERTS);
        Vector3d[] rounded = new Vector3d[limit];
        for (int i = 0; i < limit; i++) {
            int index = count <= MAX_TRIPLE_VERTS ? i : (int) ((long) i * count / limit);
            rounded[i] = roundVertex(winding.get(index));
        }
        var triples = new ArrayList<Triple>();
        for (int i = 0; i < limit; i++) {
            for (int j = 0; j < limit; j++) {
                if (i == j) {
                    continue;
                }
                for (int k = 0; k < limit; k++) {
                    if (k == i || k == j) {
                        continue;
                    }
                    double area = rounded[i].sub(rounded[j]).cross(rounded[k].sub(rounded[j])).length();
                    if (!(area > 0) || !Double.isFinite(area)) {
                        continue;
                    }
                    triples.add(new Triple(rounded[i], rounded[j], rounded[k], area));
                }
            }
        }
        triples.sort(Comparator.comparingDouble(Triple::area).reversed());
        return triples;
    }

    /**
     * The {@code plane} value VmfWriter emits at {@code decimalPlaces}.
     * vbsp reads it with {@code sscanf "%f"} and does not modify the text.
     */
    public static String formatPlane(Vector3d p0, Vector3d p1, Vector3d p2, int decimalPlaces) {
        return formatPoint(p0, decimalPlaces) + " "
                + formatPoint(p1, decimalPlaces) + " "
                + formatPoint(p2, decimalPlaces);
    }

    /**
     * {@code PlaneFromPoints} on the floats {@code sscanf "%f"} returns for a
     * formatted plane value. Includes the second {@code SnapPlane} inside
     * {@code FindFloatPlane}.
     */
    public static Snap snapText(String planeValue) {
        float[] parsed = parseNine(planeValue);
        if (parsed == null) {
            return null;
        }
        Snap snap = snapPlane(
                new Vector3d(parsed[0], parsed[1], parsed[2]),
                new Vector3d(parsed[3], parsed[4], parsed[5]),
                new Vector3d(parsed[6], parsed[7], parsed[8])
        );
        return resnap(snap);
    }

    /**
     * True when the points, formatted the way they will be written, reproduce
     * {@code plane} after vbsp's load. A non-zero {@code origin} is the entity
     * origin vbsp subtracts: {@code dist -= dot(normal, origin)}, then
     * {@code FindFloatPlane} snaps once more. Rotation is already in the points.
     * vbsp does not undo it.
     */
    public static boolean matchesWritten(
            Vector3d p0, Vector3d p1, Vector3d p2,
            DPlane plane, Vector3d origin, int decimalPlaces
    ) {
        return matches(writtenSnap(p0, p1, p2, origin, decimalPlaces), plane);
    }

    /**
     * {@link #matchesWritten} with no slack: the written text gives the stored
     * plane itself, not a plane inside the {@code FindFloatPlane} epsilons.
     * vbsp keeps the first plane created inside those epsilons, so a side that
     * only lands near the stored plane fixes that near value for every later
     * side on the plane when it happens to be compiled first.
     */
    public static boolean matchesWrittenExactly(
            Vector3d p0, Vector3d p1, Vector3d p2,
            DPlane plane, Vector3d origin, int decimalPlaces
    ) {
        return sameExact(writtenSnap(p0, p1, p2, origin, decimalPlaces), plane);
    }

    /**
     * The stored plane itself, not a neighbor inside the {@code FindFloatPlane}
     * epsilons. {@code snap} is already the plane vbsp would compute.
     */
    public static boolean sameExact(Snap snap, DPlane plane) {
        if (!matches(snap, plane)) {
            return false;
        }
        return Math.abs((float) snap.normal.x() - plane.normal.x()) <= EXACT_NORMAL
                && Math.abs((float) snap.normal.y() - plane.normal.y()) <= EXACT_NORMAL
                && Math.abs((float) snap.normal.z() - plane.normal.z()) <= EXACT_NORMAL
                && Math.abs((float) snap.dist - plane.dist) <= exactDist(plane.dist);
    }

    /**
     * Two float32 ulps of the stored distance. A fixed 2e-3 let sp_a2 side
     * 404:8 through at 799.9717 against a stored 799.9723.
     */
    private static float exactDist(float dist) {
        return 2f * Math.ulp(Math.max(Math.abs(dist), 1f));
    }

    /**
     * World-space plane of the text that will be written, before vbsp subtracts
     * the entity origin. Points are already placed.
     */
    public static Snap worldSnap(Vector3d p0, Vector3d p1, Vector3d p2, int decimalPlaces) {
        return snapText(formatPlane(p0, p1, p2, decimalPlaces));
    }

    /**
     * {@code newdist = dist - dot(normal, origin)} then the second
     * {@code SnapPlane}, matching the entity-end pass in {@code map.cpp}.
     * A null or zero origin leaves the world plane unchanged.
     */
    public static Snap shiftOrigin(Snap world, Vector3d origin) {
        if (world == null) {
            return null;
        }
        if (origin == null || (origin.x() == 0 && origin.y() == 0 && origin.z() == 0)) {
            return world;
        }
        float nx = (float) world.normal.x();
        float ny = (float) world.normal.y();
        float nz = (float) world.normal.z();
        float ox = (float) origin.x();
        float oy = (float) origin.y();
        float oz = (float) origin.z();
        float dist = (float) world.dist - (nx * ox + ny * oy + nz * oz);
        return resnap(new Snap(world.normal, dist));
    }

    private static Snap writtenSnap(Vector3d p0, Vector3d p1, Vector3d p2, Vector3d origin, int decimalPlaces) {
        return shiftOrigin(worldSnap(p0, p1, p2, decimalPlaces), origin);
    }

    /**
     * Cheap reject before the text gate. Eight decimal digits cannot pull a
     * normal that is already a thousandth off back onto the stored plane.
     * The final decision stays {@link #matchesWritten}.
     */
    public static boolean worthWriting(Snap snap, DPlane plane) {
        if (snap == null || plane == null || plane.normal == null) {
            return false;
        }
        if (Math.abs((float) snap.normal.x() - plane.normal.x()) > 1e-3f) {
            return false;
        }
        if (Math.abs((float) snap.normal.y() - plane.normal.y()) > 1e-3f) {
            return false;
        }
        if (Math.abs((float) snap.normal.z() - plane.normal.z()) > 1e-3f) {
            return false;
        }
        return Math.abs((float) snap.dist - plane.dist) <= 0.05f;
    }

    /**
     * Three points whose float32 {@code SnapPlane} result is {@code plane}.
     * Winding vertices are rounded first. A constructed basis triangle is used
     * when no stored vertex triple survives the snap.
     */
    public static Vector3d[] choose(List<Vector3d> winding, DPlane plane) {
        Choice choice = chooseChoice(winding, plane);
        return choice == null ? null : choice.points();
    }

    /**
     * {@link #choose} plus the path that produced the points.
     * {@link PlaneSource#WINDING} is a vertex triple. {@link PlaneSource#BASIS}
     * is the constructed triangle.
     */
    public static Choice chooseChoice(List<Vector3d> winding, DPlane plane) {
        if (winding == null || winding.isEmpty() || plane == null || plane.normal == null) {
            return null;
        }

        int count = winding.size();
        int limit = Math.min(count, MAX_TRIPLE_VERTS);
        Vector3d[] rounded = new Vector3d[limit];
        for (int i = 0; i < limit; i++) {
            int index = count <= MAX_TRIPLE_VERTS ? i : (int) ((long) i * count / limit);
            rounded[i] = roundVertex(winding.get(index));
        }

        Vector3d[] best = null;
        double bestArea = -1;
        for (int i = 0; i < limit; i++) {
            for (int j = 0; j < limit; j++) {
                if (i == j) {
                    continue;
                }
                for (int k = 0; k < limit; k++) {
                    if (k == i || k == j) {
                        continue;
                    }
                    Snap snap = snapPlane(rounded[i], rounded[j], rounded[k]);
                    if (!matches(snap, plane)) {
                        continue;
                    }
                    double area = rounded[i].sub(rounded[j]).cross(rounded[k].sub(rounded[j])).length();
                    if (area > bestArea) {
                        bestArea = area;
                        best = new Vector3d[] {rounded[i], rounded[j], rounded[k]};
                    }
                }
            }
        }
        if (best != null) {
            return new Choice(best, PlaneSource.WINDING);
        }
        Vector3d[] constructed = basis(winding, plane);
        if (constructed == null) {
            return null;
        }
        return new Choice(constructed, PlaneSource.BASIS);
    }

    /**
     * Hammer {@code CheckFace}. Returns null when the face is valid, otherwise
     * the failure name from {@code ssolid.cpp}. The edge test uses
     * {@code normal × edge} as the outward direction, so a valid face is
     * clockwise when looking along the plane normal. A polygon wound the other
     * way is reversed before that test.
     */
    public static String checkFace(List<Vector3d> points, Vector3d p0, Vector3d p1, Vector3d p2) {
        Vector3d cross = p0.sub(p1).cross(p2.sub(p1));
        double length = cross.length();
        if (length < 1e-12) {
            return "plane with no normal";
        }
        Vector3d normal = cross.scalar(1.0 / length);
        double dist = normal.dot(p0);

        int count = points.size();
        if (count == 0) {
            return "no points";
        }
        if (count < 3) {
            return "fewer than three points";
        }

        List<Vector3d> ordered = orient(points, normal);
        for (int i = 0; i < count; i++) {
            Vector3d point = ordered.get(i);
            if (outOfRange(point)) {
                return "out of range";
            }

            double planeDistance = point.dot(normal) - dist;
            if (planeDistance < -ON_PLANE_EPSILON || planeDistance > ON_PLANE_EPSILON) {
                return "point off plane";
            }

            Vector3d next = ordered.get(i + 1 == count ? 0 : i + 1);
            Vector3d edge = next.sub(point);
            if (edge.length() < MIN_EDGE_LENGTH_EPSILON) {
                return "edge is too small";
            }

            Vector3d edgeNormal = normal.cross(edge);
            double edgeLength = edgeNormal.length();
            if (edgeLength < 1e-12) {
                return "face is not convex";
            }
            edgeNormal = edgeNormal.scalar(1.0 / edgeLength);
            double edgeDist = point.dot(edgeNormal) + ON_PLANE_EPSILON;
            for (int j = 0; j < count; j++) {
                if (j == i) {
                    continue;
                }
                if (ordered.get(j).dot(edgeNormal) > edgeDist) {
                    return "face is not convex";
                }
            }
        }
        return null;
    }

    private static List<Vector3d> orient(List<Vector3d> points, Vector3d normal) {
        Vector3d area = Vector3d.NULL;
        Vector3d origin = points.get(0);
        for (int i = 2; i < points.size(); i++) {
            area = area.add(points.get(i - 1).sub(origin).cross(points.get(i).sub(origin)));
        }
        // CheckFace's outward edge normal is planeNormal × edge. That matches a
        // winding whose (p1 - p0) × (p2 - p0) points opposite the plane normal,
        // the same order CreateWindingFromPlane writes.
        if (area.dot(normal) <= 0) {
            return points;
        }
        var reversed = new ArrayList<Vector3d>(points.size());
        for (int i = points.size() - 1; i >= 0; i--) {
            reversed.add(points.get(i));
        }
        return reversed;
    }

    /**
     * Triangle on {@code plane} when clipping left no polygon. vbsp still emits
     * that brush side. The edge is {@link #MIN_BASIS_EDGE}. Points stay inside
     * {@link #MAX_COORD}. Returns null when the triangle does not snap back to
     * {@code plane}.
     */
    public static Vector3d[] basisOnPlane(DPlane plane) {
        if (plane == null || plane.normal == null) {
            return null;
        }
        Vector3d normal = plane.normal.toDouble();
        if (normal.length() < 1e-12) {
            return null;
        }
        normal = normal.normalize();
        Vector3d anchor = normal.scalar(plane.dist);
        Vector3d fallback = Math.abs(normal.z()) < 0.9 ? Vector3d.BASE_VECTOR_Z : Vector3d.BASE_VECTOR_X;
        Vector3d u = normal.cross(fallback);
        if (u.length() < 1e-8) {
            u = normal.cross(Vector3d.BASE_VECTOR_Y);
        }
        if (u.length() < 1e-8) {
            return null;
        }
        u = u.normalize();
        Vector3d v = normal.cross(u).normalize();

        double scale = Math.min(MIN_BASIS_EDGE, fitScale(anchor, u));
        scale = Math.min(scale, fitScale(anchor, v));
        if (!(scale >= 1)) {
            return null;
        }

        Vector3d[] rounded = {
                roundVertex(anchor.add(u.scalar(scale))),
                roundVertex(anchor),
                roundVertex(anchor.add(v.scalar(scale)))
        };
        if (matches(snapPlane(rounded[0], rounded[1], rounded[2]), plane)) {
            return rounded;
        }
        Vector3d[] raw = {
                anchor.add(u.scalar(scale)),
                anchor,
                anchor.add(v.scalar(scale))
        };
        return matches(snapPlane(raw[0], raw[1], raw[2]), plane) ? raw : null;
    }

    /**
     * Triangle on {@code plane}, large enough that float32 {@code PlaneFromPoints}
     * still sees the stored normal. The edge is the winding's longest span, and
     * at least {@link #MIN_BASIS_EDGE}. Points stay inside {@link #MAX_COORD}.
     */
    private static Vector3d[] basis(List<Vector3d> winding, DPlane plane) {
        Vector3d normal = plane.normal.toDouble();
        if (normal.length() < 1e-12) {
            return null;
        }
        normal = normal.normalize();
        Vector3d anchor = winding.get(0);
        anchor = anchor.sub(normal.scalar(normal.dot(anchor) - plane.dist));

        Vector3d fallback = Math.abs(normal.z()) < 0.9 ? Vector3d.BASE_VECTOR_Z : Vector3d.BASE_VECTOR_X;
        Vector3d u = normal.cross(fallback);
        if (u.length() < 1e-8) {
            u = normal.cross(Vector3d.BASE_VECTOR_Y);
        }
        if (u.length() < 1e-8) {
            return null;
        }
        u = u.normalize();
        // u × v = normal, and (p0 - p1) × (p2 - p1) = u × v.
        Vector3d v = normal.cross(u).normalize();

        double scale = Math.max(MIN_BASIS_EDGE, windingExtent(winding));
        scale = Math.min(scale, fitScale(anchor, u));
        scale = Math.min(scale, fitScale(anchor, v));
        if (scale < 1) {
            return null;
        }

        Vector3d[] rounded = {
                roundVertex(anchor.add(u.scalar(scale))),
                roundVertex(anchor),
                roundVertex(anchor.add(v.scalar(scale)))
        };
        if (matches(snapPlane(rounded[0], rounded[1], rounded[2]), plane)) {
            return rounded;
        }
        Vector3d[] raw = {
                anchor.add(u.scalar(scale)),
                anchor,
                anchor.add(v.scalar(scale))
        };
        return matches(snapPlane(raw[0], raw[1], raw[2]), plane) ? raw : null;
    }

    /**
     * Basis triangles on {@code plane} at growing edge lengths, each rounded and
     * raw, that pass the float32 snap. vbsp reads the written points as float32;
     * near 4096 a coordinate carries about 0.0005 of error, so a 64-unit edge
     * can move the normal past the 1e-5 match. A longer edge on the same plane
     * keeps the plane and shrinks that error. The caller still runs the text gate.
     */
    public static List<Vector3d[]> basisCandidates(List<Vector3d> winding, DPlane plane) {
        var out = new ArrayList<Vector3d[]>();
        if (winding == null || winding.isEmpty() || plane == null || plane.normal == null) {
            return out;
        }
        Vector3d normal = plane.normal.toDouble();
        if (normal.length() < 1e-12) {
            return out;
        }
        normal = normal.normalize();
        Vector3d anchor = winding.get(0);
        anchor = anchor.sub(normal.scalar(normal.dot(anchor) - plane.dist));
        Vector3d fallback = Math.abs(normal.z()) < 0.9 ? Vector3d.BASE_VECTOR_Z : Vector3d.BASE_VECTOR_X;
        Vector3d u = normal.cross(fallback);
        if (u.length() < 1e-8) {
            u = normal.cross(Vector3d.BASE_VECTOR_Y);
        }
        if (u.length() < 1e-8) {
            return out;
        }
        u = u.normalize();
        Vector3d v = normal.cross(u).normalize();
        double fit = Math.min(fitScale(anchor, u), fitScale(anchor, v));
        double first = Math.max(MIN_BASIS_EDGE, windingExtent(winding));
        for (double scale : new double[] {first, 256, 1024, 4096, fit}) {
            scale = Math.min(scale, fit);
            if (scale < 1) {
                continue;
            }
            Vector3d[] raw = {anchor.add(u.scalar(scale)), anchor, anchor.add(v.scalar(scale))};
            Vector3d[] rounded = {roundVertex(raw[0]), roundVertex(raw[1]), roundVertex(raw[2])};
            if (matches(snapPlane(rounded[0], rounded[1], rounded[2]), plane)) {
                out.add(rounded);
            }
            if (matches(snapPlane(raw[0], raw[1], raw[2]), plane)) {
                out.add(raw);
            }
        }
        return out;
    }

    private static double windingExtent(List<Vector3d> winding) {
        double extent = 0;
        int count = winding.size();
        for (int i = 0; i < count; i++) {
            Vector3d a = winding.get(i);
            for (int j = i + 1; j < count; j++) {
                extent = Math.max(extent, a.sub(winding.get(j)).length());
            }
        }
        return extent;
    }

    /** Largest positive scale that keeps {@code anchor + direction * scale} inside the map. */
    private static double fitScale(Vector3d anchor, Vector3d direction) {
        double limit = Double.POSITIVE_INFINITY;
        double[] origin = {anchor.x(), anchor.y(), anchor.z()};
        double[] step = {direction.x(), direction.y(), direction.z()};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(origin[i]) > MAX_COORD && Math.abs(step[i]) < 1e-12) {
                return 0;
            }
            if (Math.abs(step[i]) < 1e-12) {
                continue;
            }
            double room = step[i] > 0
                    ? (MAX_COORD - origin[i]) / step[i]
                    : (-MAX_COORD - origin[i]) / step[i];
            limit = Math.min(limit, room);
        }
        return limit;
    }

    private static boolean nearUnit(float component) {
        float positive = Math.abs(component - 1f);
        float negative = Math.abs(component + 1f);
        return (double) positive < RENDER_NORMAL_EPSILON || (double) negative < RENDER_NORMAL_EPSILON;
    }

    private static float centroidDot(
            float nx, float ny, float nz,
            float ax, float ay, float az,
            float bx, float by, float bz,
            float cx, float cy, float cz
    ) {
        float px = (ax + bx + cx) / 3f;
        float py = (ay + by + cy) / 3f;
        float pz = (az + bz + cz) / 3f;
        return nx * px + ny * py + nz * pz;
    }

    private static boolean normalMatches(float snapped, float stored) {
        return (double) Math.abs(snapped - stored) < RENDER_NORMAL_EPSILON;
    }

    /** Second {@code SnapPlane(normal, dist)} used by {@code FindFloatPlane}. */
    public static Snap resnap(Snap snap) {
        if (snap == null) {
            return null;
        }
        float nx = (float) snap.normal.x();
        float ny = (float) snap.normal.y();
        float nz = (float) snap.normal.z();
        float dist = (float) snap.dist;
        if (nearUnit(nx)) {
            nx = nx > 0f ? 1f : -1f;
            ny = 0f;
            nz = 0f;
        } else if (nearUnit(ny)) {
            nx = 0f;
            ny = ny > 0f ? 1f : -1f;
            nz = 0f;
        } else if (nearUnit(nz)) {
            nx = 0f;
            ny = 0f;
            nz = nz > 0f ? 1f : -1f;
        }
        float rounded = (float) Math.floor(dist + 0.5f);
        if (Math.abs(dist - rounded) < 0.01f) {
            dist = rounded;
        }
        if (!Float.isFinite(dist)) {
            return null;
        }
        return new Snap(new Vector3d(nx, ny, nz), dist);
    }

    private static final ThreadLocal<Map<Integer, DecimalFormat>> PLANE_FORMATS =
            ThreadLocal.withInitial(java.util.HashMap::new);

    /** Same digits as {@code VmfWriter}'s {@code 0.########} formatter. */
    static String formatComponent(double value, int decimalPlaces) {
        if (!Double.isFinite(value)) {
            return "0";
        }
        if (decimalPlaces <= 0) {
            return Double.toString(value);
        }
        return PLANE_FORMATS.get()
                .computeIfAbsent(decimalPlaces, places -> {
                    var format = new DecimalFormat(
                            "0." + "#".repeat(places),
                            DecimalFormatSymbols.getInstance(Locale.ENGLISH)
                    );
                    format.setGroupingUsed(false);
                    return format;
                })
                .format(value);
    }

    private static String formatPoint(Vector3d point, int decimalPlaces) {
        return "(" + formatComponent(point.x(), decimalPlaces)
                + " " + formatComponent(point.y(), decimalPlaces)
                + " " + formatComponent(point.z(), decimalPlaces) + ")";
    }

    private static float[] parseNine(String planeValue) {
        if (planeValue == null) {
            return null;
        }
        var numbers = new float[9];
        int found = 0;
        int i = 0;
        int length = planeValue.length();
        while (i < length && found < 9) {
            char ch = planeValue.charAt(i);
            if (ch == '(' || ch == ')' || ch == ' ' || ch == '\t') {
                i++;
                continue;
            }
            int start = i;
            if (ch == '+' || ch == '-') {
                i++;
            }
            while (i < length) {
                char c = planeValue.charAt(i);
                if ((c >= '0' && c <= '9') || c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    i++;
                    continue;
                }
                break;
            }
            try {
                numbers[found++] = Float.parseFloat(planeValue.substring(start, i));
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return found == 9 ? numbers : null;
    }

    private static boolean outOfRange(Vector3d point) {
        return point.x() > MAX_COORD || point.x() < -MAX_COORD
                || point.y() > MAX_COORD || point.y() < -MAX_COORD
                || point.z() > MAX_COORD || point.z() < -MAX_COORD;
    }

    private static boolean isExactAxis(Vector3d normal) {
        return normal.equals(Vector3d.BASE_VECTOR_X)
                || normal.equals(Vector3d.BASE_VECTOR_Y)
                || normal.equals(Vector3d.BASE_VECTOR_Z)
                || normal.equals(new Vector3d(-1, 0, 0))
                || normal.equals(new Vector3d(0, -1, 0))
                || normal.equals(new Vector3d(0, 0, -1));
    }

    private static Vector3d axis(int index, double sign) {
        double[] components = new double[3];
        components[index] = sign;
        return new Vector3d(components[0], components[1], components[2]);
    }
}
