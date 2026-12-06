package info.ata4.bspsrc.decompiler.modules.geom;

import info.ata4.bspsrc.decompiler.modules.geom.HammerPlane.Snap;
import info.ata4.bspsrc.lib.struct.DPlane;
import info.ata4.bspsrc.lib.vector.Vector3d;

/**
 * Write-order imitation of vbsp {@code FindFloatPlane} ({@code map.cpp}).
 *
 * <p>The hash is {@code ((int) fabs(dist)) / 8 & 1023}. Lookup walks the
 * neighbor bucket, the query bucket, then the other neighbor, newest plane
 * first. {@code PlaneEqual} uses {@code <} at 1e-5 and 0.01, so the first hit
 * can be an older plane from the previous bucket. A new plane is stored with
 * its opposite; an axial plane whose normal has a negative component is
 * hashed positive-first so the requested negative plane is the chain head.
 * Oblique edge bevels are not inserted.
 */
public final class VbspPlaneTable {

    static final int HASHES = 1024;
    private static final float NORMAL_EPS = 1e-5f;
    private static final float DIST_EPS = 0.01f;

    private final Node[] heads = new Node[HASHES];

    /** Chain heads. Inserts only prepend, so copying the heads undoes a brush. */
    public static final class Snapshot {
        private final Node[] heads;

        private Snapshot(Node[] heads) {
            this.heads = heads;
        }
    }

    public Snapshot snapshot() {
        return new Snapshot(heads.clone());
    }

    public void restore(Snapshot saved) {
        System.arraycopy(saved.heads, 0, heads, 0, HASHES);
    }

    /**
     * The plane {@code FindFloatPlane} would return, or null when none of the
     * three buckets holds a match. Does not insert.
     */
    public Snap find(Snap query) {
        Snap snapped = HammerPlane.resnap(query);
        if (snapped == null) {
            return null;
        }
        float nx = (float) snapped.normal().x();
        float ny = (float) snapped.normal().y();
        float nz = (float) snapped.normal().z();
        float dist = (float) snapped.dist();
        int hash = hash(dist);
        for (int i = -1; i <= 1; i++) {
            Node node = heads[(hash + i) & (HASHES - 1)];
            while (node != null) {
                if (planeEqual(node, nx, ny, nz, dist)) {
                    return node.snap();
                }
                node = node.next;
            }
        }
        return null;
    }

    /** {@link #find} or the snapped query when the table has no match. */
    public Snap findOrSelf(Snap query) {
        Snap snapped = HammerPlane.resnap(query);
        if (snapped == null) {
            return null;
        }
        Snap found = find(snapped);
        return found != null ? found : snapped;
    }

    /**
     * {@code CreateNewFloatPlane} when {@link #find} misses. A hit leaves the
     * table unchanged, including the chain order.
     */
    public void insert(Snap query) {
        Snap snapped = HammerPlane.resnap(query);
        if (snapped == null || find(snapped) != null) {
            return;
        }
        storeNew(snapped);
    }

    /**
     * Stores {@code query} without {@code SnapPlane} and without the
     * already-present check. {@code FindFloatPlane} always snaps; tests use
     * this so a distance that snapping would round can still sit in the
     * neighbor bucket beside a newer plane.
     */
    void insertUnsnapped(Snap query) {
        if (query == null) {
            return;
        }
        storeNew(query);
    }

    private void storeNew(Snap snapped) {
        float nx = (float) snapped.normal().x();
        float ny = (float) snapped.normal().y();
        float nz = (float) snapped.normal().z();
        float dist = (float) snapped.dist();
        boolean axial = nx == 1f || nx == -1f || ny == 1f || ny == -1f || nz == 1f || nz == -1f;
        boolean negative = nx < 0f || ny < 0f || nz < 0f;
        if (axial && negative) {
            prepend(-nx, -ny, -nz, -dist);
            prepend(nx, ny, nz, dist);
        } else {
            prepend(nx, ny, nz, dist);
            prepend(-nx, -ny, -nz, -dist);
        }
    }

    /**
     * Read-only. World snap, then the entity-end shift of the plane the table
     * kept, then that model plane's own lookup. True when the result is the
     * stored plane with no slack.
     */
    public boolean resolvesExact(
            Vector3d p0, Vector3d p1, Vector3d p2,
            DPlane stored, Vector3d origin, int decimals
    ) {
        Snap world = HammerPlane.worldSnap(p0, p1, p2, decimals);
        if (world == null) {
            return false;
        }
        Snap kept = findOrSelf(world);
        Snap result = kept;
        if (origin != null && (origin.x() != 0 || origin.y() != 0 || origin.z() != 0)) {
            Snap shifted = HammerPlane.shiftOrigin(kept, origin);
            if (shifted == null) {
                return false;
            }
            result = findOrSelf(shifted);
        }
        return HammerPlane.sameExact(result, stored);
    }

    /**
     * Inserts the world plane of the written triple and, when {@code origin}
     * is set, the model plane vbsp derives from the kept world plane.
     * Returns that kept world plane.
     */
    public Snap commitWritten(Vector3d p0, Vector3d p1, Vector3d p2, Vector3d origin, int decimals) {
        Snap world = HammerPlane.worldSnap(p0, p1, p2, decimals);
        if (world == null) {
            return null;
        }
        Snap kept = findOrSelf(world);
        insert(world);
        if (origin != null && (origin.x() != 0 || origin.y() != 0 || origin.z() != 0)) {
            insert(HammerPlane.shiftOrigin(kept, origin));
        }
        return kept;
    }

    /**
     * Axial box bevels for one accepted brush ({@code AddBrushBevels} stops
     * before the edge bevels when every direction is already present).
     * {@code sideWorldPlanes} are the kept world planes of the written sides.
     * Bounds are the float AABB of the placed windings, in world space.
     */
    public void commitAxialBounds(Iterable<Snap> sideWorldPlanes, Iterable<? extends Iterable<Vector3d>> windings) {
        float[] mins = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        float[] maxs = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        boolean any = false;
        if (windings != null) {
            for (Iterable<Vector3d> winding : windings) {
                if (winding == null) {
                    continue;
                }
                for (Vector3d vertex : winding) {
                    float x = (float) vertex.x();
                    float y = (float) vertex.y();
                    float z = (float) vertex.z();
                    if (x < mins[0]) {
                        mins[0] = x;
                    }
                    if (y < mins[1]) {
                        mins[1] = y;
                    }
                    if (z < mins[2]) {
                        mins[2] = z;
                    }
                    if (x > maxs[0]) {
                        maxs[0] = x;
                    }
                    if (y > maxs[1]) {
                        maxs[1] = y;
                    }
                    if (z > maxs[2]) {
                        maxs[2] = z;
                    }
                    any = true;
                }
            }
        }
        if (!any) {
            return;
        }
        for (int axis = 0; axis < 3; axis++) {
            for (int dir = -1; dir <= 1; dir += 2) {
                if (hasAxial(sideWorldPlanes, axis, dir)) {
                    continue;
                }
                float nx = axis == 0 ? dir : 0f;
                float ny = axis == 1 ? dir : 0f;
                float nz = axis == 2 ? dir : 0f;
                float dist = dir == 1 ? maxs[axis] : -mins[axis];
                insert(new Snap(new Vector3d(nx, ny, nz), dist));
            }
        }
    }

    private static boolean hasAxial(Iterable<Snap> planes, int axis, int dir) {
        if (planes == null) {
            return false;
        }
        float want = dir;
        for (Snap plane : planes) {
            if (plane == null || plane.normal() == null) {
                continue;
            }
            float component = axis == 0
                    ? (float) plane.normal().x()
                    : axis == 1 ? (float) plane.normal().y() : (float) plane.normal().z();
            if (component == want) {
                return true;
            }
        }
        return false;
    }

    private void prepend(float nx, float ny, float nz, float dist) {
        int bucket = hash(dist);
        heads[bucket] = new Node(nx, ny, nz, dist, heads[bucket]);
    }

    private static int hash(float dist) {
        return ((int) Math.abs(dist) / 8) & (HASHES - 1);
    }

    private static boolean planeEqual(Node node, float nx, float ny, float nz, float dist) {
        return Math.abs(node.nx - nx) < NORMAL_EPS
                && Math.abs(node.ny - ny) < NORMAL_EPS
                && Math.abs(node.nz - nz) < NORMAL_EPS
                && Math.abs(node.dist - dist) < DIST_EPS;
    }

    private static final class Node {
        final float nx;
        final float ny;
        final float nz;
        final float dist;
        final Node next;

        Node(float nx, float ny, float nz, float dist, Node next) {
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.dist = dist;
            this.next = next;
        }

        Snap snap() {
            return new Snap(new Vector3d(nx, ny, nz), dist);
        }
    }
}
