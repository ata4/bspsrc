/*
 ** 2013 May 23
 **
 ** The author disclaims copyright to this source code.  In place of
 ** a legal notice, here is a blessing:
 **    May you do good and not evil.
 **    May you find forgiveness for yourself and forgive others.
 **    May you share freely, never taking more than you give.
 */
package info.ata4.bspsrc.decompiler.modules;

import info.ata4.bspsrc.common.util.AlphanumComparator;
import info.ata4.bspsrc.decompiler.VmfWriter;
import info.ata4.bspsrc.decompiler.modules.entity.Camera;
import info.ata4.bspsrc.decompiler.modules.geom.HammerFaceIds;
import info.ata4.bspsrc.lib.BspFileReader;
import info.ata4.bspsrc.lib.entity.Entity;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.awt.*;
import java.util.List;
import java.util.*;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * VMF metadata control class.
 * 
 * @author Nico Bergemann <barracuda415 at yahoo.de>
 */
public class VmfMeta extends ModuleDecompile {

    // logger
    private static final Logger L = LogManager.getLogger();

    // Fixed seed: visgroup colours are created in a fixed order, so the same
    // BSP gives the same VMF bytes.
    private final Random random = new Random(0x5EEDL);

    // UID mappings
    private Map<Integer, Integer> faceUIDs = new HashMap<>();
    private Map<Integer, Integer> origFaceUIDs = new HashMap<>();
    private Map<Integer, Integer> dispinfoUIDs = new HashMap<>();

    // UID blacklist
    private Set<Integer> uidbl = new HashSet<>();

    // Ids already written into the VMF. A stored face id must not reuse one.
    private final Set<Integer> issuedIds = new HashSet<>();

    // VMF unique ID
    private int uid = 0;

    private int storedIdsUsed;
    private HammerFaceIds hammerFaceIds;

    // reserved visgroup ids. Main use for nmrih objectives visgroups
    private Map<List<String>, Integer> reservedVisgroups = new HashMap<>();
    // number for indexing every visgroup incrementally
    private int visgroupIndex = 0;
    // visgroup root node. Will not actualy be written in the final vmf but rather serves as the root node which contains every visgroup
    private Visgroup rootVisgroup = new Visgroup("root", null);

    // camera list
    private List<Camera> cameras = new ArrayList<>();

    private Entity worldspawn;

    public VmfMeta(BspFileReader reader, VmfWriter writer) {
        super(reader, writer);

        worldspawn = bsp.entities.stream()
                .filter(entity -> entity.getClassName().equalsIgnoreCase("worldspawn"))
                .findAny()
                .orElseGet(() -> {
                    L.warn("Couldn't find worldspawn entity. This may be due to the map having stripped " +
                            "entities. Some information like skybox and detail sprites will be missing, " +
                            "because these are saved in the worldspawn entity");

                    return new Entity("worldspawn");
                });

        // print existing map comment
        if (worldspawn.getValue("comment") != null) {
            L.info("Map comment: {}", worldspawn.getValue("comment"));
        }
    }

    public Set<Integer> getUIDBlackList() {
        return uidbl;
    }

    /**
     * Returns a new VMF unique ID.
     * 
     * @return UID
     */
    public int getUID() {
        int id;
        if (uidbl.isEmpty()) {
            id = uid++;
        } else {
            // increment ID until it's not found in the blacklist anymore
            do {
                uid++;
            } while (uidbl.contains(uid));
            id = uid;
        }
        issuedIds.add(id);
        return id;
    }

    /**
     * Uses a side id stored in the BSP when that number is still free.
     *
     * @param id stored id, or -1 when there is nothing to restore
     * @return the id, or -1 when it was missing or already taken
     */
    public int takeStoredId(int id) {
        if (id < 0 || uidbl.contains(id) || issuedIds.contains(id)) {
            return -1;
        }
        uidbl.add(id);
        issuedIds.add(id);
        storedIdsUsed++;
        return id;
    }

    public int getStoredIdsUsed() {
        return storedIdsUsed;
    }

    /** Non-displacement fragments of this original face, or -1. */
    public int storedIdForOrigFace(int origFace) {
        return hammerFaceIds().idForOrigFace(origFace);
    }

    /** Displacement fragments of this original face, or -1. */
    public int storedIdForDispOrigFace(int origFace) {
        return hammerFaceIds().idForDispOrigFace(origFace);
    }

    /** Id of one final face, or -1. */
    public int storedIdForFace(int face) {
        return hammerFaceIds().idForFace(face);
    }

    private HammerFaceIds hammerFaceIds() {
        if (hammerFaceIds == null) {
            reader.loadFaceIds();
            hammerFaceIds = HammerFaceIds.index(bsp.faceIds, bsp.faces);
        }
        return hammerFaceIds;
    }

    /**
     * Returns the VMF UID for the corresponding face index.
     * It automatically looks up the original face if the split face wasn't found.
     * 
     * @param iface face index
     * @return brush side ID or -1 if the index isn't mapped yet
     */
    public int getFaceUID(int iface) {
        if (faceUIDs.containsKey(iface)) {
            return faceUIDs.get(iface);
        } else {
            // try origface
            int ioface = bsp.faces.get(iface).origFace;
            if (origFaceUIDs.containsKey(ioface)) {
                return origFaceUIDs.get(ioface);
            }
        }

        // not found
        return -1;
    }

    /**
     * Sets the VMF UID for the given face index.
     * 
     * @param iface face index
     * @param id VMF UID generated by {@link #getUID}
     * @return previously mapped UID or <tt>null</tt> if there was no mapping
     */
    public Integer setFaceUID(int iface, int id) {
        return faceUIDs.put(iface, id);
    }

    /**
     * Sets the VMF UID for the given original face index.
     * 
     * @param iface face index
     * @param id VMF UID generated by {@link #getUID}
     * @return previously mapped UID or <tt>null</tt> if there was no mapping
     */
    public Integer setOrigFaceUID(int iface, int id) {
        return origFaceUIDs.put(iface, id);
    }

    /**
     * Returns the VMF UID for the corresponding dispInfo index.
     * 
     * @param idispinfo dispinfo index
     * @return brush side ID or -1 if the index isn't mapped yet
     */
    public int getDispInfoUID(int idispinfo) {
        if (dispinfoUIDs.containsKey(idispinfo)) {
            return dispinfoUIDs.get(idispinfo);
        }

        // not found
        return -1;
    }

    /**
     * Sets the VMF UID for the given displacement info index.
     * 
     * @param idispinfo dispinfo index
     * @param id VMF UID generated by {@link #getUID}
     * @return previously mapped UID or <tt>null</tt> if there was no mapping
     */
    public Integer setDispInfoUID(int idispinfo, int id) {
        return dispinfoUIDs.put(idispinfo, id);
    }

    public void appendComment(String comment) {
        String previousComment = getComment()
                .map(s -> s + " | ")
                .orElse("");

        worldspawn.setValue("comment", previousComment + comment);
    }

    public Optional<String> getComment() {
        return Optional.ofNullable(worldspawn.getValue("comment"));
    }

    /**
     * Writes the worldspawn header
     */
    public void writeWorldHeader() {
        writer.start("world");
        writer.put("id", getUID());
        writer.put(worldspawn);
        writer.put("classname", "worldspawn");
    }

    /**
     * Writes the worldspawn footer
     */
    public void writeWorldFooter() {
        writer.end("world");
    }

    public void writeVisgroups() {
        if (rootVisgroup.visgroups.isEmpty()) {
            return;
        }

        writer.start("visgroups");
        rootVisgroup.visgroups.forEach(this::writeVisgroup);
        writer.end("visgroups");
    }

    private void writeVisgroup(Visgroup visgroup) {
        if (!visgroup.isTreeUsed()) {
            return;
        }

        writer.start("visgroup");

        writer.put("name", visgroup.name);
        writer.put("visgroupid", visgroup.id);
        writer.put("color", String.format("%s %s %s",
                visgroup.getColor().getRed(),
                visgroup.getColor().getBlue(),
                visgroup.getColor().getGreen()));

        visgroup.visgroups.forEach(this::writeVisgroup);

        writer.end("visgroup");
    }

    public void writeMetaVisgroup(String visgroupName) {
        writeMetaVisgroups(Collections.singletonList(rootVisgroup.getVisgroup(visgroupName)));
    }

    public void writeMetaVisgroups(List<Visgroup> visgroups) {
        writer.start("editor");
        for (Visgroup vg : visgroups) {
            if (vg == rootVisgroup) {
                throw new IllegalArgumentException("Root visgroup cannot be written");
            }
            if (vg.getRootVisgroup() != rootVisgroup) {
                throw new IllegalArgumentException(String.format(
                        "Visgroup '%s' is not part of this VmfMetas' root visgroup",
                        String.join("/", vg.getVisgroupPath())
                ));
            }

            writer.put("visgroupid", vg.id);
            vg.used = true;
        }
        writer.end("editor");
    }

    /**
     * This method returns the root visgroup, which holds every visgroup
     * that will be written into the final vmf.
     * <p>Child visgroups can be created by calling {@link Visgroup#getVisgroup(String)}
     * on the result object.
     *
     * @return the root visgroup
     * @see Visgroup#getVisgroup(String)
     */
    public Visgroup visgroups() {
        return rootVisgroup;
    }

    /**
     * Returns a new visgroup id for the specified visgroup. This method either just incrementally
     * returns a new integer or, if there exists a reseverd id for this visgroup, it returns this one.
     *
     * @param vg The specific visgroup, for which a new id should be created/retrieved
     * @return a new/resevered integer id for the specified visgroup
     */
    private int getNewVisgroupId(Visgroup vg) {
        return Optional.ofNullable(reservedVisgroups.get(vg.getVisgroupPath()))
                .orElseGet(() -> IntStream.generate(() -> visgroupIndex++)
                        .filter(id -> !reservedVisgroups.containsValue(id))
                        .findFirst()
                        .orElseThrow(RuntimeException::new));
    }

    /**
     * Overloaded method for {@link #reserveVisgroupId(int, List)}
     *
     * @param visgroupId Integer id, the specified visgroup will use in the vmf
     * @param visgroupNames Visgroup path which should use a specific id.
     *                      Each element in this list correspond to a 'node' in the visgroup path.
     *                      The first node is the root node, the second one the child of that node and so on...
     * @throws VisgroupException if the specified id is already taken by a visgroup
     * @see #reserveVisgroupId(int, List)
     */
    public void reserveVisgroupId(int visgroupId, String... visgroupNames) throws VisgroupException {
        reserveVisgroupId(visgroupId, Arrays.asList(visgroupNames));
    }

    /**
     * Reserves the specified id for the specified visgroup.
     * <p>This reserves the specified id to be used for the specified visgroup path.
     *
     * <p><b>WARNING:</b> Any calls to this method must be made <b>before</b> any subsequent calls are made to
     * either {@link #writeMetaVisgroup(String)} or {@link #writeMetaVisgroups(List)}.
     * Else no guarantee can be made that the specified id can be reserved!
     *
     * @param visgroupId Integer id, the specified visgroup will use in the vmf
     * @param visgroupPath Visgroup path which should use a specific id.
     *                     Each element in this list correspond to a 'node' in the visgroup path.
     *                     The first node is the root node, the second one the child of that node and so on...
     * @throws VisgroupException if the specified id is already taken by a visgroup
     */
    public void reserveVisgroupId(int visgroupId, List<String> visgroupPath) throws VisgroupException {
        if (visgroupPath.isEmpty() || visgroupPath.stream().anyMatch(String::isEmpty)) {
            throw new IllegalArgumentException("Invalid visgroup path: " + visgroupPath);
        }

        // We add the 'root' visgroup as first element, because internally we always include it
        // Eg: Visgroup.getVisgroupPath() always has the root visgroup as first element
        List<String> visgroupPathFixed = new ArrayList<>(visgroupPath);
        visgroupPathFixed.add(0, rootVisgroup.name);

        if (rootVisgroup.containsVisgroupId(visgroupId)) {
            throw new VisgroupException(String.format("Tried to reserve already taken visgroup id %d to '%s'",
                    visgroupId,
                    String.join("/", visgroupPathFixed)));
        }

        // Find a duplicate with the same reserved id
        Optional<List<String>> duplicatedVisgroupPath = reservedVisgroups.entrySet().stream()
                .filter(entry -> entry.getValue() == visgroupId)
                .map(Map.Entry::getKey)
                .findAny();

        if (duplicatedVisgroupPath.isPresent()) {
            throw new VisgroupException(String.format(
                    "Tried to reserve visgroup %s with id %d, which is already reserved by %s",
                    String.join("/", visgroupPathFixed),
                    visgroupId,
                    String.join("/", duplicatedVisgroupPath.get())
            ));
        }
        if (reservedVisgroups.containsKey(visgroupPathFixed)) {
            L.warn(String.format(
                    "Visgroup '%s' is already reserved with id %d, overwriting with %d",
                    String.join("/", visgroupPathFixed),
                    reservedVisgroups.get(visgroupPathFixed),
                    visgroupId
            ));
        }

        reservedVisgroups.put(new ArrayList<>(visgroupPathFixed), visgroupId);
    }

    public void writeCameras() {
        writer.start("cameras");

        if (cameras.isEmpty()) {
            writer.put("activecamera", -1);
        } else {
            writer.put("activecamera", 0);

            for (Camera camera : cameras) {
                writer.start("camera");
                writer.put("position", camera.pos, 2);
                writer.put("look", camera.look, 2);
                writer.end("camera");
            }
        }

        writer.end("cameras");
    }

    public List<Camera> getCameras() {
        return cameras;
    }

    /**
     * Class for representing visgroups in a tree like structure
     */
    public class Visgroup
    {
        private final String name;
        private final int id;
        private Color color;

        private final Visgroup parent;
        private final SortedSet<Visgroup> visgroups = new TreeSet<>(Comparator.comparing(vg -> vg.name, AlphanumComparator.COMPARATOR));

        private boolean used = false;

        private Visgroup(String name, Visgroup parent) {
            if (name.isEmpty()) {
                throw new IllegalArgumentException("A visgroup cannot have an empty name");
            }

            this.name = name;
            this.color = getNewVisgroupColor();
            this.parent = parent;

            if (parent != null) {
                parent.visgroups.add(this);
            }

            // Call last, else we might get problems because variables like 'parent' are not set
            this.id = getNewVisgroupId(this);
        }

        /**
         * @param visgroupName The name of the searched for visgroup
         * @return the child visgroup of this object with the specified name.
         */
        public Visgroup getVisgroup(String visgroupName) {
            if (name.isEmpty()) {
                throw new IllegalArgumentException("A visgroup cannot have an empty name");
            }

            return visgroups.stream()
                    .filter(visgroup -> visgroup.name.equals(visgroupName))
                    .findAny()
                    .orElseGet(() -> new Visgroup(visgroupName, this));
        }

        private Visgroup getRootVisgroup() {
            Visgroup root = this;
            while (root.parent != null) {
                root = root.parent;
            }
            return root;
        }

        private List<String> getVisgroupPath() {
            ArrayList<String> path = new ArrayList<>();
            path.add(name);

            Visgroup vg = this;
            while ((vg = vg.parent) != null) {
                path.add(0, vg.name);
            }

            return path;
        }

        /**
         * @return {@code true}, if any visgroup in this tree is flag as used
         * @see #used
         */
        private boolean isTreeUsed() {
            return visgroupStream().anyMatch(vg -> vg.used);
        }

        /**
         * @param id The specified visgroup id to test for
         * @return {@code true}, if any visgroup, with the specified id, exist in this tree
         */
        private boolean containsVisgroupId(int id) {
            return visgroupStream().anyMatch(vg -> vg.id == id);
        }

        /**
         * @return a {@link Stream} of all visgroup objects in this tree
         */
        private Stream<Visgroup> visgroupStream() {
            return Stream.concat(Stream.of(this), visgroups.stream().flatMap(Visgroup::visgroupStream));
        }

        public Visgroup setColor(Color color) {
            Objects.requireNonNull(color);
            this.color = color;
            return this;
        }

        public Color getColor() {
            return color;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;

            Visgroup visgroup = (Visgroup) o;

            return id == visgroup.id;
        }

        @Override
        public int hashCode() {
            return id;
        }

        private Color getNewVisgroupColor() {
            float hue = random.nextFloat();
            float saturation = random.nextFloat() * 0.8f + 0.1f;
            float luminance = random.nextFloat() * 0.4f + 0.5f;
            return Color.getHSBColor(hue, saturation, luminance);
        }
    }

    public static class VisgroupException extends Exception {
        public VisgroupException() {
        }

        public VisgroupException(String message) {
            super(message);
        }

        public VisgroupException(String message, Throwable cause) {
            super(message, cause);
        }

        public VisgroupException(Throwable cause) {
            super(cause);
        }

        public VisgroupException(String message, Throwable cause, boolean enableSuppression, boolean writableStackTrace) {
            super(message, cause, enableSuppression, writableStackTrace);
        }
    }
}
